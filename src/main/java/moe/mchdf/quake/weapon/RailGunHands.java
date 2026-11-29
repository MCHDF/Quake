package moe.mchdf.quake.weapon;

import java.util.function.Function;
import java.util.function.Predicate;
import moe.mchdf.quake.item.HandPlaceholder;
import moe.mchdf.quake.item.RailGunItem;
import moe.mchdf.quake.settings.PlayerSettings;
import moe.mchdf.quake.settings.RailGunHand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.MainHand;
import org.bukkit.inventory.PlayerInventory;

/**
 * 게임 중 레일건을 개인 설정({@link PlayerSettings#hand})의 손에 쥐여 주고, 게임 동안 그대로 유지한다.
 *
 * <p>오른손이면 레일건을 핫바 첫 칸(주 손)에, 왼손이면 보조 손에 두고 주 손에는 보이지 않는 자리 채움
 * 아이템({@link HandPlaceholder})을 둬 맨팔이 보이지 않게 한다. 손은 설정으로만 바꾼다: 게임 중에는 F(손 바꾸기),
 * 아이템 버리기, 인벤토리에서 옮기기를 막고, 왼손이면 핫바 칸도 고정한다(다른 칸으로 넘기면 맨팔이 보이므로).
 * 게임 중 설정을 바꾸면 바로 바꿔 쥐여 준다.
 */
public final class RailGunHands implements Listener {
    static final int SLOT = 0;

    private final Predicate<Player> playing;
    private final Function<Player, PlayerSettings> settings;

    public RailGunHands(Predicate<Player> playing, Function<Player, PlayerSettings> settings) {
        this.playing = playing;
        this.settings = settings;
    }

    /** 설정한 손에 레일건을 쥐여 준다. 이미 들고 있던 레일건과 자리 채움 아이템은 먼저 치운다. */
    public void equip(Player player) {
        PlayerInventory inventory = player.getInventory();
        RailGunItem.removeFromInventory(player);
        for (int i = 0; i < inventory.getSize(); i++) {
            if (HandPlaceholder.is(inventory.getItem(i))) {
                inventory.clear(i);
            }
        }
        if (settings.apply(player).hand() == RailGunHand.LEFT) {
            inventory.setItem(SLOT, HandPlaceholder.create());
            inventory.setItemInOffHand(RailGunItem.create());
        } else {
            inventory.setItem(SLOT, RailGunItem.create());
        }
        inventory.setHeldItemSlot(SLOT);
    }

    /** 게임 중 손 설정을 바꾸면 바로 바꿔 쥐여 준다. */
    public void onSettingsChanged(Player player, PlayerSettings before, PlayerSettings after) {
        if (before.hand() != after.hand() && playing.test(player)) {
            equip(player);
        }
    }

    /**
     * 게임 레일건이 화면 왼쪽에 보이는지. 빔이 나가는 쪽을 맞추는 데 쓴다. 마인크래프트 옵션의 「주 손」이 왼쪽이면
     * 주 손이 왼쪽에 그려지므로, 레일건을 주 손에 쥐었는지(오른손 설정)와 옵션을 함께 본다.
     */
    public boolean railGunOnLeft(Player player) {
        boolean inMainHand = settings.apply(player).hand() == RailGunHand.RIGHT;
        boolean mainHandLeft = player.getMainHand() == MainHand.LEFT;
        return inMainHand == mainHandLeft;
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (playing.test(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        var dropped = event.getItemDrop().getItemStack();
        if (playing.test(event.getPlayer())
                && (RailGunItem.isRailGun(dropped) || HandPlaceholder.is(dropped))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onHeldSlot(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (playing.test(player) && settings.apply(player).hand() == RailGunHand.LEFT) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !playing.test(player)) {
            return;
        }
        // 내 인벤토리 칸을 건드리거나, 숫자 키·F로 핫바·보조 손과 바꾸는 클릭을 막는다.
        if (event.getClickedInventory() instanceof PlayerInventory
                || event.getClick() == ClickType.NUMBER_KEY || event.getClick() == ClickType.SWAP_OFFHAND) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && playing.test(player)
                && event.getView().getType() == InventoryType.CRAFTING) {
            event.setCancelled(true);
        }
    }
}
