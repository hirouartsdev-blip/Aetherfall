package dev.arcanum.irons.spells.crush.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.spells.crush.ArcanumCrushEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Draws only the server's frozen mark, timed fall and confirmed contact; never follows a moving target. */
public final class ArcanumCrushRenderer extends EntityRenderer<ArcanumCrushEntity> {
    private static final ResourceLocation MATERIAL = ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");

    public ArcanumCrushRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override public void render(ArcanumCrushEntity entity, float yaw, float partialTick, PoseStack poses,
                                 MultiBufferSource buffers, int light) {
        int phase = entity.phase();
        double age = entity.level().getGameTime() + partialTick - entity.phaseStarted();
        if (!Double.isFinite(age) || age < 0) return;
        double phaseProgress = Mth.clamp(age / Math.max(1, entity.phaseTicks()), 0, 1);
        if (phase == ArcanumCrushEntity.MARK || phase == ArcanumCrushEntity.FALL) {
            CrushHammerMesh.mark(poses, buffers, entity.markRadius(), phaseProgress, false);
        } else if (phase == ArcanumCrushEntity.IMPACT) {
            CrushHammerMesh.mark(poses, buffers, entity.markRadius(), phaseProgress, true);
        }
        if (entity.wasLaunched() && (phase == ArcanumCrushEntity.FALL || phase == ArcanumCrushEntity.MISS)
                && age < entity.phaseTicks()) {
            double p = Mth.clamp(entity.fallProgress(partialTick), 0, 1);
            double bottom = entity.targetContactHeight() + 2.5 * (1 - p * p);
            CrushHammerMesh.mass(poses, buffers, bottom, entity.sizeMultiplier(), p);
        } else if (phase == ArcanumCrushEntity.IMPACT && age < 2) {
            // Two visual contact frames have no collision or further damage.
            CrushHammerMesh.mass(poses, buffers, entity.targetContactHeight(), entity.sizeMultiplier(), 1);
        }
    }

    @Override public boolean shouldRender(ArcanumCrushEntity entity, Frustum frustum,
                                          double cameraX, double cameraY, double cameraZ) {
        if (!entity.shouldRender(cameraX, cameraY, cameraZ)) return false;
        Vec3 center = entity.markCenter();
        double radius = Math.max(entity.markRadius(), 1.1 * entity.sizeMultiplier());
        double top = entity.targetContactHeight() + 2.5 + 2.15 * entity.sizeMultiplier();
        return frustum.isVisible(new AABB(center.x - radius, center.y - .1, center.z - radius,
                center.x + radius, center.y + top, center.z + radius));
    }

    @Override public ResourceLocation getTextureLocation(ArcanumCrushEntity entity) { return MATERIAL; }
}
