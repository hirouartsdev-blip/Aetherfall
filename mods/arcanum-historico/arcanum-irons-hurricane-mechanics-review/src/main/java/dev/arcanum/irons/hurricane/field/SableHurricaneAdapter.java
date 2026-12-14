package dev.arcanum.irons.hurricane.field;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.force.ForceGroups;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Server-only, optional Sable bridge. Register only through {@link HurricanePhysics}. */
public final class SableHurricaneAdapter {
    private static final int MAX_CANDIDATES_PER_CALLBACK = 16;
    private static final Map<ServerLevel, Integer> CURSORS = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<UUID, FieldState>> STATES = new WeakHashMap<>();
    private static boolean registered;

    private SableHurricaneAdapter() { }

    public static void register() {
        if (registered) return;
        SableEventPlatform.INSTANCE.onPhysicsTick(SableHurricaneAdapter::physicsTick);
        registered = true;
    }

    public static void stop(UUID fieldId) {
        if (fieldId == null) return;
        for (Map<UUID, FieldState> states : STATES.values()) states.remove(fieldId);
    }

    private static void physicsTick(SubLevelPhysicsSystem system, double timeStep) {
        if (!Double.isFinite(timeStep) || timeStep <= 0) return;
        ServerLevel level = system.getLevel();
        List<HurricaneFieldEntity> fields = HurricaneFieldRuntime.fields(level);
        Map<UUID, FieldState> states = STATES.computeIfAbsent(level, ignored -> new HashMap<>());
        if (fields.isEmpty()) {
            STATES.remove(level);
            CURSORS.remove(level);
            return;
        }
        Set<UUID> liveFields = new HashSet<>();
        for (HurricaneFieldEntity field : fields) liveFields.add(field.getUUID());
        states.keySet().retainAll(liveFields);

        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        int start = Math.floorMod(CURSORS.getOrDefault(level, 0), fields.size());
        CURSORS.put(level, (start + 1) % fields.size());
        int candidates = 0;

        for (int i = 0; i < fields.size(); i++) {
            HurricaneFieldEntity field = fields.get((start + i) % fields.size());
            double radius = field.getVisualRadius();
            double height = field.getVisualHeight();
            if (!Double.isFinite(radius + height) || radius <= 0 || height <= 0) continue;
            double captureRadius = HurricaneFlow.captureRadius(radius, 0);
            AABB broad = new AABB(field.getX() - captureRadius, field.getY() - 0.15,
                    field.getZ() - captureRadius, field.getX() + captureRadius,
                    field.getY() + height, field.getZ() + captureRadius);
            FieldState state = states.computeIfAbsent(field.getUUID(), ignored -> new FieldState());
            long now = level.getGameTime();

            // Retained bodies get first access to the bounded callback budget and refresh their shared slot.
            Set<UUID> visited = new HashSet<>();
            for (Map.Entry<UUID, WeakReference<ServerSubLevel>> entry : List.copyOf(state.capturedBodies.entrySet())) {
                UUID bodyId = entry.getKey();
                ServerSubLevel body = entry.getValue().get();
                if (body == null || body.isRemoved()) {
                    field.stopPhysicalCapture(bodyId);
                    state.capturedBodies.remove(bodyId);
                    continue;
                }
                if (++candidates > MAX_CANDIDATES_PER_CALLBACK) return;
                visited.add(bodyId);
                processBody(level, field, body, state, now, timeStep, broad);
            }

            for (SubLevel subLevel : container.getAllSubLevels()) {
                if (!(subLevel instanceof ServerSubLevel body) || body.isRemoved()) continue;
                UUID bodyId = body.getUniqueId();
                if (visited.contains(bodyId)) continue;
                var bounds = body.boundingBox();
                AABB bodyBounds = new AABB(bounds.minX(), bounds.minY(), bounds.minZ(),
                        bounds.maxX(), bounds.maxY(), bounds.maxZ());
                if (!bodyBounds.intersects(broad)) continue;
                if (++candidates > MAX_CANDIDATES_PER_CALLBACK) return;
                processBody(level, field, body, state, now, timeStep, broad);
            }
        }
    }

