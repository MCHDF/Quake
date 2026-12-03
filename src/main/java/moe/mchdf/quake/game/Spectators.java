package moe.mchdf.quake.game;

import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import moe.mchdf.quake.item.SpectatorItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.RayTraceResult;

/**
 * 진행 중인 판의 관전자. 게임 중에 참여해 다음 판을 기다리는 사람이 게임 월드를 본다.
 *
 * <p>관전은 두 상태를 오간다.
 * <ul>
 *   <li><b>자유 비행</b>: 어드벤처 모드로 날아다닌다. 모든 플레이어에게서 숨겨지고 레일건 빔도 지나간다.
 *       핫바의 나침반으로 플레이어 목록을, 침대로 대기열 나가기를 쓴다.</li>
 *   <li><b>대상 관전</b>: 바라보는 참가자를 클릭하거나 목록에서 고르면 관전 모드로 바뀌어 그 사람 시점을 따라간다.
 *       웅크리면(Shift) 시점이 풀리면서 그 자리에서 다시 자유 비행으로 돌아온다.</li>
 * </ul>
 * 두 상태 모두 월드 보더 밖이나 다른 월드로 갈 수 없다.
 * 채팅은 참가자 채팅을 참가자와 관전자가, 관전자 채팅은 관전자만, 그 밖의(로비) 채팅은 로비만 본다.
 *
 * <p>채팅 이벤트와 발광 패킷 처리({@code SpectatorGlow})는 서버 스레드 밖에서 읽으므로 상태는 동시성 집합에 둔다.
 * 바꾸는 것은 서버 스레드뿐이다.
 */
public final class Spectators implements Listener {
    /** 바라보는 참가자를 클릭해 관전할 수 있는 거리 */
    static final double SELECT_RANGE = 64.0D;
    private static final double SELECT_MARGIN = 0.5D;
    private static final int MENU_SIZE = 54;

    private final Plugin plugin;
    private final Supplier<? extends Collection<? extends Player>> onlinePlayers;
    private final Set<UUID> spectators = ConcurrentHashMap.newKeySet();
    /** 이번 판 참가자(진행 중일 때만). 엔티티 ID로도 찾을 수 있게 따로 둔다. */
    private final Map<UUID, Integer> players = new ConcurrentHashMap<>();
    private final Map<Integer, Player> playerEntities = new ConcurrentHashMap<>();
    private volatile World gameWorld;
    /** 관전을 시작하는 자리. 보더 밖으로 끌려간 관전자를 되돌릴 때도 쓴다. */
    private Supplier<Location> home;
    private Function<Player, String> teamOf = player -> null;
    private Consumer<Player> leaveAction = player -> {
    };

    private enum Group {
        PLAYING, SPECTATING, LOBBY
    }

    public Spectators(Plugin plugin) {
        this(plugin, Bukkit::getOnlinePlayers);
    }

    Spectators(Plugin plugin, Supplier<? extends Collection<? extends Player>> onlinePlayers) {
        this.plugin = plugin;
        this.onlinePlayers = onlinePlayers;
    }

    /** 침대(대기열 나가기)를 눌렀을 때 할 일. 대기열에서 빼고 로비로 보내는 것은 {@link GameSession}이 한다. */
    public void setLeaveAction(Consumer<Player> leaveAction) {
        this.leaveAction = leaveAction;
    }

    /** 판이 시작됐다. 이 참가자들이 관전 대상이 되고 채팅이 나뉜다. {@code home}은 관전을 시작하는 자리 */
    void startRound(World world, Collection<Player> playing, Supplier<Location> home,
                    Function<Player, String> teamOf) {
        gameWorld = world;
        this.home = home;
        this.teamOf = teamOf;
        players.clear();
        playerEntities.clear();
        for (Player player : playing) {
            players.put(player.getUniqueId(), player.getEntityId());
            playerEntities.put(player.getEntityId(), player);
        }
    }

    /** 참가자가 판에서 나갔다. */
    void removePlaying(Player player) {
        Integer entityId = players.remove(player.getUniqueId());
        if (entityId != null) {
            playerEntities.remove(entityId);
        }
    }

