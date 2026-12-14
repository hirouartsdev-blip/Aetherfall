package dev.minezinho.ward;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/** A smooth, convex ward made of eight ellipsoid octants joined at the totem.
 * Every extent is measured from the crystal, in blocks. No world or chunk queries
 * are needed: collision, persistence and drawing share this same geometry. */
public record WardShape(double east, double west, double up, double down, double south, double north) {
    private static final double EPS = 1.0e-10;
    private static final double THOMSEN_P = 1.6075;

    public WardShape {
        requireExtent(east); requireExtent(west); requireExtent(up);
        requireExtent(down); requireExtent(south); requireExtent(north);
    }

    private static void requireExtent(double value) {
        if (!Double.isFinite(value) || value < 1)
            throw new IllegalArgumentException("Ward extents must be finite and at least one block");
    }

    public static WardShape spherical(double radius) {
        return new WardShape(radius, radius, radius, radius, radius, radius);
    }

    public double horizontalRadius() { return Math.max(Math.max(east, west), Math.max(south, north)); }
    public double maxRadius() { return Math.max(horizontalRadius(), Math.max(up, down)); }
    public boolean spherical() { return east == west && east == up && east == down && east == south && east == north; }

    private double xRadius(double x) { return x < 0 ? west : east; }
    private double yRadius(double y) { return y < 0 ? down : up; }
    private double zRadius(double z) { return z < 0 ? north : south; }

    /** Squared normalized distance; one is the shell. The input is relative to its center. */
    public double normalizedSquared(Vec3 relative) {
        double x = relative.x / xRadius(relative.x);
        double y = relative.y / yRadius(relative.y);
        double z = relative.z / zRadius(relative.z);
        return x*x + y*y + z*z;
    }

    /** Strict interior: an entity merely touching the shell is still outside. */
    public boolean contains(Vec3 center, Vec3 worldPoint) {
        return normalizedSquared(worldPoint.subtract(center)) < 1 - EPS;
    }

    public AABB bounds(Vec3 center) {
        return new AABB(center.x-west, center.y-down, center.z-north,
                center.x+east, center.y+up, center.z+south);
    }

    /** Maps a point on a unit sphere to the corresponding relative ellipsoid point. */
    public Vec3 unitToWorld(Vec3 unit) {
        return new Vec3(unit.x*xRadius(unit.x), unit.y*yRadius(unit.y), unit.z*zRadius(unit.z));
    }

    /** Radial distance in the requested direction; the direction need not be normalized. */
    public double radius(Vec3 direction) {
        double lengthSquared = direction.lengthSqr();
        if (lengthSquared == 0) return east;
        return Math.sqrt(lengthSquared / normalizedSquared(direction));
    }

    public Vec3 surface(Vec3 center, Vec3 towardWorldPoint) {
        Vec3 direction = towardWorldPoint.subtract(center);
        double normalized = normalizedSquared(direction);
        if (!(normalized > 0) || !Double.isFinite(normalized)) return center.add(east, 0, 0);
        return center.add(direction.scale(1 / Math.sqrt(normalized)));
    }

    /** Outward unit normal, which differs from a radial direction on a flattened ward. */
    public Vec3 normal(Vec3 center, Vec3 shellWorldPoint) {
        Vec3 offset = shellWorldPoint.subtract(center);
        double rx=xRadius(offset.x), ry=yRadius(offset.y), rz=zRadius(offset.z);
        Vec3 gradient = new Vec3(offset.x/(rx*rx), offset.y/(ry*ry), offset.z/(rz*rz));
        return gradient.lengthSqr() > 0 ? gradient.normalize() : new Vec3(1, 0, 0);
    }

    /** Absolute radial gap used only for client visibility, never for collision. */
    public double approximateSurfaceDistance(Vec3 center, Vec3 point) {
        Vec3 offset = point.subtract(center);
        double lengthSquared = offset.lengthSqr();
        if (lengthSquared == 0) return Math.min(Math.min(east, west), Math.min(Math.min(up, down), Math.min(south, north)));
        return Math.abs(Math.sqrt(lengthSquared) - radius(offset));
    }

    /** Octant-wise Knud Thomsen surface estimate; exact for a sphere and monotone in every extent. */
    public double surfaceArea() {
        if (spherical()) return 4*Math.PI*east*east;
        double sum=0;
        for (double rx:new double[] {east, west})
            for (double ry:new double[] {up, down})
                for (double rz:new double[] {south, north}) {
                    double average=(Math.pow(rx*ry, THOMSEN_P) + Math.pow(rx*rz, THOMSEN_P)
                            + Math.pow(ry*rz, THOMSEN_P))/3;
                    sum += Math.PI*.5*Math.pow(average, 1/THOMSEN_P);
                }
        return sum;
    }

    /** Exact intersection with an axis-aligned box, including contact with the shell. */
    public boolean intersects(AABB box, Vec3 center) {
        Vec3 nearest = new Vec3(nearest(box.minX-center.x, box.maxX-center.x),
                nearest(box.minY-center.y, box.maxY-center.y), nearest(box.minZ-center.z, box.maxZ-center.z));
        return normalizedSquared(nearest) <= 1 + EPS;
    }

