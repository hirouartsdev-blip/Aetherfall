package dev.arcanum.visualbridge.physics;

import dev.arcanum.visualbridge.server.TornadoController;
import dev.arcanum.visualbridge.server.HurricaneConfig;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.force.ForceGroups;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Optional server-only Sable wind field; load/register only while Sable is installed. */
public final class SableVortexAdapter {
    private static final int MAX_CANDIDATES_PER_CALLBACK = 16;
    private static final Map<ServerLevel, Integer> CURSORS = new WeakHashMap<>();
    private static boolean registered;
    private static volatile long applications;

    private SableVortexAdapter() {}

    public static void register() {
        if (registered) return;
        SableEventPlatform.INSTANCE.onPhysicsTick(SableVortexAdapter::physicsTick);
        registered = true;
    }

    /** Ars block hits may use Sable's plot coordinates. Entity/world points pass through unchanged. */
    public static Vec3 worldPoint(ServerLevel level, Vec3 point) {
        if (!TornadoController.finite(point)) return point;
        if (Sable.HELPER.getContaining(level, BlockPos.containing(point)) instanceof ServerSubLevel body)
            return body.logicalPose().transformPosition(point);
        return point;
    }

    private static void physicsTick(SubLevelPhysicsSystem system, double timeStep) {
        if (!Double.isFinite(timeStep) || timeStep <= 0) return;
        ServerLevel level = system.getLevel();
        List<TornadoController.Field> fields = TornadoController.activeFields(level).stream()
                .sorted(Comparator.comparingInt(TornadoController.Field::id)).toList();
        if (fields.isEmpty()) return;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        int start = Math.floorMod(CURSORS.getOrDefault(level, 0), fields.size());
        CURSORS.put(level, (start + 1) % fields.size());
        int candidates = 0;
        for (int i = 0; i < fields.size(); i++) {
            TornadoController.Field field = fields.get((start + i) % fields.size());
            Vec3 base = field.center();
            double capture = dev.arcanum.visualbridge.common.spell.HurricaneFlow.captureRadius(field.radius(), 0);
            AABB broad = new AABB(base.x - capture, base.y - 0.15, base.z - capture,
                    base.x + capture, base.y + field.height(), base.z + capture);
            for (SubLevel subLevel : container.getAllSubLevels()) {
                if (!(subLevel instanceof ServerSubLevel body) || body.isRemoved()) continue;
                var bounds = body.boundingBox();
                AABB box = new AABB(bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ());
                if (!box.intersects(broad)) continue;
                if (++candidates > MAX_CANDIDATES_PER_CALLBACK) return;
                Hit hit = findHit(field, body, box);
                if (hit == null) continue;
                var massCenter = body.getMassTracker().getCenterOfMass();
                if (massCenter == null || TornadoController.recentlyReleased(field, body.getUniqueId())) continue;
                Vec3 worldCenter = body.logicalPose().transformPosition(new Vec3(massCenter.x(), massCenter.y(), massCenter.z()));
                if (TornadoController.readyForTopRelease(field, body.getUniqueId(), worldCenter)) {
                    releaseBody(field, body, hit, worldCenter);
                    continue;
                }
                Vec3 impulse = airForce(field, body, hit.point).scale(timeStep);
                // ForceGroups consume plot-space point impulses. The backend applies mass/inertia.
                // Apply force*dt once per physics callback, and leave natural torque intact.
                Vec3 plotPoint = body.logicalPose().transformPositionInverse(hit.point);
                Vec3 plotImpulse = body.logicalPose().transformNormalInverse(impulse);
                if (!TornadoController.finite(plotPoint) || !TornadoController.finite(plotImpulse)
                        || plotImpulse.lengthSqr() < 1.0e-10) continue;
                body.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get()).applyAndRecordPointForce(
                        new Vector3d(plotPoint.x, plotPoint.y, plotPoint.z),
                        new Vector3d(plotImpulse.x, plotImpulse.y, plotImpulse.z));
                applications++;
                Vec3 worldMassCenter = body.logicalPose().transformPosition(new Vec3(
                        body.getMassTracker().getCenterOfMass().x(), body.getMassTracker().getCenterOfMass().y(),
                        body.getMassTracker().getCenterOfMass().z()));
                TornadoController.observeWork(field, body.getUniqueId(), worldMassCenter);
            }
        }
    }

    private static Hit findHit(TornadoController.Field field, ServerSubLevel body, AABB bounds) {
        Vec3 middle = bounds.getCenter();
        double height = Mth.clamp(middle.y, field.center().y + 0.1, field.center().y + field.height() - 0.1);
        Vec3 axis = new Vec3(field.center().x, height, field.center().z);
        Vec3 closest = new Vec3(Mth.clamp(axis.x, bounds.minX, bounds.maxX),
                Mth.clamp(axis.y, bounds.minY, bounds.maxY), Mth.clamp(axis.z, bounds.minZ, bounds.maxZ));
        Vec3[] points = {closest, middle,
                new Vec3(middle.x, bounds.minY, middle.z), new Vec3(middle.x, bounds.maxY, middle.z),
                new Vec3(bounds.minX, middle.y, middle.z), new Vec3(bounds.maxX, middle.y, middle.z),
                new Vec3(middle.x, middle.y, bounds.minZ), new Vec3(middle.x, middle.y, bounds.maxZ)};
        Hit best = null;
        for (Vec3 candidate : points) {
            double y = Mth.clamp(candidate.y, field.center().y + 0.05, field.center().y + field.height() - 0.05);
            Vec3 from = new Vec3(field.center().x, y, field.center().z);
            Vec3 toward = candidate.subtract(from);
            if (toward.lengthSqr() < 1.0e-8) toward = new Vec3(1, 0, 0);
            Vec3 end = from.add(toward.normalize().scale(field.radius() * 2 + 0.5));
            if (!TornadoController.loadedSegment(field.level(), from, end)) continue;
            BlockHitResult local = clipLoadedBody(body, from, end);
            if (local == null) continue;
            Vec3 point = body.logicalPose().transformPosition(local.getLocation());
            Vec3 wind = TornadoController.sample(field, point);
            double weight = wind.lengthSqr();
            if (!TornadoController.finite(wind) || weight < 1.0e-10) continue;
            Vec3 relative = point.subtract(from);
            Vec3 visibleEnd = relative.lengthSqr() < 1.0e-8 ? point.add(0.02, 0, 0)
                    : point.add(relative.normalize().scale(0.02));
            if (!TornadoController.loadedSegment(field.level(), from, visibleEnd)) continue;
            BlockHitResult visible = field.level().clip(new ClipContext(from, visibleEnd,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, field.caster()));
            if (visible.getType() != HitResult.Type.BLOCK
                    || Sable.HELPER.getContaining(field.level(), visible.getBlockPos()) != body) continue;
            if (best == null || weight > best.weight) best = new Hit(point, weight);
        }
        return best;
    }

    public static long applications() { return applications; }

    /** Drag against contact velocity produces a finite orbit instead of an additive catapult. */
    private static Vec3 airForce(TornadoController.Field field, ServerSubLevel body, Vec3 point) {
        var handle = RigidBodyHandle.of(body);
        var localCenter = body.getMassTracker().getCenterOfMass();
        double mass = body.getMassTracker().getMass();
        if (handle == null || !handle.isValid() || localCenter == null || !Double.isFinite(mass) || mass <= 0) return Vec3.ZERO;
        Vec3 center = body.logicalPose().transformPosition(new Vec3(localCenter.x(), localCenter.y(), localCenter.z()));
        Vector3d linear = handle.getLinearVelocity(new Vector3d()), angular = handle.getAngularVelocity(new Vector3d());
        if (!linear.isFinite() || !angular.isFinite()) return Vec3.ZERO;
        Vector3d lever = new Vector3d(point.x - center.x, point.y - center.y, point.z - center.z);
        Vector3d contactVelocity = angular.cross(lever, new Vector3d()).add(linear);
        Vec3 wind = TornadoController.sample(field, point);
        double relaxation = HurricaneConfig.SABLE_AIR_DRAG.get();
        double gravityY = DimensionPhysicsData.getGravity(field.level()).y();
        // Heavy bodies request lift but cannot exceed the finite available force.
        double desiredUp = Mth.clamp((field.center().y + field.height() * 0.98 - center.y) * 1.5,
                -4, 4 * Math.sqrt(field.power())) * HurricaneConfig.LIFT.get() - gravityY / relaxation;
        Vec3 drift = TornadoController.drift(field).scale(20);
        Vec3 desired = new Vec3(drift.x + wind.x * HurricaneConfig.SABLE_AIR_SPEED.get(), desiredUp,
                drift.z + wind.z * HurricaneConfig.SABLE_AIR_SPEED.get());
        Vec3 force = desired.subtract(contactVelocity.x, contactVelocity.y, contactVelocity.z).scale(mass * relaxation);
        double available = HurricaneConfig.SABLE_FORCE.get() * Math.min(4, wind.length());
        if (!TornadoController.finite(force) || available <= 0) return Vec3.ZERO;
        return force.lengthSqr() > available * available ? force.normalize().scale(available) : force;
    }

    /** One bounded physical impulse on bodies still in the upper orbit at natural expiry. */
    public static void release(TornadoController.Field field) {
        var container = SubLevelContainer.getContainer(field.level());
        if (container == null) return;
        int checked = 0;
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (!(subLevel instanceof ServerSubLevel body) || body.isRemoved()) continue;
            var massCenter = body.getMassTracker().getCenterOfMass();
            if (massCenter == null) continue;
            Vec3 point = body.logicalPose().transformPosition(new Vec3(massCenter.x(), massCenter.y(), massCenter.z()));
            double dx = point.x - field.center().x, dz = point.z - field.center().z, radial = Math.hypot(dx, dz);
            if (radial > field.radius() || point.y < field.center().y + field.height() * 0.65
                    || point.y > field.center().y + field.height() + 1) continue;
            if (++checked > MAX_CANDIDATES_PER_CALLBACK) break;
            Hit hit = findHit(field, body, new AABB(body.boundingBox().minX(), body.boundingBox().minY(), body.boundingBox().minZ(),
                    body.boundingBox().maxX(), body.boundingBox().maxY(), body.boundingBox().maxZ()));
            if (hit == null) continue;
            if (TornadoController.recentlyReleased(field, body.getUniqueId())) continue;
            releaseBody(field, body, hit, point);
        }
    }

    private static void releaseBody(TornadoController.Field field, ServerSubLevel body, Hit hit, Vec3 point) {
            double dx = point.x - field.center().x, dz = point.z - field.center().z, radial = Math.hypot(dx, dz);
            double nx = radial > 0.2 ? dx / radial : 1, nz = radial > 0.2 ? dz / radial : 0;
            Vec3 impulse = new Vec3(nx - nz * 0.45, 0.30, nz + nx * 0.45)
                    .scale(Math.min(5000, HurricaneConfig.SABLE_FORCE.get() * field.power() * 0.15));
            Vec3 localPoint = body.logicalPose().transformPositionInverse(hit.point);
            Vec3 localImpulse = body.logicalPose().transformNormalInverse(impulse);
            if (!TornadoController.finite(localPoint) || !TornadoController.finite(localImpulse)) return;
            body.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get()).applyAndRecordPointForce(
                    new Vector3d(localPoint.x, localPoint.y, localPoint.z), new Vector3d(localImpulse.x, localImpulse.y, localImpulse.z));
    }

    private static BlockHitResult clipLoadedBody(ServerSubLevel body, Vec3 worldFrom, Vec3 worldTo) {
        Vec3 from = body.logicalPose().transformPositionInverse(worldFrom);
        Vec3 to = body.logicalPose().transformPositionInverse(worldTo);
        if (!TornadoController.finite(from) || !TornadoController.finite(to)) return null;
        return BlockGetter.traverseBlocks(from, to, body, (target, pos) -> {
            if (Sable.HELPER.getContaining(target.getLevel(), pos) != target
                    || !target.getLevel().hasChunkAt(pos)) return null;
            return target.getLevel().getBlockState(pos).getCollisionShape(target.getLevel(), pos).clip(from, to, pos);
        }, target -> null);
    }

    private record Hit(Vec3 point, double weight) {}
}
