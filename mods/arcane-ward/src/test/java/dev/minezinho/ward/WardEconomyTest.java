package dev.minezinho.ward;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class WardEconomyTest {
    @Test void twoOrdinaryPoolsLastEightRealHours() {
        double rate=WardEconomy.rate(96,96,200,8);
        assertEquals(8*3600,200/rate,1e-8);
        assertEquals(100,WardEconomy.remaining(200,0,4*3600*1000,rate),1e-8);
        assertEquals(0,WardEconomy.remaining(200,0,9*3600*1000,rate));
    }
    @Test void doublingRadiusQuadruplesDrain() {
        assertEquals(4,WardEconomy.rate(192,96,200,8)/WardEconomy.rate(96,96,200,8),1e-8);
    }
    @Test void unloadedTimeAndRestartTimeAreStillCharged() {
        var rate=WardEconomy.rate(96,96,200,8);
        long saved=1780000000000L;
        assertEquals(0,WardEconomy.remaining(200,saved,saved+8*3600000L,rate),1e-8);
        assertEquals(200,WardEconomy.remaining(200,saved,saved-100000,rate));
    }
    @Test void maliciousAmountsCannotCreateOrOverfillMana() {
        assertEquals(0,WardEconomy.accepted(1,1600,Double.NaN));
        assertEquals(0,WardEconomy.accepted(1,1600,Double.POSITIVE_INFINITY));
        assertEquals(0,WardEconomy.accepted(1,1600,-2));
        assertEquals(2,WardEconomy.accepted(1598,1600,100));
    }
}
