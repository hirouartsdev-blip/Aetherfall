package dev.arcanum.visualbridge.common.spell;

/** Pure native air response in the travelling field's frame. Config values are supplied by its owner. */
public final class HurricaneFlow {
    public record Parameters(double power, double radius, double height, double capacity,
                             double attraction, double rotation, double lift, double maximumAcceleration) { }
    public record Motion(double x, double y, double z) {
        public static final Motion ZERO = new Motion(0, 0, 0);
        public double length() { return Math.sqrt(x * x + y * y + z * z); }
    }
    public static double captureRadius(double radius, double fraction) {
        return radius * (1.10 + .20 * (1 - clamp(fraction, 0, 1)));
    }
    public static Motion acceleration(Parameters p, double weight, double x, double y, double z,
                                      double vx, double vy, double vz, double driftX, double driftZ,
                                      double gravity, double phase) {
        if (!(p.radius > 0) || !(p.height > 0) || !(weight > 0) || y < -.15 || y > p.height
                || !Double.isFinite(x + y + z + vx + vy + vz + driftX + driftZ + gravity + weight)) return Motion.ZERO;
        double fraction = clamp(y / p.height, 0, 1);
        double radial = Math.hypot(x, z), q = radial / captureRadius(p.radius, fraction);
        if (q >= 1) return Motion.ZERO;
        // Nearby creatures are drawn toward the visible funnel. The outer fifth stays permeable.
        double edge = clamp((1 - q) / .22, 0, 1);
        double response = clamp(p.power * p.capacity / weight, .03, 1.4);
        double coupling = Math.min(.42, (.16 + p.power * .05) * response) * edge;
        double nx = radial > .2 ? x / radial : Math.cos(phase);
        double nz = radial > .2 ? z / radial : Math.sin(phase);
        double top = clamp((fraction - .70) / .25, 0, 1);
        double inward = (.18 + .10 * p.power) * p.attraction * (q - .22) * (1 - .75 * top);
        double tangent = (.22 + .08 * Math.sqrt(p.power)) * p.rotation * (.35 + .65 * q);
        double up = clamp((p.height * .98 - y) * .10, -.18, (.11 + .055 * p.power) * p.lift)
                * Math.min(1, response);
        // Advect captured targets with the moving centre, while retaining their own momentum.
        double ax = (driftX - nx * inward - nz * tangent - vx) * coupling;
        double ay = (up - vy) * coupling + gravity * Math.min(1, response) * edge;
        double az = (driftZ - nz * inward + nx * tangent - vz) * coupling;
        double length = Math.sqrt(ax * ax + ay * ay + az * az);
        double scale = length > p.maximumAcceleration ? p.maximumAcceleration / length : 1;
        return new Motion(ax * scale, ay * scale, az * scale);
    }
    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }
    private HurricaneFlow() { }
}
