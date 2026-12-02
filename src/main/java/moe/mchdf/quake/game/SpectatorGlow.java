package moe.mchdf.quake.game;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.WrappedDataValue;
import com.comphenix.protocol.wrappers.WrappedDataWatcher;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * 관전자에게만 이번 판 참가자가 발광해 보이게 한다(ProtocolLib).
 *
 * <p>서버가 참가자의 엔티티 데이터(SET_ENTITY_DATA)를 관전자에게 보낼 때, 공통 플래그 바이트(인덱스 0)에 발광 비트를
 * 켠 사본으로 바꿔 보낸다. 같은 패킷 객체가 다른 플레이어에게도 가므로 원본은 고치지 않는다. 발광 테두리 색은 받는 사람
 * 스코어보드의 팀 색이며, 관전자 스코어보드에도 두 팀이 등록돼 있다({@link GameTeams#addViewer}).
 * 서버 쪽 엔티티는 그대로라 참가자들 화면에는 발광이 보이지 않는다.
 */
public final class SpectatorGlow extends PacketAdapter {
    private static final int SHARED_FLAGS = 0;
    private static final byte ON_FIRE = 0x01;
    private static final byte SNEAKING = 0x02;
    private static final byte SPRINTING = 0x08;
    private static final byte SWIMMING = 0x10;
    private static final byte INVISIBLE = 0x20;
    private static final byte GLOWING = 0x40;
    private static final byte GLIDING = (byte) 0x80;

    private final Spectators spectators;

    public SpectatorGlow(Plugin plugin, Spectators spectators) {
        super(plugin, ListenerPriority.NORMAL, PacketType.Play.Server.ENTITY_METADATA);
        this.spectators = spectators;
    }

    public void register() {
        ProtocolLibrary.getProtocolManager().addPacketListener(this);
    }

    @Override
    public void onPacketSending(PacketEvent event) {
        if (event.isPlayerTemporary() || !spectators.isSpectator(event.getPlayer().getUniqueId())) {
            return;
        }
        PacketContainer packet = event.getPacket();
        Player target = spectators.playerByEntityId(packet.getIntegers().read(0));
        if (target == null) {
            return;
        }
        List<WrappedDataValue> values = packet.getDataValueCollectionModifier().read(0);
        List<WrappedDataValue> glowing = new ArrayList<>(values.size() + 1);
        boolean hasFlags = false;
        for (WrappedDataValue value : values) {
            if (value.getIndex() == SHARED_FLAGS && value.getValue() instanceof Byte flags) {
                glowing.add(flags((byte) (flags | GLOWING)));
                hasFlags = true;
            } else {
                glowing.add(value);
            }
        }
        // 처음 보이는 때처럼 플래그가 빠진 패킷이면 지금 상태로 플래그를 만들어 넣는다.
        if (!hasFlags) {
            glowing.add(flags((byte) (currentFlags(target) | GLOWING)));
        }
        PacketContainer copy = packet.shallowClone();
        copy.getDataValueCollectionModifier().write(0, glowing);
        event.setPacket(copy);
    }

    private static WrappedDataValue flags(byte value) {
        return new WrappedDataValue(SHARED_FLAGS, WrappedDataWatcher.Registry.get(Byte.class), value);
    }

    /** 바닐라 공통 플래그 바이트를 지금 플레이어 상태로 만든다(발광 비트 제외). */
    static byte currentFlags(Player player) {
        int flags = 0;
        if (player.getFireTicks() > 0 || player.isVisualFire()) {
            flags |= ON_FIRE;
        }
        if (player.isSneaking()) {
            flags |= SNEAKING;
        }
        if (player.isSprinting()) {
            flags |= SPRINTING;
        }
        if (player.isSwimming()) {
            flags |= SWIMMING;
        }
        if (player.isInvisible()) {
            flags |= INVISIBLE;
        }
        if (player.isGliding()) {
            flags |= GLIDING;
        }
        return (byte) flags;
    }
}