    private static void processBody(ServerLevel level, HurricaneFieldEntity field, ServerSubLevel body,
                                    FieldState state, long now, double timeStep, AABB broad) {
        UUID bodyId = body.getUniqueId();
        var bounds = body.boundingBox();
        AABB bodyBounds = new AABB(bounds.minX(), bounds.minY(), bounds.minZ(),
                bounds.maxX(), bounds.maxY(), bounds.maxZ());
        if (!bodyBounds.intersects(broad)) {
            forget(field, state, bodyId);
            return;
        }

        MassData massData = body.getMassTracker();
        RigidBodyHandle handle = RigidBodyHandle.of(body);
        var centerLocalRaw = massData.getCenterOfMass();
        double mass = massData.getMass();
        if (handle == null || !handle.isValid() || massData.isInvalid()
                || centerLocalRaw == null || !Double.isFinite(mass) || mass <= 0) {
            forget(field, state, bodyId);
            return;
        }
        Vec3 centerLocal = new Vec3(centerLocalRaw.x(), centerLocalRaw.y(), centerLocalRaw.z());
        Vec3 centerWorld = body.logicalPose().transformPosition(centerLocal);
        if (!finite(centerWorld)) {
            forget(field, state, bodyId);
            return;
        }

        double captureRadius = HurricaneFlow.captureRadius(field.getVisualRadius(), 0);
        Hit hit = findHit(level, field, body, bodyBounds, captureRadius);
        if (hit == null || field.wasPhysicalReleased(bodyId)) {
            forget(field, state, bodyId);
            return;
        }

        boolean captured = field.isPhysicalCaptured(bodyId);
        Vec3 force = airForce(level, field, handle, mass, centerWorld, hit.flow, true);
        if (!captured) {
            boolean fits = HurricaneFlow.insideBody(bodyBounds.minX - field.getX(), bodyBounds.minY - field.getY(),
                    bodyBounds.minZ - field.getZ(), bodyBounds.maxX - field.getX(), bodyBounds.maxY - field.getY(),
                    bodyBounds.maxZ - field.getZ(), field.getVisualRadius(), field.getVisualHeight());
            double gravityY = DimensionPhysicsData.getGravity(level).y();
            if (fits && force.y > -mass * gravityY && field.tryCapturePhysical(bodyId, now)) {
                captured = true;
                state.capturedBodies.put(bodyId, new WeakReference<>(body));
            } else {
                Vec3 haloFlow = sampleFlow(field, hit.point, false);
                force = airForce(level, field, handle, mass, centerWorld, haloFlow, false);
            }
        } else {
            // Refresh on every validated physics callback; the shared top tracker advances only by game tick.
            field.tryCapturePhysical(bodyId, now);
            state.capturedBodies.put(bodyId, new WeakReference<>(body));
        }

        if (captured && field.readyForSableRelease(bodyId, centerWorld, now)) {
            if (enqueueRelease(field, body, centerLocal, centerWorld, mass))
                state.capturedBodies.remove(bodyId);
            return;
        }
        enqueueForce(body, centerLocal, force, timeStep);
    }

    private static void forget(HurricaneFieldEntity field, FieldState state, UUID bodyId) {
        if (field.isPhysicalCaptured(bodyId)) field.stopPhysicalCapture(bodyId);
        state.capturedBodies.remove(bodyId);
    }

