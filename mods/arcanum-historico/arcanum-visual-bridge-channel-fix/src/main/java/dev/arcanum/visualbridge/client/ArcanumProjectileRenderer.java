package dev.arcanum.visualbridge.client;

import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.arcanum.visualbridge.visual.VisualProfile;
import dev.arcanum.visualbridge.visual.SpellVisualKey;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import io.redspace.ironsspellbooks.entity.spells.fireball.FireballRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Decorates Ars' existing renderer while retaining the Ars projectile entity.
 * Iron's renderer supplies the model, full-bright core and animated flame shell.
 */
public final class ArcanumProjectileRenderer extends EntityRenderer<EntityProjectileSpell> {
    private static final float FIREBALL_SCALE = 1.8f;
    private static final ResourceLocation WHITE_TEXTURE = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");

    private final EntityRenderer<EntityProjectileSpell> fallback;
    private final FireballRenderer fireball;
    private final ElementalProjectileModels elements;

    public ArcanumProjectileRenderer(EntityRendererProvider.Context context,
                                     EntityRenderer<EntityProjectileSpell> fallback) {
        super(context);
        this.fallback = fallback;
        this.fireball = new FireballRenderer(context, FIREBALL_SCALE);
        this.elements = new ElementalProjectileModels(context);
    }

    private Optional<VisualProfile> profile(EntityProjectileSpell entity) {
        return BridgeConfig.ENABLED.get() ? VisualProfiles.forProjectile(entity)
                .filter(profile -> SpellVisualKey.supported(profile.visualKey())) : Optional.empty();
    }

    @Override
    public void render(EntityProjectileSpell entity, float yaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource bufferSource, int light) {
        Optional<VisualProfile> profile = profile(entity);
        if (profile.isEmpty()) {
            fallback.render(entity, yaw, partialTicks, poseStack, bufferSource, light);
            return;
        }

        // These action-first spells are represented by their own travelling
        // visual sequences. Drawing an entity core here would read as an
        // unrelated projectile (most often the old Ars light or an Iron fireball).
        if (SpellVisualKey.parse(profile.get().visualKey()) != null) return;

        float age = entity.tickCount + partialTicks;
        float pulse = 1.0f + Mth.sin(age * 0.65f + entity.getId()) * 0.045f;
        float visualScale = visualScale(profile.get()) * pulse;
        double centerY = entity.getBoundingBox().getYsize() * 0.5;

        var style = ElementalStyle.fromKey(profile.get().visualKey());
        if (style == null) {
            // A future visual rule without a client adapter keeps Ars' own art.
            fallback.render(entity, yaw, partialTicks, poseStack, bufferSource, light);
            return;
        }
        if (style.mask() != ElementalStyle.FIRE) {
            poseStack.pushPose();
            try {
                var offset = ProjectilePresentation.offset(entity, age);
                poseStack.translate(offset.x, offset.y + centerY, offset.z);
                elements.render(style, profile.get(), entity.getDeltaMovement(), age, poseStack, bufferSource);
            } finally { poseStack.popPose(); }
            return;
        }

        // FireballRenderer selects vanilla orientation for an Ars projectile.
        // Cancel that rotation in the pose, then orient its +Z tail opposite the
        // current movement. No entity rotations or other gameplay data change.
        float arsYaw = Mth.lerp(partialTicks, entity.yRotO, entity.getYRot());
        float arsPitch = Mth.lerp(partialTicks, entity.xRotO, entity.getXRot());
        Vec3 motion = entity.getDeltaMovement();
        float motionYaw = arsYaw;
        float motionPitch = arsPitch;
        if (motion.lengthSqr() > 1.0e-8) {
            motionYaw = (float) (Mth.atan2(motion.x, motion.z) * Mth.RAD_TO_DEG);
            motionPitch = (float) (Mth.atan2(motion.y, motion.horizontalDistance()) * Mth.RAD_TO_DEG);
        }

        poseStack.pushPose();
        try {
            Vec3 presentation = ProjectilePresentation.offset(entity, age);
            poseStack.translate(presentation.x, presentation.y, presentation.z);
            poseStack.translate(0.0, centerY, 0.0);
            poseStack.scale(visualScale, visualScale, visualScale);
            poseStack.mulPose(Axis.YP.rotationDegrees(motionYaw + 180.0f));
            poseStack.mulPose(Axis.XP.rotationDegrees(motionPitch));
            poseStack.mulPose(Axis.XP.rotationDegrees(arsPitch));
            poseStack.mulPose(Axis.YP.rotationDegrees(arsYaw));
            poseStack.translate(0.0, -centerY, 0.0);
            fireball.render(entity, yaw, partialTicks, poseStack, bufferSource, light);
        } finally {
            poseStack.popPose();
        }
    }

    @Override
    public boolean shouldRender(EntityProjectileSpell entity, Frustum camera,
                                double cameraX, double cameraY, double cameraZ) {
        Optional<VisualProfile> profile = profile(entity);
        if (profile.isPresent() && SpellVisualKey.parse(profile.get().visualKey()) != null) return false;
        if (fallback.shouldRender(entity, camera, cameraX, cameraY, cameraZ)) {
            return true;
        }
        if (profile.isEmpty() || !entity.shouldRender(cameraX, cameraY, cameraZ)) {
            return false;
        }
        // Extend only the visual frustum bounds, never the gameplay hitbox.
        double margin = FIREBALL_SCALE * visualScale(profile.get());
        return camera.isVisible(entity.getBoundingBox().inflate(margin));
    }

    @Override
    public ResourceLocation getTextureLocation(EntityProjectileSpell entity) {
        var profile = profile(entity);
        if (profile.isEmpty()) return fallback.getTextureLocation(entity);
        if (SpellVisualKey.parse(profile.get().visualKey()) != null) return WHITE_TEXTURE;
        var style = ElementalStyle.fromKey(profile.get().visualKey());
        return style.mask() == ElementalStyle.FIRE ? fireball.getTextureLocation(entity) : ElementalProjectileModels.texture(style);
    }

    private static float visualScale(VisualProfile profile) {
        return BridgeConfig.SIZE_MULTIPLIER.get().floatValue() *
                Mth.clamp(profile.radius() / 0.55f, 0.8f, 1.65f);
    }
}
