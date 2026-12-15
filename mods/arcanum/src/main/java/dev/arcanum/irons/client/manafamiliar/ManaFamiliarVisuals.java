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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
public final class ManaFamiliarVisuals {
    private static final Map<UUID, State> STATES = new HashMap<>();
    private static Object currentWorld;
    private static int ticks;
    private static boolean conflictsChecked;
    private static AllayModel model;
    private static final double NORMAL_SCALE = 0.66;
    private static final class State {
        ManaFamiliarProfilePayload profile;
        int receivedAt, absentTicks, idleTicks, interruptUntil, lastCuteSound = -900;
        int syncedIdleTicks, syncedIdleAt = -100;
        Vec3 lastOwnerPosition;
        float lastOwnerYaw, lastOwnerPitch;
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
        state.syncedIdleTicks = Math.max(0, profile.idleTicks());
        state.syncedIdleAt = ticks;
    }

    /** Optional server clock: the player pose and the familiar always sample the same timeline. */
    public static void synchronizedIdle(UUID owner, int idleTicks) {
        State state = STATES.get(owner);
        if (state == null) return;
        state.syncedIdleTicks = Math.max(0, idleTicks);
        state.syncedIdleAt = ticks;
        state.idleTicks = state.syncedIdleTicks;
    }

    public static ManaFamiliarIdleTimeline.Pose idlePose(UUID owner, float partialTick) {
        State state = STATES.get(owner);
        if (state == null || state.alpha < 0.05F || state.remaining() > 0
                || state.profile.maximumMana() <= 0 || !state.profile.interactionAllowed() || state.interruptUntil > ticks) {
            return ManaFamiliarIdleTimeline.Pose.FOLLOW;
        }
        return ManaFamiliarIdleTimeline.sample(state.idleTicks + Math.clamp(partialTick, 0, 1));
    }

