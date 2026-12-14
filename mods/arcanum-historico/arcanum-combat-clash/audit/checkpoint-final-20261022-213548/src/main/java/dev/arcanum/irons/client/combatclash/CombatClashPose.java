package dev.arcanum.irons.client.combatclash;

import dev.arcanum.irons.armedguard.ArmedGuardSpellEngineCompat;
import dev.arcanum.irons.client.armedguard.ArmedGuardAttackClient;
import dev.arcanum.irons.client.armedguard.ArmedGuardClient;
import dev.arcanum.irons.client.armedguard.ArmedGuardWristMath;
import dev.arcanum.irons.client.combatclash.slam.GroundSlamClient;
import dev.arcanum.irons.combatclash.WeaponStyles;
import dev.arcanum.irons.combatclash.slam.GroundSlamImpactKind;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Original, additive-to-native-model combat poses. No foreign animation assets or duplicate players. */
public final class CombatClashPose {
    public enum Kind { LOCK, STAGGER, CHARGE, RISE, PLUNGE, RECOVERY, HEAVY, RAPIER, ONE_HANDED, FIST }
    public record Sample(Kind kind, float blend, float effort, float time, boolean twoHanded,
                         CombatClashPoseLibrary.Frame authored, GroundSlamImpactKind impactKind) {
        public Sample(Kind kind, float blend, float effort, float time, boolean twoHanded,
                CombatClashPoseLibrary.Frame authored) {
            this(kind, blend, effort, time, twoHanded, authored, null);
        }
        public Sample(Kind kind, float blend, float effort, float time, boolean twoHanded) {
            this(kind, blend, effort, time, twoHanded, null);
        }
        public Sample(Kind kind, float blend, float effort, float time) {
            this(kind, blend, effort, time, kind != Kind.LOCK);
        }
        public boolean cinematic() { return kind.ordinal() <= Kind.RECOVERY.ordinal(); }
        public boolean usesSupportHand() {
            return kind == Kind.LOCK || impactKind == GroundSlamImpactKind.DESCENDING_CUT ? twoHanded : true;
        }
    }
    private static final Method SWING = api("net.bettercombat.api.MinecraftClient_BetterCombat", "isWeaponSwingInProgress");
    private static final Method CANCEL_UPSWING = api("net.bettercombat.api.MinecraftClient_BetterCombat", "cancelUpswing");
    private static final Method STOP_ATTACK = stopApi();
    private static final Field ATTACK_ANIMATION = field("net.minecraft.client.player.AbstractClientPlayer", "attackAnimation",
            "net.bettercombat.client.animation.AttackAnimationSubStack");
    private static final Field ATTACK_BASE = field("net.bettercombat.client.animation.AttackAnimationSubStack", "base",
            "dev.kosmx.playerAnim.api.layered.ModifierLayer");
    private static final Method GET_ANIMATION = api("dev.kosmx.playerAnim.api.layered.ModifierLayer", "getAnimation");
    private static final Method ANIMATION_ACTIVE = api("dev.kosmx.playerAnim.api.layered.IAnimation", "isActive");
    private static final Method WEAPON_ATTRIBUTES = weaponAttributesApi();
    private static final Method WEAPON_TWO_HANDED = api("net.bettercombat.api.WeaponAttributes", "isTwoHanded");

    /** Existing native/EMF render hooks own registration; retained as an explicit client entry point. */
    public static void register(IEventBus modBus) { }

    /** Only call on authoritative phase entry; removes stale attack keyframes before the new pose takes over. */
    public static void interruptAttack(LivingEntity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        if (entity != null && entity == minecraft.player) invoke(CANCEL_UPSWING, minecraft);
        if (STOP_ATTACK == null || entity == null || !STOP_ATTACK.getDeclaringClass().isInstance(entity)) return;
        try { STOP_ATTACK.invoke(entity, .08F); }
        catch (ReflectiveOperationException | LinkageError ignored) { }
    }