    private static double nearest(double min, double max) { return min > 0 ? min : max < 0 ? max : 0; }

    /** Earliest time in [0,1] at which a translating box touches the ward, or NaN.
     * The nearest box point is affine between crossings of each min/max face past
     * the center. Solving all (at most seven) quadratic intervals prevents even
     * a projectile whose two endpoints are outside from tunneling through. */
    public double firstEntry(AABB box, Vec3 movement, Vec3 center) {
        if (!finite(movement) || !finite(center)) return Double.NaN;
        if (intersects(box, center)) return 0;
        double minX=box.minX-center.x, maxX=box.maxX-center.x;
        double minY=box.minY-center.y, maxY=box.maxY-center.y;
        double minZ=box.minZ-center.z, maxZ=box.maxZ-center.z;
        double[] cuts=new double[8]; cuts[0]=0; cuts[1]=1;
        int count=2;
        count=addCuts(cuts, count, minX, maxX, movement.x);
        count=addCuts(cuts, count, minY, maxY, movement.y);
        count=addCuts(cuts, count, minZ, maxZ, movement.z);
        Arrays.sort(cuts, 0, count);
        for (int i=0; i<count-1; i++) {
            double lo=cuts[i], hi=cuts[i+1];
            if (hi <= lo) continue;
            double mid=(lo+hi)*.5;
            Component x=component(minX, maxX, movement.x, mid, east, west);
            Component y=component(minY, maxY, movement.y, mid, up, down);
            Component z=component(minZ, maxZ, movement.z, mid, south, north);
            double a=x.velocity*x.velocity+y.velocity*y.velocity+z.velocity*z.velocity;
            double b=2*(x.start*x.velocity+y.start*y.velocity+z.start*z.velocity);
            double c=x.start*x.start+y.start*y.start+z.start*z.start-1;
            if ((a*lo+b)*lo+c <= EPS) return lo;
            if (a == 0) continue;
            double product=4*a*c;
            double discriminant=b*b-product;
            if (discriminant < -EPS*(b*b+Math.abs(product)+1)) continue;
            double sqrt=Math.sqrt(Math.max(0, discriminant));
            // Stable quadratic roots, including a trajectory close to tangency.
            double q=-.5*(b+Math.copySign(sqrt, b));
            double first, last;
            if (q == 0) first=last=-b/(2*a);
            else {
                double t0=q/a, t1=c/q;
                first=Math.min(t0, t1); last=Math.max(t0, t1);
            }
            if (first >= lo-EPS && first <= hi+EPS) return Math.clamp(first, 0, 1);
            if (last >= lo-EPS && last <= hi+EPS && first < lo && last-first < EPS)
                return Math.clamp(last, 0, 1);
        }
        return Double.NaN;
    }

    public double firstPointEntry(Vec3 start, Vec3 end, Vec3 center) {
        return firstEntry(new AABB(start, start), end.subtract(start), center);
    }

    private static boolean finite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static int addCuts(double[] cuts, int count, double min, double max, double velocity) {
        if (velocity == 0) return count;
        double a=-min/velocity, b=-max/velocity;
        if (a > 0 && a < 1) cuts[count++]=a;
        if (b > 0 && b < 1) cuts[count++]=b;
        return count;
    }

    private record Component(double start, double velocity) {}
    private static Component component(double min, double max, double velocity, double time,
                                       double positiveRadius, double negativeRadius) {
        if (min+velocity*time > 0) return new Component(min/positiveRadius, velocity/positiveRadius);
        if (max+velocity*time < 0) return new Component(max/negativeRadius, velocity/negativeRadius);
        return new Component(0, 0);
    }

    /** Exact support point for this convex, axis-asymmetric shape, relative to its center. */
    private Vec3 support(Vec3 direction) {
        double rx=xRadius(direction.x), ry=yRadius(direction.y), rz=zRadius(direction.z);
        double denominator=Math.sqrt(rx*rx*direction.x*direction.x + ry*ry*direction.y*direction.y
                + rz*rz*direction.z*direction.z);
        if (!(denominator > 0)) return new Vec3(east, 0, 0);
        return new Vec3(rx*rx*direction.x/denominator, ry*ry*direction.y/denominator,
                rz*rz*direction.z/denominator);
    }

    /** Convex overlap using exact support points. Only used when placing/resizing a ward.
     * A degenerate or non-convergent simplex conservatively counts as overlap. */
    public boolean overlaps(Vec3 center, WardShape other, Vec3 otherCenter) {
        AABB a=bounds(center), b=other.bounds(otherCenter);
        if (a.maxX < b.minX || a.minX > b.maxX || a.maxY < b.minY || a.minY > b.maxY
                || a.maxZ < b.minZ || a.minZ > b.maxZ) return false;
        Vec3 delta=center.subtract(otherCenter);
        if (delta.lengthSqr() < EPS*EPS) return true;
        Vec3 direction=delta.scale(-1);
        Vec3 first=minkowski(other, delta, direction);
        Closest simplex=new Closest(first, new Vec3[] {first});
        for (int iteration=0; iteration<48; iteration++) {
            double distanceSquared=simplex.point.lengthSqr();
            if (distanceSquared <= EPS*EPS) return true;
            direction=simplex.point.scale(-1);
            Vec3 candidate=minkowski(other, delta, direction);
            if (candidate.dot(direction) < -EPS*Math.sqrt(distanceSquared)) return false;
            boolean repeated=false;
            for (Vec3 old:simplex.vertices) if (old.distanceToSqr(candidate) <= EPS*EPS) { repeated=true; break; }
            if (repeated) return true;
            Vec3[] vertices=Arrays.copyOf(simplex.vertices, simplex.vertices.length+1);
            vertices[vertices.length-1]=candidate;
            simplex=closest(vertices);
        }
        return true;
    }

