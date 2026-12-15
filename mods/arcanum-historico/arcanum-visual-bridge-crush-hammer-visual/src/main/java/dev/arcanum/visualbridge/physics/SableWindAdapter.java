package dev.arcanum.visualbridge.physics;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.force.ForceGroups;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Optional Sable integration. Load this class only after checking that the Sable mod is present. */
public final class SableWindAdapter {
    private static final Map<UUID, Pulse> PULSES = new HashMap<>();
    private static boolean registered;
    private static long reactionApplications;
    private static long pressureApplications;
    private static UUID lastReactionBody;
    private static final int MAX_TARGETS = 16;

    private SableWindAdapter() {}

    public static void register() {
        if (registered) return;
        SableEventPlatform.INSTANCE.onPhysicsTick(SableWindAdapter::physicsTick);
        registered = true;
    }

    /**
     * Refreshes one physical game tick of wind. Aperture is the cone's half-angle in radians;
     * force uses Sable simulation units (pixel-newtons), independent of substep count.
     * Returns actual deck support.
     */
    public static boolean applyWind(ServerPlayer caster, Vec3 origin, Vec3 direction,
                                    double reach, double aperture, double force) {
        if (!finite(origin) || !finite(direction) || direction.lengthSqr() < 1.0e-8
                || !Double.isFinite(force) || force <= 0 || !Double.isFinite(reach)
                || !Double.isFinite(aperture)) return false;
        register();
        SableSupport.Contact contact = SableSupport.standingOn(caster);
        PULSES.put(caster.getUUID(), new Pulse(caster, origin, direction.normalize(),
                Mth.clamp(reach, 1, 96), Mth.clamp(aperture, 0.05, 1.2),
                Mth.clamp(force, 0, 10_000_000), caster.serverLevel().getGameTime()));
        return contact != null;
    }

    public static void stopWind(ServerPlayer caster) { PULSES.remove(caster.getUUID()); }
    public static long reactionApplications() { return reactionApplications; }
    public static long pressureApplications() { return pressureApplications; }
    public static UUID lastReactionBody() { return lastReactionBody; }

