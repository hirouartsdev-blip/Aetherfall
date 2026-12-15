package dev.arcanum.irons.client.combatclash;

import dev.arcanum.irons.client.armedguard.ArmedGuardWristMath;
import dev.arcanum.irons.combatclash.slam.GroundSlamImpactKind;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Proves first-person grip continuity across authored native display transforms; not a visual acceptance. */
public final class CombatClashPoseAcceptance {
    public static void main(String[] args) {
        int checked = 0;
        for (var kind : CombatClashPose.Kind.values()) {
            for (boolean twoHanded : kind == CombatClashPose.Kind.LOCK ? new boolean[]{false, true} : new boolean[]{true}) {
            for (boolean right : new boolean[]{false, true}) {
                for (int variation = 0; variation < 8; variation++) {
                    var pose = new CombatClashPose.Sample(kind, 1, .4F, 8, twoHanded);
                    Matrix4f camera = new Matrix4f().translate(.3F, -.2F, .1F).rotateXYZ(.2F, -.3F, .1F);
                    Matrix4f item = new Matrix4f(camera).translate(.5F, -.6F, -.4F)
                            .rotateXYZ(.13F * variation, -.19F * variation, .27F * variation).scale(.5F + variation * .1F);
                    Matrix4f arm = new Matrix4f(camera).translate(-.4F, -.7F, -.6F)
                            .rotateXYZ(.2F, .12F * variation, -.31F);
                    Vector3f palm = new Vector3f(0, .625F, 0);
                    Matrix4f weaponDelta = CombatClashPose.firstPersonWeapon(item, camera, right, pose);
                    Matrix4f armDelta = CombatClashPose.firstPersonArm(arm, palm, camera, right, right, false, pose);
                    require(weaponDelta.isFinite() && armDelta.isFinite(), "Non-finite pose " + kind);
                    Vector3f weaponGrip = new Matrix4f(weaponDelta).mul(item).transformPosition(ArmedGuardWristMath.spriteGrip());
                    Vector3f armGrip = new Matrix4f(armDelta).mul(arm).transformPosition(new Vector3f(palm));
                    require(weaponGrip.distance(armGrip) < .0001F, "Hand detached from hilt: " + kind);
                    if (kind == CombatClashPose.Kind.LOCK) {
                        Matrix4f supportDelta = CombatClashPose.firstPersonArm(arm, palm, camera, !right, right, true, pose);
                        Vector3f supportGrip = new Matrix4f(supportDelta).mul(arm).transformPosition(new Vector3f(palm));
                        require(supportDelta.isFinite(), "Non-finite support arm");
                        require(pose.usesSupportHand() == twoHanded, "Lock support disagrees with resolved weapon flag");
                        if (twoHanded) require(supportGrip.distance(weaponGrip) < .15F, "Two-handed grip lost its support");
                        else {
                            require(supportGrip.distance(weaponGrip) > 1F, "One-handed lock kept support at the hilt");
                            Vector3f localSupport = new Matrix4f(camera).invert().transformPosition(supportGrip);
                            require(localSupport.y < -1F, "Free hand blocks the combat view");
                        }
                    }
                    var zero = new CombatClashPose.Sample(kind, 0, .4F, 8, twoHanded);
                    Matrix4f noChange = CombatClashPose.firstPersonWeapon(item, camera, right, zero);
                    require(noChange.equals(new Matrix4f(), .0001F), "Zero blend altered native item " + kind);
                    require(CombatClashPose.thirdPersonWeapon(item, camera, right, pose).isFinite(), "Non-finite wrist " + kind);
                    checked++;
                }
            }
            }
        }
        require(!new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 1, 0, 0).usesSupportHand(),
                "Unknown lock grip must not invent a two-handed weapon");
        checked += authoredChannels();
        checked += headChannels();
        checked += pressurePreservesContact();
        checked += impactGrips();
        System.out.println("COMBAT_CLASH_POSE_ACCEPTANCE PASS cases=" + checked + " (matrix/grip/head checks only)");
    }
    private static int impactGrips() {
        for (boolean right : new boolean[]{false, true}) {
            for (var kind : new CombatClashPose.Kind[]{CombatClashPose.Kind.CHARGE, CombatClashPose.Kind.RISE,
                    CombatClashPose.Kind.PLUNGE, CombatClashPose.Kind.RECOVERY}) {
                var fist = new CombatClashPose.Sample(kind, 1, 1, 10, false, null, GroundSlamImpactKind.GROUND_PUNCH);
                Vector3f palm = new Vector3f(0, .625F, 0);
                Matrix4f main = CombatClashPose.firstPersonArm(new Matrix4f(), palm, new Matrix4f(), right, right, false, fist);
                Matrix4f support = CombatClashPose.firstPersonArm(new Matrix4f(), palm, new Matrix4f(), !right, right, true, fist);
                require(main.isFinite() && support.isFinite(), "Fist pose is not finite");
                require(main.transformPosition(new Vector3f(palm)).distance(support.transformPosition(new Vector3f(palm))) > .5F,
                        "Unarmed attack clasped both hands around an absent weapon");
                var cut = new CombatClashPose.Sample(kind, 1, 1, 10, false, null, GroundSlamImpactKind.DESCENDING_CUT);
                require(!cut.usesSupportHand(), "One-handed aerial cut incorrectly required both hands");
            }
        }
        return 8;
    }
    private static int pressurePreservesContact() {
        var clip = CombatClashPoseLibrary.parseDocument(JsonParser.parseString("""
                {"version":1,"poses":{"lock":{"length":0,"loop":false,"keyframes":[{"time":0,
                  "body":[7.5,10,-3],"head_rotation":[2.5,0,0],"head_position":[0,0,-2],
                  "blade":[0.415684,0.181273,-0.891262],"blade_normal":[-0.809917,0.519634,-0.272057],
                  "blade_anchor":[-2.947866,-1.788504,-10.341451]}]}}}
                """), warning -> { throw new AssertionError(warning); }).get("lock").sample(0, false);
        var neutral = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 1, 0, 10, false, clip);
        Matrix4f root = new Matrix4f().rotateXYZ(.2F, -.7F, -.3F);
        Matrix4f item = new Matrix4f(root).translate(.4F, -.6F, -.2F).rotateXYZ(.9F, .3F, -.8F).scale(.85F);
        for (float pressure : new float[]{-5, -1, 0, 1, 5, Float.NaN}) {
            var sample = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 1, pressure, 10, false, clip);
            var body = CombatClashPose.authoredBodyRotation(sample);
            float delta = body.x() - clip.body().x();
            require(Float.isFinite(delta) && Math.abs(delta) <= 2.01F, "Pressure tilt exceeded two degrees");
            require(body.y() == clip.body().y() && body.z() == clip.body().z(), "Pressure twisted authored torso");
            if (Float.isFinite(pressure)) require(Math.signum(delta) == Math.signum(pressure), "Pressure cue points the wrong way");
            else require(delta == 0, "Invalid pressure changed the artist's pose");
            for (boolean right : new boolean[]{false, true}) {
                Matrix4f neutralItem = ArmedGuardWristMath.aroundGrip(item,
                        CombatClashPose.thirdPersonWeapon(item, root, right, neutral));
                CombatClashPose.applyThirdPersonGrip(neutralItem, root, right, neutral);
                Matrix4f pushedItem = ArmedGuardWristMath.aroundGrip(item,
                        CombatClashPose.thirdPersonWeapon(item, root, right, sample));
                CombatClashPose.applyThirdPersonGrip(pushedItem, root, right, sample);
                require(neutralItem.equals(pushedItem, .000001F), "Pressure detached the authored blade contact");
                ModelPart head = new ModelPart(List.of(), Map.of());
                head.setInitialPose(PartPose.ZERO);
                CombatClashPose.applyHead(head, null, right, sample);
                require(Math.abs(head.xRot - Math.toRadians(2.5)) < .0001F && head.z == -2,
                        "Pressure moved the authored head");
            }
        }
        var stagger = new CombatClashPose.Sample(CombatClashPose.Kind.STAGGER, 1, 1, 10, false, clip);
        require(CombatClashPose.authoredBodyRotation(stagger).equals(clip.body()), "Lock pressure affected another phase");
        return 6;
    }
    private static int headChannels() {
        var clips = CombatClashPoseLibrary.parseDocument(JsonParser.parseString("""
                {"version":1,"poses":{
                  "head":{"length":0,"loop":false,"keyframes":[{"time":0,"head_rotation":[2.5,20,-10],"head_position":[1,0,-2]}]},
                  "position_only":{"length":0,"loop":false,"keyframes":[{"time":0,"head_position":[0,0,-2]}]},
                  "absent":{"length":0,"loop":false,"keyframes":[{"time":0,"body":[0,0,0]}]}
                }}
                """), warning -> { throw new AssertionError(warning); });
        for (boolean right : new boolean[]{false, true}) {
            float hand = right ? 1 : -1;
            ModelPart head = new ModelPart(List.of(), Map.of());
            head.setInitialPose(PartPose.ZERO);
            ModelPart hat = new ModelPart(List.of(), Map.of());
            head.setRotation(.3F, .4F, .5F);
            hat.setRotation(.6F, .7F, .8F);
            var absent = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 1, 0, 0, false, clips.get("absent").sample(0, false));
            require(!CombatClashPose.applyHead(head, hat, right, absent) && head.xRot == .3F && head.yRot == .4F
                    && head.zRot == .5F && hat.xRot == .6F, "Absent head channels altered native look or hat");
            var positionOnly = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 1, 0, 0, false,
                    clips.get("position_only").sample(0, false));
            require(CombatClashPose.applyHead(head, hat, right, positionOnly) && head.z == -2
                    && head.xRot == .3F && head.yRot == .4F && head.zRot == .5F,
                    "A head position-only clip replaced the native look direction");
            require(hat.z == head.z && hat.xRot == head.xRot && hat.yRot == head.yRot,
                    "Headwear detached after positional head override");
            var authored = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 1, 0, 0, false, clips.get("head").sample(0, false));
            require(CombatClashPose.applyHead(head, hat, right, authored), "Authored head was ignored");
            require(Math.abs(head.xRot - Math.toRadians(2.5)) < .0001F
                    && Math.abs(head.yRot - Math.toRadians(20 * hand)) < .0001F
                    && Math.abs(head.zRot - Math.toRadians(-10 * hand)) < .0001F
                    && head.x == hand && head.z == -2, "Authored head Euler/offset mirror mismatch");
            CombatClashPose.applyHead(head, hat, right, authored);
            require(head.x == hand && head.z == -2 && hat.x == head.x && hat.z == head.z,
                    "Repeated head override accumulated offset or detached headwear");
            head.setRotation(.3F, .4F, .5F); head.setPos(0, 0, 0);
            var half = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, .5F, 0, 0, false, authored.authored());
            CombatClashPose.applyHead(head, hat, right, half);
            require(Math.abs(head.xRot - (.3F + Math.toRadians(2.5)) * .5F) < .0001F && head.z == -1,
                    "Head override ignored blend transition");
            float before = head.xRot;
            var zero = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 0, 0, 0, false, authored.authored());
            require(!CombatClashPose.applyHead(head, hat, right, zero) && head.xRot == before && head.z == -1,
                    "Zero blend altered the native head");
        }
        return 6;
    }
    private static int authoredChannels() {
        var clips = CombatClashPoseLibrary.parseDocument(JsonParser.parseString("""
                {"version":1,"poses":{
                  "authored":{"length":0,"loop":false,"keyframes":[{"time":0,
                    "main_arm":[-80,20,-30],"body":[10,20,30],"body_position":[1,2,3],
                    "blade":[0.2,-0.8,-0.9],"blade_normal":[1,0,0],"blade_position":[2,4,6],
                    "main_grip":[0.2,-0.4,-1.2],"support_grip":[0.18,-0.42,-1.2]}]},
                  "anchor":{"length":0,"loop":false,"keyframes":[{"time":0,
                    "blade":[0,-1,0],"blade_normal":[0,-1,0],"blade_anchor":[-8,6,-12],"blade_position":[15,15,15]}]}
                }}
                """), warning -> { throw new AssertionError(warning); });
        int checked = 0;
        for (boolean right : new boolean[]{false, true}) {
            float hand = right ? 1 : -1;
            var frame = clips.get("authored").sample(0, false);
            var pose = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 1, 0, 0, true, frame);
            Matrix4f root = new Matrix4f().translate(1.5F, -.7F, .9F).rotateXYZ(.2F, -.7F, -.3F);
            Matrix4f item = new Matrix4f(root).translate(.4F, -.6F, -.2F).rotateXYZ(.9F, .3F, -.8F).scale(.85F);
            Matrix4f oriented = ArmedGuardWristMath.aroundGrip(item, CombatClashPose.thirdPersonWeapon(item, root, right, pose));
            Vector3f initialGrip = item.transformPosition(ArmedGuardWristMath.spriteGrip());
            CombatClashPose.applyThirdPersonGrip(oriented, root, right, pose);
            Vector3f expectedGrip = new Vector3f(initialGrip).add(root.transformDirection(new Vector3f(2 * hand, 4, 6).div(16)));
            require(oriented.transformPosition(ArmedGuardWristMath.spriteGrip()).distance(expectedGrip) < .0001F,
                    "Authored blade offset changed native scale/grip or mirrored the wrong axis");
            Vector3f expectedBlade = root.transformDirection(new Vector3f(.2F * hand, -.8F, -.9F)).normalize();
            require(oriented.transformDirection(new Vector3f(1, 1, 0)).normalize().distance(expectedBlade) < .0001F,
                    "Authored blade direction did not reach its target");
            Matrix4f fp = CombatClashPose.firstPersonWeapon(item, root, right, pose).mul(item);
            require(fp.transformPosition(ArmedGuardWristMath.spriteGrip()).distance(
                    root.transformPosition(new Vector3f(.2F * hand, -.4F, -1.2F))) < .0001F,
                    "Authored first-person grip did not reach the camera-space target");
            var anchorPose = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 1, 0, 0, false,
                    clips.get("anchor").sample(0, false));
            Matrix4f anchored = ArmedGuardWristMath.aroundGrip(item, CombatClashPose.thirdPersonWeapon(item, root, right, anchorPose));
            CombatClashPose.applyThirdPersonGrip(anchored, root, right, anchorPose);
            require(anchored.isFinite(), "Parallel authored blade/normal produced NaN");
            require(anchored.transformPosition(ArmedGuardWristMath.spriteGrip()).distance(
                    root.transformPosition(new Vector3f(-8 * hand, 6, -12).div(16))) < .0001F,
                    "Absolute blade anchor failed or also added the offset");
            var zero = new CombatClashPose.Sample(CombatClashPose.Kind.LOCK, 0, 0, 0, false, anchorPose.authored());
            Matrix4f unchanged = new Matrix4f(item);
            CombatClashPose.applyThirdPersonGrip(unchanged, root, right, zero);
            require(unchanged.equals(item, .0001F), "Zero blend moved authored grip");
            ModelPart part = new ModelPart(List.of(), Map.of());
            part.setInitialPose(PartPose.offset(-5, 2, 0));
            part.setPos(200, 200, 200);
            CombatClashPose.applyAuthoredPart(part, frame.body(), frame.bodyPosition(), right, 1);
            require(Math.abs(part.xRot - Math.toRadians(10)) < .0001F
                    && Math.abs(part.yRot - Math.toRadians(20 * hand)) < .0001F
                    && Math.abs(part.zRot - Math.toRadians(30 * hand)) < .0001F,
                    "Full Euler override or handedness reflection failed");
            require(part.x == -5 + hand && part.y == 4 && part.z == 3, "Offset replaced the baked pivot");
            CombatClashPose.applyAuthoredPart(part, frame.body(), frame.bodyPosition(), right, 1);
            require(part.x == -5 + hand && part.y == 4 && part.z == 3, "Repeated render accumulated offsets");
            checked++;
        }
        return checked;
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
