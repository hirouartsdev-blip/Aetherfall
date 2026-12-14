package dev.arcanum.visualbridge.common.spell;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HurricaneFlowTest {
    private static final HurricaneFlow.Parameters NORMAL = new HurricaneFlow.Parameters(1, 3, 10, 3, 1.5, 1, 1, .28);
    private static HurricaneFlow.Motion at(double weight, double x, double y, double z, double vx, double vy, double vz, double drift) {
        return HurricaneFlow.acceleration(NORMAL, weight, x, y, z, vx, vy, vz, 0, drift, .08, 0);
    }
    @Test void attractsNearbyCreatureOutsideNarrowLowerCone() {
        var change = at(1.08, 2.0, .9, 0, 0, 0, 0, 0);
        assertTrue(change.x() < 0);
        assertTrue(change.y() > .08);
    }
    @Test void travellingFrameAddsForwardAirResponseWithoutAssigningVelocity() {
        var fixed = at(1.08, 0, .9, 0, 0, 0, 0, 0);
        var moving = at(1.08, 0, .9, 0, 0, 0, 0, .35);
        assertEquals(.35 * .294, moving.z() - fixed.z(), 1.0e-9);
    }
    @Test void heavierTargetReceivesLessLift() {
        assertTrue(at(32.67, 0, .9, 0, 0, 0, 0, .35).y()
                < at(1.08, 0, .9, 0, 0, 0, 0, .35).y());
    }
    @Test void accelerationRemainsBoundedWithExternalMomentum() {
        assertEquals(.28, at(1.08, 0, .9, 0, 100, -100, 100, .35).length(), 1.0e-9);
    }
    @Test void outerBoundaryIsPermeableAndOutsideReceivesNoCorrection() {
        assertEquals(HurricaneFlow.Motion.ZERO, at(1.08, 4.1, .9, 0, 2, 0, 0, .35));
        assertTrue(at(1.08, 3.8, .9, 0, 0, 0, 0, .35).length()
                < at(1.08, 3.1, .9, 0, 0, 0, 0, .35).length());
    }
    @Test void growingMovingFieldCanCarryOrdinaryTargetToExistingTopReleaseThreshold() {
        double x = .5, y = .9, z = 8.5, vx = 0, vy = 0, vz = 0, maximumY = y;
        int affected = 0, topDwell = 0, maximumTopDwell = 0;
        int travel = (int)Math.ceil(21.6 / .35);
        for (int tick = 0; tick < 200; tick++) {
            // Deliberately small approximate vanilla motion model, not a Minecraft integration test.
            x += vx; y += vy; z += vz;
            boolean grounded = y <= .9;
            if (grounded) { y = .9; vy = 0; }
            vx *= grounded ? .546 : .91; vz *= grounded ? .546 : .91; vy = (vy - .08) * .98;
            double progress = Math.min(1, tick / (double)travel), growth = .16 + .84 * progress;
            double centerZ = .85 + 21.6 * progress;
            double radius = 3 * growth, height = 10 * growth;
            var parameters = new HurricaneFlow.Parameters(1, radius, height, 3, 1.5, 1, 1, .28);
            var change = HurricaneFlow.acceleration(parameters, 1.08, x - .5, y, z - centerZ,
                    vx, vy, vz, 0, tick < travel ? 21.6 / travel : 0, .08, tick * .045 + .73);
            if (change.length() > 0) affected++;
            vx += change.x(); vy += change.y(); vz += change.z(); maximumY = Math.max(maximumY, y);
            boolean atTop = y >= height * .86 && y <= height + 1 && Math.hypot(x - .5, z - centerZ) <= radius;
            topDwell = atTop ? topDwell + 1 : 0; maximumTopDwell = Math.max(maximumTopDwell, topDwell);
        }
        assertTrue(affected >= 40, "affected ticks=" + affected);
        assertTrue(maximumY >= 8.6, "maximum Y=" + maximumY);
        assertTrue(maximumTopDwell >= 16, "top dwell=" + maximumTopDwell);
        System.out.printf("Approximate motion model: affected=%d, maximumY=%.4f, maximumTopDwell=%d%n",
                affected, maximumY, maximumTopDwell);
    }
}
