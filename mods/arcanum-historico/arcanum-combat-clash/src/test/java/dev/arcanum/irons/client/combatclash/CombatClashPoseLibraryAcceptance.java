package dev.arcanum.irons.client.combatclash;

import com.google.gson.JsonParser;
import java.util.ArrayList;

/** Data/interpolation acceptance only; visual and resource-pack reload acceptance require the game. */
public final class CombatClashPoseLibraryAcceptance {
    public static void main(String[] args) {
        var warnings = new ArrayList<String>();
        var clips = CombatClashPoseLibrary.parseDocument(JsonParser.parseString("""
                {"version":1,"poses":{
                  "lock_one_handed":{"length":2,"loop":true,"keyframes":[
                    {"time":0,"main_arm":[0,0,0],"blade":[0,0,-2],"head_rotation":[2.5,12,-5],"head_position":[1,2,-2]},
                    {"time":1,"support_arm":[10,20,30]},
                    {"time":2,"main_arm":[270,0,0],"blade":[0,0,2],"head_rotation":[7.5,16,3],"head_position":[3,4,-6]}]},
                  "heavy":{"length":0,"loop":false,"keyframes":[{"time":0,"main_arm":[-90,0,0]}]},
                  "rapier":{"length":1,"loop":false,"keyframes":[{"time":0,"main_grip":[0.1,-0.2,-1]}]},
                  "lock_one_handed_opponent":{"length":1,"loop":false,"keyframes":[
                    {"time":0,"main_arm_position":[1,2,3],"body_position":[-2,0,4],"blade_position":[0,0,8],"blade_normal":[2,0,0],"blade_anchor":[-8,9,-12]},
                    {"time":1,"main_arm_position":[3,4,5],"body_position":[2,0,4],"blade_position":[0,0,-8],"blade_normal":[0,0,2],"blade_anchor":[-4,13,-16]}]}
                }}
                """), warnings::add);
        require(warnings.isEmpty() && clips.size() == 4, "valid document rejected");
        var lock = clips.get("lock_one_handed");
        var middle = lock.sample(1, true);
        near(middle.mainArm().x(), 135, "long Euler arc incorrectly shortened");
        near(middle.supportArm().y(), 20, "sparse channel lost its independent track");
        near(middle.head().x(), 5, "head rotation interpolation");
        near(middle.head().z(), -1, "head roll interpolation");
        near(middle.headPosition().z(), -4, "head position interpolation");
        require(clips.get("heavy").sample(0, false).head() == null
                && clips.get("heavy").sample(0, false).headPosition() == null,
                "missing head channels replaced the native look");
        require(middle.body() == null && middle.rightLeg() == null, "missing channel replaced procedural pose");
        require(middle.blade() == null, "opposite blade directions produced an invalid midpoint");
        near(lock.sample(.5F, true).blade().z(), -1, "blade not normalized");
        near(lock.sample(2.5F, true).mainArm().x(), 67.5F, "loop time mismatch");
        near(lock.sample(5, false).mainArm().x(), 270, "phase sample wrapped instead of clamping");
        near(lock.sample(-5, true).mainArm().x(), 0, "negative time did not clamp");
        near(clips.get("heavy").sample(500, true).mainArm().x(), -90, "zero length static pose");
        near(clips.get("rapier").sample(500, true).mainGrip().z(), -1, "non-looping final grip");
        var opponent = clips.get("lock_one_handed_opponent").sample(.5F, false);
        near(opponent.mainArmPosition().x(), 2, "opponent arm translation");
        near(opponent.bodyPosition().x(), 0, "body offset interpolation");
        near(opponent.bladePosition().z(), 0, "grip offset interpolation");
        near(opponent.bladeNormal().x(), (float)Math.sqrt(.5), "blade normal interpolation");
        near(opponent.bladeAnchor().x(), -6, "absolute grip anchor interpolation");
        near(opponent.bladeAnchor().z(), -14, "absolute grip anchor axes");

        var partial = CombatClashPoseLibrary.parseDocument(JsonParser.parseString("""
                {"version":1,"poses":{
                  "heavy":{"length":0,"loop":false,"keyframes":[{"time":0,"main_arm":[-90,0,0]}]},
                  "rapier":{"length":1,"loop":false,"keyframes":[{"time":0,"main_arm":["NaN",0,0]}]},
                  "rise":{"length":1,"loop":false,"keyframes":[{"time":0,"blade":[0,0,0]}]},
                  "charge":{"length":1,"loop":false,"keyframes":[{"time":0,"body":[0,0,0]},{"time":0,"body":[1,0,0]}]},
                  "plunge":{"length":1,"loop":false,"keyframes":[{"time":2,"body":[0,0,0]}]},
                  "recovery":{"length":1,"loop":false,"keyframes":[{"time":0,"body_scale":[0,0,0]}]},
                  "one_handed":{"length":1,"loop":false,"keyframes":[{"time":0,"body":[1e100,0,0]}]},
                  "lock_two_handed":{"length":1,"loop":false,"keyframes":[{"time":0,"main_grip":[999,0,0]}]},
                  "far_position":{"length":1,"loop":false,"keyframes":[{"time":0,"body_position":[17,0,0]}]},
                  "far_head":{"length":1,"loop":false,"keyframes":[{"time":0,"head_position":[0,17,0]}]},
                  "far_anchor":{"length":1,"loop":false,"keyframes":[{"time":0,"blade_anchor":[0,65,0]}]},
                  "invalid-key":{"length":0,"loop":false,"keyframes":[{"time":0,"main_arm":[0,0,0]}]}
                }}
                """), warnings::add);
        require(partial.size() == 1 && partial.containsKey("heavy") && warnings.size() == 11,
                "invalid poses did not fall back independently");
        reject("{\"version\":2,\"poses\":{}}");
        reject("{\"version\":1,\"poses\":[]}");
        reject("{\"version\":\"1\",\"poses\":{}}");
        require(CombatClashPoseLibrary.sample("missing", 0) == null, "absent library must retain procedural poses");
        require(CombatClashPoseLibrary.sampleProgress("missing", Float.NaN) == null, "non-finite phase fallback");
        System.out.println("COMBAT_CLASH_POSE_LIBRARY_ACCEPTANCE PASS: sparse tracks, long arcs, loops, phase clamp, optional head channels, immutable vectors, per-pose fallback, numeric/schema validation");
    }
    private static void reject(String json) {
        try {
            CombatClashPoseLibrary.parseDocument(JsonParser.parseString(json), ignored -> {});
            throw new AssertionError("invalid document accepted");
        } catch (IllegalArgumentException expected) { }
    }
    private static void near(float actual, float expected, String message) {
        require(Math.abs(actual - expected) < .0001F, message + ": " + actual);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
