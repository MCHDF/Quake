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
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;

/**
 * 서버 전체(로비·게임 월드)의 전투 규칙. 이 게임에서 승패는 레일건 명중으로만 정해지고 체력·허기는 쓰지 않는다.
 *
 * <ul>
 *   <li>플레이어는 어떤 피해도 받지 않는다(주먹·낙하·불 등). 피해가 없으니 밀치기도 생기지 않는다.
 *       크리에이티브 플레이어가 때려도 마찬가지다.</li>
 *   <li>허기가 줄지 않는다.</li>
 *   <li>Quake 아이템(레일건, 메뉴 책, 설정 아이템 등)을 쓰는 게 아니면 블록·엔티티와의 상호작용(맨손 클릭, 공격,
 *       액자·그림·보트·광산 수레 부수기)을 막는다. 블록을 부수거나 놓는 것은 무엇을 들었든 막는다.
 *       맵을 꾸미는 관리자를 위해 크리에이티브 모드만 예외로 둔다.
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

    /** 보트·광산 수레는 일반 엔티티 피해 이벤트가 아니라 차량 이벤트로 부서진다. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onVehicleDamage(VehicleDamageEvent event) {
        Player attacker = event.getAttacker() == null ? null : attacker(event.getAttacker());
        if (attacker != null && !isCreative(attacker)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        Player attacker = event.getAttacker() == null ? null : attacker(event.getAttacker());
        if (attacker != null && !isCreative(attacker)) {
            event.setCancelled(true);
        }
    }

    /** Quake 아이템을 들고 있어도 블록은 부술 수 없다(서바이벌로 바뀐 플레이어 대비). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!isCreative(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!isCreative(event.getPlayer())) {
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
