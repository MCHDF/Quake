package moe.mchdf.quake.game;

import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * 처치당한 플레이어의 킬캠과 리스폰.
 *
 * <p>맞은 플레이어를 관전 모드로 바꾸고, 처치한 플레이어 뒤쪽 위에 둔 보이지 않는 카메라 엔티티를 2초 동안 보게 한다(3인칭).
 * 카메라는 매 틱 처치한 플레이어를 따라가며 늘 그 사람을 바라본다. 끝나면 어드벤처 모드로 돌려 리스폰 콜백(팀 스폰 이동)을
 * 부르고, 리스폰 직후 2초 동안은 맞아도 처치되지 않는다.
 */
public final class KillCam implements Listener {
    static final int KILL_CAM_TICKS = 40;
    static final int SPAWN_PROTECTION_TICKS = 40;
    /** 처치한 사람 눈 위치에서 카메라까지의 수평 거리(블록) */
    static final double CAMERA_DISTANCE = 3.0D;
    /** 처치한 사람 눈 높이보다 카메라를 얼마나 위에 둘지(블록) */
    static final double CAMERA_HEIGHT = 0.6D;
    /** 카메라가 벽에 막힐 때 벽에서 띄우는 거리 */
    private static final double WALL_GAP = 0.3D;
    /** 카메라 이동을 부드럽게 보이게 하는 보간 시간(틱) */
    private static final int CAMERA_SMOOTHING_TICKS = 2;

    private final JavaPlugin plugin;
    private final Consumer<Player> respawn;
    private final Map<UUID, Death> deaths = new HashMap<>();
    private final Map<UUID, Integer> protectedUntil = new HashMap<>();

    private static final class Death {
        private final UUID killerId;
        private final ItemDisplay camera;
        private BukkitTask task;
        private int age;

        private Death(UUID killerId, ItemDisplay camera) {
            this.killerId = killerId;
            this.camera = camera;
        }
    }

    /** @param respawn 킬캠이 끝난 플레이어를 팀 스폰으로 보내는 방법. 어드벤처 모드로 돌린 뒤에 부른다. */
    KillCam(JavaPlugin plugin, Consumer<Player> respawn) {
        this.plugin = plugin;
        this.respawn = respawn;
    }

