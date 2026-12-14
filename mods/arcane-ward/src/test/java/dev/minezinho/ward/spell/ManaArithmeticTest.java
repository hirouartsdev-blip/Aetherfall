package dev.minezinho.ward.spell;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class ManaArithmeticTest {
    @Test void exactWardDepositAndCapacity() {
        var all = ManaArithmetic.debit(100, 100, 1000);
        assertEquals(0, all.after()); assertEquals(100, all.paid());
        var partial = ManaArithmetic.debit(100.25f, 100, 12.345);
        assertEquals(100.25d - partial.after(), partial.paid());
        assertTrue(partial.paid() <= 12.345);
        assertTrue(partial.paid() > 12.344);
    }
    @Test void fullRecipientCannotDrainDonor() {
        var full = ManaArithmetic.transfer(100, 100, 100, 20);
        assertFalse(full.valid()); assertEquals(100, full.donorAfter());
        var self = ManaArithmetic.transfer(0, 0, 100, 20);
        assertFalse(self.valid());
    }
    @Test void fractionalRoundingNeverMintsMana() {
        var transfer = ManaArithmetic.transfer(100, .1f, 1000, 20);
        assertTrue(transfer.valid());
        assertTrue(transfer.received() <= transfer.paid());
        assertEquals(100d - transfer.donorAfter(), transfer.paid());
        assertEquals((double) transfer.recipientAfter() - .1f, transfer.received());
        assertTrue(transfer.paid() - transfer.received() < Math.ulp(transfer.recipientAfter()));
    }
    @Test void invalidNumbersNeverChangeBalances() {
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, -1, 0}) {
            assertEquals(0, ManaArithmetic.debit(100, invalid, 1000).paid());
            assertFalse(ManaArithmetic.transfer(100, 0, 1000, invalid).valid());
        }
        assertEquals(0, ManaArithmetic.debit(Float.NaN, 100, 1000).paid());
        assertFalse(ManaArithmetic.transfer(100, Float.NaN, 1000, 10).valid());
    }
    @Test void manyRealisticFractionalTransfersRespectOfferCapacityAndConservation() {
        Random random = new Random(73918813);
        for (int i = 0; i < 100_000; i++) {
            float donor = random.nextFloat() * 50_000;
            float recipient = random.nextFloat() * 50_000;
            double max = recipient + random.nextDouble() * 50_000;
            double offered = random.nextDouble() * 50_000;
            var transfer = ManaArithmetic.transfer(donor, recipient, max, offered);
            assertTrue(transfer.donorAfter() >= 0);
            assertTrue(transfer.recipientAfter() <= max);
            assertTrue(transfer.paid() <= offered);
            assertTrue(transfer.received() <= transfer.paid());
            assertTrue((double) transfer.donorAfter() + transfer.recipientAfter() <= (double) donor + recipient);
            if (transfer.valid()) assertTrue(transfer.paid() - transfer.received() < Math.ulp(transfer.recipientAfter()));
        }
    }
}
