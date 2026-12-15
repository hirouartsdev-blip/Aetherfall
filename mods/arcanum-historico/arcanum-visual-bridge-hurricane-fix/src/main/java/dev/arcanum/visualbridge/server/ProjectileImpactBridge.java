package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.block.IPrismaticBlock;
import com.hollingsworth.arsnouveau.api.event.SpellProjectileHitEvent;
import dev.arcanum.visualbridge.network.ImpactVisualPayload;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import dev.arcanum.visualbridge.visual.VisualProfile;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.SpellVisualKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ProjectileImpactBridge {
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHit(SpellProjectileHitEvent event) {
        var projectile = event.getProjectile();
        var hit = event.getHitResult();
        if (!(projectile.level() instanceof ServerLevel level) || projectile.isRemoved()
                || hit.getType() == HitResult.Type.MISS) return;
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() == projectile.getOwner()) return;
        if (hit instanceof BlockHitResult blockHit) {
            var state = level.getBlockState(blockHit.getBlockPos());
            if (projectile.hitList.contains(blockHit.getBlockPos()) || state.is(BlockTags.PORTALS)
                    || state.getBlock() instanceof IPrismaticBlock
                    || (projectile.canBounce() && projectile.numSensitive > 1)) return;
        }
        VisualProfiles.forProjectile(projectile)
                .filter(profile -> SpellVisualKey.supported(profile.visualKey())).ifPresent(profile -> {
            SpellVisualKey action = SpellVisualKey.parse(profile.visualKey());
            // Living Crush now owns a server-timed mark/fall/impact payload. The older generic
            // projectile impact would start a second, unsynchronized falling-mass animation.
            if (action != null && action.action() == SpellVisualKey.Action.CRUSH
                    && hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity) return;
            Vec3 position = hit.getLocation();
            if (hit instanceof BlockHitResult blockHit) {
                position = position.add(Vec3.atLowerCornerOf(blockHit.getDirection().getNormal()).scale(0.08));
            }
            PacketDistributor.sendToPlayersTrackingEntity(projectile,
                    new ImpactVisualPayload(level.dimension().location(), position,
                            profile.intensity(), profile.radius(), profile.durationTicks(), profile.projectileCount(), profile.visualKey()));
        });
    }
    private ProjectileImpactBridge() {}
}
