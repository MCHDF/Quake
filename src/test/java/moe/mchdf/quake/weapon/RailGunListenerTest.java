package moe.mchdf.quake.weapon;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import moe.mchdf.quake.item.HandPlaceholder;
import moe.mchdf.quake.item.RailGunItem;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class RailGunListenerTest {
    private MockedStatic<RailGunItem> railGunItem;
    private MockedStatic<HandPlaceholder> placeholderItem;
    private final ItemStack railGun = mock(ItemStack.class);
    private final ItemStack placeholder = mock(ItemStack.class);
    private final ItemStack paper = mock(ItemStack.class);
    private RailGunWeapon weapon;
    private RailGunListener listener;

    @BeforeEach
    void setUp() {
        railGunItem = mockStatic(RailGunItem.class);
        railGunItem.when(() -> RailGunItem.isRailGun(any())).thenAnswer(call -> call.getArgument(0) == railGun);
        railGunItem.when(() -> RailGunItem.isTestRailGun(any())).thenReturn(false);
        placeholderItem = mockStatic(HandPlaceholder.class);
        placeholderItem.when(() -> HandPlaceholder.is(any())).thenAnswer(call -> call.getArgument(0) == placeholder);
        weapon = mock(RailGunWeapon.class);
        listener = new RailGunListener(weapon);
    }

    @AfterEach
    void tearDown() {
        railGunItem.close();
        placeholderItem.close();
    }

    private static Player player(ItemStack offHand) {
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(inventory.getItemInOffHand()).thenReturn(offHand);
        when(player.getInventory()).thenReturn(inventory);
        return player;
    }

    @Test
    void rightClickingBlockWithPlaceholderFiresOffHandRailGunInsteadOfUsingBlock() {
        Player player = player(railGun);
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, placeholder, mock(Block.class),
                BlockFace.NORTH, EquipmentSlot.HAND);

        listener.onInteract(event);

        assertTrue(event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY);
        verify(weapon).fire(player);
    }

    @Test
    void placeholderWithoutOffHandRailGunAndOtherItemsAreIgnored() {
        // 공중 클릭은 처음부터 블록 사용이 막힌 상태라, 블록 클릭으로 "건드리지 않음"을 확인한다.
        var noRailGun = new PlayerInteractEvent(player(null), Action.RIGHT_CLICK_BLOCK, placeholder,
                mock(Block.class), BlockFace.NORTH, EquipmentSlot.HAND);
        var otherItem = new PlayerInteractEvent(player(railGun), Action.RIGHT_CLICK_BLOCK, paper,
                mock(Block.class), BlockFace.NORTH, EquipmentSlot.HAND);

        listener.onInteract(noRailGun);
        listener.onInteract(otherItem);

        assertFalse(noRailGun.useInteractedBlock() == org.bukkit.event.Event.Result.DENY);
        assertFalse(otherItem.useInteractedBlock() == org.bukkit.event.Event.Result.DENY);
        verify(weapon, never()).fire(any());
    }
}
