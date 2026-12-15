package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.visualbridge.network.GeomancyStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import java.util.LinkedHashMap;
import java.util.Map;

/** Original basalt wedges and ground runes; all positions/timing come from the server's action plan. */
public final class GeomancyVisuals {
    private record Visible(ClientLevel level, GeomancyStatePayload packet) { }
    private static final Map<Long, Visible> ACTIVE = new LinkedHashMap<>();
    private static final ResourceLocation STONE = ResourceLocation.withDefaultNamespace("textures/block/polished_basalt_side.png");
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    public static void receive(GeomancyStatePayload packet) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(packet.dimension())) return;
        if (!packet.active()) { ACTIVE.remove(packet.actionId()); return; }
        if (packet.points().isEmpty() || packet.points().size() > 24 || packet.warning() < 0 || packet.interval() < 1
                || !Float.isFinite(packet.height()) || !Float.isFinite(packet.radius())) return;
        for (Vec3 p : packet.points()) if (!Double.isFinite(p.lengthSqr())) return;
        if (ACTIVE.size() >= 256) ACTIVE.remove(ACTIVE.keySet().iterator().next());
        ACTIVE.put(packet.actionId(), new Visible(mc.level, packet));
    }
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        ACTIVE.values().removeIf(v -> v.level() != mc.level || mc.level == null
                || mc.level.getGameTime() - v.packet().born() > v.packet().warning()
                + (v.packet().points().size() - 1) * v.packet().interval() + 17);
        if (mc.level == null || !BridgeConfig.ENABLED.get()) return;
        int budget = 24;
        for (Visible visible : ACTIVE.values()) {
            var p = visible.packet(); long age = mc.level.getGameTime() - p.born();
            for (int i = 0; i < p.points().size() && budget > 0; i++) {
                long local = age - p.warning() - i * p.interval();
                if (local < 0 || local > 6 || local % 2 != 0) continue;
                Vec3 point = p.points().get(i);
                if (mc.player == null || point.distanceToSqr(mc.player.position()) > 96 * 96) continue;
                for (int n = 0; n < 2 && budget > 0; n++, budget--) {
                    mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BASALT.defaultBlockState()),
                            point.x + (mc.level.random.nextDouble() - .5) * p.radius(), point.y + .15,
                            point.z + (mc.level.random.nextDouble() - .5) * p.radius(), 0, .07, 0);
                }
            }
        }
    }
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !BridgeConfig.ENABLED.get()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || ACTIVE.isEmpty()) return;
        var buffers = mc.renderBuffers().bufferSource();
        PoseStack poses = event.getPoseStack(); Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        poses.pushPose(); poses.translate(-camera.x, -camera.y, -camera.z);
        try {
            for (boolean rocks : new boolean[]{false, true}) {
            var type = RenderType.entityTranslucent(rocks ? STONE : WHITE);
            var vertices = buffers.getBuffer(type);
            for (Visible visible : ACTIVE.values()) {
                if (visible.level() != mc.level) continue;
                var p = visible.packet(); double age = mc.level.getGameTime() + partial - p.born();
                for (int i = 0; i < p.points().size(); i++) {
                    Vec3 point = p.points().get(i);
                    if (point.distanceToSqr(camera) > 96 * 96) continue;
                    double local = age - p.warning() - i * p.interval();
                    float radius = i == p.points().size() - 1 ? p.terminalRadius() : p.radius();
                    if (!rocks && local < 3) ring(vertices, poses, point.add(0, .025, 0), radius, p.kind() == GeomancyStatePayload.SPIRES, 180);
                    if (local < 0 || local > 15) continue;
                    double growth = Math.min(1, local / 3), fade = Math.min(1, (16 - local) / 4);
                    float h = (float)(p.height() * Math.max(0, growth) * Math.max(0, fade));
                    int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(point.add(0, .25, 0)));
                    if (rocks) pyramid(vertices, poses, point, radius, h, light);
                    if (!rocks && p.kind() == GeomancyStatePayload.FRACTURE && local >= 3 && local < 7)
                        ring(vertices, poses, point.add(0, .07, 0), (float)(radius * (1 + (local - 3) * .05)), false, 150);
                }
            }
            buffers.endBatch(type);
            }
        } finally { poses.popPose(); }
    }
    private static void ring(VertexConsumer v, PoseStack poses, Vec3 center, float radius, boolean square, int alpha) {
        int sides = square ? 4 : 24;
        double r = square ? radius * Math.sqrt(2) : radius;
        for (int i = 0; i < sides; i++) {
            double a = i * Math.PI * 2 / sides + (square ? Math.PI / 4 : 0);
            double b = (i + 1) * Math.PI * 2 / sides + (square ? Math.PI / 4 : 0);
            Vec3 p = center.add(Math.cos(a) * r, 0, Math.sin(a) * r), q = center.add(Math.cos(b) * r, 0, Math.sin(b) * r);
            Vec3 width = q.subtract(p).cross(new Vec3(0, 1, 0)).normalize().scale(.025);
            vertex(v, poses, p.subtract(width), 0, 0, new Vec3(0, 1, 0), LightTexture.FULL_BRIGHT, 235, 184, 78, alpha);
            vertex(v, poses, p.add(width), 1, 0, new Vec3(0, 1, 0), LightTexture.FULL_BRIGHT, 235, 184, 78, alpha);
            vertex(v, poses, q.add(width), 1, 1, new Vec3(0, 1, 0), LightTexture.FULL_BRIGHT, 235, 184, 78, alpha);
            vertex(v, poses, q.subtract(width), 0, 1, new Vec3(0, 1, 0), LightTexture.FULL_BRIGHT, 235, 184, 78, alpha);
        }
    }
    private static void pyramid(VertexConsumer v, PoseStack poses, Vec3 p, float radius, float height, int light) {
        Vec3[] base = { p.add(-radius, .015, -radius), p.add(radius, .015, -radius),
                p.add(radius, .015, radius), p.add(-radius, .015, radius) };
        Vec3 peak = p.add(radius * .16, height, -radius * .13);
        for (int i = 0; i < 4; i++) {
            Vec3 a = base[i], b = base[(i + 1) % 4];
            Vec3 normal = peak.subtract(a).cross(b.subtract(a)).normalize();
            vertex(v, poses, a, 0, 1, normal, light, 170, 175, 185, 255);
            vertex(v, poses, peak, .5f, 0, normal, light, 215, 215, 220, 255);
            vertex(v, poses, peak, .5f, 0, normal, light, 215, 215, 220, 255);
            vertex(v, poses, b, 1, 1, normal, light, 170, 175, 185, 255);
        }
    }
    private static void vertex(VertexConsumer v, PoseStack poses, Vec3 p, float u, float t, Vec3 normal,
                               int light, int red, int green, int blue, int alpha) {
        v.addVertex(poses.last().pose(), (float)p.x, (float)p.y, (float)p.z).setColor(red, green, blue, alpha)
                .setUv(u, t).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(poses.last(), (float)normal.x, (float)normal.y, (float)normal.z);
    }
    private GeomancyVisuals() { }
}
