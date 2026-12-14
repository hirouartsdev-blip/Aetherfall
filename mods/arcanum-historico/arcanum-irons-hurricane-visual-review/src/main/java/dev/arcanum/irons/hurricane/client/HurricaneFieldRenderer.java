package dev.arcanum.irons.hurricane.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.hurricane.field.HurricaneFieldEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/** A single synchronized field rendered as animated, depth-tested smoke billboards. */
public final class HurricaneFieldRenderer extends EntityRenderer<HurricaneFieldEntity> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int PUFF_COUNT = 96;
    private static final int LANES = 4;
    private static final int PUFFS_PER_LANE = PUFF_COUNT / LANES;
    private static final List<ResourceLocation> VANILLA_SMOKE_FRAMES = textureFrames("minecraft");
    private static volatile List<ResourceLocation> smokeTextures = List.of(VANILLA_SMOKE_FRAMES.getFirst());
    private static volatile boolean reportedFallback;

    public HurricaneFieldRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    static void reloadTextures(ResourceManager resources) {
        List<ResourceLocation> available = availableFrames(resources, "irons_spellbooks");
        if (available.isEmpty()) {
            available = availableFrames(resources, "minecraft");
            smokeTextures = List.copyOf(available);
            if (!reportedFallback) {
                reportedFallback = true;
                if (available.isEmpty()) {
                    LOGGER.warn("No Iron's or vanilla big_smoke frames were found; Arcanum hurricane body rendering is omitted.");
                } else {
                    LOGGER.warn("Iron's big_smoke textures were not found; Arcanum hurricane uses available neutral vanilla smoke frames.");
                }
            }
        } else {
            smokeTextures = List.copyOf(available);
            reportedFallback = false;
            if (available.size() < 12) {
                LOGGER.warn("Only {} of 12 Iron's big_smoke frames are available; the hurricane animation will use the available frames.",
                        available.size());
            }
        }
    }

    private static List<ResourceLocation> textureFrames(String namespace) {
        List<ResourceLocation> frames = new ArrayList<>(12);
        for (int frame = 0; frame < 12; frame++) {
            frames.add(ResourceLocation.fromNamespaceAndPath(namespace,
                    "textures/particle/big_smoke_" + frame + ".png"));
        }
        return List.copyOf(frames);
    }

    /** Shared by client-only charge/target cues so every part uses the same runtime family. */
    static List<ResourceLocation> smokeFrames() { return smokeTextures; }

    private static List<ResourceLocation> availableFrames(ResourceManager resources, String namespace) {
        return textureFrames(namespace).stream().filter(texture -> resources.getResource(texture).isPresent()).toList();
    }

    @Override
    public ResourceLocation getTextureLocation(HurricaneFieldEntity entity) {
        List<ResourceLocation> frames = smokeTextures;
        return frames.isEmpty() ? VANILLA_SMOKE_FRAMES.getFirst() : frames.getFirst();
    }

    @Override
    public boolean shouldRender(HurricaneFieldEntity entity, Frustum camera,
                                double cameraX, double cameraY, double cameraZ) {
        if (!Double.isFinite(entity.getX()) || !Double.isFinite(entity.getY())
                || !Double.isFinite(entity.getZ())) return false;
        if (!entity.shouldRender(cameraX, cameraY, cameraZ)) return false;
        float radius = finitePositive(entity.getVisualRadius())
                ? Mth.clamp(entity.getVisualRadius(), 0.25F, 24.0F) : 0.25F;
        float height = finitePositive(entity.getVisualHeight())
                ? Mth.clamp(entity.getVisualHeight(), 0.5F, 48.0F) : 0.5F;
        AABB visualBounds = new AABB(entity.getX() - radius, entity.getY() - 0.25, entity.getZ() - radius,
                entity.getX() + radius, entity.getY() + height, entity.getZ() + radius).inflate(1.0);
        return camera.isVisible(visualBounds);
    }

    @Override
    public void render(HurricaneFieldEntity entity, float yaw, float partialTick, PoseStack poses,
                       MultiBufferSource buffers, int packedLight) {
        float radius = entity.getVisualRadius();
        float height = entity.getVisualHeight();
        double power = entity.getPower();
        int lifetimeTicks = entity.getLifetimeTicks();
        if (!finitePositive(radius) || !finitePositive(height) || !Double.isFinite(power)
                || lifetimeTicks <= 0 || !Double.isFinite(entity.getX()) || !Double.isFinite(entity.getY())
                || !Double.isFinite(entity.getZ())) {
            super.render(entity, yaw, partialTick, poses, buffers, packedLight);
            return;
        }
        radius = Mth.clamp(radius, 0.25F, 24.0F);
        height = Mth.clamp(height, 0.5F, 48.0F);
        double age = Mth.clamp(entity.getAgeTicks() + partialTick, 0.0, lifetimeTicks);
        float fadeIn = Mth.clamp((float) (age / 4.0), 0.0F, 1.0F);
        float fadeOut = Mth.clamp((float) ((lifetimeTicks - age) / 10.0), 0.0F, 1.0F);
        float opacity = fadeIn * fadeOut;
        if (opacity <= 0.01F) {
            super.render(entity, yaw, partialTick, poses, buffers, packedLight);
            return;
        }

        List<ResourceLocation> frames = smokeTextures;
        if (frames.isEmpty()) {
            super.render(entity, yaw, partialTick, poses, buffers, packedLight);
            return;
        }
        boolean fire = entity.isFireHurricane();
        double spinScale = Mth.clamp(Math.sqrt(Mth.clamp(power, 0.25, 8.0)), 0.5, 2.0);
        double scroll = age * 0.0045 * spinScale;
        int light = LightTexture.FULL_BRIGHT;

        // Resolve one texture buffer at a time; entityTranslucent keeps the field
        // depth-tested and sorted with Minecraft's normal translucent renderer.
        for (int frameIndex = 0; frameIndex < frames.size(); frameIndex++) {
            ResourceLocation texture = frames.get(frameIndex);
            VertexConsumer vertices = buffers.getBuffer(RenderType.entityTranslucent(texture));
            for (int puff = 0; puff < PUFF_COUNT; puff++) {
                if (frameFor(puff, age, frames.size()) != frameIndex) continue;
                drawPuff(entity, poses, vertices, puff, age, scroll, spinScale,
                        radius, height, opacity, fire, light);
            }
        }
        super.render(entity, yaw, partialTick, poses, buffers, packedLight);
    }

    private void drawPuff(HurricaneFieldEntity entity, PoseStack poses, VertexConsumer vertices,
                          int puff, double age, double scroll, double spinScale, float radius,
                          float height, float opacity, boolean fire, int light) {
        int lane = puff % LANES;
        int step = puff / LANES;
        double f = (step + 0.5) / PUFFS_PER_LANE + lane * 0.018 + scroll;
        f -= Math.floor(f);
        double seed = unitHash(entity.getId(), puff);
        double phase = lane * Math.PI * 0.5 + f * 15.0 + age * 0.11 * spinScale + (seed - 0.5) * 0.24;
        double radialSeed = 0.79 + seed * 0.2;
        double radial = radius * (0.34 + 0.60 * Math.pow(f, 0.65)) * radialSeed;
        double swayX = Math.sin(age * 0.045 + f * 4.0 + lane) * radius * 0.085 * f;
        double swayZ = Math.cos(age * 0.033 + f * 6.0 + lane * 0.7) * radius * 0.065 * f;
        double x = Math.cos(phase) * radial + swayX;
        double y = f * height + Math.sin(age * 0.08 + puff * 1.7) * 0.035;
        double z = Math.sin(phase) * radial + swayZ;
        float halfSize = (float) (0.20 + radius * 0.025 + seed * 0.08);

        boolean warm = fire && seed < 0.65;
        int red = warm ? 255 : 222;
        int green = warm ? 160 : 241;
        int blue = warm ? 82 : 255;
        float baseAlpha = fire ? 0.34F : 0.30F;
        int alpha = Mth.clamp(Math.round(255 * baseAlpha * opacity * (0.88F + (float) seed * 0.24F)), 0, 255);

        poses.pushPose();
        poses.translate(x, y, z);
        poses.mulPose(this.entityRenderDispatcher.cameraOrientation());
        PoseStack.Pose pose = poses.last();
        vertex(vertices, pose, -halfSize, -halfSize, 0, 0, 1, red, green, blue, alpha, light);
        vertex(vertices, pose, -halfSize, halfSize, 0, 0, 0, red, green, blue, alpha, light);
        vertex(vertices, pose, halfSize, halfSize, 0, 1, 0, red, green, blue, alpha, light);
        vertex(vertices, pose, halfSize, -halfSize, 0, 1, 1, red, green, blue, alpha, light);
        poses.popPose();
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z,
                               float u, float v, int red, int green, int blue, int alpha, int light) {
        vertices.addVertex(pose.pose(), x, y, z).setColor(red, green, blue, alpha).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
    }

    private static int frameFor(int puff, double age, int frameCount) {
        int phase = (int) Math.floor(age * 0.24) + (int) Math.floor(unitHash(0, puff) * frameCount);
        return Math.floorMod(phase, frameCount);
    }

    private static double unitHash(int entityId, int index) {
        int hash = entityId * 0x9E3779B9 + index * 0x85EBCA6B;
        hash ^= hash >>> 16;
        hash *= 0x7FEB352D;
        hash ^= hash >>> 15;
        hash *= 0x846CA68B;
        hash ^= hash >>> 16;
        return (hash & 0x00FFFFFF) / 16777216.0;
    }

    private static boolean finitePositive(float value) {
        return Float.isFinite(value) && value > 0;
    }
}
