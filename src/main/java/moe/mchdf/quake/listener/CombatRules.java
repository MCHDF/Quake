package moe.mchdf.quake.listener;

import moe.mchdf.quake.item.QuakeItems;
import org.bukkit.GameMode;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/**
 * 서버 전체(로비·게임 월드)의 전투 규칙. 이 게임에서 승패는 레일건 명중으로만 정해지고 체력·허기는 쓰지 않는다.
 *
 * <ul>
 *   <li>플레이어는 어떤 피해도 받지 않는다(주먹·낙하·불 등). 피해가 없으니 밀치기도 생기지 않는다.
 *       크리에이티브 플레이어가 때려도 마찬가지다.</li>
 *   <li>허기가 줄지 않는다.</li>
 *   <li>Quake 아이템(레일건, 메뉴 책, 설정 아이템 등)을 쓰는 게 아니면 블록·엔티티와의 상호작용(맨손 클릭, 공격,
 *       액자·그림 부수기)을 막는다. 맵을 꾸미는 관리자를 위해 크리에이티브 모드만 예외로 둔다.
 *       밟아서 작동하는 압력판 같은 동작(PHYSICAL)은 막지 않는다.</li>
 * </ul>
 */
public final class CombatRules implements Listener {

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        Player attacker = attacker(event.getDamager());
        if (attacker != null && !isCreative(attacker)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        Player remover = event.getRemover() == null ? null : attacker(event.getRemover());
        if (remover != null && !isCreative(remover)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && event.getFoodLevel() < player.getFoodLevel()) {
            event.setCancelled(true);
        }
    }

    /** 레일건·메뉴 책 같은 Quake 아이템은 각 리스너가 처리하므로 건드리지 않는다. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() == Action.PHYSICAL || isCreative(event.getPlayer())
                || QuakeItems.idOf(event.getItem()) != null) {
            return;
        }
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (!isCreative(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    /** 직접 때렸거나, 쏜 발사체(화살 등)의 주인인 플레이어 */
    private static Player attacker(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    private static boolean isCreative(Player player) {
        return player.getGameMode() == GameMode.CREATIVE;
    }
}
