package dev.arcanum.irons.hurricane.field;

/** Native air response ported from the 0.3.4 moving field, without spell framework dependencies. */
public final class HurricaneFlow {
    public record Parameters(double power, double radius, double height, double capacity,
                             double attraction, double rotation, double lift, double maximumAcceleration) { }
    public record Motion(double x, double y, double z) {
        public static final Motion ZERO = new Motion(0, 0, 0);
    }
    public static double captureRadius(double radius, double fraction) {
        return radius * (1.10 + 0.20 * (1 - clamp(fraction, 0, 1)));
    }
    public static Motion acceleration(Parameters p, double weight, double x, double y, double z,
                                      double vx, double vy, double vz, double driftX, double driftZ,
                                      double gravity, double phase) {
        return acceleration(p, weight, x, y, z, vx, vy, vz, driftX, driftZ, gravity, phase, true);
    }
    /** Nearby bodies receive attraction, without gaining orbit, lift or a retention slot. */
    public static Motion haloAcceleration(Parameters p, double weight, double x, double y, double z,
                                          double vx, double vz, double driftX, double driftZ, double phase) {
        return acceleration(p, weight, x, y, z, vx, 0, vz, driftX, driftZ, 0, phase, false);
    }
    private static Motion acceleration(Parameters p, double weight, double x, double y, double z,
                                       double vx, double vy, double vz, double driftX, double driftZ,
                                       double gravity, double phase, boolean captured) {
        if (!valid(p) || !(weight > 0) || y < -0.15 || y > p.height
                || !Double.isFinite(x + y + z + vx + vy + vz + driftX + driftZ + gravity + weight + phase)) return Motion.ZERO;
        double fraction = clamp(y / p.height, 0, 1);
        double radial = Math.hypot(x, z), q = radial / captureRadius(p.radius, fraction);
        if (q >= 1) return Motion.ZERO;
        double edge = clamp((1 - q) / 0.22, 0, 1);
        double response = clamp(p.power * p.capacity / weight, 0.03, 1.4);
        double coupling = Math.min(0.42, (0.16 + p.power * 0.05) * response) * edge;
        double nx = radial > 0.2 ? x / radial : Math.cos(phase);
        double nz = radial > 0.2 ? z / radial : Math.sin(phase);
        double top = clamp((fraction - 0.70) / 0.25, 0, 1);
        double inward = (0.18 + 0.10 * p.power) * p.attraction * (q - 0.22) * (1 - 0.75 * top);
        if (!captured) inward = Math.max(0, inward);
        double tangent = captured ? (0.22 + 0.08 * Math.sqrt(p.power)) * p.rotation * (0.35 + 0.65 * q) : 0;
        double up = clamp((p.height * 0.98 - y) * 0.10, -0.18, (0.11 + 0.055 * p.power) * p.lift)
                * Math.min(1, response);
        double ax = (driftX - nx * inward - nz * tangent - vx) * coupling;
        double ay = captured ? (up - vy) * coupling + gravity * Math.min(1, response) * edge : 0;
        double az = (driftZ - nz * inward + nx * tangent - vz) * coupling;
        double length = Math.sqrt(ax * ax + ay * ay + az * az);
        double scale = length > p.maximumAcceleration ? p.maximumAcceleration / length : 1;
        return new Motion(ax * scale, ay * scale, az * scale);
    }
    /** A complete body must fit inside the visible funnel to enter sustained capture. */
    public static boolean insideBody(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                                     double radius, double height) {
        if (!Double.isFinite(minX + minY + minZ + maxX + maxY + maxZ + radius + height)
                || radius <= 0 || height <= 0 || minX > maxX || minY > maxY || minZ > maxZ
                || minY < -0.15 || maxY > height) return false;
        double localRadius = radius * (0.45 + 0.55 * clamp(minY / height, 0, 1));
        double cornerX = Math.max(Math.abs(minX), Math.abs(maxX));
        double cornerZ = Math.max(Math.abs(minZ), Math.abs(maxZ));
        return cornerX * cornerX + cornerZ * cornerZ <= localRadius * localRadius;
    }
    /** Admission needs enough upward acceleration to overcome this body's native gravity. */
    public static boolean canLift(Parameters p, double weight, double x, double y, double z, double gravity) {
        if (!Double.isFinite(gravity) || gravity < 0) return false;
        Motion offered = acceleration(p, weight, x, y, z, 0, 0, 0, 0, 0, gravity, 0);
        return offered.y > gravity;
    }
    /** Ejection adds this bounded impulse to the existing velocity; it never supplies a total velocity. */
    public static Motion releaseImpulse(Parameters p, double weight, double x, double z, double phase) {
        if (!valid(p) || !(weight > 0) || !Double.isFinite(weight + x + z + phase)) return Motion.ZERO;
        double radial = Math.hypot(x, z);
        double nx = radial > 0.2 ? x / radial : Math.cos(phase);
        double nz = radial > 0.2 ? z / radial : Math.sin(phase);
        double strength = Math.min(1.25, 0.7 * Math.sqrt(p.power));
        double ax = (nx - nz * 0.45) * strength, ay = 0.12, az = (nz + nx * 0.45) * strength;
        double length = Math.sqrt(ax * ax + ay * ay + az * az);
        double scale = Math.min(1, p.maximumAcceleration / length) * clamp(p.power * p.capacity / weight, 0, 1);
        return new Motion(ax * scale, ay * scale, az * scale);
    }
    private static boolean valid(Parameters p) {
        return p != null && Double.isFinite(p.power + p.radius + p.height + p.capacity + p.attraction
                + p.rotation + p.lift + p.maximumAcceleration) && p.power > 0 && p.radius > 0 && p.height > 0
                && p.capacity > 0 && p.attraction >= 0 && p.rotation >= 0 && p.lift >= 0 && p.maximumAcceleration > 0;
    }
    public static boolean insideFireColumn(double x, double y, double z, double radius, double height) {
        if (!Double.isFinite(x + y + z + radius + height) || radius <= 0 || height <= 0
                || y < -0.15 || y > height) return false;
        double localRadius = radius * (0.45 + 0.55 * clamp(y / height, 0, 1));
        return x * x + z * z < localRadius * localRadius;
    }
    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }
    private HurricaneFlow() { }
}