    private static void physicsTick(SubLevelPhysicsSystem system, double timeStep) {
        if (!(timeStep > 0)) return;
        ServerLevel level = system.getLevel();
        Iterator<Pulse> iterator = PULSES.values().iterator();
        while (iterator.hasNext()) {
            Pulse pulse = iterator.next();
            ServerPlayer caster = pulse.caster;
            if (!caster.isAlive() || caster.isRemoved() || caster.serverLevel() != pulse.level
                    || pulse.level.getGameTime() > pulse.createdTick + 1) {
                iterator.remove();
                continue;
            }
            if (pulse.level != level) continue;
            // The refresh can occur before or after Sable's game tick. Sustain every substep
            // of the first physical game tick, then expire rather than repeating an old pulse.
            if (pulse.firstPhysicsTick == Long.MIN_VALUE) pulse.firstPhysicsTick = level.getGameTime();
            if (pulse.firstPhysicsTick != level.getGameTime()) { iterator.remove(); continue; }

            SableSupport.Contact contact = SableSupport.standingOn(caster);
            ServerSubLevel support = contact == null ? null : contact.body();
            if (support != null) {
                if (enqueuePropulsion(support, pulse.direction.scale(-pulse.force * timeStep))) {
                    reactionApplications++;
                    lastReactionBody = support.getUniqueId();
                }
            }
            SubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container == null) continue;
            int affected = 0;
            Vec3 end = pulse.origin.add(pulse.direction.scale(pulse.reach));
            double tipRadius = Math.tan(pulse.aperture) * pulse.reach;
            AABB broad = new AABB(pulse.origin, end).inflate(tipRadius);
            for (SubLevel subLevel : container.getAllSubLevels()) {
                if (!(subLevel instanceof ServerSubLevel body) || body == support || body.isRemoved()) continue;
                var bounds = body.boundingBox();
                AABB box = new AABB(bounds.minX(), bounds.minY(), bounds.minZ(),
                        bounds.maxX(), bounds.maxY(), bounds.maxZ());
                if (!box.intersects(broad)) continue;
                PressureHit hit = findPressure(pulse, body, box);
                if (hit == null) continue;
                enqueue(body, hit.point, pulse.direction.scale(pulse.force * hit.weight * timeStep));
                pressureApplications++;
                if (++affected >= MAX_TARGETS) break;
            }
        }
    }

    private static PressureHit findPressure(Pulse pulse, ServerSubLevel body, AABB bounds) {
        Vec3 center = bounds.getCenter();
        double axial = Mth.clamp(center.subtract(pulse.origin).dot(pulse.direction), 0, pulse.reach);
        Vec3 axisPoint = pulse.origin.add(pulse.direction.scale(axial));
        Vec3 closest = new Vec3(Mth.clamp(axisPoint.x, bounds.minX, bounds.maxX),
                Mth.clamp(axisPoint.y, bounds.minY, bounds.maxY),
                Mth.clamp(axisPoint.z, bounds.minZ, bounds.maxZ));
        Vec3[] candidates = {closest, center,
                new Vec3(center.x, bounds.minY, center.z), new Vec3(center.x, bounds.maxY, center.z),
                new Vec3(bounds.minX, center.y, center.z), new Vec3(bounds.maxX, center.y, center.z),
                new Vec3(center.x, center.y, bounds.minZ), new Vec3(center.x, center.y, bounds.maxZ)};
        PressureHit best = null;
        for (Vec3 candidate : candidates) {
            Vec3 relative = candidate.subtract(pulse.origin);
            if (relative.lengthSqr() < 1.0e-8) continue;
            double candidateAxial = relative.dot(pulse.direction);
            if (candidateAxial <= 0 || candidateAxial > pulse.reach) continue;
            double radial = relative.subtract(pulse.direction.scale(candidateAxial)).length();
            double radius = 0.35 + Math.tan(pulse.aperture) * candidateAxial;
            if (radial > radius) continue;
            Vec3 rayEnd = pulse.origin.add(relative.normalize().scale(pulse.reach));
            BlockHitResult result = SableSupport.clipBody(body, pulse.origin, rayEnd);
            if (result == null) continue;
            Vec3 point = body.logicalPose().transformPosition(result.getLocation());
            Vec3 hitRelative = point.subtract(pulse.origin);
            double hitAxial = hitRelative.dot(pulse.direction);
            if (hitAxial <= 0 || hitAxial > pulse.reach) continue;
            double hitRadial = hitRelative.subtract(pulse.direction.scale(hitAxial)).length();
            double hitRadius = 0.35 + Math.tan(pulse.aperture) * hitAxial;
            if (hitRadial > hitRadius) continue;
            // Sable's global clip returns plot block positions for a sublevel hit. Require
            // the first solid collider to belong to this target, so terrain and other hulls
            // obstruct the jet instead of receiving force through a wall.
            Vec3 clipEnd = point.add(point.subtract(pulse.origin).normalize().scale(0.02));
            BlockHitResult visible = pulse.level.clip(new ClipContext(pulse.origin, clipEnd,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pulse.caster));
            if (visible.getType() != HitResult.Type.BLOCK
                    || Sable.HELPER.getContaining(pulse.level, visible.getBlockPos()) != body) continue;
            double weight = (1.0 - 0.7 * hitAxial / pulse.reach)
                    * (1.0 - 0.65 * hitRadial / hitRadius);
            if (best == null || weight > best.weight) best = new PressureHit(point, weight);
        }
        return best;
    }

    private static boolean enqueuePropulsion(ServerSubLevel body, Vec3 worldImpulse) {
        // Aboard wind is propulsion. The contact authorizes the supporting body, while
        // its mass tracker supplies the plot-space point. Applying at a player's feet
        // turns the deck height/position into a lever and pitches or rolls a boat.
        // The exact centre of mass gives translation without adding wind torque;
        // existing gravity, collisions, buoyancy and other angular motion remain.
        var center = body.getMassTracker().getCenterOfMass();
        if (center == null || !Double.isFinite(center.x()) || !Double.isFinite(center.y())
                || !Double.isFinite(center.z())) return false;
        Vec3 impulse = body.logicalPose().transformNormalInverse(worldImpulse);
        if (!finite(impulse)) return false;
        body.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get()).applyAndRecordPointForce(
                new Vector3d(center), new Vector3d(impulse.x, impulse.y, impulse.z));
        return true;
    }

    private static void enqueue(ServerSubLevel body, Vec3 worldPoint, Vec3 worldImpulse) {
        // Sable's queued force and point APIs both use plot space. Their force totals already
        // divide impulses by backend mass/inertia; multiply by dt exactly once here.
        Vec3 point = body.logicalPose().transformPositionInverse(worldPoint);
        Vec3 impulse = body.logicalPose().transformNormalInverse(worldImpulse);
        body.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get()).applyAndRecordPointForce(
                new Vector3d(point.x, point.y, point.z), new Vector3d(impulse.x, impulse.y, impulse.z));
    }

    private static boolean finite(Vec3 vec) {
        return Double.isFinite(vec.x) && Double.isFinite(vec.y) && Double.isFinite(vec.z);
    }

    private record PressureHit(Vec3 point, double weight) {}

    private static final class Pulse {
        private final ServerPlayer caster;
        private final ServerLevel level;
        private final Vec3 origin, direction;
        private final double reach, aperture, force;
        private final long createdTick;
        private long firstPhysicsTick = Long.MIN_VALUE;
        private Pulse(ServerPlayer caster, Vec3 origin, Vec3 direction, double reach,
                      double aperture, double force, long createdTick) {
            this.caster = caster; this.level = caster.serverLevel(); this.origin = origin;
            this.direction = direction; this.reach = reach; this.aperture = aperture;
            this.force = force; this.createdTick = createdTick;
        }
    }
}
