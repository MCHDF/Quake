package moe.mchdf.quake.mod;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Set;
import java.util.UUID;
import moe.mchdf.quake.game.GameEvent;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class ModKillCamTest {
    private final Plugin plugin = mock(Plugin.class);
    private final ModHandshake handshake = mock(ModHandshake.class);
    private final ModKillCam killCam = new ModKillCam(plugin, handshake);

    private Player player(String name, boolean hasMod) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn(name);
        when(handshake.hasMod(player)).thenReturn(hasMod);
        when(player.getListeningPluginChannels())
                .thenReturn(hasMod ? Set.of(ModProtocol.KILL_CAM_CHANNEL) : Set.of());
        return player;
    }

    @Test
    void encodesKillerCard() throws Exception {
        var expected = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(expected)) {
            out.writeLong(1);
            out.writeLong(2);
            ModSidebar.writeString(out, "MCHDF");
            out.writeInt(24);
            out.writeInt(12);
            out.writeInt(4);
            out.writeInt(40);
        }
        assertArrayEquals(expected.toByteArray(),
                ModKillCam.encode(new UUID(1, 2), "MCHDF", 24, 12, 4, 40));
    }

    @Test
    void sendsOnlyToVictimWithMod() {
        Player killer = player("Alice", true);
        Player modVictim = player("Bob", true);
        Player vanillaVictim = player("Carol", false);

        killCam.onGameEvent(new GameEvent.KillCamStarted(modVictim, killer, 24, 12, 4, 40));
        killCam.onGameEvent(new GameEvent.KillCamStarted(vanillaVictim, killer, 24, 12, 4, 40));

        verify(modVictim).sendPluginMessage(eq(plugin), eq(ModProtocol.KILL_CAM_CHANNEL), any());
        verify(vanillaVictim, never()).sendPluginMessage(any(), anyString(), any());
        verify(killer, never()).sendPluginMessage(any(), anyString(), any());
    }
}
