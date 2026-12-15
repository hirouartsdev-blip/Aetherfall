package dev.minezinho.ward.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WardApproachMathTest {
    @Test void warningIsCappedAt15AndShrinksWithTheBarrier(){
        assertEquals(15,WardApproachMath.warningDistance(96));
        assertEquals(7.5,WardApproachMath.warningDistance(48));
        assertEquals(1.25,WardApproachMath.warningDistance(8));
        assertEquals(15,WardApproachMath.warningDistance(512));
    }

    @Test void noApproachPatchIsVisibleBeyondTheLimitOnEitherSideOfTheShell(){
        for(double radius:new double[]{8,48,96,512}){
            double warning=WardApproachMath.warningDistance(radius);
            for(double signedGap:new double[]{warning,-warning,warning+1,-warning-1})
                assertEquals(0,WardApproachMath.proximityAlpha(Math.abs(signedGap),warning));
            assertTrue(WardApproachMath.proximityAlpha(warning*.5,warning)>0);
        }
    }

    @Test void defaultBarrierIsClearlyVisibleBy10BlocksAndOpacityRisesSmoothly(){
        double warning=WardApproachMath.warningDistance(96);
        assertTrue(WardApproachMath.proximityAlpha(10,warning)>=40);
        int previous=0;
        for(double gap=warning;gap>=0;gap-=.1){
            int alpha=WardApproachMath.proximityAlpha(gap,warning);
            assertTrue(alpha>=previous&&alpha<=195);previous=alpha;
        }
        assertEquals(195,WardApproachMath.proximityAlpha(0,warning));
    }

    @Test void localPatchScalesToSmallBarriersAndRemainsBounded(){
        assertEquals(8,WardApproachMath.patchRadius(96,0));
        assertEquals(8,WardApproachMath.patchRadius(512,0));
        assertEquals(1.6,WardApproachMath.patchRadius(8,0),1e-10);
        for(double radius:new double[]{8,48,96,512})
            for(double gap=0;gap<=15;gap+=.5)assertTrue(WardApproachMath.patchRadius(radius,gap)<=8);
    }

    @Test void invalidInputCannotGenerateUnboundedOrVisibleNanGeometry(){
        assertEquals(0,WardApproachMath.warningDistance(Double.NaN));
        assertEquals(0,WardApproachMath.warningDistance(Double.POSITIVE_INFINITY));
        assertEquals(0,WardApproachMath.warningDistance(-1));
        assertEquals(0,WardApproachMath.proximityAlpha(Double.NaN,15));
        assertEquals(0,WardApproachMath.proximityAlpha(5,0));
        assertEquals(0,WardApproachMath.patchRadius(96,Double.NaN));
    }
}
