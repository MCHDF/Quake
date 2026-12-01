package moe.mchdf.quake.game;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

class KillCamTest {
    private static final double EPSILON = 1.0E-6;

    @Test
    void cameraSitsBehindAndAboveKillerFacingThem() {
        // yaw 0은 +Z(남쪽)를 본다. 카메라는 북쪽(-Z)으로 3블록, 0.6블록 위에서 남쪽을 내려다본다.
        Location eye = new Location(null, 10.0, 65.6, 20.0, 0.0F, 0.0F);

        Location camera = KillCam.behind(eye, KillCam.CAMERA_DISTANCE, KillCam.CAMERA_HEIGHT);

        assertEquals(10.0, camera.getX(), EPSILON);
        assertEquals(66.2, camera.getY(), EPSILON);
        assertEquals(17.0, camera.getZ(), EPSILON);
        assertEquals(0.0F, camera.getYaw(), 1.0E-3F);
        assertEquals(Math.toDegrees(Math.atan2(0.6, 3.0)), camera.getPitch(), 1.0E-3);
    }

    @Test
    void cameraIgnoresKillerPitchAndFollowsYaw() {
        // yaw 90은 서쪽(-X)을 본다. 위를 보고 있어도 카메라는 수평으로 뒤쪽(+X)에 둔다.
        Location eye = new Location(null, 0.0, 70.0, 0.0, 90.0F, -60.0F);

        Location camera = KillCam.behind(eye, KillCam.CAMERA_DISTANCE, KillCam.CAMERA_HEIGHT);

        assertEquals(3.0, camera.getX(), EPSILON);
        assertEquals(70.6, camera.getY(), EPSILON);
        assertEquals(0.0, camera.getZ(), EPSILON);
        assertEquals(90.0F, camera.getYaw(), 1.0E-3F);
    }
}
