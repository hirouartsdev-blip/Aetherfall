package dev.arcanum.irons.hurricane.field;

import dev.arcanum.irons.spells.ArcanumFireballEntity;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Consumes one compatible fireball before its tick can apply native impact/explosion effects. */
final class HurricaneFireAbsorption {
    static void absorb(EntityTickEvent.Pre event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Projectile projectile)
                || !(projectile instanceof MagicFireball || projectile instanceof ArcanumFireballEntity)
                || !(projectile.level() instanceof ServerLevel server) || projectile.isRemoved()) return;
        Vec3 from = projectile.position(), motion = projectile.getDeltaMovement();
        if (!HurricaneFieldEntity.finite(from) || !HurricaneFieldEntity.finite(motion)) return;
        // Iron resolves homing inside tick(), after this hook. Do not predict a straight
        // sweep for a projectile that can turn: consume it only once its actual position enters.
        if (projectile instanceof MagicFireball nativeBall
                && (nativeBall.isCursorHoming() || nativeBall.getHomingTarget() != null)) motion = Vec3.ZERO;
        if (projectile instanceof ArcanumFireballEntity own && motion.length() > own.remainingRange()) {
            if (motion.lengthSqr() == 0) return;
            motion = motion.scale(own.remainingRange() / motion.length());
        }
        Vec3 end = from.add(motion);
        if (!HurricaneFieldEntity.loadedSegment(server, from, end)) return;
        var blockHit = server.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile));
        if (blockHit.getType() != HitResult.Type.MISS) end = blockHit.getLocation();
        // Preserve an earlier normal entity impact: fire cannot be absorbed beyond its first collision.
        Entity owner = projectile.getOwner();
        float inflation = projectile instanceof ArcanumFireballEntity own ? 0.3F * own.sizeMultiplier() : 0.3F;
        var entityHit = ProjectileUtil.getEntityHitResult(server, projectile, from, end,
                projectile.getBoundingBox().expandTowards(end.subtract(from)).inflate(inflation),
                target -> target != owner && target.canBeHitByProjectile() && !target.isSpectator()
                        && (owner == null || !(owner.isAlliedTo(target) || target.isAlliedTo(owner))), inflation);
        if (entityHit != null) end = entityHit.getEntity().getBoundingBox().inflate(inflation).clip(from, end).orElse(from);
        HurricaneFieldEntity best = null;
        double first = Double.POSITIVE_INFINITY;
        for (HurricaneFieldEntity field : HurricaneFieldRuntime.fields(server)) {
            if (field.isFireHurricane()) continue;
            // Legacy swept column test retained with denser bounded sampling for small initial fields.
            for (int step = 0; step <= 64; step++) {
                double t = step / 64.0;
                Vec3 point = from.lerp(end, t);
                if (!HurricaneFlow.insideFireColumn(point.x - field.getX(), point.y - field.getY(),
                        point.z - field.getZ(), field.getVisualRadius(), field.getVisualHeight())
                        || !field.visible(server, point)) continue;
                if (t < first) { first = t; best = field; }
                break;
            }
        }
        if (best == null || !best.ignite()) return;
        projectile.discard();
        event.setCanceled(true);
    }
    private HurricaneFireAbsorption() { }
}