    /** 판이 끝났다. 관전자는 {@link GameSession}이 먼저 로비로 보낸 뒤 부른다. */
    void endRound() {
        gameWorld = null;
        home = null;
        teamOf = player -> null;
        players.clear();
        playerEntities.clear();
        spectators.clear();
    }

    /**
     * 관전을 시작한다. 발광 패킷이 첫 화면부터 붙도록 목록에 먼저 넣고 나서 게임 월드로 옮긴다.
     * 옮기지 못하면(다른 플러그인이 막는 등) 되돌리고 {@code false}를 돌려준다.
     */
    boolean add(Player player) {
        if (gameWorld == null || home == null || !spectators.add(player.getUniqueId())) {
            return false;
        }
        GameMode previous = player.getGameMode();
        player.closeInventory();
        if (!player.teleport(home.get())) {
            spectators.remove(player.getUniqueId());
            player.setGameMode(previous);
            return false;
        }
        player.getInventory().clear();
        player.setItemOnCursor(null);
        SpectatorItems.give(player);
        for (Player other : onlinePlayers.get()) {
            if (!other.equals(player)) {
                other.hidePlayer(plugin, player);
            }
        }
        fly(player);
        player.sendMessage(Component.text("관전 중입니다. 플레이어를 바라보고 클릭하거나 나침반으로 골라 관전하세요.",
                NamedTextColor.GRAY));
        return true;
    }

    /** 자유 비행 상태로 둔다: 어드벤처 모드로 바꾸면 비행 허용이 꺼지므로 그 뒤에 다시 켠다. */
    private void fly(Player player) {
        player.setGameMode(GameMode.ADVENTURE);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setCollidable(false);
    }

    /** 참가자 {@code target}의 시점으로 관전을 시작한다. 이번 판 참가자가 아니면 아무것도 하지 않는다. */
    boolean follow(Player spectator, Player target) {
        if (!isSpectator(spectator.getUniqueId()) || !players.containsKey(target.getUniqueId())
                || !target.isOnline() || !inside(target.getLocation())) {
            return false;
        }
        spectator.closeInventory();
        spectator.setGameMode(GameMode.SPECTATOR);
        spectator.setSpectatorTarget(target);
        if (spectator.getSpectatorTarget() != target) {
            fly(spectator);
            return false;
        }
        return true;
    }

    /**
     * 매초 부른다. 보더 밖에 있는 관전자는 시점을 풀고 관전 시작 자리로 되돌린다(관전하던 참가자가 처치당하면 시점이 보더 밖에
     * 놓일 수 있는 킬캠 카메라를 따라가는데, 이 이동은 이동 이벤트를 거치지 않는다). 대상 없이 관전 모드에 남은 관전자는
     * 자유 비행으로 돌리고, 지금 상태에 맞는 조작 안내를 액션바에 띄운다.
     */
    void keepInside() {
        if (gameWorld == null || home == null) {
            return;
        }
        for (Player player : online(spectators)) {
            if (!inside(player.getLocation())) {
                if (player.getSpectatorTarget() != null) {
                    player.setSpectatorTarget(null);
                }
                player.teleport(home.get());
            }
            if (player.getGameMode() == GameMode.SPECTATOR && !(player.getSpectatorTarget() instanceof Player)) {
                fly(player);
            }
            player.sendActionBar(hint(player));
        }
    }

    private static Component hint(Player player) {
        if (player.getSpectatorTarget() instanceof Player target) {
            return Component.textOfChildren(
                    Component.text(target.getName(), NamedTextColor.WHITE, TextDecoration.BOLD),
                    Component.text(" 관전 중  ·  웅크리기(Shift)로 나가기", NamedTextColor.GRAY));
        }
        return Component.text("플레이어를 바라보고 클릭하면 관전합니다", NamedTextColor.GRAY);
    }

    /** 관전을 끝낸다. 비행·숨김을 되돌리고, 로비로 보내는 것은 부른 쪽이 한다. */
    boolean remove(Player player) {
        return remove(player.getUniqueId());
    }

