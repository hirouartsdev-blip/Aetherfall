package dev.aetherfall.mana.core;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
final class ManaAccountTest {
    static final long START=1_800_000_000_000L;
    @ParameterizedTest @ValueSource(doubles={50,100,400})
    void normalHourAndEightHours(double max){
        var a=new ManaAccount(0,max,START);a.advance(START+3600000,max,1,28800);assertEquals(max/8,a.balance,1e-10);
        a.advance(START+28800000,max,1,28800);assertEquals(max,a.balance,1e-10);
    }
    @ParameterizedTest @ValueSource(doubles={50,100,400})
    void fullHungerFiveHoursTwentyMinutes(double max){var a=new ManaAccount(0,max,START);a.advance(START+19200000,max,1.5,28800);assertEquals(max,a.balance,1e-10);}
    @ParameterizedTest @ValueSource(doubles={50,100,400})
    void skippedNightUsesRemainingTimeAndAwardsOnlyOncePerWakeDay(double max){
        double remainingNightSeconds=(24000-18000)/20d;
        double equivalentNormalSeconds=remainingNightSeconds*1.5;
        var a=new ManaAccount(0,max,START);assertTrue(a.sleep(7,equivalentNormalSeconds,28800));
        double expected=max*450/28800;assertEquals(expected,a.balance,1e-10);
        assertFalse(a.sleep(7,equivalentNormalSeconds,28800));assertFalse(a.sleep(6,equivalentNormalSeconds,28800));assertEquals(expected,a.balance,1e-10);
        assertTrue(a.sleep(8,remainingNightSeconds*2,28800));assertEquals(expected+max*600/28800,a.balance,1e-10);
    }
    @ParameterizedTest @ValueSource(doubles={50,100,400})
    void hungerAndRestTogetherFillInFourHours(double max){var a=new ManaAccount(0,max,START);a.advance(START+14400000,max,2,28800);assertEquals(max,a.balance,1e-10);}
    @Test void lowTpsAndManyTicksHaveSameRealDuration(){
        var low=new ManaAccount(0,400,START);low.advance(START+3600000,400,1,28800);
        var high=new ManaAccount(0,400,START);for(int n=1;n<=72000;n++)high.advance(START+n*50L,400,1,28800);
        assertEquals(50,low.balance,1e-10);assertEquals(low.balance,high.balance,1e-8);
    }
    @Test void equipmentCannotRescaleOrRetroactivelyAccelerateOffline(){
        var a=new ManaAccount(10,50,START);a.advance(START+3600000,400,1,28800);assertEquals(16.25,a.balance,1e-10);
        a.advance(START+7200000,400,1,28800);assertEquals(66.25,a.balance,1e-10);
        a.advance(START+7200000,50,1,28800);assertEquals(50,a.balance,1e-10);
        a.advance(START+7200000,400,1,28800);assertEquals(50,a.balance,1e-10);
    }
    @Test void backwardClockNeverRecreditsSameTime(){var a=new ManaAccount(0,400,START);a.advance(START+3600000,400,1,28800);a.advance(START,400,1,28800);a.advance(START+3600000,400,1,28800);assertEquals(50,a.balance,1e-10);}
    @Test void preservesFractionalRemainderThroughFloatSpending(){
        var a=new ManaAccount(100.000000001,400,START);float before=(float)a.balance;a.observe(before,before-20);assertEquals(80.000000001,a.balance,1e-10);
        a.observe((float)a.balance,0);assertEquals(.000000001,a.balance,1e-12);a.grant(2);assertEquals(2.000000001,a.balance,1e-12);
    }
    @Test void nativeFloatNeverPublishesRoundedUpCanonicalMana(){
        double canonical=.1;
        assertTrue((double)(float)canonical>canonical,"fixture must round upward with a regular float cast");
        float published=ManaAccount.publishableFloat(canonical);
        assertTrue((double)published<=canonical);
        assertTrue((double)Math.nextUp(published)>canonical,"published value is the largest affordable float");
    }
    @Test void overflowNegativeInvalidAndPermanentNoMana(){
        var a=new ManaAccount(49,50,START);assertEquals(1,a.grant(8));assertEquals(0,a.grant(Double.NaN));assertEquals(0,a.grant(-1));
        a.observe(50,-5);assertEquals(0,a.balance);a.advance(START+28800000,0,1,28800);assertEquals(0,a.balance);
        a.grant(8);assertEquals(0,a.balance);
    }
    @Test void deathPendingDoesNotRestoreOldReserveAfterRespawn(){
        var a=new ManaAccount(50,100,START);a.deathPending=true;a.advance(START+28800000,100,1,28800);assertEquals(50,a.balance);
        a.pendingRecovery=2;a.authoritative(0,100,START+28800000);assertEquals(0,a.pendingRecovery);a.deathPending=false;a.advance(START+32400000,100,1,28800);assertEquals(12.5,a.balance);
    }
}
