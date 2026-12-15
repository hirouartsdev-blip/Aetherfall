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
        if (!(p.radius > 0) || !(p.height > 0) || !(weight > 0) || y < -0.15 || y > p.height
                || !Double.isFinite(x + y + z + vx + vy + vz + driftX + driftZ + gravity + weight)) return Motion.ZERO;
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
        double tangent = (0.22 + 0.08 * Math.sqrt(p.power)) * p.rotation * (0.35 + 0.65 * q);
        double up = clamp((p.height * 0.98 - y) * 0.10, -0.18, (0.11 + 0.055 * p.power) * p.lift)
                * Math.min(1, response);
        double ax = (driftX - nx * inward - nz * tangent - vx) * coupling;
        double ay = (up - vy) * coupling + gravity * Math.min(1, response) * edge;
        double az = (driftZ - nz * inward + nx * tangent - vz) * coupling;
        double length = Math.sqrt(ax * ax + ay * ay + az * az);
        double scale = length > p.maximumAcceleration ? p.maximumAcceleration / length : 1;
        return new Motion(ax * scale, ay * scale, az * scale);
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
