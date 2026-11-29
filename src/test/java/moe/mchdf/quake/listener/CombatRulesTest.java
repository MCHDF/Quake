package moe.mchdf.quake.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;

class CombatRulesTest {
    private final CombatRules rules = new CombatRules();

    private static Player player(GameMode mode) {
        Player player = mock(Player.class);
        when(player.getGameMode()).thenReturn(mode);
        when(player.getFoodLevel()).thenReturn(20);
        return player;
    }

    @Test
    void bareHandBlockClickIsBlockedExceptInCreative() {
        var adventure = new PlayerInteractEvent(player(GameMode.ADVENTURE), Action.RIGHT_CLICK_BLOCK, null,
                mock(Block.class), BlockFace.NORTH, EquipmentSlot.HAND);
        var creative = new PlayerInteractEvent(player(GameMode.CREATIVE), Action.RIGHT_CLICK_BLOCK, null,
                mock(Block.class), BlockFace.NORTH, EquipmentSlot.HAND);

        rules.onInteract(adventure);
        rules.onInteract(creative);

        assertEquals(Event.Result.DENY, adventure.useInteractedBlock());
        assertEquals(Event.Result.ALLOW, creative.useInteractedBlock());
    }

    @Test
    void steppingOnPressurePlatesIsNotBlocked() {
        var step = new PlayerInteractEvent(player(GameMode.ADVENTURE), Action.PHYSICAL, null,
                mock(Block.class), BlockFace.SELF, null);

        rules.onInteract(step);

        assertEquals(Event.Result.ALLOW, step.useInteractedBlock());
    }

    @Test
    void entityClicksAreBlockedExceptInCreative() {
        var adventure = new PlayerInteractEntityEvent(player(GameMode.ADVENTURE), mock(ArmorStand.class));
        var creative = new PlayerInteractEntityEvent(player(GameMode.CREATIVE), mock(ArmorStand.class));

        rules.onInteractEntity(adventure);
        rules.onInteractEntity(creative);

        assertTrue(adventure.isCancelled());
        assertFalse(creative.isCancelled());
    }

    @Test
    void hungerNeverDropsButMayRise() {
        Player player = player(GameMode.ADVENTURE);
        var drop = new FoodLevelChangeEvent(player, 19);
        var rise = new FoodLevelChangeEvent(player, 20);

        rules.onFoodLevelChange(drop);
        rules.onFoodLevelChange(rise);

        assertTrue(drop.isCancelled());
        assertFalse(rise.isCancelled());
    }

    @Test
    void projectileShooterCountsAsAttacker() throws Exception {
        // 크리에이티브가 아닌 플레이어가 쏜 화살로 엔티티를 맞히는 것도 막는다.
        Player shooter = player(GameMode.ADVENTURE);
        Arrow arrow = mock(Arrow.class);
        when(arrow.getShooter()).thenReturn(shooter);
        var method = CombatRules.class.getDeclaredMethod("attacker", org.bukkit.entity.Entity.class);
        method.setAccessible(true);
        assertEquals(shooter, method.invoke(null, arrow));
    }

    @Test
    void breakingVehiclesAndBlocksIsBlockedExceptInCreative() {
        var boat = mock(org.bukkit.entity.Boat.class);
        var punch = new org.bukkit.event.vehicle.VehicleDamageEvent(boat, mock(org.bukkit.damage.DamageSource.class), player(GameMode.ADVENTURE), 1.0);
        var creativePunch = new org.bukkit.event.vehicle.VehicleDamageEvent(boat, mock(org.bukkit.damage.DamageSource.class), player(GameMode.CREATIVE), 1.0);
        var breakBlock = new org.bukkit.event.block.BlockBreakEvent(mock(Block.class), player(GameMode.SURVIVAL));
        var creativeBreak = new org.bukkit.event.block.BlockBreakEvent(mock(Block.class), player(GameMode.CREATIVE));

        rules.onVehicleDamage(punch);
        rules.onVehicleDamage(creativePunch);
        rules.onBlockBreak(breakBlock);
        rules.onBlockBreak(creativeBreak);

        assertTrue(punch.isCancelled());
        assertFalse(creativePunch.isCancelled());
        assertTrue(breakBlock.isCancelled());
        assertFalse(creativeBreak.isCancelled());
    }
}