    /** {@code killer}에게 처치당한 {@code victim}의 킬캠을 시작한다. 이미 킬캠 중이면 무시하고 {@code false}를 돌려준다. */
    boolean start(Player victim, Player killer) {
        UUID victimId = victim.getUniqueId();
        if (deaths.containsKey(victimId) || victim.equals(killer)) {
            return false;
        }
        protectedUntil.remove(victimId);
        Location cameraAt = cameraLocation(killer);
        victim.setGameMode(GameMode.SPECTATOR);
        // 카메라 엔티티가 맞은 사람 클라이언트에 보이도록(추적 범위 안) 먼저 카메라 자리로 옮긴다.
        victim.teleport(cameraAt);
        ItemDisplay camera = cameraAt.getWorld().spawn(cameraAt, ItemDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setTeleportDuration(CAMERA_SMOOTHING_TICKS);
        });
        Death death = new Death(killer.getUniqueId(), camera);
        deaths.put(victimId, death);
        death.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(victimId, death), 1L, 1L);
        return true;
    }

    private void tick(UUID victimId, Death death) {
        if (++death.age >= KILL_CAM_TICKS) {
            finish(victimId, true);
            return;
        }
        Player victim = Bukkit.getPlayer(victimId);
        if (victim == null || !death.camera.isValid()) {
            return;
        }
        Player killer = Bukkit.getPlayer(death.killerId);
        // 처치한 사람이 나갔거나, 다른 월드로 갔거나, 그 사이 처치당해 자기 킬캠으로 옮겨 갔으면 카메라는 마지막 자리에 둔다.
        if (killer != null && !deaths.containsKey(death.killerId)
                && killer.getWorld().equals(death.camera.getWorld())) {
            death.camera.teleport(cameraLocation(killer));
        }
        // 엔티티가 클라이언트에 막 생긴 다음 틱부터 시점을 붙이고, 풀렸으면 다시 붙인다.
        // 관리자가 게임 모드를 바꿨으면 붙일 수 없으므로(예외) 건너뛴다.
        if (victim.getGameMode() == GameMode.SPECTATOR && victim.getSpectatorTarget() != death.camera) {
            victim.setSpectatorTarget(death.camera);
        }
    }

    private void finish(UUID victimId, boolean respawnPlayer) {
        Death death = deaths.remove(victimId);
        if (death == null) {
            return;
        }
        death.task.cancel();
        Player victim = Bukkit.getPlayer(victimId);
        try {
            // 관전 모드가 아니면 시점 해제가 예외를 던진다(킬캠 중 관리자가 게임 모드를 바꾼 경우).
            if (victim != null && victim.getGameMode() == GameMode.SPECTATOR) {
                victim.setSpectatorTarget(null);
            }
        } finally {
            death.camera.remove();
        }
        if (victim == null) {
            return;
        }
        victim.setGameMode(GameMode.ADVENTURE);
        if (respawnPlayer) {
            respawn.accept(victim);
            protectedUntil.put(victimId, Bukkit.getCurrentTick() + SPAWN_PROTECTION_TICKS);
        }
    }

    /** 리스폰 없이 킬캠과 무적을 끝낸다. 게임에서 나가거나 게임이 끝날 때 쓴다. */
    void cancel(Player player) {
        finish(player.getUniqueId(), false);
        protectedUntil.remove(player.getUniqueId());
    }

    void cancelAll() {
        for (UUID id : new ArrayList<>(deaths.keySet())) {
            finish(id, false);
        }
        protectedUntil.clear();
    }

    /** 킬캠 중(처치당해 리스폰을 기다리는 중)인지 */
    public boolean isDead(Player player) {
        return deaths.containsKey(player.getUniqueId());
    }

    /** 리스폰 직후 무적 시간인지 */
    public boolean isProtected(Player player) {
        Integer until = protectedUntil.get(player.getUniqueId());
        return until != null && Bukkit.getCurrentTick() < until;
    }

    /** 웅크리기로 카메라에서 빠져나가지 못하게 한다. 끝날 때 플러그인이 직접 풀 때는 이미 목록에서 빠져 있다. */
    @EventHandler(ignoreCancelled = true)
    public void onStopSpectating(PlayerStopSpectatingEntityEvent event) {
        Death death = deaths.get(event.getPlayer().getUniqueId());
        if (death != null && event.getSpectatorTarget().equals(death.camera)) {
            event.setCancelled(true);
        }
    }

    /** 킬캠 중에 다른 엔티티를 클릭해 시점을 옮기지 못하게 한다. */
    @EventHandler(ignoreCancelled = true)
    public void onStartSpectating(PlayerStartSpectatingEntityEvent event) {
        Death death = deaths.get(event.getPlayer().getUniqueId());
        if (death != null && !event.getNewSpectatorTarget().equals(death.camera)) {
            event.setCancelled(true);
        }
    }

    /** 관전 모드의 숫자 키 메뉴로 다른 플레이어에게 순간이동하지 못하게 한다. */
    @EventHandler(ignoreCancelled = true)
    public void onSpectatorTeleport(PlayerTeleportEvent event) {
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE
                && deaths.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /** 처치한 사람 뒤쪽 위의 카메라 위치. 사이에 벽이 있으면 벽 앞까지 당긴다. */
    private static Location cameraLocation(Player killer) {
        Location eye = killer.getEyeLocation();
        Location wanted = behind(eye, CAMERA_DISTANCE, CAMERA_HEIGHT);
        World world = eye.getWorld();
        Vector offset = wanted.toVector().subtract(eye.toVector());
        double length = offset.length();
        RayTraceResult wall = world.rayTraceBlocks(eye, offset.clone().normalize(), length,
                FluidCollisionMode.NEVER, true);
        if (wall == null) {
            return wanted;
        }
        double clear = Math.max(0.0D, wall.getHitPosition().distance(eye.toVector()) - WALL_GAP);
        Location pulled = eye.clone().add(offset.multiply(clear / length));
        return lookAt(pulled, eye);
    }

    /**
     * 눈 위치 {@code eye}에서 바라보는 방향의 반대쪽으로 수평 {@code distance}, 위로 {@code height}만큼 떨어진 자리에서
     * {@code eye}를 바라보는 위치. 위아래를 보고 있어도 카메라는 같은 높이에 둔다(수평 방향만 쓴다).
     */
    static Location behind(Location eye, double distance, double height) {
        double yaw = Math.toRadians(eye.getYaw());
        // 마인크래프트 yaw 0은 +Z(남쪽)를 보고, 늘어날수록 서쪽(-X)으로 돈다.
        Vector forward = new Vector(-Math.sin(yaw), 0.0D, Math.cos(yaw));
        Location camera = eye.clone().subtract(forward.multiply(distance)).add(0.0D, height, 0.0D);
        return lookAt(camera, eye);
    }

    private static Location lookAt(Location from, Location target) {
        Location result = from.clone();
        Vector direction = target.toVector().subtract(from.toVector());
        if (direction.lengthSquared() > 1.0E-6) {
            result.setDirection(direction);
        }
        return result;
    }
}
