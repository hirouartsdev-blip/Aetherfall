package dev.arcanum.irons.staffs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.irons.staffs.ArcaneStaffItem;
import dev.arcanum.irons.staffs.StaffGlow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/**
 * Draws a staff in two passes. Pass 1: the staff, without the {@code brilho*} halo bones. Pass 2 (only while the
 * holder is casting): the halo bones alone, full-bright and translucent. The {@code cristal} bone, when the model has
 * one, floats and spins: slowly at rest, fast while casting.
 */
public final class StaffRenderer extends GeoItemRenderer<ArcaneStaffItem> {
    private static final String CRYSTAL = "cristal";
    private static final String GLOW_PREFIX = "brilho";

    private boolean glowPass;
    private int glowColour;
    private double renderTime;
    private StaffGlow renderGlow;

    public StaffRenderer(ArcaneStaffItem item) {
        super(new Model(item.modelId()));
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
                             MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        var mc = Minecraft.getInstance();
        renderTime = mc.level == null ? 0 : mc.level.getGameTime() + mc.getTimer().getGameTimeDeltaPartialTick(true);
        // o brilho vem do cliente (quem segura o cajado e se está conjurando), nunca do item: mexer no item cancela a magia
        renderGlow = StaffGlowClient.glowFor(stack, context);
        glowPass = false;
        super.renderByItem(stack, context, poseStack, bufferSource, packedLight, packedOverlay);

        float strength = StaffGlow.glowStrength(renderGlow, renderTime);
        if (strength > 0.01f) {
            glowPass = true;
            glowColour = ((int) (strength * 255f) << 24) | 0xFFFFFF;
            try {
                super.renderByItem(stack, context, poseStack, bufferSource, LightTexture.FULL_BRIGHT, packedOverlay);
            } finally {
                glowPass = false;
            }
        }
    }

    @Override
    public void preRender(PoseStack poseStack, ArcaneStaffItem animatable, BakedGeoModel model,
                          MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedOverlay, int colour) {
        model.getBone(CRYSTAL).ifPresent(bone -> {
            bone.setRotY((float) Math.toRadians(StaffGlow.crystalAngle(renderGlow, renderTime)));
            bone.setPosY(0.3f * (float) Math.sin(renderTime * 2 * Math.PI / 160.0));
        });
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender, partialTick,
                packedLight, packedOverlay, colour);
    }

    @Override
    public RenderType getRenderType(ArcaneStaffItem animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return glowPass ? RenderType.entityTranslucentEmissive(texture)
                : super.getRenderType(animatable, texture, bufferSource, partialTick);
    }

    @Override
    public void renderCubesOfBone(PoseStack poseStack, GeoBone bone, VertexConsumer buffer,
                                  int packedLight, int packedOverlay, int colour) {
        if (isGlowBone(bone) != glowPass) return;
        super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, glowPass ? glowColour : colour);
    }

    private static boolean isGlowBone(GeoBone bone) {
        for (GeoBone b = bone; b != null; b = b.getParent()) {
            if (b.getName().startsWith(GLOW_PREFIX)) return true;
        }
        return false;
    }

    /** One geo file per staff, one shared texture, no keyframe animations. */
    private static final class Model extends GeoModel<ArcaneStaffItem> {
        private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("arcanum", "textures/item/staffs.png");
        private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath("arcanum", "animations/item/staffs.animation.json");
        private final ResourceLocation geo;

        Model(String id) {
            geo = ResourceLocation.fromNamespaceAndPath("arcanum", "geo/item/" + id + ".geo.json");
        }

        @Override public ResourceLocation getModelResource(ArcaneStaffItem animatable) { return geo; }
        @Override public ResourceLocation getTextureResource(ArcaneStaffItem animatable) { return TEXTURE; }
        @Override public ResourceLocation getAnimationResource(ArcaneStaffItem animatable) { return ANIMATION; }
    }
}
