package moe.mchdf.quake.mod;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;
import moe.mchdf.quake.combat.HitZone;
import moe.mchdf.quake.game.GameEvent;
import moe.mchdf.quake.game.GameListener;
import moe.mchdf.quake.game.GameTeams;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * 처치가 나면 모드 사용자에게 처치 기록(헤드샷 여부 포함)을 보내({@link ModProtocol#KILL_CHANNEL}) 화면 오른쪽 위 킬로그에 띄우게 한다.
 * 모드는 UUID로 탭 목록의 스킨을 찾아 얼굴을 그린다. 바닐라 사용자는 지금처럼 채팅으로 받는다
 * ({@link moe.mchdf.quake.menu.GameChatNotifier}).
 */
public final class ModKillFeed implements GameListener {
    private final Plugin plugin;
    private final ModHandshake handshake;

    public ModKillFeed(Plugin plugin, ModHandshake handshake) {
        this.plugin = plugin;
        this.handshake = handshake;
    }

    public void register() {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, ModProtocol.KILL_CHANNEL);
    }

    /** 처치를 채팅 대신 킬로그로 받는 플레이어인지 (모드가 있고 채널을 등록함) */
    public boolean receives(Player player) {
        return handshake.hasMod(player) && player.getListeningPluginChannels().contains(ModProtocol.KILL_CHANNEL);
    }

    @Override
    public void onGameEvent(GameEvent event) {
        if (!(event instanceof GameEvent.PointScored scored)) {
            return;
        }
        byte[] data = encode(scored.shooter().getUniqueId(), scored.shooter().getName(),
                argb(scored.shooterTeam()), scored.target().getUniqueId(), scored.target().getName(),
                argb(scored.targetTeam()), scored.zone());
        for (UUID id : scored.recipients()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && receives(player)) {
                player.sendPluginMessage(plugin, ModProtocol.KILL_CHANNEL, data);
            }
        }
    }

    private static int argb(String team) {
        return 0xFF000000 | GameTeams.colorOf(team).value();
    }

    /**
     * 형식: 쏜 사람 UUID(long 2개), 이름, 팀 색(ARGB int), 맞은 사람 UUID, 이름, 팀 색, byte 맞은 부위.
     * 문자열은 VarInt 길이 + UTF-8이고, 맞은 부위 번호는 명중 채널과 같다({@link ModHitMarker#encode}).
     * 모드는 헤드샷이면 화살표 대신 헤드샷 아이콘을 그린다.
     */
    static byte[] encode(UUID shooter, String shooterName, int shooterColor,
                         UUID target, String targetName, int targetColor, HitZone zone) {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            writePlayer(out, shooter, shooterName, shooterColor);
            writePlayer(out, target, targetName, targetColor);
            out.write(ModHitMarker.encode(zone));
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
        return bytes.toByteArray();
    }

    private static void writePlayer(DataOutputStream out, UUID id, String name, int color) throws IOException {
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
        ModSidebar.writeString(out, name);
        out.writeInt(color);
    }
}
