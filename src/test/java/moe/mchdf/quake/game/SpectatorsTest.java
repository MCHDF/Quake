package moe.mchdf.quake.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.audience.Audience;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import moe.mchdf.quake.item.SpectatorItems;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.Test;

class SpectatorsTest {
    private final Plugin plugin = mock(Plugin.class);
    private final List<Player> online = new ArrayList<>();
    private final Spectators spectators = new Spectators(plugin, () -> online);
    private MockedStatic<SpectatorItems> items;
    private final World world = mock(World.class);
    private final WorldBorder border = mock(WorldBorder.class);
    private Player playing;
    private Player spectator;
    private Player lobby;
    private int nextEntityId = 1;

    private Player player() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getEntityId()).thenReturn(nextEntityId++);
        when(player.getInventory()).thenReturn(mock(PlayerInventory.class));
        online.add(player);
        return player;
    }

    @BeforeEach
    void setUp() {
        items = mockStatic(SpectatorItems.class);
        when(world.getWorldBorder()).thenReturn(border);
        playing = player();
        spectator = player();
        lobby = player();
        spectators.startRound(world, List.of(playing), () -> new Location(world, 0, 80, 0), player -> "RED");
        when(spectator.teleport(any(Location.class))).thenReturn(true);
        assertTrue(spectators.add(spectator));
    }

    @AfterEach
    void tearDown() {
        items.close();
    }

    private Set<Audience> chatViewers(Player sender) {
        Set<Audience> viewers = new HashSet<>(Set.of(playing, spectator, lobby));
        AsyncChatEvent event = mock(AsyncChatEvent.class);
        when(event.getPlayer()).thenReturn(sender);
        when(event.viewers()).thenReturn(viewers);
        spectators.onChat(event);
        return viewers;
    }

    @Test
    void addingSpectatorFliesHiddenWithSpectatorItems() {
        verify(spectator).setGameMode(GameMode.ADVENTURE);
        verify(spectator, never()).setGameMode(GameMode.SPECTATOR);
        verify(spectator).setAllowFlight(true);
        verify(spectator).setFlying(true);
        verify(spectator).teleport(any(Location.class));
        items.verify(() -> SpectatorItems.give(spectator));
        verify(playing).hidePlayer(plugin, spectator);
        verify(lobby).hidePlayer(plugin, spectator);
        // 나중에 접속한 사람에게도 숨긴다.
        Player joined = player();
        spectators.onJoin(new PlayerJoinEvent(joined, (net.kyori.adventure.text.Component) null));
        verify(joined).hidePlayer(plugin, spectator);
        assertTrue(spectators.isSpectator(spectator.getUniqueId()));
        assertSame(playing, spectators.playerByEntityId(playing.getEntityId()));
        assertNull(spectators.playerByEntityId(spectator.getEntityId()));
    }

    @Test
    void failedTeleportUndoesSpectating() {
        Player blocked = player();
        when(blocked.getGameMode()).thenReturn(GameMode.ADVENTURE);
        when(blocked.teleport(any(Location.class))).thenReturn(false);

        assertFalse(spectators.add(blocked));

        assertFalse(spectators.isSpectator(blocked.getUniqueId()));
        verify(blocked).setGameMode(GameMode.ADVENTURE);
    }

    @Test
    void spectatorsCannotTeleportOutOfTheArenaByAnyCause() {
        Location inside = new Location(world, 0, 70, 0);
        Location otherWorld = new Location(mock(World.class), 0, 70, 0);
        when(border.isInside(inside)).thenReturn(true);
        var command = new org.bukkit.event.player.PlayerTeleportEvent(spectator, inside, otherWorld,
                org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.COMMAND);
        var stay = new org.bukkit.event.player.PlayerTeleportEvent(spectator, inside, inside,
                org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.COMMAND);
        // 관전 모드 숫자 키 메뉴 순간이동은 보더 안이어도 막는다(벽을 통과하는 자유 시점이 되므로).
        var menu = new org.bukkit.event.player.PlayerTeleportEvent(spectator, inside, inside,
                org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.SPECTATE);

        spectators.onTeleport(command);
        spectators.onTeleport(stay);
        spectators.onTeleport(menu);

        assertTrue(command.isCancelled());
        assertFalse(stay.isCancelled());
        assertTrue(menu.isCancelled());
    }

    @Test
    void spectatorDraggedOutsideBorderIsBroughtBack() {
        Location outside = new Location(world, 999, 70, 0);
        when(border.isInside(outside)).thenReturn(false);
        when(spectator.getLocation()).thenReturn(outside);
        when(spectator.getSpectatorTarget()).thenReturn(playing);
        when(playing.getName()).thenReturn("Steve");
        spectators.keepInside();
        verify(spectator).setSpectatorTarget(null);
        org.mockito.Mockito.verify(spectator, org.mockito.Mockito.times(2)).teleport(any(Location.class));
    }

    @Test
    void chatIsSplitBetweenPlayersSpectatorsAndLobby() {
        assertEquals(Set.of(playing, spectator), chatViewers(playing));
        assertEquals(Set.of(spectator), chatViewers(spectator));
        assertEquals(Set.of(lobby), chatViewers(lobby));
    }

    @Test
    void chatIsNotSplitWhenNoRoundIsRunning() {
        spectators.endRound();
        assertEquals(Set.of(playing, spectator, lobby), chatViewers(lobby));
    }

    @Test
    void spectatorsCanOnlyWatchPlayersOfThisRound() {
        var watchPlayer = new PlayerStartSpectatingEntityEvent(spectator, spectator, playing);
        var watchOther = new PlayerStartSpectatingEntityEvent(spectator, spectator, lobby);
        var watchEntity = new PlayerStartSpectatingEntityEvent(spectator, spectator, mock(ItemDisplay.class));

        spectators.onStartSpectating(watchPlayer);
        spectators.onStartSpectating(watchOther);
        spectators.onStartSpectating(watchEntity);

        assertFalse(watchPlayer.isCancelled());
        assertTrue(watchOther.isCancelled());
        assertTrue(watchEntity.isCancelled());
    }

    @Test
    void spectatorsCannotFlyOutsideTheWorldBorder() {
        Location inside = new Location(world, 0, 70, 0);
        Location outside = new Location(world, 999, 70, 0);
        when(border.isInside(inside)).thenReturn(true);
        when(border.isInside(outside)).thenReturn(false);
        var stay = new PlayerMoveEvent(spectator, inside, inside);
        var leave = new PlayerMoveEvent(spectator, inside, outside);
        var playerLeaves = new PlayerMoveEvent(playing, inside, outside);

        spectators.onMove(stay);
        spectators.onMove(leave);
        spectators.onMove(playerLeaves);

        assertFalse(stay.isCancelled());
        assertTrue(leave.isCancelled());
        assertFalse(playerLeaves.isCancelled());
    }

    private void inArena(Player player) {
        Location location = new Location(world, 0, 70, 0);
        when(border.isInside(location)).thenReturn(true);
        when(player.getLocation()).thenReturn(location);
        when(player.isOnline()).thenReturn(true);
    }

    @Test
    void clickingAPlayerSwitchesToSpectatorModeOnThem() {
        inArena(playing);
        when(spectator.getSpectatorTarget()).thenReturn(playing);

        spectators.onInteractEntity(new PlayerInteractEntityEvent(spectator, playing, EquipmentSlot.HAND));

        verify(spectator).setGameMode(GameMode.SPECTATOR);
        verify(spectator).setSpectatorTarget(playing);
    }

    @Test
    void onlyPlayersOfThisRoundCanBeFollowed() {
        inArena(lobby);
        assertFalse(spectators.follow(spectator, lobby));
        assertFalse(spectators.follow(lobby, playing));
        verify(spectator, never()).setGameMode(GameMode.SPECTATOR);
    }

    @Test
    void refusedFollowGoesBackToFlying() {
        inArena(playing);
        when(spectator.getSpectatorTarget()).thenReturn(null);

        assertFalse(spectators.follow(spectator, playing));

        verify(spectator, times(2)).setGameMode(GameMode.ADVENTURE);
        verify(spectator, times(2)).setAllowFlight(true);
    }

    @Test
    void spectatorStuckInSpectatorModeWithoutTargetFliesAgain() {
        Location inside = new Location(world, 0, 70, 0);
        when(border.isInside(inside)).thenReturn(true);
        when(spectator.getLocation()).thenReturn(inside);
        when(spectator.getGameMode()).thenReturn(GameMode.SPECTATOR);

        spectators.keepInside();

        verify(spectator, times(2)).setAllowFlight(true);
        verify(spectator).sendActionBar(any(net.kyori.adventure.text.Component.class));
    }

    @Test
    void leaveItemRunsLeaveAction() {
        List<Player> left = new ArrayList<>();
        spectators.setLeaveAction(left::add);
        ItemStack bed = mock(ItemStack.class);
        items.when(() -> SpectatorItems.isLeave(bed)).thenReturn(true);

        spectators.onInteract(new PlayerInteractEvent(spectator, Action.RIGHT_CLICK_AIR, bed, null, BlockFace.SELF));

        assertEquals(List.of(spectator), left);
    }

    @Test
    void removingSpectatorStopsFlyingAndShowsThemAgain() {
        when(spectator.getGameMode()).thenReturn(GameMode.SPECTATOR);
        assertTrue(spectators.remove(spectator));

        assertFalse(spectators.isSpectator(spectator.getUniqueId()));
        verify(spectator).setAllowFlight(false);
        verify(spectator).setFlying(false);
        verify(spectator).setCollidable(true);
        verify(playing).showPlayer(plugin, spectator);
    }
}
