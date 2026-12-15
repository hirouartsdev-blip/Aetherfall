package dev.arcanum.irons.client.manafamiliar;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import dev.arcanum.irons.manafamiliar.ManaFamiliarProfilePayload;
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
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.KeyMapping;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One client-only Allay model per owner; it is never inserted into or saved with the world. */
final class ManaFamiliarVisuals {
    private static final Map<UUID, State> STATES = new HashMap<>();
    private static Object currentWorld;
    private static int ticks;
    private static boolean conflictsChecked;
    private static AllayModel model;
    private static final double NORMAL_SCALE = 0.66;
    private static final class State {
        ManaFamiliarProfilePayload profile;
        int receivedAt, absentTicks;
        Vec3 previous, position;
        float previousAlpha, alpha;
        float previousYaw, yaw;
        boolean facingInitialized;
        Allay visual;
        State(ManaFamiliarProfilePayload profile) { this.profile = profile; receivedAt = ticks; }
        int remaining() { return Math.max(0, profile.revealRemaining() - (ticks - receivedAt)); }
    }

    static void receive(ManaFamiliarProfilePayload profile) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !minecraft.level.dimension().location().equals(profile.dimension())) return;
        resetWorld(minecraft.level);
        if (!STATES.containsKey(profile.player()) && STATES.size() >= 256) return;
        State state = STATES.computeIfAbsent(profile.player(), ignored -> new State(profile));
        state.profile = profile;
        state.receivedAt = ticks;
    }

    static void clear() {
        STATES.clear();
        currentWorld = null;
        model = null;
        ticks = 0;
        conflictsChecked = false;
    }

    private static void resetWorld(Object world) {
        if (currentWorld == world) return;
        currentWorld = world;
        STATES.clear();
        model = null;
        ticks = 0;
    }

    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        resetWorld(minecraft.level);
        if (minecraft.level == null || minecraft.player == null) return;
        ticks++;
        if (!conflictsChecked) {
            checkConflict(minecraft, ManaFamiliarClient.TOGGLE);
            checkConflict(minecraft, ManaFamiliarClient.REVEAL);
            conflictsChecked = true;
        }
        ManaFamiliarClient.handleInput(minecraft);

        int particleBudget = 12;
        var iterator = STATES.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            State state = entry.getValue();
            var owner = minecraft.level.getPlayerByUUID(entry.getKey());
            if (owner == null) {
                if (++state.absentTicks > 100) iterator.remove();
                continue;
            }
            state.absentTicks = 0;
            if (state.visual == null) state.visual = new Allay(EntityType.ALLAY, minecraft.level);

            double reveal = revealBlend(state, 0);
            Vec3 forward = Vec3.directionFromRotation(0, owner.getYRot());
            Vec3 side = new Vec3(forward.z, 0, -forward.x);
            double revealScale = ManaFamiliarScale.revealScale(state.profile.maximumMana(), state.profile.scaleLimit());
            Vec3 shoulder = owner.position().subtract(forward.scale(0.65)).add(side.scale(0.95))
                    .add(0, 1.2 + Math.sin((ticks + owner.getId() * 7) * 0.09) * 0.1, 0);
            Vec3 behind = owner.position().subtract(forward.scale(1 + revealScale * 0.28))
                    .add(0, 1.3 + revealScale * 0.18, 0);
            Vec3 target = shoulder.lerp(behind, reveal);
            if (state.position == null || state.position.distanceToSqr(target) > 144) state.position = target;
            state.previous = state.position;
            state.position = state.position.lerp(target, 0.3);
            Vec3 towardOwner = owner.position().subtract(state.position);
            float desiredYaw = (float) Math.toDegrees(Math.atan2(-towardOwner.x, towardOwner.z));
            if (!state.facingInitialized) { state.yaw = desiredYaw; state.facingInitialized = true; }
            state.previousYaw = state.yaw;
            state.yaw = Mth.rotLerp(0.25F, state.yaw, desiredYaw);
            state.previousAlpha = state.alpha;
            boolean visible = owner.isAlive() && !owner.isSpectator()
                    && (state.profile.visible() || state.remaining() > 0);
            state.alpha += ((visible ? 1 : 0) - state.alpha) * 0.2F;

            if (particleBudget > 0 && state.alpha > 0.1F && ticks % (reveal > 0 ? 2 : 8) == 0
                    && minecraft.player.distanceToSqr(owner) < 32 * 32) {
                int color = state.profile.rgb();
                Vector3f rgb = new Vector3f((color >> 16 & 255) / 255F,
                        (color >> 8 & 255) / 255F, (color & 255) / 255F);
                double intensity = state.profile.maximumMana() > 0
                        ? state.profile.currentMana() / state.profile.maximumMana() : 0;
                minecraft.level.addParticle(new DustParticleOptions(rgb,
                                (float) (0.4 + 0.4 * Math.clamp(intensity, 0, 1))),
                        state.position.x, state.position.y + 0.35, state.position.z, 0, 0.015, 0);
                particleBudget--;
            }
        }
    }

    private static void checkConflict(Minecraft minecraft, KeyMapping own) {
        if (own.getKey().equals(InputConstants.UNKNOWN)) return;
        for (KeyMapping other : minecraft.options.keyMappings) {
            if (other == own || other == ManaFamiliarClient.TOGGLE || other == ManaFamiliarClient.REVEAL
                    || !other.getKey().equals(own.getKey())) continue;
            own.setKey(InputConstants.UNKNOWN);
            KeyMapping.resetMapping();
            minecraft.player.sendSystemMessage(Component.translatable("arcanum.spirit.key_conflict",
                    Component.translatable(own.getName()), Component.translatable(other.getName())));
            break;
        }
    }

    private static double revealBlend(State state, float partialTick) {
        double remaining = state.remaining() - partialTick;
        if (remaining <= 0) return 0;
        double elapsed = state.profile.revealDuration() - remaining;
        double blend = Math.clamp(Math.min(elapsed / 16, remaining / 20), 0, 1);
        return blend * blend * (3 - 2 * blend);
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return;
        if (model == null) model = new AllayModel(AllayModel.createBodyLayer().bakeRoot());

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = minecraft.renderBuffers().bufferSource();
        for (var entry : STATES.entrySet().stream().sorted(Comparator.comparingDouble(e ->
                e.getValue().position == null ? Double.MAX_VALUE : e.getValue().position.distanceToSqr(camera)))
                .limit(8).toList()) {
            State state = entry.getValue();
            var owner = minecraft.level.getPlayerByUUID(entry.getKey());
            if (owner == null || state.position == null || state.previous == null || state.visual == null
                    || state.position.distanceToSqr(camera) > 64 * 64) continue;
            float alpha = Mth.lerp(partialTick, state.previousAlpha, state.alpha) * 0.6F;
            if (alpha < 0.01F) continue;
            Vec3 position = state.previous.lerp(state.position, partialTick);
            double revealScale = ManaFamiliarScale.revealScale(state.profile.maximumMana(), state.profile.scaleLimit());
            double scale = NORMAL_SCALE + (revealScale - NORMAL_SCALE) * revealBlend(state, partialTick);
            if (!event.getFrustum().isVisible(new AABB(position.x - scale, position.y, position.z - scale,
                    position.x + scale, position.y + scale, position.z + scale))) continue;

            pose.pushPose();
            pose.translate(position.x - camera.x, position.y - camera.y, position.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partialTick, state.previousYaw, state.yaw)));
            pose.scale((float) -scale, (float) -scale, (float) scale);
            pose.translate(0, -1.501, 0);
            state.visual.tickCount = ticks;
            Vec3 gaze = owner.getPosition(partialTick).add(0, 1.4, 0).subtract(position.add(0, scale * 0.45, 0));
            float pitch = (float) Math.clamp(-Math.toDegrees(Math.atan2(gaze.y, Math.hypot(gaze.x, gaze.z))), -35, 35);
            model.setupAnim(state.visual, 0, 0, ticks + partialTick, 0, pitch);
            var body = model.root().getChild("body");
            body.getChild("left_wing").visible = false;
            body.getChild("right_wing").visible = false;
            int color = state.profile.rgb();
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.body())),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, (int) (alpha * 255) << 24 | color);
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.eyes())),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, (int) (alpha * 1.4F * 255) << 24 | 0xFFFFFF);
            ManaFamiliarWings.render(model, pose, buffers, color, alpha);
            pose.popPose();
        }
    }

    private ManaFamiliarVisuals() {}
}