    public static Sample sample(LivingEntity entity, float partialTick, boolean idleAllowed) {
        if (entity == null || !entity.isAlive() || entity.isInvisible() || entity.isSpectator()) return null;
        float elapsed = CombatClashClient.phaseTicks(entity) + partialTick;
        if (CombatClashClient.isLocked(entity)) return authored(entity, new Sample(Kind.LOCK,
                smooth(Math.clamp(elapsed / 3F, 0, 1)), CombatClashClient.strain(entity), elapsed, lockUsesTwoHands(entity)));
        if (CombatClashClient.isStaggered(entity)) return authored(entity, new Sample(Kind.STAGGER, 1,
                Math.max(.15F, 1 - elapsed / 20F), elapsed));
        int slam = GroundSlamClient.phase(entity);
        if (slam > 0) {
            float progress = Math.clamp(GroundSlamClient.progress(entity, partialTick), 0, 1);
            Kind kind = switch (slam) {
                case 1 -> Kind.RISE;
                case 2 -> Kind.PLUNGE;
                case 3 -> Kind.RECOVERY;
                case 4 -> Kind.CHARGE;
                default -> null;
            };
            if (kind == null) return null;
            return authored(entity, new Sample(kind,
                    slam == 3 ? 1 - smooth(progress) : 1, progress, entity.tickCount + partialTick,
                    lockUsesTwoHands(entity), null, GroundSlamClient.impactKind(entity)));
        }
        if (!idleAllowed || !(entity instanceof Player player) || !CombatClashClientConfig.IDLE_STANCES.get()
                || !idleEligible(player, partialTick)) return null;
        String idleKey = WeaponStyles.idlePoseKey(player.getMainHandItem());
        if (idleKey == null) return null;
        Kind kind = idleKey.equals("idle_fist") ? Kind.FIST : idleKey.equals("idle_rapier") ? Kind.RAPIER
                : idleKey.equals("idle_one_handed") ? Kind.ONE_HANDED : Kind.HEAVY;
        return authored(entity, new Sample(kind, 1, 0, entity.tickCount + partialTick));
    }

    private static Sample authored(LivingEntity entity, Sample pose) {
        String generic = switch (pose.kind) {
            case LOCK -> pose.twoHanded ? "lock_two_handed" : "lock_one_handed";
            case STAGGER -> "stagger";
            case CHARGE -> "charge";
            case RISE -> "rise";
            case PLUNGE -> "plunge";
            case RECOVERY -> "recovery";
            default -> WeaponStyles.idlePoseKey(entity.getMainHandItem());
        };
        String idle = WeaponStyles.idlePoseKey(entity.getMainHandItem());
        String specific = generic;
        if (pose.cinematic() && idle != null) {
            String phase = pose.kind == Kind.LOCK ? "lock" : generic;
            specific = phase + "_" + idle.substring("idle_".length());
        }
        if (pose.kind == Kind.CHARGE || pose.kind == Kind.RISE || pose.kind == Kind.PLUNGE || pose.kind == Kind.RECOVERY) {
            var impact = GroundSlamClient.impactKind(entity);
            if (impact == GroundSlamImpactKind.GROUND_PUNCH) specific = generic + "_fist";
            else if (impact == GroundSlamImpactKind.DESCENDING_CUT) {
                // A cut must never inherit an authored ground-impact clip.
                var cut = authoredRoleFrame(generic + "_cut", pose, false);
                return withAuthored(pose, cut);
            }
        }
        var state = CombatClashClient.snapshot(entity);
        boolean opponent = state != null && state.payload().second().equals(entity.getUUID());
        CombatClashPoseLibrary.Frame frame = authoredRoleFrame(specific, pose, opponent);
        if (frame == null && !java.util.Objects.equals(generic, specific))
            frame = authoredRoleFrame(generic, pose, opponent);
        if (frame == null && pose.kind == Kind.HEAVY && !"idle_two_handed".equals(generic))
            frame = authoredFrame("idle_two_handed", pose);
        return withAuthored(pose, frame);
    }

    private static Sample withAuthored(Sample pose, CombatClashPoseLibrary.Frame frame) {
        return frame == null ? pose : new Sample(pose.kind, pose.blend, pose.effort, pose.time,
                pose.twoHanded, frame, pose.impactKind);
    }

