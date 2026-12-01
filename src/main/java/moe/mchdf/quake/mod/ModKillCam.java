package moe.mchdf.quake.mod;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;
import moe.mchdf.quake.game.GameEvent;
import moe.mchdf.quake.game.GameListener;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * 킬캠이 시작되면 처치당한 모드 사용자에게 처치한 사람 정보를 보내({@link ModProtocol#KILL_CAM_CHANNEL}) 핫바 위에
 * 「[얼굴] 이름 | 레일건 · 거리 / 킬 · 데스」 카드를 띄우게 한다. 바닐라 사용자는 킬캠 화면만 본다.
 */
public final class ModKillCam implements GameListener {
    private final Plugin plugin;
    private final ModHandshake handshake;

    public ModKillCam(Plugin plugin, ModHandshake handshake) {
        this.plugin = plugin;
        this.handshake = handshake;
    }

    public void register() {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, ModProtocol.KILL_CAM_CHANNEL);
    }

    @Override
    public void onGameEvent(GameEvent event) {
        if (!(event instanceof GameEvent.KillCamStarted started)) {
            return;
        }
        Player victim = started.victim();
        if (!handshake.hasMod(victim)
                || !victim.getListeningPluginChannels().contains(ModProtocol.KILL_CAM_CHANNEL)) {
            return;
        }
        Player killer = started.killer();
        victim.sendPluginMessage(plugin, ModProtocol.KILL_CAM_CHANNEL, encode(killer.getUniqueId(), killer.getName(),
                started.distance(), started.killerKills(), started.killerDeaths(), started.durationTicks()));
    }

    /**
     * 형식: 처치한 사람 UUID(long 2개), 이름(VarInt 길이 + UTF-8), 거리(int, 블록), 킬 수(int), 데스 수(int),
     * 킬캠 길이(int, 틱). 모드는 UUID로 탭 목록의 스킨을 찾아 얼굴을 그린다.
     */
    static byte[] encode(UUID killer, String name, int distance, int kills, int deaths, int durationTicks) {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeLong(killer.getMostSignificantBits());
            out.writeLong(killer.getLeastSignificantBits());
            ModSidebar.writeString(out, name);
            out.writeInt(distance);
            out.writeInt(kills);
            out.writeInt(deaths);
            out.writeInt(durationTicks);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
        return bytes.toByteArray();
    }
}