    boolean remove(UUID id) {
        if (!spectators.remove(id)) {
            return false;
        }
        for (Player player : online(Set.of(id))) {
            // 관전 모드에서 비행을 끄면 떨어지므로 어드벤처로 먼저 돌린다. 목록에서 이미 빠졌으니 자유 비행으로 돌아가지 않는다.
            if (player.getGameMode() == GameMode.SPECTATOR) {
                player.setGameMode(GameMode.ADVENTURE);
            }
            player.setFlying(false);
            player.setAllowFlight(false);
            player.setCollidable(true);
            for (Player other : onlinePlayers.get()) {
                other.showPlayer(plugin, player);
            }
        }
        return true;
    }

    List<UUID> list() {
        return List.copyOf(spectators);
    }

    public boolean isSpectator(UUID id) {
        return spectators.contains(id);
    }

    /** 엔티티 ID가 이번 판 참가자면 그 플레이어, 아니면 {@code null}. 관전자에게 발광해 보일 대상이다. */
    public Player playerByEntityId(int entityId) {
        return playerEntities.get(entityId);
    }

    private List<Player> online(Collection<UUID> ids) {
        List<Player> result = new ArrayList<>();
        for (Player player : onlinePlayers.get()) {
            if (ids.contains(player.getUniqueId())) {
                result.add(player);
            }
        }
        return result;
    }

    private boolean isFlying(Player player) {
        return isSpectator(player.getUniqueId()) && player.getGameMode() != GameMode.SPECTATOR;
    }

    /** 바라보는 방향(블록에 가리지 않은)에 있는 참가자를 관전한다. */
    private void followLookedAt(Player spectator) {
        Location eye = spectator.getEyeLocation();
        RayTraceResult result = spectator.getWorld().rayTrace(eye, eye.getDirection(), SELECT_RANGE,
                FluidCollisionMode.NEVER, true, SELECT_MARGIN,
                entity -> entity instanceof Player player && players.containsKey(player.getUniqueId()));
        if (result != null && result.getHitEntity() instanceof Player target) {
            follow(spectator, target);
        }
    }

    // ---- 플레이어 목록 메뉴 ----

    void openMenu(Player spectator) {
        List<Player> targets = online(players.keySet());
        MenuHolder holder = new MenuHolder(targets.stream().map(Player::getUniqueId).toList());
        int size = Math.min(MENU_SIZE, Math.max(9, (targets.size() + 8) / 9 * 9));
        holder.inventory = Bukkit.createInventory(holder, size, Component.text("관전할 플레이어", NamedTextColor.DARK_GRAY));
        for (int slot = 0; slot < Math.min(size, targets.size()); slot++) {
            holder.inventory.setItem(slot, head(targets.get(slot)));
        }
        spectator.openInventory(holder.inventory);
    }