    private static void enqueueForce(ServerSubLevel body, Vec3 centerLocal, Vec3 force, double timeStep) {
        if (!finite(force) || force.lengthSqr() < 1.0e-10) return;
        Vec3 plotImpulse = body.logicalPose().transformNormalInverse(force.scale(timeStep));
        if (!finite(plotImpulse) || plotImpulse.lengthSqr() < 1.0e-10) return;
        body.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get()).applyAndRecordPointForce(
                new Vector3d(centerLocal.x, centerLocal.y, centerLocal.z),
                new Vector3d(plotImpulse.x, plotImpulse.y, plotImpulse.z));
    }

    private static Hit findHit(ServerLevel level, HurricaneFieldEntity field, ServerSubLevel body, AABB bounds,
                               double captureRadius) {
        Vec3 middle = bounds.getCenter();
        double height = Mth.clamp(middle.y, field.getY() + 0.1,
                field.getY() + field.getVisualHeight() - 0.1);
        Vec3 axis = new Vec3(field.getX(), height, field.getZ());
        Vec3 closest = new Vec3(Mth.clamp(axis.x, bounds.minX, bounds.maxX),
                Mth.clamp(axis.y, bounds.minY, bounds.maxY), Mth.clamp(axis.z, bounds.minZ, bounds.maxZ));
        Vec3[] points = {closest, middle,
                new Vec3(middle.x, bounds.minY, middle.z), new Vec3(middle.x, bounds.maxY, middle.z),
                new Vec3(bounds.minX, middle.y, middle.z), new Vec3(bounds.maxX, middle.y, middle.z),
                new Vec3(middle.x, middle.y, bounds.minZ), new Vec3(middle.x, middle.y, bounds.maxZ)};
        Hit best = null;
        for (Vec3 candidate : points) {
            Vec3 toward = candidate.subtract(axis);
            if (toward.lengthSqr() < 1.0e-8) toward = new Vec3(1, 0, 0);
            Vec3 end = axis.add(toward.normalize().scale(captureRadius * 2 + 0.5));
            if (!HurricaneFieldEntity.loadedSegment(level, axis, end)) continue;
            BlockHitResult localHit = clipLoadedBody(body, axis, end);
            if (localHit == null) continue;
            Vec3 point = body.logicalPose().transformPosition(localHit.getLocation());
            if (!finite(point) || !visibleHullHit(level, field, body, axis, point)) continue;
            Vec3 flow = sampleFlow(field, point, true);
            double score = flow.lengthSqr();
            if (!finite(flow) || score < 1.0e-10) continue;
            if (best == null || score > best.score) best = new Hit(point, flow, score);
        }
        return best;
    }

    private static boolean visibleHullHit(ServerLevel level, HurricaneFieldEntity field, ServerSubLevel body,
                                          Vec3 from, Vec3 point) {
        Vec3 relative = point.subtract(from);
        if (relative.lengthSqr() < 1.0e-8) return false;
        Vec3 end = point.add(relative.normalize().scale(0.02));
        if (!HurricaneFieldEntity.loadedSegment(level, from, end)) return false;
        Entity caster = field.getOwner() == null ? field : field.getOwner();
        BlockHitResult visible = level.clip(new ClipContext(from, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        return visible.getType() == HitResult.Type.BLOCK
                && Sable.HELPER.getContaining(level, visible.getBlockPos()) == body;
    }

    private static BlockHitResult clipLoadedBody(ServerSubLevel body, Vec3 worldFrom, Vec3 worldTo) {
        Vec3 from = body.logicalPose().transformPositionInverse(worldFrom);
        Vec3 to = body.logicalPose().transformPositionInverse(worldTo);
        if (!finite(from) || !finite(to)) return null;
        return BlockGetter.traverseBlocks(from, to, body, (target, pos) -> {
            if (Sable.HELPER.getContaining(target.getLevel(), pos) != target
                    || !target.getLevel().hasChunkAt(pos)) return null;
            return target.getLevel().getBlockState(pos).getCollisionShape(target.getLevel(), pos)
                    .clip(from, to, pos);
        }, target -> null);
    }

    /** Legacy field profile selects the airflow; Sable's real mass controls the resulting acceleration. */
    private static Vec3 sampleFlow(HurricaneFieldEntity field, Vec3 point, boolean captured) {
        double radius = field.getVisualRadius(), height = field.getVisualHeight();
        double y = point.y - field.getY();
        if (!finite(point) || radius <= 0 || height <= 0 || y < -0.15 || y > height) return Vec3.ZERO;
        double fraction = Math.max(0, y / height);
        double localRadius = HurricaneFlow.captureRadius(radius, fraction);
        double x = point.x - field.getX(), z = point.z - field.getZ();
        double radial = Math.hypot(x, z);
        if (radial > localRadius) return Vec3.ZERO;
        double radialFraction = radial / localRadius;
        double strength = field.getPower() * (1 - 0.7 * radialFraction) * (1 - 0.35 * fraction);
        double divisor = Math.max(0.35, radial);
        double nx = x / divisor, nz = z / divisor;
        double top = clamp((fraction - 0.70) / 0.25, 0, 1);
        double inward = HurricaneFieldConfig.ATTRACTION.get()
                * (0.4 + 0.6 * radialFraction) * (1 - 0.75 * top);
        double tangential = captured ? 1.3 * HurricaneFieldConfig.ROTATION.get()
                * (0.3 + 0.7 * radialFraction) : 0;
        double uplift = captured ? 1.2 * HurricaneFieldConfig.LIFT.get()
                * clamp((0.96 - fraction) / 0.2, -0.2, 1) : 0;
        return new Vec3((-nx * inward - nz * tangential) * strength,
                uplift * strength, (-nz * inward + nx * tangential) * strength);
    }

    private static Vec3 airForce(ServerLevel level, HurricaneFieldEntity field, RigidBodyHandle handle,
                                 double mass, Vec3 centerWorld, Vec3 flow, boolean captured) {
        double drag = HurricaneSableConfig.SABLE_AIR_DRAG.get();
        double flowStrength = flow.length();
        if (!(drag > 0) || !Double.isFinite(flowStrength) || flowStrength <= 0) return Vec3.ZERO;
        Vector3d linear = handle.getLinearVelocity(new Vector3d());
        if (!linear.isFinite() || !finite(centerWorld)) return Vec3.ZERO;

        double speed = HurricaneSableConfig.SABLE_AIR_SPEED.get();
        Vec3 drift = field.getDeltaMovement().scale(20);
        double desiredX = drift.x + flow.x * speed;
        double desiredZ = drift.z + flow.z * speed;
        double desiredUp = 0;
        if (captured) {
            double gravityY = DimensionPhysicsData.getGravity(level).y();
            desiredUp = Mth.clamp((field.getY() + field.getVisualHeight() * 0.98 - centerWorld.y) * 1.5,
                    -4, 4 * Math.sqrt(field.getPower())) * HurricaneFieldConfig.LIFT.get() - gravityY / drag;
        }
        Vec3 force = new Vec3((desiredX - linear.x) * mass * drag,
                captured ? (desiredUp - linear.y) * mass * drag : 0,
                (desiredZ - linear.z) * mass * drag);
        double available = HurricaneSableConfig.SABLE_FORCE.get() * Math.min(4, flowStrength);
        if (!finite(force) || !Double.isFinite(available) || available <= 0) return Vec3.ZERO;
        return force.lengthSqr() > available * available ? force.normalize().scale(available) : force;
    }

    private static boolean enqueueRelease(HurricaneFieldEntity field, ServerSubLevel body,
                                          Vec3 centerLocal, Vec3 centerWorld, double mass) {
        var motion = HurricaneFlow.releaseImpulse(field.flowParameters(), mass,
                centerWorld.x - field.getX(), centerWorld.z - field.getZ(), body.getUniqueId().hashCode() * 0.73);
        Vec3 impulse = new Vec3(motion.x(), motion.y(), motion.z());
        Vec3 plotImpulse = body.logicalPose().transformNormalInverse(impulse);
        if (!finite(plotImpulse) || plotImpulse.lengthSqr() < 1.0e-10) return false;
        // One shared, mass-adjusted release impulse at the COM; no artificial torque or extra dt.
        body.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get()).applyAndRecordPointForce(
                new Vector3d(centerLocal.x, centerLocal.y, centerLocal.z),
                new Vector3d(plotImpulse.x, plotImpulse.y, plotImpulse.z));
        return true;
    }

    private static boolean finite(Vec3 value) {
        return value != null && Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private record Hit(Vec3 point, Vec3 flow, double score) { }

    private static final class FieldState {
        private final Map<UUID, WeakReference<ServerSubLevel>> capturedBodies = new HashMap<>();
    }
}
