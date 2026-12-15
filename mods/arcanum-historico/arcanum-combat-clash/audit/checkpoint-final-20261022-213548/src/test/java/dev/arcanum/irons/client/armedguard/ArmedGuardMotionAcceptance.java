package dev.arcanum.irons.client.armedguard;

/** Confirmed impacts turn the wrist; input repetition alone cannot invent another defended hit. */
public final class ArmedGuardMotionAcceptance {
    private static int checks;
    public static void main(String[] args) {
        expect(ArmedGuardMotion.PARRY_TICKS == 6 && ArmedGuardMotion.RECOIL_TICKS == 10,
                "confirmed blocks turn the wrist over 0.3 seconds and recoil for half a second");
        for (int serial = 0; serial < 4; serial++) {
            float settled = (serial & 1) == 0 ? -1 : 1;
            for (int quarterTick = 0; quarterTick <= 80; quarterTick++) {
                float age = quarterTick / 4F;
                var pose = ArmedGuardMotion.sample(serial, age, 10);
                expect(Float.isFinite(pose.side()) && Math.abs(pose.side()) <= 1, "wrist stays within its physical arc");
                expect(pose.blend() == 1 && pose.recoil() >= 0 && pose.recoil() <= 1, "raised guard has bounded recoil");
                if (age >= ArmedGuardMotion.PARRY_TICKS) expect(Math.abs(pose.side() - settled) < .0001F, "each confirmed impact settles on its alternating side");
                if (age >= ArmedGuardMotion.RECOIL_TICKS || serial == 0) expect(pose.recoil() == 0, "recoil ends and is never triggered merely by raising guard");
            }
        }
        for (int serial = 1; serial <= 3; serial++) {
            var previous = ArmedGuardMotion.sample(serial - 1, 20, 20);
            var next = ArmedGuardMotion.sample(serial, 0, 20);
            expect(previous.side() == next.side(), "an impact starts from the current wrist instead of snapping to the new side");
            expect(next.recoil() > 0, "confirmed block produces a short reaction");
            var finished = ArmedGuardMotion.sample(serial, ArmedGuardMotion.RECOIL_TICKS, 20);
            expect(previous.side() != finished.side(), "the next defended strike uses the opposite wrist position");
        }
        float previousBlend = 0;
        for (int quarterTick = 0; quarterTick <= 16; quarterTick++) {
            var pose = ArmedGuardMotion.sample(0, 100, quarterTick / 4F);
            expect(pose.blend() >= previousBlend && pose.blend() <= 1, "raising the weapon is smooth and bounded");
            previousBlend = pose.blend();
        }
        expect(previousBlend == 1, "weapon reaches its defensive stance");
        System.out.println("ARCANUM_ARMED_GUARD_MOTION PASS checks=" + checks + " confirmedBlocks=3 alternatingWrists=true");
    }
    private static void expect(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
    private ArmedGuardMotionAcceptance() {}
}
