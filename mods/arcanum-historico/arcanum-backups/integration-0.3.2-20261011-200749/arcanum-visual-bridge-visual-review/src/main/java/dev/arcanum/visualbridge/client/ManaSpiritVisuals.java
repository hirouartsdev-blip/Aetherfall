package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import dev.arcanum.visualbridge.network.ManaProfilePayload;
import dev.arcanum.visualbridge.network.SpiritActionPayload;
import dev.arcanum.visualbridge.progression.ManaRules;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AllayModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One client-only model per player, never added to the world or simulated as a real creature. */
public final class ManaSpiritVisuals {
    public static final KeyMapping TOGGLE = new KeyMapping("key.arcanum.spirit_toggle", GLFW.GLFW_KEY_H, "key.categories.arcanum");
    public static final KeyMapping REVEAL = new KeyMapping("key.arcanum.spirit_reveal", GLFW.GLFW_KEY_P, "key.categories.arcanum");
    private static final Map<UUID, State> STATES = new HashMap<>();
    private static Object world;
    private static int ticks;
    private static boolean conflictsChecked;
    private static AllayModel model;
    private static long rendered;
    private static final double NORMAL_SCALE = 0.66;
    private static final class State {
        ManaProfilePayload profile;
        int receivedAt, absentTicks;
        Vec3 previous, position;
        float previousAlpha, alpha;
        float previousYaw, yaw;
        boolean facingInitialized;
        Allay visual;
        State(ManaProfilePayload profile) { this.profile = profile; receivedAt = ticks; }
        int remaining() { return Math.max(0, profile.revealRemaining() - (ticks - receivedAt)); }
    }
    public static void register(IEventBus bus) {
        ManaSpiritTexture.register(bus);
        bus.addListener((RegisterKeyMappingsEvent event) -> { event.register(TOGGLE); event.register(REVEAL); });
    }
    public static void receive(ManaProfilePayload profile) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(profile.dimension())) return;
        resetWorld(mc.level);
        if (!STATES.containsKey(profile.player()) && STATES.size() >= 256) return;
        State state = STATES.computeIfAbsent(profile.player(), ignored -> new State(profile));
        state.profile = profile; state.receivedAt = ticks;
    }
    private static void resetWorld(Object current) {
        if (world == current) return;
        world = current; STATES.clear(); model = null; ticks = 0;
    }
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance(); resetWorld(mc.level);
        if (mc.level == null || mc.player == null) return;
        ticks++;
        if (!conflictsChecked) { checkConflict(mc, TOGGLE); checkConflict(mc, REVEAL); conflictsChecked = true; }
        if (mc.screen == null && !mc.isPaused()) {
            while (TOGGLE.consumeClick()) PacketDistributor.sendToServer(new SpiritActionPayload((byte) 0));
            while (REVEAL.consumeClick()) PacketDistributor.sendToServer(new SpiritActionPayload((byte) 1));
        }
        int particleBudget = 12;
        var iterator = STATES.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next(); State state = entry.getValue();
            var player = mc.level.getPlayerByUUID(entry.getKey());
            if (player == null) { if (++state.absentTicks > 100) iterator.remove(); continue; }
            state.absentTicks = 0;
            if (state.visual == null) state.visual = new Allay(EntityType.ALLAY, mc.level);
            double reveal = revealBlend(state, 0);
            Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
            Vec3 side = new Vec3(forward.z, 0, -forward.x);
            double maxScale = ManaRules.revealScale(state.profile.maximumMana(), state.profile.scaleLimit());
            Vec3 shoulder = player.position().subtract(forward.scale(0.65)).add(side.scale(0.95))
                    .add(0, 1.2 + Math.sin((ticks + player.getId() * 7) * 0.09) * 0.1, 0);
            Vec3 behind = player.position().subtract(forward.scale(1 + maxScale * 0.28)).add(0, 1.3 + maxScale * 0.18, 0);
            Vec3 target = shoulder.lerp(behind, reveal);
            if (state.position == null || state.position.distanceToSqr(target) > 144) state.position = target;
            state.previous = state.position; state.position = state.position.lerp(target, 0.3);
            Vec3 towardPlayer = player.position().subtract(state.position);
            float desiredYaw = (float) Math.toDegrees(Math.atan2(-towardPlayer.x, towardPlayer.z));
            if (!state.facingInitialized) { state.yaw = desiredYaw; state.facingInitialized = true; }
            state.previousYaw = state.yaw; state.yaw = Mth.rotLerp(0.25F, state.yaw, desiredYaw);
            state.previousAlpha = state.alpha;
            boolean visible = player.isAlive() && !player.isSpectator() && (state.profile.visible() || state.remaining() > 0);
            state.alpha += ((visible ? 1 : 0) - state.alpha) * 0.2F;
            if (particleBudget > 0 && state.alpha > 0.1 && ticks % (reveal > 0 ? 2 : 8) == 0
                    && mc.player.distanceToSqr(player) < 32 * 32) {
                int color = state.profile.color();
                Vector3f rgb = new Vector3f((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F);
                double intensity = state.profile.maximumMana() > 0 ? state.profile.currentMana() / state.profile.maximumMana() : 0;
                mc.level.addParticle(new DustParticleOptions(rgb, (float) (0.4 + 0.4 * Math.clamp(intensity, 0, 1))),
                        state.position.x, state.position.y + 0.35, state.position.z, 0, 0.015, 0); particleBudget--;
            }
        }
    }
    private static void checkConflict(Minecraft mc, KeyMapping own) {
        if (own.getKey().equals(InputConstants.UNKNOWN)) return;
        for (KeyMapping other : mc.options.keyMappings) {
            if (other == own || other == TOGGLE || other == REVEAL || !other.getKey().equals(own.getKey())) continue;
            own.setKey(InputConstants.UNKNOWN); KeyMapping.resetMapping();
            mc.player.sendSystemMessage(Component.translatable("arcanum.spirit.key_conflict", Component.translatable(own.getName()),
                    Component.translatable(other.getName()))); break;
        }
    }
    private static double revealBlend(State state, float partial) {
        double remaining = state.remaining() - partial;
        if (remaining <= 0) return 0;
        double elapsed = state.profile.revealDuration() - remaining;
        double x = Math.clamp(Math.min(elapsed / 16, remaining / 20), 0, 1);
        return x * x * (3 - 2 * x);
    }
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = Minecraft.getInstance(); if (mc.level == null || mc.player == null) return;
        // A private vanilla layer prevents resource-pack replacements from adding a second wing style.
        if (model == null) model = new AllayModel(AllayModel.createBodyLayer().bakeRoot());
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition(); var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        for (var entry : STATES.entrySet().stream().sorted(Comparator.comparingDouble(e ->
                e.getValue().position == null ? Double.MAX_VALUE : e.getValue().position.distanceToSqr(camera))).limit(8).toList()) {
            State state = entry.getValue(); var player = mc.level.getPlayerByUUID(entry.getKey());
            if (player == null || state.position == null || state.visual == null || state.position.distanceToSqr(camera) > 64 * 64) continue;
            float alpha = Mth.lerp(partial, state.previousAlpha, state.alpha) * 0.6F;
            if (alpha < 0.01F) continue;
            Vec3 position = state.previous.lerp(state.position, partial);
            double scale = NORMAL_SCALE + (ManaRules.revealScale(state.profile.maximumMana(), state.profile.scaleLimit()) - NORMAL_SCALE) * revealBlend(state, partial);
            if (!event.getFrustum().isVisible(new AABB(position.x - scale, position.y, position.z - scale,
                    position.x + scale, position.y + scale, position.z + scale))) continue;
            pose.pushPose(); pose.translate(position.x - camera.x, position.y - camera.y, position.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, state.previousYaw, state.yaw)));
            // Match vanilla's X/Y model flips so the Allay's face actually points toward its owner.
            pose.scale((float) -scale, (float) -scale, (float) scale); pose.translate(0, -1.501, 0);
            state.visual.tickCount = ticks;
            Vec3 gaze = player.getPosition(partial).add(0, 1.4, 0).subtract(position.add(0, scale * 0.45, 0));
            float pitch = (float) Math.clamp(-Math.toDegrees(Math.atan2(gaze.y, Math.hypot(gaze.x, gaze.z))), -35, 35);
            model.setupAnim(state.visual, 0, 0, ticks + partial, 0, pitch);
            var body = model.root().getChild("body");
            body.getChild("left_wing").visible = false; body.getChild("right_wing").visible = false;
            // Preserve the native atlas' eyes and alpha mask instead of covering it with opaque block pixels.
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(ManaSpiritTexture.body())), LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, (int) (alpha * 255) << 24 | state.profile.color());
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(ManaSpiritTexture.eyes())), LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, (int) (alpha * 1.4F * 255) << 24 | 0xFFFFFF);
            ManaSpiritWings.render(model, pose, buffers, state.profile.color(), alpha);
            pose.popPose(); rendered++;
        }
    }
    public static long renderedModels() { return rendered; }
    public static int trackedSpirits() { return STATES.size(); }
    public static ManaProfilePayload profile(UUID player) { var state = STATES.get(player); return state == null ? null : state.profile; }
    /** Alignment of the rendered body heading with its owner, for the isolated runtime check. */
    public static double ownerFacingAlignment(UUID id) {
        var state = STATES.get(id); var mc = Minecraft.getInstance();
        var owner = mc.level == null ? null : mc.level.getPlayerByUUID(id);
        if (state == null || state.position == null || owner == null) return -1;
        Vec3 towardOwner = owner.position().subtract(state.position).multiply(1, 0, 1).normalize();
        return Vec3.directionFromRotation(0, state.yaw).dot(towardOwner);
    }
    private ManaSpiritVisuals() {}
}
