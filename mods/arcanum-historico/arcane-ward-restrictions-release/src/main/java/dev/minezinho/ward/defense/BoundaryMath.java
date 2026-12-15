package dev.minezinho.ward.defense;

import java.util.Arrays;

/** Pure geometry used by the server; no world/chunk queries and no Minecraft bootstrap. */
public final class BoundaryMath {
    private static final double EPS = 1.0e-10;
    private BoundaryMath() {}

    public record Point(double x, double y, double z) {
        public Point plus(Point p) { return new Point(x + p.x, y + p.y, z + p.z); }
        public Point times(double t) { return new Point(x * t, y * t, z * t); }
    }
    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {}

    public static double distanceSquared(Point p, Box box) {
        double x = Math.max(Math.max(box.minX - p.x, p.x - box.maxX), 0);
        double y = Math.max(Math.max(box.minY - p.y, p.y - box.maxY), 0);
        double z = Math.max(Math.max(box.minZ - p.z, p.z - box.maxZ), 0);
        return x*x + y*y + z*z;
    }

    /** First entry of a translated AABB into a sphere, or NaN if there is no contact.
     * Distance to a moving box is piecewise quadratic; solving every interval prevents
     * tunneling even when both endpoints of a very fast projectile are outside. */
    public static double firstEntry(Box box, Point movement, Point center, double radius) {
        double rr = radius * radius;
        if (distanceSquared(center, box) <= rr + EPS) return 0;
        double[] cuts = new double[8];
        cuts[0] = 0; cuts[1] = 1;
        int count = 2;
        count = addCuts(cuts, count, box.minX, box.maxX, movement.x, center.x);
        count = addCuts(cuts, count, box.minY, box.maxY, movement.y, center.y);
        count = addCuts(cuts, count, box.minZ, box.maxZ, movement.z, center.z);
        Arrays.sort(cuts, 0, count);
        for (int i = 0; i < count - 1; i++) {
            double lo = cuts[i], hi = cuts[i + 1];
            if (hi - lo < EPS) continue;
            double mid = (lo + hi) * .5;
            double[] x = component(box.minX, box.maxX, movement.x, center.x, mid);
            double[] y = component(box.minY, box.maxY, movement.y, center.y, mid);
            double[] z = component(box.minZ, box.maxZ, movement.z, center.z, mid);
            double a = x[1]*x[1] + y[1]*y[1] + z[1]*z[1];
            double b = 2 * (x[0]*x[1] + y[0]*y[1] + z[0]*z[1]);
            double c = x[0]*x[0] + y[0]*y[0] + z[0]*z[0] - rr;
            if ((a*lo + b)*lo + c <= EPS) return lo;
            if (a < EPS) continue;
            double discriminant = b*b - 4*a*c;
            if (discriminant < -EPS) continue;
            double root = (-b - Math.sqrt(Math.max(0, discriminant))) / (2*a);
            if (root >= lo - EPS && root <= hi + EPS) return Math.max(0, Math.min(1, root));
        }
        return Double.NaN;
    }

    /** A point is a zero-size swept box. */
    public static double firstPointEntry(Point start, Point end, Point center, double radius) {
        return firstEntry(new Box(start.x, start.y, start.z, start.x, start.y, start.z),
                new Point(end.x-start.x, end.y-start.y, end.z-start.z), center, radius);
    }

    private static int addCuts(double[] cuts, int count, double min, double max, double velocity, double center) {
        if (Math.abs(velocity) < EPS) return count;
        double a = (center - min) / velocity, b = (center - max) / velocity;
        if (a > 0 && a < 1) cuts[count++] = a;
        if (b > 0 && b < 1) cuts[count++] = b;
        return count;
    }

    private static double[] component(double min, double max, double velocity, double center, double time) {
        if (center < min + velocity*time) return new double[] {min-center, velocity};
        if (center > max + velocity*time) return new double[] {center-max, -velocity};
        return new double[] {0, 0};
    }
}