    private ItemStack head(Player target) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        item.editMeta(SkullMeta.class, meta -> {
            meta.setOwningPlayer(target);
            meta.displayName(Component.text(target.getName(), GameTeams.colorOf(teamOf.apply(target)))
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(Component.text("클릭하여 관전합니다.", NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false)));
        });
        return item;
    }

    private static final class MenuHolder implements InventoryHolder {
        private final List<UUID> targets;
        private Inventory inventory;

        private MenuHolder(List<UUID> targets) {
            this.targets = targets;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    // ---- 이벤트 ----

    /** 새로 들어온 사람에게도 관전자는 보이지 않는다. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        for (Player spectator : online(spectators)) {
            event.getPlayer().hidePlayer(plugin, spectator);
        }
    }

    /** 판이 진행 중일 때만 채팅을 나눈다. 콘솔 같은 플레이어가 아닌 수신자는 그대로 둔다. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (gameWorld == null) {
            return;
        }
        Group sender = group(event.getPlayer().getUniqueId());
        event.viewers().removeIf(viewer -> viewer instanceof Player player
                && !canSee(sender, group(player.getUniqueId())));
    }

    private Group group(UUID id) {
        if (players.containsKey(id)) {
            return Group.PLAYING;
        }
        return spectators.contains(id) ? Group.SPECTATING : Group.LOBBY;
    }

    private static boolean canSee(Group sender, Group viewer) {
        return switch (sender) {
            case PLAYING -> viewer == Group.PLAYING || viewer == Group.SPECTATING;
            case SPECTATING -> viewer == Group.SPECTATING;
            case LOBBY -> viewer == Group.LOBBY;
        };
    }

    /** 월드 보더 밖으로 날아가지 못하게 한다. */
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (isSpectator(event.getPlayer().getUniqueId()) && !inside(event.getTo())) {
            event.setCancelled(true);
        }
    }

    /**
     * 명령어 등 어떤 순간이동으로도 다른 월드나 월드 보더 밖으로 가지 못하게 한다. 관전 모드의 숫자 키 메뉴로 하는 순간이동은
     * 벽을 통과하는 자유 시점이 되므로 아예 막는다. 관전을 끝내고 로비로 보낼 때는 목록에서 먼저 빼므로 막히지 않는다.
     */
    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (isSpectator(event.getPlayer().getUniqueId())
                && (!inside(event.getTo()) || event.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE)) {
            event.setCancelled(true);
        }
    }

    /** 관전 대상은 이번 판 참가자만 */
    @EventHandler(ignoreCancelled = true)
    public void onStartSpectating(PlayerStartSpectatingEntityEvent event) {
        if (isSpectator(event.getPlayer().getUniqueId())
                && !(event.getNewSpectatorTarget() instanceof Player target
                        && players.containsKey(target.getUniqueId()))) {
            event.setCancelled(true);
        }
    }

    /**
     * 웅크려 시점을 풀었거나, 대상이 게임을 떠나 시점이 풀렸다. 그 자리에서 자유 비행으로 돌아온다.
     * 이벤트 도중에 게임 모드를 바꾸지 않도록 다음 틱에 처리한다.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStopSpectating(PlayerStopSpectatingEntityEvent event) {
        Player player = event.getPlayer();
        if (!isSpectator(player.getUniqueId())) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && isSpectator(player.getUniqueId())
                    && player.getGameMode() == GameMode.SPECTATOR && player.getSpectatorTarget() == null) {
                fly(player);
            }
        });
    }

    /** 나침반(우클릭) → 목록, 침대(우클릭) → 대기열 나가기, 그 밖의 클릭 → 바라보는 참가자 관전 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!isSpectator(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND || !isFlying(player)) {
            return;
        }
        boolean rightClick = event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (rightClick && SpectatorItems.isTarget(event.getItem())) {
            openMenu(player);
        } else if (rightClick && SpectatorItems.isLeave(event.getItem())) {
            leaveAction.accept(player);
        } else if (event.getAction() != Action.PHYSICAL) {
            followLookedAt(player);
        }
    }

    /** 가까이 있는 참가자를 직접 때리면 피해 없이 그 사람을 관전한다. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        if (!isSpectator(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        if (isFlying(player) && event.getAttacked() instanceof Player target) {
            follow(player, target);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (!isSpectator(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND && isFlying(player)
                && event.getRightClicked() instanceof Player target) {
            follow(player, target);
        }
    }

    /** 관전자는 핫바 아이템을 옮길 수 없다. 플레이어 목록에서 고르면 그 사람을 관전한다. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isSpectator(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getView().getTopInventory().getHolder() instanceof MenuHolder holder)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= holder.targets.size()) {
            return;
        }
        UUID targetId = holder.targets.get(slot);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player target = Bukkit.getPlayer(targetId);
            player.closeInventory();
            if (target == null || !follow(player, target)) {
                player.sendMessage(Component.text("지금은 그 플레이어를 관전할 수 없습니다.", NamedTextColor.RED));
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (isSpectator(event.getWhoClicked().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent event) {
        if (isSpectator(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (isSpectator(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(EntityPickupItemEvent event) {
        if (isSpectator(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    private boolean inside(Location location) {
        World world = gameWorld;
        return world != null && location != null && world.equals(location.getWorld())
                && world.getWorldBorder().isInside(location);
    }
}
