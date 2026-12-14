package dev.arcanum.irons.spells.crush;

import io.redspace.ironsspellbooks.api.util.RaycastBuilder;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.damage.DamageSources;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Aim acquires once. Further checks validate that same target, never replace it. */
public final class CrushTargeting {
    public static LivingEntity acquire(ServerLevel level, LivingEntity caster, double range) {
        if (!Double.isFinite(range) || range <= 0 || range > Float.MAX_VALUE) return null;
        var hit = RaycastBuilder.begin(level, caster).range((float) range).checkForBlocks(true)
                .filter(entity -> entity instanceof LivingEntity target && canTarget(level, caster, target)).build();
        return hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity target ? target : null;
    }

    public static boolean canTarget(ServerLevel level, LivingEntity caster, LivingEntity target) {
        return caster != target && caster.isAlive() && !caster.isRemoved() && caster.level() == level
                && target.level() == level && !target.isRemoved() && Utils.canHitWithRaycast(target)
                && !DamageSources.isFriendlyFireBetween(caster, target)
                && (!(caster instanceof Player && target instanceof Player) || level.getServer().isPvpAllowed());
    }

    public static boolean validMarkedTarget(ServerLevel level, LivingEntity caster, LivingEntity target,
                                             Vec3 mark, float radius, double range) {
        if (target == null || mark == null || !canTarget(level, caster, target)
                || !CrushRules.insideMark(target.getX(), target.getZ(), mark.x, mark.z, radius)) return false;
        Vec3 eye = caster.getEyePosition();
        Vec3 centre = target.getBoundingBox().getCenter();
        return eye.distanceToSqr(centre) <= range * range
                && level.hasChunkAt(target.blockPosition())
                && Utils.hasLineOfSight(level, eye, centre, true);
    }

    public static boolean clearFallPath(ServerLevel level, LivingEntity target, float size) {
        if (!Float.isFinite(size) || size <= 0) return false;
        Vec3 centre = target.position();
        double top = target.getBoundingBox().maxY;
        AABB path = new AABB(centre.x - .84 * size, top + .01, centre.z - .43 * size,
                centre.x + .84 * size, top + 2.5 + 2.12 * size, centre.z + .43 * size);
        return path.maxY < level.getMaxBuildHeight() && path.minY >= level.getMinBuildHeight()
                && level.hasChunksAt(BlockPos.containing(path.minX, path.minY, path.minZ),
                BlockPos.containing(path.maxX, path.maxY, path.maxZ))
                && !level.getBlockCollisions(null, path).iterator().hasNext();
    }
    private CrushTargeting() { }
}
