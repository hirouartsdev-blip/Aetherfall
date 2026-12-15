package dev.arcanum.irons.combatclash.slam;

/** Pure charge/flight timeline. Flight never becomes a plunge without a separate validated attack intent. */
public final class GroundSlamModel {
    public static final int IDLE = 0, RISING = 1, PLUNGE = 2, RECOVERY = 3, CHARGING = 4;
    public static final int RISE_TICKS = 8, RECOVERY_TICKS = 12, MAX_AIR_TICKS = 60;
    public record State(int phase, int age, int phaseAge, boolean airborne) {
        public static State begin() { return new State(RISING, 0, 0, false); }
        public static State charge() { return new State(CHARGING, 0, 0, false); }
        public static State idle() { return new State(IDLE, 0, 0, false); }
    }
    public record Step(State state, boolean impact, boolean plungeStarted) {}
    public record Launch(double x, double y, double z) {}

    public static Step tick(State old, boolean grounded, double verticalSpeed) {
        return tick(old, grounded, verticalSpeed, RECOVERY_TICKS);
    }
    public static Step tick(State old, boolean grounded, double verticalSpeed, int recoveryTicks) {
        if (old.phase == IDLE) return new Step(old, false, false);
        int age = old.age + 1;
        if (old.phase == CHARGING) return new Step(new State(CHARGING, age, old.phaseAge + 1, false), false, false);
        if (old.phase == RECOVERY) return new Step(old.phaseAge + 1 >= Math.clamp(recoveryTicks, 1, 40)
                ? State.idle() : new State(RECOVERY, age, old.phaseAge + 1, true), false, false);
        if (age > MAX_AIR_TICKS || !old.airborne && grounded && age > 6)
            return new Step(State.idle(), false, false);
        boolean airborne = old.airborne || !grounded;
        if (old.airborne && grounded) return old.phase == PLUNGE
                ? new Step(new State(RECOVERY, age, 0, true), true, false)
                : new Step(State.idle(), false, false);
        return new Step(new State(old.phase, age, old.phaseAge + 1, airborne), false, false);
    }
    public static boolean canPlunge(State state, int windowTicks, double pitch, double minimumPitch) {
        return state.phase == RISING && state.airborne && state.age >= 1 && state.age <= windowTicks
                && Double.isFinite(pitch) && pitch >= minimumPitch && pitch <= 90;
    }
    public static State plunge(State state) { return new State(PLUNGE, state.age, 0, state.airborne); }
    public static Launch launch(int heldTicks, int minimumTicks, int fullTicks, double yaw, double pitch, int forward, int strafe) {
        if (heldTicks < minimumTicks || !Double.isFinite(yaw) || !Double.isFinite(pitch)
                || Math.abs(forward) > 1 || Math.abs(strafe) > 1) return new Launch(0, 0, 0);
        double power = Math.clamp((heldTicks - minimumTicks) / (double) Math.max(1, fullTicks - minimumTicks), 0, 1);
        double up = Math.clamp(-pitch / 90, 0, 1);
        double speed = (.55 + .45 * power) * (1 - up), y = .42 + .20 * power + .30 * up;
        if (forward == 0 && strafe == 0) forward = 1;
        double size = Math.sqrt(forward * forward + strafe * strafe), angle = Math.toRadians(yaw);
        return new Launch((strafe * Math.cos(angle) - forward * Math.sin(angle)) / size * speed, y,
                (forward * Math.cos(angle) + strafe * Math.sin(angle)) / size * speed);
    }
    public static double falloff(double distance, double radius) {
        if (!Double.isFinite(distance) || !Double.isFinite(radius) || radius <= 0 || distance >= radius) return 0;
        return 1 - .55 * Math.clamp(distance / radius, 0, 1);
    }
    /** Horizontal cone fixed at the validated attack press; looking elsewhere during descent cannot rotate a hit. */
    public static boolean withinCutArc(double x, double z, double attackYaw, double arcDegrees) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(attackYaw)
                || !Double.isFinite(arcDegrees) || arcDegrees <= 0 || arcDegrees > 180) return false;
        double size = Math.hypot(x, z);
        if (size < .001) return true;
        double yaw = Math.toRadians(attackYaw);
        double dot = (-Math.sin(yaw) * x + Math.cos(yaw) * z) / size;
        return dot >= Math.cos(Math.toRadians(arcDegrees * .5));
    }
    public static double debrisHeight(double age, double velocity) {
        return Math.max(0, velocity * age - .022 * age * age);
    }
    private GroundSlamModel() {}
}
