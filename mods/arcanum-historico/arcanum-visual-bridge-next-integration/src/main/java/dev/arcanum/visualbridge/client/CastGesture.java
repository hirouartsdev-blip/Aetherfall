package dev.arcanum.visualbridge.client;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonConfiguration;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.api.layered.modifier.MirrorModifier;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/**
 * Cosmetic arm gesture on an addon-owned Player Animator layer.
 * The animation is resolved from the installed Iron's JAR; no asset is copied,
 * and no Iron's casting state or animation layer is changed.
 */
public final class CastGesture {
    private static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(
            ArcanumVisualBridge.MOD_ID, "fire_cast_gesture");
    private static final ResourceLocation CLIP_ID = ResourceLocation.fromNamespaceAndPath(
            "irons_spellbooks", "continuous_thrust_one_handed");
    private static final int LAYER_PRIORITY = 43;
    private static final int FADE_TICKS = 3;
    private static boolean reportedMissingClip;
    private static long triggers;

    private CastGesture() {
    }

    /** Must be called on the client thread, and only for a supported fire cast. */
    public static void trigger(Player player, int durationTicks) {
        if (!(player instanceof AbstractClientPlayer clientPlayer)) {
            return;
        }
        if (durationTicks <= 0 || !BridgeConfig.ENABLED.get() || !BridgeConfig.CAST_GESTURE.get() || !player.isAlive()) {
            stop(player);
            return;
        }
        if (!(PlayerAnimationRegistry.getAnimation(CLIP_ID) instanceof KeyframeAnimation clip)) {
            if (!reportedMissingClip) {
                ArcanumVisualBridge.LOGGER.warn("Arcanum fire gesture: runtime animation {} is unavailable", CLIP_ID);
                reportedMissingClip = true;
            }
            return;
        }
        var associated = PlayerAnimationAccess.getPlayerAssociatedData(clientPlayer);
        IAnimation existing = associated.get(LAYER_ID);
        GestureLayer layer;
        if (existing instanceof GestureLayer gesture) {
            layer = gesture;
        } else {
            layer = new GestureLayer(clientPlayer);
            associated.set(LAYER_ID, layer);
            PlayerAnimationAccess.getPlayerAnimLayer(clientPlayer).addAnimLayer(LAYER_PRIORITY, layer);
        }
        layer.begin(clip, Mth.clamp(durationTicks, 1, 200));
        triggers++;
    }

    public static long triggerCount() {
        return triggers;
    }

    /** Hold the same arm clip without restarting its fade on every wind update. */
    public static void hold(Player player) {
        if (player instanceof AbstractClientPlayer clientPlayer
                && PlayerAnimationAccess.getPlayerAssociatedData(clientPlayer).get(LAYER_ID) instanceof GestureLayer layer
                && layer.getAnimation() != null) {
            layer.remaining = 200;
            layer.releaseRemaining = 0;
        } else {
            trigger(player, 200);
        }
    }

    public static boolean isActive(Player player) {
        return player instanceof AbstractClientPlayer clientPlayer
                && PlayerAnimationAccess.getPlayerAssociatedData(clientPlayer).get(LAYER_ID) instanceof GestureLayer layer
                && layer.isActive();
    }

    /** Releases only this addon's gesture; all other animation layers are retained. */
    public static void stop(Player player) {
        if (player instanceof AbstractClientPlayer clientPlayer
                && PlayerAnimationAccess.getPlayerAssociatedData(clientPlayer).get(LAYER_ID) instanceof GestureLayer layer) {
            layer.release();
        }
    }

    private static final class GestureLayer extends ModifierLayer<IAnimation> {
        private final AbstractClientPlayer player;
        private final MirrorModifier mirror = new MirrorModifier();
        private int remaining;
        private int age;
        private int releaseRemaining;

        private GestureLayer(AbstractClientPlayer player) {
            this.player = player;
            addModifierLast(mirror);
        }

        private void begin(KeyframeAnimation clip, int durationTicks) {
            mirror.setEnabled(player.getMainArm() == HumanoidArm.LEFT);
            var animation = new KeyframeAnimationPlayer(clip);
            animation.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
            animation.setFirstPersonConfiguration(new FirstPersonConfiguration(true, true, true, true));
            setAnimation(animation);
            remaining = durationTicks;
            releaseRemaining = 0;
            age = 0;
        }

        private void release() {
            if (getAnimation() != null && releaseRemaining == 0) {
                remaining = 0;
                releaseRemaining = FADE_TICKS;
            }
        }

        @Override
        public void tick() {
            if (getAnimation() == null) {
                return;
            }
            if (!BridgeConfig.ENABLED.get() || !BridgeConfig.CAST_GESTURE.get() || !player.isAlive()) {
                setAnimation(null);
                return;
            }
            super.tick();
            age++;
            if (releaseRemaining > 0) {
                if (--releaseRemaining == 0) {
                    setAnimation(null);
                }
            } else if (--remaining <= 0) {
                release();
            }
        }

        @Override
        public Vec3f get3DTransform(String part, TransformType transform, float partialTick, Vec3f value) {
            boolean left = mirror.isEnabled();
            boolean castingArm = part.equals(left ? "leftArm" : "rightArm");
            boolean castingItem = part.equals(left ? "leftItem" : "rightItem");
            // The upstream clip also moves torso, legs and the other arm.
            // Mask those channels to preserve walking, body pose and other layers.
            if ((!castingArm && !castingItem) || getAnimation() == null) {
                return value;
            }
            Vec3f target = super.get3DTransform(part, transform, partialTick, value);
            if (castingArm && transform == TransformType.ROTATION) {
                float pitch = Mth.lerp(partialTick, player.xRotO, player.getXRot());
                float headYaw = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
                float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
                float yaw = Mth.wrapDegrees(headYaw - bodyYaw);
                target = target.add(new Vec3f(pitch * Mth.DEG_TO_RAD, yaw * Mth.DEG_TO_RAD, 0.0f));
            }
            float weight = releaseRemaining > 0
                    ? Mth.clamp((releaseRemaining - partialTick) / FADE_TICKS, 0.0f, 1.0f)
                    : Mth.clamp((age + partialTick) / 2.0f, 0.0f, 1.0f);
            if (transform == TransformType.ROTATION) {
                return new Vec3f(
                        value.getX() + angleDifference(target.getX(), value.getX()) * weight,
                        value.getY() + angleDifference(target.getY(), value.getY()) * weight,
                        value.getZ() + angleDifference(target.getZ(), value.getZ()) * weight);
            }
            return value.add(target.subtract(value).scale(weight));
        }

        private static float angleDifference(float target, float source) {
            return Mth.wrapDegrees((target - source) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        }
    }
}