    private static CombatClashPoseLibrary.Frame authoredRoleFrame(String key, Sample pose, boolean opponent) {
        if (key == null) return null;
        var frame = opponent ? authoredFrame(key + "_opponent", pose) : null;
        return frame != null ? frame : authoredFrame(key, pose);
    }

    private static CombatClashPoseLibrary.Frame authoredFrame(String key, Sample pose) {
        return switch (pose.kind) {
            case CHARGE, RISE, PLUNGE, RECOVERY -> CombatClashPoseLibrary.sampleProgress(key, pose.effort);
            default -> CombatClashPoseLibrary.sample(key, pose.time / 20F);
        };
    }

    public static boolean ownsBody(LivingEntity entity, float partialTick) {
        return sample(entity, partialTick, true) != null;
    }

    /** The same resolved weapon flag governs players and mobs. Legacy guard tags intentionally do not apply. */
    public static boolean lockUsesTwoHands(LivingEntity entity) {
        if (entity == null || !entity.getOffhandItem().isEmpty() || entity.getMainHandItem().isEmpty()
                || WEAPON_ATTRIBUTES == null || WEAPON_TWO_HANDED == null) return false;
        try {
            Object attributes = WEAPON_ATTRIBUTES.invoke(null, entity.getMainHandItem());
            return attributes != null && Boolean.TRUE.equals(WEAPON_TWO_HANDED.invoke(attributes));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { return false; }
    }

    private static boolean idleEligible(Player player, float partialTick) {
        if (!player.getOffhandItem().isEmpty() || player.isUsingItem() || player.swinging || player.getAttackAnim(partialTick) > .001F
                || player.isSprinting() || player.isCrouching() || player.isPassenger() || !player.onGround()
                || player.isSwimming() || player.isFallFlying() || player.isInWaterOrBubble() || player.onClimbable()
                || player.getDeltaMovement().horizontalDistanceSqr() > .0004 || Math.abs(player.getDeltaMovement().y) > .08
                || Math.abs(player.getX() - player.xo) + Math.abs(player.getZ() - player.zo) > .02
                || MagicData.getPlayerMagicData(player).isCasting()
                || ArmedGuardSpellEngineCompat.isBusy(player) || ArmedGuardClient.motion(player, partialTick) != null) return false;
        Minecraft minecraft = Minecraft.getInstance();
        Object swing = player == minecraft.player ? invoke(SWING, minecraft) : null;
        if (player == minecraft.player && (ClientMagicData.isCasting() || ArmedGuardAttackClient.isBusy()
                || minecraft.options.keyAttack.isDown() || minecraft.options.keyUse.isDown() || minecraft.screen != null
                || Boolean.TRUE.equals(swing))) return false;
        // getCurrentAttack() selects an equipped combo even while idle. Query the actual animation instead.
        Boolean attacking = attackAnimationActive(player);
        return attacking != null ? !attacking : player == minecraft.player && Boolean.FALSE.equals(swing);
    }

    private static Boolean attackAnimationActive(Player player) {
        if (STOP_ATTACK == null || !STOP_ATTACK.getDeclaringClass().isInstance(player)) return false;
        // Matches Better Combat 2.4's own activity check, including remote players and attack recovery.
        // Unknown internals preserve native remote poses; the local player still has the public swing API.
        if (ATTACK_ANIMATION == null || ATTACK_BASE == null || GET_ANIMATION == null || ANIMATION_ACTIVE == null) return null;
        try {
            Object state = ATTACK_ANIMATION.get(player);
            if (state == null) return null;
            Object base = ATTACK_BASE.get(state);
            if (base == null) return null;
            Object animation = GET_ANIMATION.invoke(base);
            return animation == null ? false : (Boolean) ANIMATION_ACTIVE.invoke(animation);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { return null; }
    }

    public static boolean applyHumanoid(HumanoidModel<?> model, LivingEntity entity, float partialTick) {
        Sample pose = sample(entity, partialTick, true);
        if (pose == null) return false;
        applyHead(model.head, model.hat, entity.getMainArm() == HumanoidArm.RIGHT, pose);
        applyParts(model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg, entity, pose);
        if (model instanceof PlayerModel<?> playerModel) {
            playerModel.rightSleeve.copyFrom(model.rightArm); playerModel.leftSleeve.copyFrom(model.leftArm);
            playerModel.jacket.copyFrom(model.body);
            playerModel.rightPants.copyFrom(model.rightLeg); playerModel.leftPants.copyFrom(model.leftLeg);
        }
        return true;
    }

    /** Explicit head channels own only their authored axes; absent channels keep native camera/look behavior. */
    public static boolean applyHead(ModelPart head, ModelPart hat, boolean mainRight, Sample pose) {
        var authored = pose.authored;
        if (head == null || authored == null || pose.blend <= 0
                || authored.head() == null && authored.headPosition() == null) return false;
        applyAuthoredPart(head, authored.head(), authored.headPosition(), mainRight, pose.blend);
        if (hat != null && hat != head) hat.copyFrom(head);
        return true;
    }

    public static void applyParts(ModelPart body, ModelPart rightArm, ModelPart leftArm,
            ModelPart rightLeg, ModelPart leftLeg, LivingEntity entity, Sample pose) {
        boolean right = entity.getMainArm() == HumanoidArm.RIGHT;
        var authored = pose.authored;
        var rightLegRotation = authored == null ? null : right ? authored.rightLeg() : authored.leftLeg();
        var leftLegRotation = authored == null ? null : right ? authored.leftLeg() : authored.rightLeg();
        applyArm(right ? rightArm : leftArm, entity, pose, false);
        applyArm(right ? leftArm : rightArm, entity, pose, true);
        if (body != null && pose.cinematic() && (authored == null || authored.body() == null)) {
            float tilt = switch (pose.kind) {
                case LOCK -> .13F + .06F * pose.effort;
                case STAGGER -> -.24F * pose.effort;
                case CHARGE -> Mth.lerp(smooth(pose.effort), .13F, -.12F);
                case RISE -> -.20F;
                case PLUNGE -> Mth.lerp(downstroke(pose), -.20F, .44F);
                case RECOVERY -> .40F;
                default -> 0;
            };
            body.xRot = Mth.lerp(pose.blend, body.xRot, tilt);
        }
        if (pose.kind == Kind.LOCK || pose.kind == Kind.RECOVERY) {
            float bend = pose.kind == Kind.LOCK ? .15F : .28F;
            if (rightLeg != null && rightLegRotation == null) rightLeg.xRot = Mth.lerp(pose.blend, rightLeg.xRot, bend);
            if (leftLeg != null && leftLegRotation == null) leftLeg.xRot = Mth.lerp(pose.blend, leftLeg.xRot, -bend);
        }
        if (pose.kind == Kind.CHARGE || pose.kind == Kind.RISE || pose.kind == Kind.PLUNGE) {
            // The legs trail the jump. Only a small torso pitch changes; there is no body roll or somersault.
            float trail = pose.kind == Kind.CHARGE ? .10F : pose.kind == Kind.RISE ? .58F
                    : Mth.lerp(downstroke(pose), .58F, .82F);
            if (rightLeg != null && rightLegRotation == null) rightLeg.xRot = Mth.lerp(pose.blend, rightLeg.xRot, trail + .10F);
            if (leftLeg != null && leftLegRotation == null) leftLeg.xRot = Mth.lerp(pose.blend, leftLeg.xRot,
                    pose.kind == Kind.CHARGE ? -.16F : trail - .10F);
        }
        if (authored != null) {
            applyAuthoredPart(body, authoredBodyRotation(pose), authored.bodyPosition(), right, pose.blend);
            applyAuthoredPart(rightLeg, rightLegRotation,
                    right ? authored.rightLegPosition() : authored.leftLegPosition(), right, pose.blend);
            applyAuthoredPart(leftLeg, leftLegRotation,
                    right ? authored.leftLegPosition() : authored.rightLegPosition(), right, pose.blend);
        }
    }

    /** Torso-only pressure cue: hands, head, item anchors and their matrices keep the artist's exact pose. */
    static CombatClashPoseLibrary.Vector authoredBodyRotation(Sample pose) {
        var rotation = pose.authored == null ? null : pose.authored.body();
        if (rotation == null || pose.kind != Kind.LOCK) return rotation;
        float pressure = Float.isFinite(pose.effort) ? Math.clamp(pose.effort, -1, 1) : 0;
        return new CombatClashPoseLibrary.Vector(rotation.x() + pressure * .035F * Mth.RAD_TO_DEG,
                rotation.y(), rotation.z());
    }

    /** Authoring values are canonical right-handed Euler degrees and offsets from the baked pivot in pixels. */
    static void applyAuthoredPart(ModelPart part, CombatClashPoseLibrary.Vector rotation,
            CombatClashPoseLibrary.Vector offset, boolean mainRight, float blend) {
        if (part == null) return;
        float mirror = mainRight ? 1 : -1;
        if (rotation != null) {
            part.xRot = Mth.lerp(blend, part.xRot, rotation.x() * Mth.DEG_TO_RAD);
            part.yRot = Mth.lerp(blend, part.yRot, rotation.y() * mirror * Mth.DEG_TO_RAD);
            part.zRot = Mth.lerp(blend, part.zRot, rotation.z() * mirror * Mth.DEG_TO_RAD);
        }
        if (offset != null) {
            var initial = part.getInitialPose();
            part.x = Mth.lerp(blend, part.x, initial.x + offset.x() * mirror);
            part.y = Mth.lerp(blend, part.y, initial.y + offset.y());
            part.z = Mth.lerp(blend, part.z, initial.z + offset.z());
        }
    }

    public static void applyArm(ModelPart arm, LivingEntity entity, Sample pose, boolean support) {
        if (arm == null || support && !entity.getOffhandItem().isEmpty()) return;
        float hand = entity.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float physical = support ? -hand : hand;
        float tremor = pose.kind == Kind.LOCK ? Mth.sin(pose.time * 1.7F) * .018F : 0;
        float x, y, z;
        switch (pose.kind) {
            case LOCK -> {
                if (support && !pose.usesSupportHand()) {
                    // Actively lower the free arm; a mob's native attack pose can otherwise keep it raised.
                    x = .22F; y = physical * .05F; z = -physical * .08F;
                } else {
                    x = (support ? -1.00F : -1.15F) - .05F * pose.effort + tremor;
                    y = hand * (support ? .57F : -.43F);
                    z = hand * (support ? .30F : -.28F);
                }
            }
            case STAGGER -> { x = -.36F - .30F * pose.effort; y = physical * -.24F; z = physical * -.92F; }
            case CHARGE -> {
                float lift = smooth(pose.effort);
                x = Mth.lerp(lift, support ? -.92F : -1.05F, support ? -2.58F : -2.65F);
                y = physical * Mth.lerp(lift, -.38F, -.12F);
                z = physical * Mth.lerp(lift, -.24F, .36F);
            }
            case RISE -> { x = support ? -2.58F : -2.65F; y = physical * -.12F; z = physical * .36F; }
            case PLUNGE -> {
                float stroke = downstroke(pose);
                x = Mth.lerp(stroke, support ? -2.58F : -2.65F, support ? -.48F : -.52F);
                y = physical * Mth.lerp(stroke, -.12F, -.38F);
                z = physical * Mth.lerp(stroke, .36F, -.24F);
            }
            case RECOVERY -> { x = support ? -.48F : -.52F; y = physical * -.38F; z = physical * -.24F; }
            case HEAVY -> { x = support ? .08F : -1.85F; y = support ? 0 : hand * .05F; z = support ? -physical * .04F : -hand * .12F; }
            case RAPIER -> { x = support ? .54F : -.90F; y = hand * (support ? -.48F : -.15F); z = hand * (support ? .16F : -.10F); }
            case FIST -> { x = support ? -.95F : -1.10F; y = physical * -.20F; z = physical * -.12F; }
            default -> { x = support ? .05F : -.32F; y = support ? 0 : -hand * .15F; z = -physical * .08F; }
        }
        if (pose.impactKind == GroundSlamImpactKind.GROUND_PUNCH) {
            x = support ? -.95F : switch (pose.kind) {
                case CHARGE -> Mth.lerp(smooth(pose.effort), -1.10F, -2.60F);
                case RISE -> -2.60F;
                case PLUNGE -> Mth.lerp(downstroke(pose), -2.60F, -.25F);
                default -> -.25F;
            };
            y = physical * -.18F; z = physical * -.10F;
        } else if (pose.impactKind == GroundSlamImpactKind.DESCENDING_CUT) {
            if (support && !pose.twoHanded) { x = .10F; y = 0; z = -physical * .08F; }
            else {
                float stroke = pose.kind == Kind.PLUNGE ? downstroke(pose) : pose.kind == Kind.RECOVERY ? 1 : 0;
                x = Mth.lerp(stroke, -2.15F, -.55F);
                y = hand * Mth.lerp(stroke, -.55F, .45F);
                z = hand * Mth.lerp(stroke, -.30F, .18F);
            }
        }
        var authored = pose.authored;
        var rotation = authored == null ? null : support ? authored.supportArm() : authored.mainArm();
        if (rotation != null) {
            x = rotation.x() * Mth.DEG_TO_RAD;
            y = rotation.y() * hand * Mth.DEG_TO_RAD;
            z = rotation.z() * hand * Mth.DEG_TO_RAD;
        }
        arm.xRot = Mth.lerp(pose.blend, arm.xRot, x);
        arm.yRot = Mth.lerp(pose.blend, arm.yRot, y);
        arm.zRot = Mth.lerp(pose.blend, arm.zRot, z);
        // FA/PlayerAnimator can translate the arm as well as rotate it. Keep the authored shoulder
        // pivot for the owned pose, as the existing guard does, so its sleeve and wrist stay together.
        var initial = arm.getInitialPose();
        var position = authored == null ? null : support ? authored.supportArmPosition() : authored.mainArmPosition();
        arm.x = Mth.lerp(pose.blend, arm.x, initial.x + (position == null ? 0 : position.x() * hand));
        arm.y = Mth.lerp(pose.blend, arm.y, initial.y + (position == null ? 0 : position.y()));
        arm.z = Mth.lerp(pose.blend, arm.z, initial.z + (position == null ? 0 : position.z()));
    }

    /** Idle styles deliberately leave the native first-person renderer untouched. */
    public static Sample firstPerson(Player player, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (player != minecraft.player || !minecraft.options.getCameraType().isFirstPerson()
                || minecraft.gameRenderer.getMainCamera().isDetached()) return null;
        Sample pose = sample(player, partialTick, false);
        if (pose == null) return null;
        if (player.getMainHandItem().isEmpty() && pose.impactKind == GroundSlamImpactKind.GROUND_PUNCH) return pose;
        var model = minecraft.getItemRenderer().getModel(player.getMainHandItem(), player.level(), player, 0);
        // A custom item's grip cannot be inferred. Preserve that native first-person pose in full.
        return model.isGui3d() || model.isCustomRenderer() ? null : pose;
    }

    public static Matrix4f firstPersonArm(Matrix4f current, Vector3f palm, Matrix4f camera,
            boolean rightArm, boolean mainRight, boolean support, Sample pose) {
        Vector3f from = current.transformPosition(new Vector3f(palm));
        Vector3f to = camera.transformPosition(grip(mainRight, support, pose));
        Vector3f shoulder = camera.transformPosition(new Vector3f(rightArm ? .55F : -.55F, -.86F, -.48F));
        Vector3f source = current.transformDirection(new Vector3f(0, 1, 0)).normalize();
        Quaternionf rotation = new Quaternionf().rotationTo(source, new Vector3f(to).sub(shoulder).normalize());
        return delta(from, to, new Quaternionf().slerp(rotation, pose.blend), pose.blend);
    }

    public static Matrix4f firstPersonWeapon(Matrix4f current, Matrix4f camera, boolean mainRight, Sample pose) {
        Vector3f from = current.transformPosition(ArmedGuardWristMath.spriteGrip());
        Vector3f to = camera.transformPosition(grip(mainRight, false, pose));
        Vector3f blade = blade(mainRight, pose);
        blade.y = -blade.y;
        if (pose.kind == Kind.LOCK || pose.authored != null && pose.authored.blade() != null)
            blade.x = -blade.x; // Model right is -X; camera right is +X.
        Vector3f normal = bladeNormal(mainRight, pose);
        if (pose.authored != null && pose.authored.bladeNormal() != null) { normal.x = -normal.x; normal.y = -normal.y; }
        Quaternionf rotation = orient(current, camera, blade, normal, pose.blend);
        return delta(from, to, rotation, pose.blend);
    }

    public static Quaternionf thirdPersonWeapon(Matrix4f current, Matrix4f chest, boolean mainRight, Sample pose) {
        return orient(current, chest, blade(mainRight, pose), bladeNormal(mainRight, pose), pose.blend);
    }

    /** The final native display keeps its scale; only the measured hilt position moves in the body frame. */
    public static void applyThirdPersonGrip(Matrix4f oriented, Matrix4f chest, boolean mainRight, Sample pose) {
        if (pose.authored == null) return;
        var anchor = pose.authored.bladeAnchor();
        var offset = pose.authored.bladePosition();
        if (anchor == null && offset == null) return;
        Vector3f movement;
        if (anchor != null) {
            Vector3f target = chest.transformPosition(mirrored(anchor, mainRight).div(16));
            movement = target.sub(oriented.transformPosition(ArmedGuardWristMath.spriteGrip()));
        } else movement = chest.transformDirection(mirrored(offset, mainRight).div(16));
        movement.mul(pose.blend);
        oriented.m30(oriented.m30() + movement.x).m31(oriented.m31() + movement.y).m32(oriented.m32() + movement.z);
    }

    private static Vector3f grip(boolean right, boolean support, Sample pose) {
        float hand = right ? 1 : -1;
        // Punchy may already draw the empty arm. Keep a free arm below the combat view.
        if (support && !pose.usesSupportHand()) return new Vector3f(-hand * .64F, -1.42F, -.38F);
        var authored = pose.authored == null ? null : support ? pose.authored.supportGrip() : pose.authored.mainGrip();
        if (authored != null) return mirrored(authored, right);
        if (pose.impactKind == GroundSlamImpactKind.GROUND_PUNCH) {
            if (support) return new Vector3f(-hand * .33F, -.32F, -.72F);
            float stroke = pose.kind == Kind.PLUNGE ? downstroke(pose) : pose.kind == Kind.RECOVERY ? 1 : 0;
            float height = pose.kind == Kind.CHARGE ? Mth.lerp(smooth(pose.effort), -.35F, .25F)
                    : Mth.lerp(stroke, .25F, -.55F);
            return new Vector3f(hand * .22F, height, Mth.lerp(stroke, -.75F, -.95F));
        }
        return switch (pose.kind) {
            case STAGGER -> new Vector3f(hand * (support ? -.64F : .64F), -.40F, -.85F);
            case CHARGE -> new Vector3f(hand * (support ? -.035F : .055F),
                    Mth.lerp(smooth(pose.effort), -.32F, .24F), Mth.lerp(smooth(pose.effort), -1.02F, -.85F));
            case RISE -> new Vector3f(hand * (support ? -.035F : .055F), .24F, -.85F);
            case PLUNGE -> new Vector3f(hand * (support ? -.035F : .055F),
                    Mth.lerp(downstroke(pose), .24F, -.52F), Mth.lerp(downstroke(pose), -.85F, -1.02F));
            case RECOVERY -> new Vector3f(hand * (support ? -.035F : .055F), -.52F, -1.02F);
            default -> new Vector3f(hand * (support ? -.025F : .07F), support ? -.34F : -.28F, -1.02F);
        };
    }

    private static Vector3f blade(boolean right, Sample pose) {
        float hand = right ? 1 : -1;
        if (pose.authored != null && pose.authored.blade() != null) return mirrored(pose.authored.blade(), right).normalize();
        return switch (pose.kind) {
            case LOCK -> new Vector3f(hand * .22F, -.80F, -.95F).normalize();
            case STAGGER -> new Vector3f(hand * .8F, -.45F, -.25F).normalize();
            // The right model shoulder is at negative X: point outward, never inward through the skull.
            case HEAVY -> new Vector3f(-hand * .08F, -.08F, 1).normalize();
            case RAPIER -> new Vector3f(0, -.16F, -1).normalize();
            case CHARGE -> slamBlade(smooth(pose.effort), false);
            case RISE -> new Vector3f(0, -1, .50F).normalize();
            case PLUNGE -> slamBlade(downstroke(pose), true);
            case RECOVERY -> new Vector3f(0, .75F, -1).normalize();
            default -> new Vector3f(hand * .10F, -.65F, -.75F).normalize();
        };
    }

    private static Vector3f bladeNormal(boolean right, Sample pose) {
        return pose.authored != null && pose.authored.bladeNormal() != null
                ? mirrored(pose.authored.bladeNormal(), right).normalize() : new Vector3f(right ? 1 : -1, 0, 0);
    }

    private static Vector3f mirrored(CombatClashPoseLibrary.Vector vector, boolean right) {
        return new Vector3f(vector.x() * (right ? 1 : -1), vector.y(), vector.z());
    }

    /** One forward overhead arc, driven only by the server's explicit plunge phase. */
    private static Vector3f slamBlade(float progress, boolean downward) {
        float angle = downward ? Mth.lerp(progress, -.463648F, 2.214297F)
                : Mth.lerp(progress, .643501F, -.463648F);
        return new Vector3f(0, -Mth.cos(angle), -Mth.sin(angle));
    }
    private static float downstroke(Sample pose) { return smooth(Math.clamp(pose.effort * 1.5F, 0, 1)); }

    private static Quaternionf orient(Matrix4f model, Matrix4f root, Vector3f blade, Vector3f normal, float blend) {
        Quaternionf source = frame(model.transformDirection(new Vector3f(1, 1, 0)).normalize(),
                model.transformDirection(new Vector3f(0, 0, 1)).normalize());
        Quaternionf target = frame(root.transformDirection(blade).normalize(),
                root.transformDirection(normal).normalize());
        return new Quaternionf().slerp(target.mul(source.conjugate()), blend).normalize();
    }
    private static Quaternionf frame(Vector3f blade, Vector3f normal) {
        normal.sub(new Vector3f(blade).mul(normal.dot(blade)));
        // An authored normal parallel to the blade has no cutting plane; choose a finite perpendicular axis.
        if (!normal.isFinite() || normal.lengthSquared() < .000001F) {
            normal.set(Math.abs(blade.x) < .8F ? 1 : 0, 0, Math.abs(blade.x) < .8F ? 0 : 1);
            normal.sub(new Vector3f(blade).mul(normal.dot(blade)));
        }
        normal.normalize();
        return new Matrix3f().setColumn(0, new Vector3f(blade).cross(normal).normalize())
                .setColumn(1, blade).setColumn(2, normal).getNormalizedRotation(new Quaternionf());
    }
    private static Matrix4f delta(Vector3f from, Vector3f to, Quaternionf rotation, float blend) {
        return new Matrix4f().translation(new Vector3f(from).lerp(to, blend)).rotate(rotation).translate(-from.x, -from.y, -from.z);
    }
    private static float smooth(float value) { return value * value * (3 - 2 * value); }
    private static Method api(String type, String method) {
        try { return Class.forName(type, false, CombatClashPose.class.getClassLoader()).getMethod(method); }
        catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
    private static Method weaponAttributesApi() {
        try {
            return Class.forName("net.bettercombat.logic.WeaponRegistry", false, CombatClashPose.class.getClassLoader())
                    .getMethod("getAttributes", ItemStack.class);
        } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
    private static Field field(String type, String name, String expectedType) {
        try {
            Field field = Class.forName(type, false, CombatClashPose.class.getClassLoader()).getDeclaredField(name);
            return field.getType().getName().equals(expectedType) && field.trySetAccessible() ? field : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { return null; }
    }
    private static Method stopApi() {
        try { return Class.forName("net.bettercombat.client.animation.PlayerAttackAnimatable", false,
                CombatClashPose.class.getClassLoader()).getMethod("stopAttackAnimation", float.class); }
        catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
    private static Object invoke(Method method, Object target) {
        if (method == null || !method.getDeclaringClass().isInstance(target)) return null;
        try { return method.invoke(target); }
        catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
    private CombatClashPose() { }
}
