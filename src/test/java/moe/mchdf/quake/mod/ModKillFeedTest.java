package moe.mchdf.quake.mod;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import moe.mchdf.quake.combat.HitZone;
import moe.mchdf.quake.game.GameEvent;
import moe.mchdf.quake.menu.GameChatNotifier;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class ModKillFeedTest {
    private MockedStatic<Bukkit> bukkit;
    private Plugin plugin;
    private ModHandshake handshake;
    private ModKillFeed feed;

    @BeforeEach
    void setUp() {
        bukkit = mockStatic(Bukkit.class);
        plugin = mock(Plugin.class);
        handshake = mock(ModHandshake.class);
        feed = new ModKillFeed(plugin, handshake);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private Player player(String name, boolean hasMod) {
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn(name);
        when(handshake.hasMod(player)).thenReturn(hasMod);
        when(player.getListeningPluginChannels())
                .thenReturn(hasMod ? Set.of(ModProtocol.KILL_CHANNEL) : Set.of());
        bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        return player;
    }

    private static GameEvent.PointScored kill(Player shooter, Player target, Player... others) {
        List<UUID> recipients = new java.util.ArrayList<>(List.of(shooter.getUniqueId(), target.getUniqueId()));
        for (Player other : others) {
            recipients.add(other.getUniqueId());
        }
        return new GameEvent.PointScored(shooter, "RED", target, "BLUE", HitZone.BODY, recipients);
    }

    @Test
    void encodesBothPlayersAndHitZone() throws Exception {
        UUID shooter = new UUID(1, 2);
        UUID target = new UUID(3, 4);
        var expected = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(expected)) {
            out.writeLong(1);
            out.writeLong(2);
            ModSidebar.writeString(out, "Alice");
            out.writeInt(0xFFFF5555);
            out.writeLong(3);
            out.writeLong(4);
            ModSidebar.writeString(out, "Bob");
            out.writeInt(0xFF5555FF);
            out.writeByte(ModHitMarker.ZONE_HEAD);
        }
        assertArrayEquals(expected.toByteArray(),
                ModKillFeed.encode(shooter, "Alice", 0xFFFF5555, target, "Bob", 0xFF5555FF, HitZone.HEAD));
    }

    @Test
    void onlyModUsersAmongParticipantsGetThePacket() {
        Player shooter = player("Alice", true);
        Player target = player("Bob", false);
        Player watcher = player("Carol", true);

        feed.onGameEvent(kill(shooter, target, watcher));

        verify(shooter).sendPluginMessage(any(), any(), any());
        verify(watcher).sendPluginMessage(any(), any(), any());
        verify(target, never()).sendPluginMessage(any(), anyString(), any());
        assertTrue(feed.receives(shooter));
        assertFalse(feed.receives(target));
    }

    @Test
    void chatSkipsPlayersWhoSeeTheKillFeed() {
        Player shooter = player("Alice", true);
        Player target = player("Bob", false);

        new GameChatNotifier(feed::receives).onGameEvent(kill(shooter, target));

        verify(shooter, never()).sendMessage(any(Component.class));
        verify(target).sendMessage(any(Component.class));
    }
}
