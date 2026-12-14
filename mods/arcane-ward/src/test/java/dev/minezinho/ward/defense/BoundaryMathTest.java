package dev.minezinho.ward.defense;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;
import static dev.minezinho.ward.defense.BoundaryMath.*;

class BoundaryMathTest {
    private static final Point ORIGIN = new Point(0, 0, 0);

    @Test void projectileCannotTunnelThroughBothSidesInOneTick() {
        assertEquals(.25, firstPointEntry(new Point(-20,0,0), new Point(20,0,0), ORIGIN,10),1e-9);
    }
    @Test void theClosestFaceOfAFullDragonBoxHitsBeforeItsCenter() {
        assertEquals(.2, firstEntry(new Box(-30,-4,-4,-20,4,4),new Point(50,0,0),ORIGIN,10),1e-9);
    }
    @Test void cornersUseEuclideanDistanceInsteadOfCubeApproximation() {
        assertTrue(Double.isNaN(firstEntry(new Box(8,8,-1,9,9,1),new Point(0,0,1),ORIGIN,10)));
        assertEquals(8-10/Math.sqrt(2),firstEntry(new Box(8,8,-1,9,9,1),new Point(-1,-1,0),ORIGIN,10),1e-9);
    }
    @Test void existingInsideEntityIsReportedInsideAndCanBeExempted() {
        assertEquals(0,firstEntry(new Box(-1,0,-1,1,2,1),new Point(100,0,0),ORIGIN,10));
    }
    @Test void undergroundShellAlsoStopsEntry() {
        assertEquals(.5,firstPointEntry(new Point(0,-20,0),new Point(0,0,0),ORIGIN,10),1e-9);
    }
    @Test void grazingTrajectoryMakesContactAndNearMissDoesNot() {
        assertEquals(.5,firstPointEntry(new Point(-20,10,0),new Point(20,10,0),ORIGIN,10),1e-9);
        assertTrue(Double.isNaN(firstPointEntry(new Point(-20,10.001,0),new Point(20,10.001,0),ORIGIN,10)));
    }
    @Test void zeroMotionAndMotionAwayAreSafe() {
        Box box = new Box(15,0,0,16,1,1);
        assertTrue(Double.isNaN(firstEntry(box,ORIGIN,ORIGIN,10)));
        assertTrue(Double.isNaN(firstEntry(box,new Point(20,0,0),ORIGIN,10)));
    }
    @Test void contactIsAtShellAndEverythingEarlierRemainsOutsideForRandomSweeps() {
        Random random = new Random(5173);
        for (int i = 0; i < 3000; i++) {
            double x = random.nextDouble()*80-40, y=random.nextDouble()*80-40, z=random.nextDouble()*80-40;
            Box b = new Box(x,y,z,x+random.nextDouble()*15,y+random.nextDouble()*15,z+random.nextDouble()*15);
            Point v = new Point(random.nextDouble()*150-75,random.nextDouble()*150-75,random.nextDouble()*150-75);
            double t = firstEntry(b,v,ORIGIN,10);
            if (distanceSquared(ORIGIN,b) <= 100) continue;
            if (!Double.isNaN(t)) {
                assertEquals(100,distanceSquared(ORIGIN,translate(b,v.times(t))),1e-5);
                if (t > 1e-5) assertTrue(distanceSquared(ORIGIN,translate(b,v.times(t-1e-5))) >= 100-1e-6);
            } else {
                for (int step=1;step<=100;step++) assertTrue(distanceSquared(ORIGIN,translate(b,v.times(step/100.)))>=100-1e-6);
            }
        }
    }
    private static Box translate(Box b, Point v) {
        return new Box(b.minX()+v.x(),b.minY()+v.y(),b.minZ()+v.z(),b.maxX()+v.x(),b.maxY()+v.y(),b.maxZ()+v.z());
    }
}
