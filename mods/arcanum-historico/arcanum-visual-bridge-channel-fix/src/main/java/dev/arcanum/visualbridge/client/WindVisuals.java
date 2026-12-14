package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.visualbridge.network.WindStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Client wind ribbons and mist. Their count never participates in the force calculation. */
public final class WindVisuals {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private record State(WindStatePayload packet, long expires) {}
    private static final Map<Integer, State> ACTIVE = new HashMap<>();
    private static long time;

    public static void receive(WindStatePayload packet) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(packet.dimension())) return;
        if (packet.active()) ACTIVE.put(packet.playerId(), new State(packet, time + 35));
        else {
            ACTIVE.remove(packet.playerId());
            if (mc.level.getEntity(packet.playerId()) instanceof Player player) CastGesture.stop(player);
        }
    }

    public static boolean isActive(Player player) { return ACTIVE.containsKey(player.getId()); }

    public static void tick(ClientTickEvent.Post event) {
        time++;
        var mc = Minecraft.getInstance();
        if (mc.level == null) { ACTIVE.clear(); return; }
        int budget = BridgeConfig.TRAIL_BUDGET.get();
        Iterator<State> iterator = ACTIVE.values().iterator();
        while (iterator.hasNext()) {
            State state = iterator.next();
            if (state.expires < time || !(mc.level.getEntity(state.packet.playerId()) instanceof Player player)) {
                if (mc.level.getEntity(state.packet.playerId()) instanceof Player expired) CastGesture.stop(expired);
                iterator.remove(); continue;
            }
            if (!BridgeConfig.ENABLED.get()) { CastGesture.stop(player); continue; }
            CastGesture.hold(player);
            if (mc.player == null || player.distanceToSqr(mc.player) > 64 * 64) continue;
            Vec3 forward = player.getLookAngle();
            Vec3 origin = origin(player);
            Vec3 side = basis(forward);
            Vec3 up = forward.cross(side).normalize();
            for (int i = 0; i < 4 && budget > 0; i++, budget--) {
                double along = mc.level.random.nextDouble() * Math.min(state.packet.reach(), 12);
                double angle = mc.level.random.nextDouble() * Math.PI * 2;
                double radius = (0.2 + along * 0.08) * mc.level.random.nextDouble();
                Vec3 p = origin.add(forward.scale(along)).add(side.scale(Math.cos(angle) * radius))
                        .add(up.scale(Math.sin(angle) * radius));
                mc.level.addParticle(ParticleTypes.CLOUD, p.x, p.y, p.z,
                        forward.x * 0.22, forward.y * 0.22, forward.z * 0.22);
            }
        }
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !BridgeConfig.ENABLED.get()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || ACTIVE.isEmpty()) return;
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        var type = RenderType.entityTranslucent(WHITE);
        VertexConsumer vertices = buffers.getBuffer(type);
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        try {
            for (State state : ACTIVE.values()) {
                if (!(mc.level.getEntity(state.packet.playerId()) instanceof Player player)
                        || player.distanceToSqr(mc.player) > 64 * 64) continue;
                Vec3 forward = player.getLookAngle();
                Vec3 origin = origin(player);
                Vec3 side = basis(forward), up = forward.cross(side).normalize();
                double length = Math.min(state.packet.reach(), 14);
                for (int ribbon = 0; ribbon < 7; ribbon++) {
                    double phase = time * 0.38 + ribbon * 0.9;
                    for (int segment = 0; segment < 12; segment++) {
                        double a = (segment / 12.0 * length + time * 0.24) % length;
                        double b = a + 0.32;
                        Vec3 first = point(origin, forward, side, up, a, phase);
                        Vec3 second = point(origin, forward, side, up, b, phase + 0.08);
                        Vec3 width = second.subtract(first).cross(camera.subtract(first)).normalize().scale(0.035);
                        int alpha = (int) (90 * Math.max(0.1, 1 - a / length));
                        vertex(vertices, pose, first.subtract(width), alpha);
                        vertex(vertices, pose, first.add(width), alpha);
                        vertex(vertices, pose, second.add(width), alpha);
                        vertex(vertices, pose, second.subtract(width), alpha);
                    }
                }
            }
        } finally { pose.popPose(); }
        buffers.endBatch(type);
    }

    private static Vec3 point(Vec3 origin, Vec3 axis, Vec3 side, Vec3 up, double distance, double phase) {
        double radius = 0.12 + distance * 0.07;
        return origin.add(axis.scale(distance)).add(side.scale(Math.cos(phase + distance * 0.45) * radius))
                .add(up.scale(Math.sin(phase + distance * 0.45) * radius));
    }
    private static void vertex(VertexConsumer vertices, PoseStack pose, Vec3 point, int alpha) {
        vertices.addVertex(pose.last().pose(), (float) point.x, (float) point.y, (float) point.z)
                .setColor(215, 240, 255, alpha).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 1, 0);
    }
    private static Vec3 basis(Vec3 axis) {
        Vec3 result = new Vec3(-axis.z, 0, axis.x).normalize();
        return result.lengthSqr() < 0.1 ? new Vec3(1, 0, 0) : result;
    }
    private static Vec3 origin(Player player) {
        Vec3 side = basis(player.getLookAngle());
        return player.getEyePosition().add(0, -0.4, 0)
                .add(side.scale(player.getMainArm() == HumanoidArm.RIGHT ? 0.3 : -0.3));
    }
    private WindVisuals() {}
}
