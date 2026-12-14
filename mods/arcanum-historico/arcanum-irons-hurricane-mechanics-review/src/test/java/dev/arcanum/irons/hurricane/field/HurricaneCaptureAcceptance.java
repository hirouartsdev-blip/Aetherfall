package dev.arcanum.irons.hurricane.field;

import java.util.UUID;

/** Pure acceptance cases, requiring neither Minecraft startup nor optional physics mods. */
public final class HurricaneCaptureAcceptance {
    private static final HurricaneFlow.Parameters DEFAULT = new HurricaneFlow.Parameters(1, 3, 10, 3, 1.5, 1, 1, 0.28);

    public static void main(String[] args) {
        slotsRemainStable();
        topDwellMustBeConsecutive();
        ejectionIsPermanentAndSingle();
        bodyAndWeightGateAdmission();
        haloDoesNotOrbitOrLift();
        impulsesRetainExternalMomentum();
        malformedInputsDoNotApplyForce();
        System.out.println("Hurricane pure capture acceptance passed");
    }

    private static void slotsRemainStable() {
        var state = new HurricaneCaptureState(256);
        for (int i = 1; i <= 8; i++) require(state.touch(id(i), 100, 8), "eight bodies fit in retention");
        require(!state.touch(id(9), 100, 8), "ninth body must remain outside sustained capture");
        for (int i = 1; i <= 8; i++) require(state.touch(id(i), 101, 8), "existing captures keep their slots");
        require(!state.touch(id(9), 101, 8), "closer newcomer cannot evict an existing capture");
        require(state.stop(id(3)), "physical escape frees one slot without a throw");
        require(state.touch(id(9), 101, 8), "next distance-ordered candidate can take a vacancy");
        state.prune(104);
        require(state.capturedCount() == 0, "missed observations release retention");
    }

    private static void topDwellMustBeConsecutive() {
        var state = new HurricaneCaptureState(256);
        UUID target = id(1);
        state.touch(target, 100, 8);
        require(!state.top(target, true, 100, 16), "entering the top must not throw immediately");
        state.touch(target, 101, 8);
        require(!state.top(target, true, 101, 16), "one elapsed tick is insufficient");
        state.touch(target, 103, 8);
        require(!state.top(target, true, 103, 16), "a gap restarts the dwell timer");
        for (int tick = 104; tick < 119; tick++) {
            state.touch(target, tick, 8);
            require(!state.top(target, true, tick, 16), "dwell may not include the earlier disconnected visit");
        }
        state.touch(target, 119, 8);
        require(state.top(target, true, 119, 16), "sixteen elapsed contiguous ticks allow ejection");

        var exitTop = new HurricaneCaptureState(256);
        exitTop.touch(target, 200, 8);
        exitTop.top(target, true, 200, 16);
        exitTop.touch(target, 201, 8);
        exitTop.top(target, false, 201, 16);
        exitTop.touch(target, 202, 8);
        require(!exitTop.top(target, true, 202, 16), "leaving the top region resets dwell too");
    }

    private static void ejectionIsPermanentAndSingle() {
        var state = new HurricaneCaptureState(2);
        UUID target = id(1);
        state.touch(target, 10, 8);
        require(state.top(target, true, 10, 0), "zero configured dwell allows one immediate release");
        require(!state.top(target, true, 10, 0), "a duplicate observer cannot eject twice");
        state.prune(1000);
        require(!state.touch(target, 1000, 8) && state.wasReleased(target), "released target remains excluded beyond sixty ticks");
        require(state.touch(id(2), 1000, 8), "another body can use the released slot");
        require(!state.touch(id(3), 1000, 8), "permanent-exclusion bookkeeping remains bounded");
    }

    private static void bodyAndWeightGateAdmission() {
        require(HurricaneFlow.insideBody(-0.3, 0, -0.3, 0.3, 1.8, 0.3, 3, 10), "human body fits in the base funnel");
        require(!HurricaneFlow.insideBody(1.2, 0, -0.3, 1.8, 1.8, 0.3, 3, 10), "center alone cannot admit a body crossing the funnel edge");
        require(!HurricaneFlow.insideBody(-0.3, 0, -0.3, 0.3, 12, 0.3, 3, 10), "oversized body cannot fit vertically");
        require(HurricaneFlow.canLift(DEFAULT, 1.08, 0, 0.9, 0, 0.08), "default human weight can rise");
        require(!HurricaneFlow.canLift(DEFAULT, 10, 0, 0.9, 0, 0.08), "weight or knockback resistance can prevent sustained lifting");
    }

    private static void haloDoesNotOrbitOrLift() {
        var halo = HurricaneFlow.haloAcceleration(DEFAULT, 1.08, 3.3, 1, 0, 0, 0, 0, 0, 0);
        require(halo.x() < 0 && halo.y() == 0 && halo.z() == 0, "halo supplies radial influence without orbit or lift");
        var outside = HurricaneFlow.haloAcceleration(DEFAULT, 1.08, 4, 1, 0, 0, 0, 0, 0, 0);
        require(outside.equals(HurricaneFlow.Motion.ZERO), "outside the halo receives no wind");
        var stationary = HurricaneFlow.acceleration(DEFAULT, 1.08, 0, 1, 0, 0, 0, 0, 0, 0, 0.08, 0);
        var moving = HurricaneFlow.acceleration(DEFAULT, 1.08, 0, 1, 0, 0, 0, 0, 0.35, 0, 0.08, 0);
        require(moving.x() > stationary.x(), "captured bodies receive field translation as a bounded force");
    }

    private static void impulsesRetainExternalMomentum() {
        var light = HurricaneFlow.releaseImpulse(DEFAULT, 1.08, 1, 0, 0);
        var heavy = HurricaneFlow.releaseImpulse(DEFAULT, 6, 1, 0, 0);
        require(length(light) <= 0.28 + 1.0e-12 && light.y() <= 0.12, "ejection obeys total increment and vertical limits");
        require(length(heavy) < length(light), "weight reduces the already bounded release impulse");
        double externalDash = 3;
        require(externalDash + light.x() > externalDash, "adding an impulse preserves a faster external dash");
        var edge = HurricaneFlow.acceleration(DEFAULT, 1.08, 3.8, 0.9, 0, 2, 0, 0, 0, 0, 0.08, 0);
        require(2 + edge.x() > 0, "outward momentum can escape weak edge containment");
        require(length(edge) <= 0.28 + 1.0e-12, "edge response cannot overwrite or exceed the allowed increment");
    }

    private static void malformedInputsDoNotApplyForce() {
        var invalid = new HurricaneFlow.Parameters(Double.NaN, 3, 10, 3, 1.5, 1, 1, 0.28);
        require(HurricaneFlow.acceleration(invalid, 1, 0, 1, 0, 0, 0, 0, 0, 0, 0.08, 0).equals(HurricaneFlow.Motion.ZERO),
                "invalid parameters cannot introduce NaN velocity");
        require(HurricaneFlow.releaseImpulse(DEFAULT, Double.NaN, 0, 0, 0).equals(HurricaneFlow.Motion.ZERO),
                "invalid weight cannot create an ejection impulse");
    }

    private static UUID id(int value) { return new UUID(0, value); }
    private static double length(HurricaneFlow.Motion value) {
        return Math.sqrt(value.x() * value.x() + value.y() * value.y() + value.z() * value.z());
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private HurricaneCaptureAcceptance() { }
}
