package dev.arcanum.irons.client.manafamiliar;

/** Regresses the shared ownership decision used by Punchy's head hook and Arcanum's hand event. */
public final class ManaFamiliarHandRenderAcceptance {
    private static int checks;
    private static final int ALL_READY = 0xFF;

    public static void main(String[] args) {
        var fullPet = context(ALL_READY, 1);
        expect(ManaFamiliarHandRenderPolicy.ownsPetHands(fullPet), "empty attached first-person pet owns the arms");
        expect(arcanumArms(fullPet) == 2 && punchyArms(fullPet) == 0,
                "pet substitutes the original Punchy arms instead of adding a second pair");
        expect(2 + arcanumArms(fullPet) == 4,
                "unconditionally drawing Punchy before the hand event reproduces the reported four-arm regression");

        String[] unavailable = {"dead or invisible player", "occupied main hand or offhand", "attack or use",
                "open menu", "third-person options", "detached or foreign camera", "foreign player renderer",
                "follow or wave instead of pet"};
        for (int flag = 0; flag < unavailable.length; flag++) {
            var blocked = context(ALL_READY ^ (1 << flag), 1);
            expect(!ManaFamiliarHandRenderPolicy.ownsPetHands(blocked), unavailable[flag] + " releases ownership");
            expect(arcanumArms(blocked) == 0 && punchyArms(blocked) == 2,
                    unavailable[flag] + " leaves Punchy's existing rendering untouched");
        }

        // Multiple exclusions must remain safe too: a detached camera cannot become eligible just because
        // the menu closes, and emptying only one occupied hand cannot steal an active attack frame.
        for (int flags = 0; flags <= ALL_READY; flags++) {
            var scene = context(flags, 1);
            expect(ManaFamiliarHandRenderPolicy.ownsPetHands(scene) == (flags == ALL_READY),
                    "ownership requires every view and player prerequisite: " + flags);
            expect(arcanumArms(scene) + punchyArms(scene) == 2,
                    "two rendering pipelines retain exactly one pair of arms: " + flags);
        }

        for (float blend : new float[]{Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY,
                -1, -0.0F, 0, Float.MIN_VALUE, 0.00099F}) {
            var invalid = context(ALL_READY, blend);
            expect(!ManaFamiliarHandRenderPolicy.ownsPetHands(invalid), "invalid or invisible pet blend releases ownership");
            expect(arcanumArms(invalid) == 0 && punchyArms(invalid) == 2,
                    "invalid blend does not suppress Punchy's arms");
        }
        for (float blend : new float[]{0.001F, 0.00101F, 0.25F, 1}) {
            var visible = context(ALL_READY, blend);
            expect(ManaFamiliarHandRenderPolicy.ownsPetHands(visible), "visible pet blend takes ownership");
            expect(arcanumArms(visible) + punchyArms(visible) == 2, "visible pet has only one pair");
        }

        // Exercise approach, greeting, pet fade-in/out, long rest, and repeated pets using the production clock.
        int petFrames = 0, ordinaryFrames = 0;
        for (int quarterTick = 0; quarterTick < 16_000; quarterTick++) {
            float clock = quarterTick * 0.25F;
            var pose = ManaFamiliarIdleTimeline.sample(clock);
            var scene = context(pose.petting() ? ALL_READY : ALL_READY ^ 0x80, pose.blend());
            boolean expected = pose.phase() == ManaFamiliarIdleTimeline.Phase.PET && pose.blend() >= 0.001F;
            expect(ManaFamiliarHandRenderPolicy.ownsPetHands(scene) == expected,
                    "hand ownership follows the familiar's visible pet envelope: " + clock);
            expect(arcanumArms(scene) + punchyArms(scene) == 2,
                    "clock transition never doubles or removes the two hand renderers: " + clock);
            if (expected) petFrames++;
            else ordinaryFrames++;
        }
        expect(petFrames > 0 && ordinaryFrames > 0, "timeline exercises both hand owners");

        var stopped = context(ALL_READY ^ 0x80, ManaFamiliarIdleTimeline.sample(0).blend());
        expect(arcanumArms(stopped) == 0 && punchyArms(stopped) == 2,
                "moving or interrupting the pet immediately returns ownership to Punchy");
        System.out.println("ARCANUM_FAMILIAR_HAND_RENDER PASS checks=" + checks
                + " petFrames=" + petFrames + " ordinaryFrames=" + ordinaryFrames
                + " arms=2 previousRegressionArms=4");
    }

    private static ManaFamiliarHandRenderPolicy.Context context(int flags, float blend) {
        return new ManaFamiliarHandRenderPolicy.Context((flags & 1) != 0, (flags & 2) != 0,
                (flags & 4) != 0, (flags & 8) != 0, (flags & 16) != 0, (flags & 32) != 0,
                (flags & 64) != 0, (flags & 128) != 0, blend);
    }

    private static int arcanumArms(ManaFamiliarHandRenderPolicy.Context context) {
        return ManaFamiliarHandRenderPolicy.ownsPetHands(context) ? 2 : 0;
    }

    private static int punchyArms(ManaFamiliarHandRenderPolicy.Context context) {
        return ManaFamiliarHandRenderPolicy.ownsPetHands(context) ? 0 : 2;
    }

    private static void expect(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private ManaFamiliarHandRenderAcceptance() {}
}
