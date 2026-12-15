"""Offline transform/schema tests. All edits occur in memory; no scene/profile files are written."""
import copy
import hashlib
import json
import math
from pathlib import Path
import unittest

import export_blockbench_poses as exporter

ROOT = Path(__file__).resolve().parent


class ExportAcceptance(unittest.TestCase):
    def setUp(self):
        self.sidecar = json.loads((ROOT / "blockbench/01_Espada_uma_mao.arcanum.json").read_text(encoding="utf-8"))
        # Regression fixtures must not change when the artist saves a new pose.
        self.model = {"groups": copy.deepcopy(list(self.sidecar["bind"].values())), "outliner": []}
        for role in ("A", "B"):
            nodes = {name: {"uuid": uid, "children": []} for name, uid in self.sidecar["bones"].items() if name == role or name.startswith(role + "_")}
            for part in (*exporter.PARTS, "head"):
                nodes[role]["children"].append(nodes[role + "_" + part])
            nodes[role + "_main_arm"]["children"].append(nodes[role + "_weapon"])
            nodes[role + "_weapon"]["children"].append(nodes[role + "_sprite"])
            self.model["outliner"].append(nodes[role])
        uid, mapping = next((uid, m) for uid, m in self.sidecar["animations"].items() if m["key"].startswith("lock_"))
        self.animation = {"uuid": uid, "name": "Fixed original regression fixture", "length": 1, "loop": "loop", "animators": {}}
        self.model["animations"] = [self.animation]
        self.key = mapping["key"]
        rotations = {"main_arm": [65.89015, 24.63719, -16.04282],
                     "support_arm": [-12.60507, 2.86479, 4.58366],
                     "body": [-7.44845, 0, 0], "right_leg": [-8.59437, 0, 0], "left_leg": [8.59437, 0, 0],
                     "weapon": [-74.2021, 27.89295, 121.41405]}
        for role in ("A", "B"):
            for part, value in rotations.items(): self.track(role + "_" + part, "rotation", value)

    def convert(self):
        return exporter.convert_scene(self.model, self.sidecar, "in-memory-test.bbmodel")

    def node(self, name):
        return next(group for group in self.model["groups"] if group["uuid"] == self.sidecar["bones"][name])

    def track(self, name, channel, value, time=0):
        uid = self.sidecar["bones"][name]
        animator = self.animation["animators"].setdefault(uid, {"type": "bone", "name": name, "keyframes": []})
        animator["keyframes"] = [frame for frame in animator["keyframes"] if frame["channel"] != channel or frame["time"] != time]
        animator["keyframes"].append({"channel": channel, "time": time, "interpolation": "linear",
                                     "data_points": [dict(zip("xyz", map(str, value)))]})
        return animator["keyframes"][-1]

    def zero_arm_weapon(self, role="A"):
        self.track(role + "_main_arm", "rotation", [0, 0, 0])
        self.track(role + "_weapon", "rotation", [0, 0, 0])

    def near(self, actual, expected, places=5):
        for a, b in zip(actual, expected): self.assertAlmostEqual(a, b, places=places)

    def test_generated_pose_preserves_native_angles_and_blade(self):
        poses, reference, spacing = self.convert()
        frame = poses[self.key]["keyframes"][0]
        self.near(frame["main_arm"], [math.degrees(x) for x in [-1.15, -.43, -.28]], places=4)
        target = [.22, -.8, -.95]
        size = math.sqrt(sum(x*x for x in target))
        self.near(frame["blade"], [x/size for x in target])
        self.near(frame["main_arm_position"], [0, 0, 0])
        self.assertEqual(poses[self.key], poses[self.key + "_opponent"])
        self.assertEqual(spacing[0]["minimum_center_distance"], 2)
        self.assertFalse(reference)

    def test_actual_weapon_pivot_preserves_visual_grip_and_parent_motion(self):
        self.zero_arm_weapon()
        self.node("A_weapon")["origin"] = [7, 13, 14]
        frame = self.convert()[0][self.key]["keyframes"][0]
        # Changing a rotation pivot alone does not translate the actual sprite grip.
        self.near(frame["blade_anchor"], [-5, 12, 0])
        self.track("A_main_arm", "rotation", [0, 0, 90])
        frame = self.convert()[0][self.key]["keyframes"][0]
        # Shoulder (5,22,0) + Rz(90)*(0,-10,0) = (15,22,0).
        self.near(frame["blade_anchor"], [-15, 2, 0])
        self.track("A_weapon", "position", [2, 0, 0])
        self.near(self.convert()[0][self.key]["keyframes"][0]["blade_anchor"], [-15, 0, 0])

    def test_static_and_animated_rotation_add_before_hierarchy(self):
        self.zero_arm_weapon()
        self.node("A_weapon")["rotation"] = [30, 0, 0]
        self.track("A_weapon", "rotation", [60, 0, 0])
        frame = self.convert()[0][self.key]["keyframes"][0]
        self.near(frame["blade"], [0, 0, 1])
        self.near(frame["blade_normal"], [0, 1, 0])
        self.near(frame["blade_anchor"], [-5, 12, 0])

    def test_actor_motion_only_changes_review_and_removes_opponent_yaw(self):
        baseline = self.convert()[0]
        self.node("A")["rotation"] = [13, 37, -4]
        self.node("B")["rotation"] = [-7, -11, 3]
        self.track("A", "position", [0, 0, 0], 0)
        self.track("A", "position", [0, 0, 8], 1)
        poses, _, spacing = self.convert()
        self.assertEqual(poses, baseline)
        self.assertEqual(spacing[0]["minimum_center_distance"], 2)
        self.assertEqual(spacing[0]["maximum_center_distance"], 2.5)
        self.assertNotIn("actor_position", poses[self.key]["keyframes"][0])

    def test_20hz_sampling_preserves_multiturn_and_positions(self):
        self.zero_arm_weapon()
        self.track("A_main_arm", "rotation", [0, 0, 720], 1)
        self.track("A_main_arm", "position", [0, 0, 0], 0)
        self.track("A_main_arm", "position", [4, 2, -2], 1)
        frames = self.convert()[0][self.key]["keyframes"]
        self.assertEqual(len(frames), 21)
        half = next(frame for frame in frames if frame["time"] == .5)
        self.near(half["main_arm"], [0, 0, 360])
        self.near(half["main_arm_position"], [-2, -1, -1])
        self.near(frames[-1]["main_arm"], [0, 0, 720])

    def test_union_includes_unsnapped_keyframe_times(self):
        self.track("A_main_arm", "position", [0, 0, 0], 0)
        self.track("A_main_arm", "position", [1, 0, 0], .123)
        frames = self.convert()[0][self.key]["keyframes"]
        self.assertIn(.123, [frame["time"] for frame in frames])

    def test_nested_bone_is_flattened_relative_to_actor(self):
        self.zero_arm_weapon()
        root = next(node for node in self.model["outliner"] if node["uuid"] == self.sidecar["bones"]["A"])
        arm = next(node for node in root["children"] if isinstance(node, dict) and node["uuid"] == self.sidecar["bones"]["A_main_arm"])
        body = next(node for node in root["children"] if isinstance(node, dict) and node["uuid"] == self.sidecar["bones"]["A_body"])
        root["children"].remove(arm); body["children"].append(arm)
        self.track("A_body", "rotation", [0, 0, 90])
        frame = self.convert()[0][self.key]["keyframes"][0]
        self.near(frame["main_arm"], [0, 0, 90])
        # Body pivot (0,24,0) turns the arm pivot (5,22,0) to (2,29,0).
        self.near(frame["main_arm_position"], [3, -7, 0])
        self.near(frame["blade_anchor"], [-12, -5, 0])

    def test_unsupported_data_is_rejected_explicitly(self):
        base = copy.deepcopy(self.model)
        for case in ("expression", "scale", "bezier", "quaternion", "position_limit", "anchor_limit"):
            with self.subTest(case=case):
                self.model = copy.deepcopy(base); self.animation = self.model["animations"][0]
                if case == "expression": self.track("A_main_arm", "rotation", ["query.anim_time", 0, 0])
                if case == "scale": self.track("A_main_arm", "scale", [1, 1, 1])
                if case == "bezier": self.track("A_main_arm", "rotation", [0, 0, 0])["interpolation"] = "bezier"
                if case == "quaternion": self.animation["animators"][self.sidecar["bones"]["A_main_arm"]]["quaternion_interpolation"] = True
                if case == "position_limit": self.track("A_main_arm", "position", [17, 0, 0])
                if case == "anchor_limit": self.track("A_weapon", "position", [100, 0, 0])
                with self.assertRaises(exporter.ExportError): self.convert()

    def test_head_is_optional_and_preserves_authored_offsets(self):
        before = self.convert()[0]
        self.assertNotIn("head_rotation", before[self.key]["keyframes"][0])
        self.assertNotIn("head_position", before[self.key]["keyframes"][0])
        self.track("A_head", "position", [0, 0, -2])
        position_only = self.convert()[0][self.key]["keyframes"][0]
        self.assertNotIn("head_rotation", position_only)
        self.near(position_only["head_position"], [0, 0, -2])
        self.track("A_head", "rotation", [-2.5, 0, 0])
        poses = self.convert()[0]
        self.near(poses[self.key]["keyframes"][0]["head_rotation"], [2.5, 0, 0])
        self.near(poses[self.key]["keyframes"][0]["head_position"], [0, 0, -2])
        self.assertNotIn("head_rotation", poses[self.key + "_opponent"]["keyframes"][0])
        self.assertEqual(len(poses[self.key]["keyframes"]), 1)

    def test_sprite_child_composes_animation_and_removes_bind_once(self):
        self.zero_arm_weapon()
        self.track("A_sprite", "rotation", [0, 0, 90])
        self.track("A_sprite", "position", [2, 3, -4])
        frame = self.convert()[0][self.key]["keyframes"][0]
        self.near(frame["blade"], [1, 0, 0])
        self.near(frame["blade_normal"], [0, 0, 1])
        self.near(frame["blade_anchor"], [-7, 9, -4])
        # Parent rotation transforms the child's translation, not the child's own spin.
        self.track("A_weapon", "rotation", [0, 0, 90])
        frame = self.convert()[0][self.key]["keyframes"][0]
        self.near(frame["blade"], [0, 1, 0])
        self.near(frame["blade_anchor"], [-2, 10, -4])

    def test_nested_head_is_flattened_and_zero_authored_head_is_not_dropped(self):
        root = self.model["outliner"][0]
        head = next(node for node in root["children"] if node["uuid"] == self.sidecar["bones"]["A_head"])
        body = next(node for node in root["children"] if node["uuid"] == self.sidecar["bones"]["A_body"])
        root["children"].remove(head); body["children"].append(head)
        self.track("A_body", "rotation", [0, 0, 90])
        self.track("A_body", "position", [2, 0, 0])
        frame = self.convert()[0][self.key]["keyframes"][0]
        self.near(frame["head_rotation"], [0, 0, 90])
        self.near(frame["head_position"], [-2, 0, 0])
        self.track("A_head", "rotation", [0, 0, 0])
        self.track("A_body", "rotation", [0, 0, 0])
        self.near(self.convert()[0][self.key]["keyframes"][0]["head_rotation"], [0, 0, 0])

    def test_saved_artist_pose_keeps_head_and_both_visual_weapon_transforms(self):
        snapshot = ROOT / "backups/artist-pose01-20261022-211430/01_Espada_uma_mao.bbmodel"
        raw = snapshot.read_bytes()
        self.assertEqual(hashlib.sha256(raw).hexdigest(), "dac4c43cdc9786c08ed9e29d2ebba81ba7dae86ac3a389f010e225b9e78b2843")
        model = json.loads(raw)
        rig = exporter.Rig(model, self.sidecar)
        poses = exporter.convert_scene(model, self.sidecar, snapshot.name)[0]
        tracks, _, _ = rig.tracks(model["animations"][0])
        transforms, _ = rig.transforms(tracks, 0)
        for role in ("A", "B"):
            key = self.key + ("_opponent" if role == "B" else "")
            self.assertEqual(len(poses[key]["keyframes"]), 1)
            self.assertTrue(poses[key]["loop"])
            root_rotation, root_position = transforms[self.sidecar["bones"][role]]
            sprite_rotation, sprite_position = transforms[self.sidecar["bones"][role + "_sprite"]]
            inverse = exporter.transpose(root_rotation)
            # The original actual texture's diagonal points toward its tip; this is
            # independent of the exported weapon +Y normalization implementation.
            texture_diagonal = exporter.norm((1, 1, 0))
            expected_tip = exporter.java_direction(exporter.mv(inverse, exporter.mv(sprite_rotation, texture_diagonal)))
            expected_normal = exporter.java_direction(exporter.mv(inverse, exporter.mv(sprite_rotation, (0, 0, 1))))
            expected_grip = exporter.java_point(exporter.mv(inverse, exporter.sub(sprite_position, root_position)))
            frame = poses[key]["keyframes"][0]
            self.near(frame["blade"], expected_tip)
            self.near(frame["blade_normal"], expected_normal)
            self.near(frame["blade_anchor"], expected_grip)
        self.near(poses[self.key]["keyframes"][0]["head_rotation"], [2.5, 0, 0])
        self.near(poses[self.key]["keyframes"][0]["head_position"], [0, 0, -2])

    def test_all_scenes_reference_exclusion_and_no_nonlock_opponents(self):
        encoded, report = exporter.export_data()
        poses = json.loads(encoded)["poses"]
        has_fist_scene = any(source.get("unarmed") for source in report["sources"])
        self.assertEqual(len(poses), 52 if has_fist_scene else 46)
        self.assertEqual(len(report["reference_poses"]), 16 if has_fist_scene else 15)
        self.assertTrue(report["review_only"])
        self.assertFalse(report["applies_gameplay_settings"])
        self.assertFalse(any(key.startswith("reference_") for key in poses))
        self.assertFalse(any(key.endswith("_opponent") and not key.startswith("lock_") for key in poses))
        self.assertFalse(any("arcanethyst" in key for key in poses))
        self.assertLess(len(encoded), 1_048_576)

    def test_unarmed_scene_needs_no_weapon_bones_and_cannot_export_lock(self):
        self.sidecar["unarmed"] = True
        for role in ("A", "B"):
            for part in ("weapon", "sprite"):
                key = role + "_" + part
                uid = self.sidecar["bones"].pop(key)
                self.sidecar["bind"].pop(key)
                self.model["groups"] = [node for node in self.model["groups"] if node["uuid"] != uid]
                self.animation["animators"].pop(uid, None)
            root = next(node for node in self.model["outliner"] if node["uuid"] == self.sidecar["bones"][role])
            next(node for node in root["children"] if node["uuid"] == self.sidecar["bones"][role + "_main_arm"])["children"] = []
        with self.assertRaises(exporter.ExportError): self.convert()
        mapping = self.sidecar["animations"][self.animation["uuid"]]
        mapping.update(key="plunge_fist", roles={"A": "plunge_fist", "B": "plunge_fist_opponent"})
        poses, _, _ = self.convert()
        self.assertEqual(set(poses), {"plunge_fist"})
        frame = poses["plunge_fist"]["keyframes"][0]
        self.assertIn("main_arm", frame)
        self.assertFalse(any(key.startswith("blade") for key in frame))
        self.assertNotIn("main_grip", frame)
        self.assertNotIn("support_grip", frame)


if __name__ == "__main__":
    unittest.main(verbosity=2)
