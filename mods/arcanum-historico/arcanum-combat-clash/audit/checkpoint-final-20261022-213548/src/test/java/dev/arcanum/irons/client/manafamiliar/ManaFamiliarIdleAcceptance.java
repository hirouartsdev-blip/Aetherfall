package dev.arcanum.irons.client.manafamiliar;

/** Checks behavioral transitions and the quiet interval between affectionate idle sequences. */
public final class ManaFamiliarIdleAcceptance {
    private static int checks;

    public static void main(String[] args) {
        expect(ManaFamiliarIdleTimeline.sample(Float.NaN).phase() == ManaFamiliarIdleTimeline.Phase.FOLLOW, "NaN safe");
        expect(ManaFamiliarIdleTimeline.sample(-1).blend() == 0, "negative clock safe");
        expect(ManaFamiliarIdleTimeline.sample(299).phase() == ManaFamiliarIdleTimeline.Phase.FOLLOW, "no premature wave");
        expect(ManaFamiliarIdleTimeline.sample(320).phase() == ManaFamiliarIdleTimeline.Phase.WAVE, "wave after 15 seconds");
        expect(ManaFamiliarIdleTimeline.sample(320).blend() == 1, "wave arrives in front");
        expect(ManaFamiliarIdleTimeline.sample(400).phase() == ManaFamiliarIdleTimeline.Phase.FOLLOW, "wave finishes");
        expect(ManaFamiliarIdleTimeline.sample(799).phase() == ManaFamiliarIdleTimeline.Phase.FOLLOW, "wait before pet");
        expect(ManaFamiliarIdleTimeline.sample(830).petting(), "pet after 40 seconds");
        expect(!ManaFamiliarIdleTimeline.sample(830).smiling(), "wait for the hand");
        expect(ManaFamiliarIdleTimeline.sample(850).smiling(), "smile while stroking");
        expect(ManaFamiliarIdleTimeline.sample(980).phase() == ManaFamiliarIdleTimeline.Phase.FOLLOW, "pet finishes");
        expect(ManaFamiliarIdleTimeline.sample(1699).phase() == ManaFamiliarIdleTimeline.Phase.FOLLOW, "rest between loops");
        expect(ManaFamiliarIdleTimeline.sample(1730).petting(), "later pet loop");
        expect(ManaFamiliarIdleTimeline.sample(0).phase() == ManaFamiliarIdleTimeline.Phase.FOLLOW, "movement reset cancels");
        for (int lag = 0; lag <= 80; lag++) {
            int occupied = ManaFamiliarIdleTimeline.extrapolatedClock(799, lag, false);
            expect(!ManaFamiliarIdleTimeline.sample(occupied).petting(), "occupied hand stays outside pet despite packet delay");
            int greeting = ManaFamiliarIdleTimeline.extrapolatedClock(320, lag, false);
            expect(ManaFamiliarIdleTimeline.sample(greeting).phase() == ManaFamiliarIdleTimeline.Phase.WAVE,
                    "occupied hand still gets the greeting");
            int empty = ManaFamiliarIdleTimeline.extrapolatedClock(799, lag, true);
            expect(lag == 0 || ManaFamiliarIdleTimeline.sample(empty).phase() == ManaFamiliarIdleTimeline.Phase.PET,
                    "empty hand can proceed into pet");
        }
        expect(ManaFamiliarIdleTimeline.extrapolatedClock(100, 1000, true) == 140, "stale packet stops advancing");
        for (int tick = 0; tick < 4000; tick++) {
            var pose = ManaFamiliarIdleTimeline.sample(tick + 0.25F);
            expect(pose.blend() >= 0 && pose.blend() <= 1, "bounded arm blend");
            expect(pose.stroke() >= 0 && pose.stroke() <= 1, "bounded stroke");
            expect(!pose.smiling() || pose.petting(), "smile only with pet");
            float next = ManaFamiliarIdleTimeline.sample(tick + 0.5F).blend();
            expect(Math.abs(next - pose.blend()) < 0.03F, "no visible pose snap");
        }
        System.out.println("ARCANUM_FAMILIAR_IDLE PASS checks=" + checks + " wave=15s pet=40s repeat=45s");
    }

    private static void expect(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private ManaFamiliarIdleAcceptance() {}
}
