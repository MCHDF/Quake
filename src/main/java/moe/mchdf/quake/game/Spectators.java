package moe.mchdf.quake.game;

import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * 진행 중인 판의 관전자. 게임 중에 참여해 다음 판을 기다리는 사람이 관전 모드로 게임 월드를 본다.
 *
 * <ul>
 *   <li>관전 대상은 이번 판 참가자만 고를 수 있다(플레이어 클릭, 숫자 키 메뉴는 바닐라 그대로).</li>
 *   <li>월드 보더 밖으로 나가거나 다른 월드로 순간이동할 수 없다.</li>
 *   <li>채팅: 참가자 채팅은 참가자와 관전자가, 관전자 채팅은 관전자만, 그 밖의(로비) 채팅은 로비만 본다.</li>
 * </ul>
 *
 * <p>채팅 이벤트와 발광 패킷 처리({@code SpectatorGlow})는 서버 스레드 밖에서 읽으므로 상태는 동시성 집합에 둔다.
 * 바꾸는 것은 서버 스레드({@link GameSession})뿐이다.
 */
public final class Spectators implements Listener {
    private final Set<UUID> spectators = ConcurrentHashMap.newKeySet();
    /** 이번 판 참가자(진행 중일 때만). 엔티티 ID로도 찾을 수 있게 따로 둔다. */
    private final Map<UUID, Integer> players = new ConcurrentHashMap<>();
    private final Map<Integer, Player> playerEntities = new ConcurrentHashMap<>();
    private volatile World gameWorld;
    /** 관전을 시작하는 자리. 보더 밖으로 끌려간 관전자를 되돌릴 때도 쓴다. */
    private Supplier<Location> home;

    private enum Group {
        PLAYING, SPECTATING, LOBBY
    }

    /** 판이 시작됐다. 이 참가자들이 관전 대상이 되고 채팅이 나뉜다. {@code home}은 관전을 시작하는 자리 */
    void startRound(World world, Collection<Player> playing, Supplier<Location> home) {
        gameWorld = world;
        this.home = home;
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
        player.setGameMode(GameMode.SPECTATOR);
        if (!player.teleport(home.get())) {
            spectators.remove(player.getUniqueId());
            player.setGameMode(previous);
            return false;
        }
        return true;
    }

    /**
     * 관전자가 보더 밖에 있으면 시점을 풀고 관전 시작 자리로 되돌린다. 관전하던 참가자가 처치당하면 시점이 보더 밖에 놓일 수
     * 있는 킬캠 카메라를 따라가는데, 이 이동은 이동 이벤트를 거치지 않으므로 주기적으로 확인한다.
     */
    void keepInside() {
        if (gameWorld == null || home == null) {
            return;
        }
        for (UUID id : spectators) {
            Player player = org.bukkit.Bukkit.getPlayer(id);
            if (player == null || inside(player.getLocation())) {
                continue;
            }
            if (player.getSpectatorTarget() != null) {
                player.setSpectatorTarget(null);
            }
            player.teleport(home.get());
        }
    }

    /** 관전을 끝낸다. 로비로 보내는 것은 부른 쪽이 한다. */
    boolean remove(Player player) {
        return remove(player.getUniqueId());
    }

    boolean remove(UUID id) {
        return spectators.remove(id);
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

    private Group group(UUID id) {
        if (players.containsKey(id)) {
            return Group.PLAYING;
        }
        return spectators.contains(id) ? Group.SPECTATING : Group.LOBBY;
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
     * 숫자 키 메뉴·명령어 등 어떤 순간이동으로도 다른 월드나 월드 보더 밖으로 가지 못하게 한다.
     * 관전을 끝내고 로비로 보낼 때는 목록에서 먼저 빼므로 막히지 않는다.
     */
    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (isSpectator(event.getPlayer().getUniqueId()) && !inside(event.getTo())) {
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

    private boolean inside(Location location) {
        World world = gameWorld;
        return world != null && location != null && world.equals(location.getWorld())
                && world.getWorldBorder().isInside(location);
    }
}
