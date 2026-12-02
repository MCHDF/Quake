package moe.mchdf.quake.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SpectatorsTest {
    private final Spectators spectators = new Spectators();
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
        return player;
    }

    @BeforeEach
    void setUp() {
        when(world.getWorldBorder()).thenReturn(border);
        playing = player();
        spectator = player();
        lobby = player();
        spectators.startRound(world, List.of(playing));
        assertTrue(spectators.add(spectator, () -> new Location(world, 0, 80, 0)));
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
    void addingSpectatorSwitchesModeAndMovesIntoGameWorld() {
        verify(spectator).setGameMode(GameMode.SPECTATOR);
        verify(spectator).teleport(any(Location.class));
        assertTrue(spectators.isSpectator(spectator.getUniqueId()));
        assertSame(playing, spectators.playerByEntityId(playing.getEntityId()));
        assertNull(spectators.playerByEntityId(spectator.getEntityId()));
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
}
