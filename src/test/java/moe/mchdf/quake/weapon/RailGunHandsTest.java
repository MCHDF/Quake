package moe.mchdf.quake.weapon;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import moe.mchdf.quake.item.HandPlaceholder;
import moe.mchdf.quake.item.RailGunItem;
import moe.mchdf.quake.settings.PlayerSettings;
import moe.mchdf.quake.settings.RailGunHand;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MainHand;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class RailGunHandsTest {
    private final Set<Player> playing = new HashSet<>();
    private final Map<Player, PlayerSettings> settings = new HashMap<>();
    private MockedStatic<RailGunItem> railGun;
    private MockedStatic<HandPlaceholder> placeholder;
    private ItemStack railGunStack;
    private ItemStack placeholderStack;
    private RailGunHands hands;

    @BeforeEach
    void setUp() {
        // 실제 ItemStack은 서버 레지스트리가 있어야 만들어지므로 생성 메서드를 가짜로 바꾼다.
        railGunStack = mock(ItemStack.class);
        placeholderStack = mock(ItemStack.class);
        railGun = mockStatic(RailGunItem.class);
        railGun.when(RailGunItem::create).thenReturn(railGunStack);
        placeholder = mockStatic(HandPlaceholder.class);
        placeholder.when(HandPlaceholder::create).thenReturn(placeholderStack);
        hands = new RailGunHands(playing::contains, p -> settings.getOrDefault(p, PlayerSettings.DEFAULTS));
    }

    @AfterEach
    void tearDown() {
        railGun.close();
        placeholder.close();
    }

    private Player player(RailGunHand hand, MainHand clientMainHand) {
        Player player = mock(Player.class);
        when(player.getInventory()).thenReturn(mock(PlayerInventory.class));
        when(player.getMainHand()).thenReturn(clientMainHand);
        settings.put(player, PlayerSettings.DEFAULTS.withHand(hand));
        return player;
    }

    @Test
    void rightHandHoldsRailGunInFirstHotbarSlot() {
        Player player = player(RailGunHand.RIGHT, MainHand.RIGHT);

        hands.equip(player);

        verify(player.getInventory()).setItem(RailGunHands.SLOT, railGunStack);
        verify(player.getInventory(), never()).setItemInOffHand(any());
        verify(player.getInventory()).setHeldItemSlot(RailGunHands.SLOT);
    }

    @Test
    void leftHandHoldsRailGunInOffHandAndFillsMainHandWithPlaceholder() {
        Player player = player(RailGunHand.LEFT, MainHand.RIGHT);

        hands.equip(player);

        verify(player.getInventory()).setItemInOffHand(railGunStack);
        verify(player.getInventory()).setItem(RailGunHands.SLOT, placeholderStack);
        verify(player.getInventory()).setHeldItemSlot(RailGunHands.SLOT);
    }

    @Test
    void beamSideFollowsHandSettingAndClientMainHandOption() {
        assertFalse(hands.railGunOnLeft(player(RailGunHand.RIGHT, MainHand.RIGHT)));
        assertTrue(hands.railGunOnLeft(player(RailGunHand.LEFT, MainHand.RIGHT)));
        // 마인크래프트 옵션에서 주 손을 왼쪽으로 바꾼 사람은 반대로 보인다.
        assertTrue(hands.railGunOnLeft(player(RailGunHand.RIGHT, MainHand.LEFT)));
        assertFalse(hands.railGunOnLeft(player(RailGunHand.LEFT, MainHand.LEFT)));
    }

    @Test
    void swappingHandsIsBlockedOnlyDuringGame() {
        Player inGame = player(RailGunHand.RIGHT, MainHand.RIGHT);
        Player inLobby = player(RailGunHand.RIGHT, MainHand.RIGHT);
        playing.add(inGame);
        var blocked = new PlayerSwapHandItemsEvent(inGame, null, null);
        var allowed = new PlayerSwapHandItemsEvent(inLobby, null, null);

        hands.onSwapHands(blocked);
        hands.onSwapHands(allowed);

        assertTrue(blocked.isCancelled());
        assertFalse(allowed.isCancelled());
    }

    @Test
    void leftHandedPlayerCannotScrollAwayFromPlaceholderDuringGame() {
        Player left = player(RailGunHand.LEFT, MainHand.RIGHT);
        Player right = player(RailGunHand.RIGHT, MainHand.RIGHT);
        playing.add(left);
        playing.add(right);
        var leftScroll = new PlayerItemHeldEvent(left, 0, 3);
        var rightScroll = new PlayerItemHeldEvent(right, 0, 3);

        hands.onHeldSlot(leftScroll);
        hands.onHeldSlot(rightScroll);

        assertTrue(leftScroll.isCancelled());
        assertFalse(rightScroll.isCancelled());
    }

    @Test
    void changingHandDuringGameReEquipsImmediately() {
        Player player = player(RailGunHand.LEFT, MainHand.RIGHT);
        playing.add(player);

        hands.onSettingsChanged(player, PlayerSettings.DEFAULTS, settings.get(player));

        verify(player.getInventory()).setItemInOffHand(eq(railGunStack));
    }
}
