package moe.mchdf.quake.weapon;

import moe.mchdf.quake.item.HandPlaceholder;
import moe.mchdf.quake.item.RailGunItem;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class RailGunListener implements Listener {
    private final RailGunWeapon weapon;

    public RailGunListener(RailGunWeapon weapon) {
        this.weapon = weapon;
    }

    @EventHandler
    public void onBlockDamage(BlockDamageEvent event) {
        if (RailGunItem.isRailGun(event.getItemInHand()) || RailGunItem.isTestRailGun(event.getItemInHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        // 왼손 설정이면 주 손에 보이지 않는 자리 채움 아이템을 쥔다. 레버·문 같은 블록을 우클릭하면 주 손 사용이 먼저
        // 성공해 클라이언트가 보조 손 레일건으로 넘어가지 않으므로, 주 손 우클릭도 레일건 발사로 받고 블록 사용을 막는다.
        // 뒤이어 보조 손 사용이 와도 발사 쿨다운 때문에 두 번 쏘지 않는다.
        boolean placeholderFire = event.getHand() == EquipmentSlot.HAND && HandPlaceholder.is(event.getItem())
                && RailGunItem.isRailGun(event.getPlayer().getInventory().getItemInOffHand());
        boolean railGun = placeholderFire || RailGunItem.isRailGun(event.getItem());
        boolean testRailGun = !railGun && RailGunItem.isTestRailGun(event.getItem());
        if (!railGun && !testRailGun) {
            return;
        }

        event.setCancelled(true);
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (railGun) {
            weapon.fire(event.getPlayer());
        } else {
            weapon.fireTest(event.getPlayer());
        }
    }
}
