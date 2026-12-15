package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.visualbridge.network.SustainedStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Wind ribbons use the installed Iron resource without creating shield entities. */
public final class SustainedVisuals {
    private static final ResourceLocation WIND = ResourceLocation.fromNamespaceAndPath(
            "irons_spellbooks", "textures/entity/trident_riptide.png");
    private static long time, rendered;
    public static long renderCalls() { return rendered; }
    public static void receive(SustainedStatePayload packet) {
        var mc = Minecraft.getInstance();
        if (!packet.active() && mc.level != null && mc.level.getEntity(packet.ownerId()) instanceof Player player)
            CastGesture.stop(player);
    }
    public static void tick(ClientTickEvent.Post event) {
        time++;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        int budget = Math.min(64, BridgeConfig.TRAIL_BUDGET.get());
        for (var entity : mc.level.players()) {
            var state = SustainedInput.state(entity.getId());
            if (state == null) continue;
            if (!BridgeConfig.ENABLED.get()) { CastGesture.stop(entity); continue; }
            CastGesture.hold(entity);
            Vec3 center = center(state);
            if (center.distanceToSqr(mc.player.position()) > 64 * 64) continue;
            for (int n = 0; n < (state.ward() ? 6 : 2) && budget > 0; n++, budget--) {
                double angle = mc.level.random.nextDouble() * Math.PI * 2;
                double latitude = mc.level.random.nextDouble() * 1.6 - .8;
                double radius = state.ward() ? state.radius() : .6;
                double h = Math.sqrt(1 - latitude * latitude);
                Vec3 p = center.add(Math.cos(angle) * radius * h, latitude * radius, Math.sin(angle) * radius * h);
                mc.level.addParticle(state.ward() ? ParticleTypes.CLOUD : IronVisualResources.cleanse(), p.x, p.y, p.z,
                        -Math.sin(angle) * .12, .015, Math.cos(angle) * .12);
            }
        }
    }
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !BridgeConfig.ENABLED.get()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var buffers = mc.renderBuffers().bufferSource();
        var type = RenderType.entityTranslucent(WIND);
        var vertices = buffers.getBuffer(type);
        PoseStack poses = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        poses.pushPose();
        poses.translate(-camera.x, -camera.y, -camera.z);
        try {
            for (var player : mc.level.players()) {
                var state = SustainedInput.state(player.getId());
                if (state == null || !state.ward()) continue;
                Vec3 center = center(state);
                if (center.distanceToSqr(camera) > 64 * 64) continue;
                rendered++;
                double phase = time * .035;
                for (int band = 0; band < 5; band++) {
                    double tilt = band * Math.PI / 5;
                    for (int n = 0; n < 36; n++) {
                        double a = n * Math.PI / 18 + phase;
                        // Distinct moving gaps keep the view from inside readable.
                        if ((n + band * 3 + time / 5) % 12 < 3) continue;
                        Vec3 p = point(center, state.radius(), a, tilt), q = point(center, state.radius(), a + .16, tilt);
                        Vec3 width = q.subtract(p).cross(camera.subtract(p)).normalize().scale(.038);
                        vertex(vertices, poses, p.subtract(width), 0, 1);
                        vertex(vertices, poses, p.add(width), 0, 0);
                        vertex(vertices, poses, q.add(width), 1, 0);
                        vertex(vertices, poses, q.subtract(width), 1, 1);
                    }
                }
            }
        } finally { poses.popPose(); }
        buffers.endBatch(type);
    }
    private static Vec3 center(SustainedStatePayload state) {
        var mc = Minecraft.getInstance();
        if (mc.level != null) for (var entity : mc.level.entitiesForRendering())
            if (entity.getUUID().equals(state.target())) return entity.position().add(0, entity.getBbHeight() * .5, 0);
        return new Vec3(state.x(), state.y(), state.z());
    }
    private static Vec3 point(Vec3 c, double r, double a, double tilt) {
        return c.add(r * Math.cos(a), r * Math.sin(a) * Math.cos(tilt), r * Math.sin(a) * Math.sin(tilt));
    }
    private static void vertex(VertexConsumer vertices, PoseStack poses, Vec3 p, float u, float v) {
        vertices.addVertex(poses.last().pose(), (float)p.x, (float)p.y, (float)p.z).setColor(218, 245, 255, 180)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(poses.last(), 0, 1, 0);
    }
    private SustainedVisuals() {}
}