    private Vec3 minkowski(WardShape other, Vec3 centerDelta, Vec3 direction) {
        return centerDelta.add(support(direction)).subtract(other.support(direction.scale(-1)));
    }

    private record Closest(Vec3 point, Vec3[] vertices) {}
    private static Closest closest(Vec3[] vertices) {
        return switch (vertices.length) {
            case 1 -> new Closest(vertices[0], vertices);
            case 2 -> closestLine(vertices[0], vertices[1]);
            case 3 -> closestTriangle(vertices[0], vertices[1], vertices[2]);
            case 4 -> closestTetrahedron(vertices[0], vertices[1], vertices[2], vertices[3]);
            default -> throw new IllegalArgumentException("Invalid GJK simplex");
        };
    }

    private static Closest closestLine(Vec3 a, Vec3 b) {
        Vec3 ab=b.subtract(a);
        double denominator=ab.lengthSqr();
        double t=denominator > 0 ? -a.dot(ab)/denominator : 0;
        if (t <= 0) return new Closest(a, new Vec3[] {a});
        if (t >= 1) return new Closest(b, new Vec3[] {b});
        return new Closest(a.add(ab.scale(t)), new Vec3[] {a, b});
    }

    /** Closest point in the triangle's seven Voronoi regions. */
    private static Closest closestTriangle(Vec3 a, Vec3 b, Vec3 c) {
        Vec3 ab=b.subtract(a), ac=c.subtract(a), ap=a.scale(-1);
        double d1=ab.dot(ap), d2=ac.dot(ap);
        if (d1 <= 0 && d2 <= 0) return new Closest(a, new Vec3[] {a});
        Vec3 bp=b.scale(-1);
        double d3=ab.dot(bp), d4=ac.dot(bp);
        if (d3 >= 0 && d4 <= d3) return new Closest(b, new Vec3[] {b});
        double vc=d1*d4-d3*d2;
        if (vc <= 0 && d1 >= 0 && d3 <= 0 && d1-d3 > 0)
            return new Closest(a.add(ab.scale(d1/(d1-d3))), new Vec3[] {a, b});
        Vec3 cp=c.scale(-1);
        double d5=ab.dot(cp), d6=ac.dot(cp);
        if (d6 >= 0 && d5 <= d6) return new Closest(c, new Vec3[] {c});
        double vb=d5*d2-d1*d6;
        if (vb <= 0 && d2 >= 0 && d6 <= 0 && d2-d6 > 0)
            return new Closest(a.add(ac.scale(d2/(d2-d6))), new Vec3[] {a, c});
        double va=d3*d6-d5*d4;
        if (va <= 0 && d4-d3 >= 0 && d5-d6 >= 0 && d4-d3+d5-d6 > 0) {
            double t=(d4-d3)/(d4-d3+d5-d6);
            return new Closest(b.add(c.subtract(b).scale(t)), new Vec3[] {b, c});
        }
        double denominator=va+vb+vc;
        if (!(Math.abs(denominator) > 1.0e-30))
            return nearer(nearer(closestLine(a, b), closestLine(a, c)), closestLine(b, c));
        return new Closest(a.add(ab.scale(vb/denominator)).add(ac.scale(vc/denominator)), new Vec3[] {a, b, c});
    }

    private static Closest nearer(Closest a, Closest b) { return a.point.lengthSqr() <= b.point.lengthSqr() ? a : b; }

    private static Closest closestTetrahedron(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        Vec3[][] faces={{a, b, c, d}, {a, b, d, c}, {a, c, d, b}, {b, c, d, a}};
        double volume=b.subtract(a).cross(c.subtract(a)).dot(d.subtract(a));
        boolean degenerate=Math.abs(volume) <= 1.0e-20;
        Closest best=null;
        for (Vec3[] face:faces) {
            Vec3 normal=face[1].subtract(face[0]).cross(face[2].subtract(face[0]));
            double opposite=normal.dot(face[3].subtract(face[0]));
            double origin=normal.dot(face[0].scale(-1));
            boolean outside=opposite > 0 ? origin < 0 : origin > 0;
            if (degenerate || outside) {
                Closest candidate=closestTriangle(face[0], face[1], face[2]);
                best=best == null ? candidate : nearer(best, candidate);
            }
        }
        return best != null ? best : new Closest(Vec3.ZERO, new Vec3[] {a, b, c, d});
    }
}