    public static void clearInteraction(UUID owner) {
        State state = STATES.get(owner);
        if (state == null) return;
        state.idleTicks = 0;
        state.syncedIdleAt = -100;
        state.interruptUntil = ticks + 40;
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

            boolean moved = state.lastOwnerPosition == null
                    || state.lastOwnerPosition.distanceToSqr(owner.position()) > 0.000025
                    || Math.abs(Mth.wrapDegrees(owner.getYRot() - state.lastOwnerYaw)) > 3
                    || Math.abs(owner.getXRot() - state.lastOwnerPitch) > 3;
            boolean localInput = owner == minecraft.player && (minecraft.screen != null
                    || minecraft.options.keyUp.isDown() || minecraft.options.keyDown.isDown()
                    || minecraft.options.keyLeft.isDown() || minecraft.options.keyRight.isDown()
                    || minecraft.options.keyJump.isDown() || minecraft.options.keyShift.isDown()
                    || minecraft.options.keyAttack.isDown() || minecraft.options.keyUse.isDown()
                    || ManaFamiliarClient.REVEAL.isDown() || ManaFamiliarClient.TOGGLE.isDown());
            boolean eligible = owner.isAlive() && !owner.isSpectator() && owner.onGround()
                    && !owner.isPassenger() && !owner.isFallFlying() && !owner.isSwimming()
                    && !owner.isInWaterOrBubble() && !owner.isUsingItem() && !owner.swinging
                    && owner.hurtTime == 0 && !moved && !localInput && state.remaining() == 0
                    && state.profile.visible() && state.profile.maximumMana() > 0 && state.profile.interactionAllowed()
                    && ticks >= state.interruptUntil;
            if (moved || localInput || owner.swinging || owner.hurtTime > 0 || state.remaining() > 0) {
                state.interruptUntil = Math.max(state.interruptUntil, ticks + 20);
            }
            if (!eligible) {
                state.idleTicks = 0;
            }
            else state.idleTicks = ManaFamiliarIdleTimeline.extrapolatedClock(state.syncedIdleTicks,
                    ticks - state.syncedIdleAt, owner.getMainHandItem().isEmpty() && owner.getOffhandItem().isEmpty());
            state.lastOwnerPosition = owner.position();
            state.lastOwnerYaw = owner.getYRot();
            state.lastOwnerPitch = owner.getXRot();
            var idle = idlePose(entry.getKey(), 0);

            double reveal = revealBlend(state, 0);
            Vec3 forward = Vec3.directionFromRotation(0, owner.getYRot());
            Vec3 side = new Vec3(forward.z, 0, -forward.x);
            double revealScale = ManaFamiliarScale.revealScale(state.profile.birthMana(), state.profile.scaleLimit());
            Vec3 shoulder = owner.position().subtract(forward.scale(0.65)).add(side.scale(0.95))
                    .add(0, 1.2 + Math.sin((ticks + owner.getId() * 7) * 0.09) * 0.1, 0);
            Vec3 behind = owner.position().subtract(forward.scale(1 + revealScale * 0.28))
                    .add(0, 1.3 + revealScale * 0.18, 0);
            Vec3 target = shoulder.lerp(behind, reveal);
            if (idle.phase() == ManaFamiliarIdleTimeline.Phase.WAVE) {
                Vec3 greet = owner.position().add(forward.scale(0.86)).add(0, 1.25, 0);
                target = target.lerp(greet, idle.blend());
            } else if (idle.petting()) {
                Vec3 bodyForward = Vec3.directionFromRotation(0, owner.yBodyRot);
                Vec3 bodyRight = new Vec3(-bodyForward.z, 0, bodyForward.x);
                Vec3 palm = owner.position().add(bodyRight.scale(0.16)).add(bodyForward.scale(0.50)).add(0, 1.08, 0);
                target = target.lerp(palm, idle.blend());
                if (idle.smiling() && ticks - state.lastCuteSound >= 600
                        && minecraft.player.distanceToSqr(owner) < 12 * 12) {
                    minecraft.level.playLocalSound(target.x, target.y + 0.2, target.z,
                            SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, SoundSource.NEUTRAL, 0.28F, 1.3F, false);
                    state.lastCuteSound = ticks;
                }
            }
            if (state.position == null || state.position.distanceToSqr(target) > 144) state.position = target;
            state.previous = state.position;
            state.position = state.position.lerp(target, 0.3);
            Vec3 towardOwner = owner.position().subtract(state.position);
            float desiredYaw = (float) Math.toDegrees(Math.atan2(-towardOwner.x, towardOwner.z));
            if (!state.facingInitialized) { state.yaw = desiredYaw; state.facingInitialized = true; }
            state.previousYaw = state.yaw;
            state.yaw = Mth.rotLerp(0.25F, state.yaw, desiredYaw);
            state.previousAlpha = state.alpha;
            boolean visible = owner.isAlive() && !owner.isSpectator() && state.profile.maximumMana() > 0
                    && (state.profile.visible() || state.remaining() > 0);
            state.alpha += ((visible ? 1 : 0) - state.alpha) * 0.2F;

            if (particleBudget > 0 && state.alpha > 0.1F && ticks % (reveal > 0 ? 2 : 8) == 0
                    && minecraft.player.distanceToSqr(owner) < 32 * 32) {
                int color = ManaFamiliarColor.particle(state.profile.rgb(), ticks + owner.getId() * 7);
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
            double revealScale = ManaFamiliarScale.revealScale(state.profile.birthMana(), state.profile.scaleLimit());
            double scale = NORMAL_SCALE + (revealScale - NORMAL_SCALE) * revealBlend(state, partialTick);
            var idle = idlePose(entry.getKey(), partialTick);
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
            applyIdlePose(model, idle);
            body.getChild("left_wing").visible = false;
            body.getChild("right_wing").visible = false;
            int color = state.profile.rgb();
            float age = ticks + partialTick + owner.getId() * 7;
            float revealGlow = (float) revealBlend(state, partialTick)
                    * (0.55F + 0.45F * (float) Math.sin(age * 0.22F));
            // A faint enlarged shell keeps dark affinities readable without replacing their body color.
            pose.pushPose();
            pose.translate(0, 1.25, 0);
            pose.scale(1.028F, 1.028F, 1.028F);
            pose.translate(0, -1.25, 0);
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(ManaFamiliarTexture.body())),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    ManaFamiliarColor.withAlpha(ManaFamiliarColor.highlight(color, age), alpha * (0.1F + revealGlow * 0.4F)));
            pose.popPose();
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.body())),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    ManaFamiliarColor.withAlpha(ManaFamiliarColor.body(color, age), alpha));
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.eyes())),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ManaFamiliarColor.withAlpha(0xFFFFFF, alpha * 1.4F));
            ManaFamiliarWings.render(model, pose, buffers, color, alpha, age);
            if (idle.smiling()) ManaFamiliarFace.smile(model, pose, buffers, alpha * idle.blend());
            pose.popPose();
        }
    }

    static void applyIdlePose(AllayModel model, ManaFamiliarIdleTimeline.Pose idle) {
        var body = model.root().getChild("body");
        var head = model.root().getChild("head");
        if (idle.phase() == ManaFamiliarIdleTimeline.Phase.WAVE) {
            var arm = body.getChild("right_arm");
            arm.xRot = Mth.lerp(idle.blend(), arm.xRot, -1.3F);
            arm.zRot = Mth.lerp(idle.blend(), arm.zRot,
                    2.25F + 0.38F * (float) Math.sin(idle.phaseTicks() * 0.35F));
            head.zRot += idle.blend() * 0.13F;
        } else if (idle.petting()) {
            body.xRot *= 1 - idle.blend();
            head.xRot = Mth.lerp(idle.blend(), head.xRot, -0.18F);
            head.zRot += idle.blend() * 0.09F * (float) Math.sin(idle.phaseTicks() * 0.08F);
            var leftWing = body.getChild("left_wing");
            var rightWing = body.getChild("right_wing");
            // Small, relaxed flaps on the hand; their original bones still drive the voxel feathers.
            leftWing.yRot = Mth.lerp(idle.blend(), leftWing.yRot, 0.48F);
            rightWing.yRot = Mth.lerp(idle.blend(), rightWing.yRot, -0.48F);
        }
    }

    private ManaFamiliarVisuals() {}
}
