package dev.arcanum.visualbridge.physics;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import dev.arcanum.visualbridge.server.TornadoController;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/** General wind affects living entities; an optional provider adds physical structures. */
public final class MagicPhysics {
    private static long windTicks;
    private static long entityImpulses;
    private static long supportedReactions;

    public static void wind(ServerPlayer caster, Vec3 origin, Vec3 direction,
                            double reach, double aperture, double force) {
        wind(caster, origin, direction, reach, aperture, force, 1.0);
    }

    public static void wind(ServerPlayer caster, Vec3 origin, Vec3 direction,
                            double reach, double aperture, double force, double mobStrength) {
        if (caster == null || !caster.isAlive() || caster.isSpectator()
                || !finite(origin) || !finite(direction) || direction.lengthSqr() < 1.0e-8
                || !Double.isFinite(reach) || !Double.isFinite(aperture)
                || !Double.isFinite(force) || force <= 0 || !Double.isFinite(mobStrength)) return;
        reach = Math.clamp(reach, 1, 64);
        aperture = Math.clamp(aperture, 0.25, 12);
        Vec3 axis = direction.normalize();
        windTicks++;
        if (ModList.get().isLoaded("sable")
                && SableWindAdapter.applyWind(caster, origin, axis, reach, Math.atan2(aperture, reach), force)) {
            supportedReactions++;
        }
        Vec3 end = origin.add(axis.scale(reach));
        AABB query = new AABB(origin, end).inflate(aperture + .35);
        for (LivingEntity entity : caster.serverLevel().getEntitiesOfClass(LivingEntity.class, query)) {
            if (entity == caster || !entity.isAlive() || entity.isSpectator() || entity.isPassenger()
                    || !caster.hasLineOfSight(entity)) continue;
            if (entity instanceof Player player && player.getAbilities().flying && player.getAbilities().mayfly) continue;
            // Pressure intersects the body, not just its centre. An eye-height horizontal
            // jet still touches a pursuer's head when its centre lies below the narrow cone.
            AABB box = entity.getBoundingBox();
            Vec3 halfSize = new Vec3(box.getXsize() * .5, box.getYsize() * .5, box.getZsize() * .5);
            double centreAlong = box.getCenter().subtract(origin).dot(axis);
            double projectedRadius = Math.abs(axis.x) * halfSize.x + Math.abs(axis.y) * halfSize.y
                    + Math.abs(axis.z) * halfSize.z;
            if (centreAlong + projectedRadius < 0 || centreAlong - projectedRadius > reach) continue;
            Vec3 axisPoint = origin.add(axis.scale(Math.clamp(centreAlong, 0, reach)));
            Vec3 contact = new Vec3(Math.clamp(axisPoint.x, box.minX, box.maxX),
                    Math.clamp(axisPoint.y, box.minY, box.maxY), Math.clamp(axisPoint.z, box.minZ, box.maxZ));
            Vec3 relative = contact.subtract(origin);
            double along = Math.clamp(relative.dot(axis), 0, reach);
            double width = 0.35 + aperture * along / reach;
            double radial = relative.subtract(axis.scale(along)).length();
            if (radial > width) continue;
            double attenuation = (1 - .35 * along / reach) * Math.clamp(1 - radial / width, .15, 1);
            Vec3 motion = entity.getDeltaMovement();
            if (!finite(motion)) continue;
            double velocityAlong = motion.dot(axis);
            // Air drag follows a bounded outward flow. Its response depends on volume
            // and native knockback resistance, independently of Sable's hull-force scale.
            double capacity = Math.clamp(mobStrength / 4.0, .025, 4);
            double response = nativeResponse(entity, mobStrength);
            double targetSpeed = Math.min(1.35, .95 * Math.sqrt(capacity)) * attenuation;
            double maxChange = Math.min(.4, .44 * response * attenuation);
            double change = Math.min(maxChange, Math.max(0, (targetSpeed - velocityAlong) * .65 * response));
            if (change <= 0) continue;
            double vertical = Math.clamp(axis.y * change, -.22, .22);
            if (entity.onGround() && axis.y > -0.15) {
                // A short lift counters ground friction without turning the jet into a launcher.
                double lift = Math.min(.10, .09 * Math.sqrt(response) * attenuation);
                vertical = Math.max(vertical, Math.max(0, lift - motion.y));
            }
            entity.push(axis.x * change, vertical, axis.z * change);
            entity.hasImpulse = true;
            entity.hurtMarked = true;
            entityImpulses++;
        }
    }

    /** Same explicit weight proxy as hurricanes; a normal adult zombie is about one. */
    public static double nativeWeight(LivingEntity entity) {
        double weight = TornadoController.effectiveWeight(entity);
        return Double.isFinite(weight) && weight > 0 ? weight : 10000;
    }

    /** Exposed for smoke diagnostics; never writes velocity, position or attributes. */
    public static double nativeResponse(LivingEntity entity, double mobStrength) {
        return Math.clamp(Math.clamp(mobStrength / 4.0, .025, 4) / nativeWeight(entity), .002, 2);
    }

    private static boolean finite(Vec3 value) {
        return value != null && Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
    public static long windTicks() { return windTicks; }
    public static long entityImpulses() { return entityImpulses; }
    public static long supportedReactions() { return supportedReactions; }
    public static void stop(ServerPlayer player) {
        if (ModList.get().isLoaded("sable")) SableWindAdapter.stopWind(player);
    }
    private MagicPhysics() {}
}
