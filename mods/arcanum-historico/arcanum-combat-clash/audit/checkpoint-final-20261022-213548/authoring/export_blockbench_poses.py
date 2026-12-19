"""Export the saved Arcanum Blockbench scenes; never modifies a scene or game profile.

Run: python export_blockbench_poses.py [--check]
Output is confined to authoring/exported/. Copy/enable the resulting resource pack manually.
Group transforms follow Blockbench's ZYX hierarchy and additive Euler/position animation:
https://github.com/JannisX11/blockbench/blob/master/js/animations/timeline_animators.js
Animated heads and weapon sprite children are retained through their actual hierarchy.
Only numeric, linear rotation/position tracks are supported. Expressions, scale, effects,
global/quaternion interpolation and unsupported channels fail explicitly before any output changes.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import math
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parent
SCENES = ROOT / "blockbench"
OUTPUT = ROOT / "exported"
PARTS = ("main_arm", "support_arm", "body", "right_leg", "left_leg")
IDENTITY = ((1., 0., 0.), (0., 1., 0.), (0., 0., 1.))
ZERO = (0., 0., 0.)
KEY = re.compile(r"[a-z0-9_]{1,64}\Z")
NUMBER = re.compile(r"[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?\Z")


class ExportError(ValueError):
    pass


def number(value, context):
    if isinstance(value, bool) or not isinstance(value, (int, float, str)):
        raise ExportError(f"{context}: expected a numeric value")
    if isinstance(value, str) and not NUMBER.fullmatch(value.strip()):
        raise ExportError(f"{context}: expression/Molang is unsupported: {value!r}")
    result = float(value)
    if not math.isfinite(result) or abs(result) > 1e8:
        raise ExportError(f"{context}: non-finite or out-of-range number")
    return result


def vector(value, context):
    if not isinstance(value, (list, tuple)) or len(value) != 3:
        raise ExportError(f"{context}: expected three coordinates")
    return tuple(number(x, context) for x in value)


def add(a, b): return tuple(x + y for x, y in zip(a, b))
def sub(a, b): return tuple(x - y for x, y in zip(a, b))
def dot(a, b): return sum(x * y for x, y in zip(a, b))
def transpose(a): return tuple(zip(*a))
def mv(a, v): return tuple(dot(row, v) for row in a)
def mm(a, b): return tuple(tuple(dot(row, column) for column in zip(*b)) for row in a)
def norm(v):
    size = math.sqrt(dot(v, v))
    if size < 1e-10:
        raise ExportError("zero direction after transform")
    return tuple(x / size for x in v)


def rotation(degrees):
    x, y, z = map(math.radians, degrees)
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    return ((cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx),
            (sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx),
            (-sy, cy * sx, cy * cx))


def euler(matrix, previous=None):
    y = math.asin(max(-1., min(1., -matrix[2][0])))
    if abs(math.cos(y)) > 1e-7:
        x, z = math.atan2(matrix[2][1], matrix[2][2]), math.atan2(matrix[1][0], matrix[0][0])
    else:
        x, z = math.atan2(-matrix[1][2], matrix[1][1]), 0.
    base = tuple(map(math.degrees, (x, y, z)))
    if previous is None:
        return base
    variants = (base, (base[0] + 180, 180 - base[1], base[2] + 180))
    candidates = [tuple(v + 360 * round((old - v) / 360) for v, old in zip(candidate, previous)) for candidate in variants]
    return min(candidates, key=lambda candidate: sum((a - b) ** 2 for a, b in zip(candidate, previous)))


def java_direction(v): return (-v[0], -v[1], v[2])
def java_point(v): return (-v[0], 24 - v[1], v[2])
def clean(v): return [0. if abs(x) < .0000005 else round(x, 6) for x in v]


def bounded(v, limit, context):
    if any(abs(x) > limit + 1e-6 for x in v):
        raise ExportError(f"{context}: outside runtime limit +/-{limit}; value={v}")
    return clean(v)


class Rig:
    def __init__(self, model, manifest):
        self.model, self.manifest = model, manifest
        self.unarmed = manifest.get("unarmed", False)
        if not isinstance(self.unarmed, bool):
            raise ExportError("sidecar unarmed must be true or false")
        self.nodes, self.parents = {}, {}
        for group in model.get("groups", []):
            uid = group.get("uuid")
            if not uid or uid in self.nodes:
                raise ExportError("missing/duplicate group UUID")
            self.nodes[uid] = dict(group)

        def visit(entries, parent=None):
            for entry in entries:
                if isinstance(entry, str):
                    continue  # A mesh UUID; meshes/textures remain native in the mod.
                if not isinstance(entry, dict) or not isinstance(entry.get("uuid"), str):
                    raise ExportError("invalid outliner node")
                uid = entry["uuid"]
                if uid in self.parents:
                    raise ExportError("duplicate/cyclic outliner group " + uid)
                if uid not in self.nodes:
                    self.nodes[uid] = dict(entry)  # Older BB saves inline group properties.
                else:
                    for key, value in entry.items():
                        if key not in ("children", "isOpen"):
                            self.nodes[uid][key] = value
                self.parents[uid] = parent
                visit(entry.get("children", []), uid)
        visit(model.get("outliner", []))
        for uid, node in self.nodes.items():
            if uid not in self.parents:
                raise ExportError("group absent from outliner: " + uid)
            node["origin"] = vector(node.get("origin", ZERO), "group origin")
            node["rotation"] = vector(node.get("rotation", ZERO), "group rotation")
            if "scale" in node and vector(node["scale"], "group scale") != (1., 1., 1.):
                raise ExportError("static group scale is unsupported: " + node.get("name", uid))
        self.bones = manifest["bones"]
        for key, uid in self.bones.items():
            if uid not in self.nodes:
                raise ExportError("required bone removed: " + key)
        for role in ("A", "B"):
            if self.parents[self.bones[role]] is not None:
                raise ExportError("actor roots must remain at the top of the outliner")
            for part in PARTS + ("head",) + (() if self.unarmed else ("weapon", "sprite")):
                uid = self.bones[f"{role}_{part}"]
                cursor = uid
                while cursor is not None and cursor != self.bones[role]:
                    cursor = self.parents[cursor]
                if cursor is None:
                    raise ExportError(f"{role}_{part}: bone is outside its actor hierarchy")
        self.bind = manifest["bind"]

    def tracks(self, animation):
        for field in ("anim_time_update", "blend_weight", "start_delay", "loop_delay"):
            value = animation.get(field)
            allowed = (None, "", 1, "1") if field == "blend_weight" else (None, "") if field == "anim_time_update" else (None, "", 0, "0")
            if value not in allowed:
                raise ExportError(f"{field}: custom expressions/timing are unsupported")
        length = number(animation.get("length", 0), "animation length")
        if not 0 <= length <= 120:
            raise ExportError("animation length must be 0..120 seconds")
        loop = animation.get("loop", "once")
        if loop not in ("loop", "hold", "once"):
            raise ExportError("unsupported loop mode " + str(loop))
        result = {}
        represented = set()
        for role in ("A", "B"):
            for part in PARTS + ("head",) + (() if self.unarmed else ("weapon", "sprite")):
                cursor = self.bones[f"{role}_{part}"]
                while cursor is not None:
                    represented.add(cursor)
                    cursor = self.parents[cursor]
        for uid, animator in animation.get("animators", {}).items():
            if uid not in self.nodes or animator.get("type", "bone") != "bone":
                if animator.get("keyframes"):
                    raise ExportError("effects/non-bone animator cannot be exported: " + uid)
                continue
            if uid not in represented and animator.get("keyframes"):
                raise ExportError("animated bone is not represented by runtime: " + animator.get("name", uid))
            if animator.get("rotation_global") or animator.get("quaternion_interpolation"):
                raise ExportError("global/quaternion rotation interpolation is unsupported")
            if any(animator.get("muted", {}).values()):
                raise ExportError("muted animator channels are unsupported; unmute or remove them")
            channels = {}
            for keyframe in animator.get("keyframes", []):
                channel = keyframe.get("channel")
                if channel not in ("rotation", "position"):
                    raise ExportError(f"{animator.get('name', uid)}: unsupported channel {channel!r}; scale is not exported")
                if keyframe.get("interpolation", "linear") != "linear":
                    raise ExportError("unsupported interpolation " + str(keyframe.get("interpolation")))
                points = keyframe.get("data_points", [])
                if len(points) != 1 or not isinstance(points[0], dict):
                    raise ExportError("pre/post keyframes or missing data points are unsupported")
                value = vector([points[0].get(axis) for axis in "xyz"], animator.get("name", uid) + "." + channel)
                time = number(keyframe.get("time", 0), "keyframe time")
                if time < 0 or time > length:
                    raise ExportError("keyframe outside animation length")
                channels.setdefault(channel, []).append((time, value))
            for channel, values in channels.items():
                values.sort()
                if len({time for time, _ in values}) != len(values):
                    raise ExportError("duplicate time on " + channel)
            result[uid] = channels
        return result, length, loop == "loop"

    @staticmethod
    def interpolate(track, time):
        if not track:
            return ZERO
        if time <= track[0][0]: return track[0][1]
        if time >= track[-1][0]: return track[-1][1]
        for (ta, a), (tb, b) in zip(track, track[1:]):
            if ta <= time <= tb:
                factor = (time - ta) / (tb - ta)
                return tuple(x + (y - x) * factor for x, y in zip(a, b))
        raise AssertionError("unreachable interpolation")

    def transforms(self, tracks, time):
        result, local_eulers = {}, {}
        def build(uid):
            if uid in result: return result[uid]
            node, parent = self.nodes[uid], self.parents[uid]
            origin = node["origin"]
            relative = origin if parent is None else sub(origin, self.nodes[parent]["origin"])
            channels = tracks.get(uid, {})
            position = add(relative, self.interpolate(channels.get("position"), time))
            angles = add(node["rotation"], self.interpolate(channels.get("rotation"), time))
            local_eulers[uid] = angles
            rot = rotation(angles)
            if parent is not None:
                parent_rot, parent_pos = build(parent)
                rot, position = mm(parent_rot, rot), add(parent_pos, mv(parent_rot, position))
            result[uid] = rot, position
            return result[uid]
        for uid in self.nodes: build(uid)
        return result, local_eulers

    def head_authored(self, role, tracks):
        """Leave native looking intact unless the author changed the head or its ancestors."""
        root_uid = self.bones[role]
        head_uid = uid = self.bones[role + "_head"]
        authored = set()
        current = sub(self.nodes[uid]["origin"], self.nodes[root_uid]["origin"])
        original = sub(vector(self.bind[role + "_head"]["origin"], "head bind"),
                       vector(self.bind[role]["origin"], "actor bind"))
        if any(abs(a - b) > 1e-6 for a, b in zip(current, original)):
            authored.add("position")
        while uid != root_uid:
            channels = tracks.get(uid, {})
            if channels.get("position"):
                authored.add("position")
            if channels.get("rotation") or any(abs(v) > 1e-6 for v in self.nodes[uid]["rotation"]):
                authored.add("rotation")
                if uid != head_uid:
                    authored.add("position")  # A parent's turn also moves the child's pivot.
            uid = self.parents[uid]
        return authored

    def weapon_transform(self, role, transforms):
        """Bake the visible child, removing its reference orientation exactly once.

        Sprite geometry stays in its original model coordinates. Its physical grip is
        the original weapon pivot, even if the artist changes a rotation pivot later.
        Root translation is removed here so moving a whole actor remains review-only.
        """
        sprite_uid = self.bones[role + "_sprite"]
        sprite_rot, sprite_pos = transforms[sprite_uid]
        bind_sprite = self.bind[role + "_sprite"]
        normalized_rotation = mm(sprite_rot, transpose(rotation(vector(bind_sprite.get("rotation", ZERO), "sprite bind rotation"))))
        bind_root = vector(self.bind[role]["origin"], "actor bind origin")
        original_grip = add(sub(vector(self.bind[role + "_weapon"]["origin"], "weapon bind origin"), bind_root),
                            self.nodes[self.bones[role]]["origin"])
        grip_in_sprite = sub(original_grip, self.nodes[sprite_uid]["origin"])
        grip_world = add(sprite_pos, mv(sprite_rot, grip_in_sprite))
        return normalized_rotation, grip_world

    def actor_frame(self, role, transforms, local_eulers, previous, head_channels=frozenset()):
        root_uid = self.bones[role]
        root_rot, root_pos = transforms[root_uid]
        inverse = transpose(root_rot)
        bind_root = vector(self.bind[role]["origin"], role + " bind origin")
        frame = {}
        for part in PARTS + (("head",) if head_channels else ()):
            uid = self.bones[f"{role}_{part}"]
            world_rot, world_pos = transforms[uid]
            if self.parents[uid] == root_uid:
                angles = local_eulers[uid]  # Preserve authored full turns without decomposing Euler angles.
            else:
                angles = euler(mm(inverse, world_rot), previous.get(part))
            previous[part] = angles
            if part != "head" or "rotation" in head_channels:
                frame["head_rotation" if part == "head" else part] = bounded(java_direction(angles), 36_000, part)
            local_pos = mv(inverse, sub(world_pos, root_pos))
            bind_pos = sub(vector(self.bind[f"{role}_{part}"]["origin"], part + " bind origin"), bind_root)
            if part != "head" or "position" in head_channels:
                frame[part + "_position"] = bounded(java_direction(sub(local_pos, bind_pos)), 16, part + " position")
        if not self.unarmed:
            weapon_rot, weapon_pos = self.weapon_transform(role, transforms)
            weapon_local = mm(inverse, weapon_rot)
            frame["blade"] = clean(norm(java_direction(mv(weapon_local, (0., 1., 0.)))))
            frame["blade_normal"] = clean(norm(java_direction(mv(weapon_local, (0., 0., 1.)))))
            frame["blade_anchor"] = bounded(java_point(mv(inverse, sub(weapon_pos, root_pos))), 64, "blade anchor")
        return frame

def sample_times(tracks, length):
    times = {0., length}
    times.update(round(tick / 20, 9) for tick in range(math.ceil(length * 20) + 1) if tick / 20 < length)
    times.update(time for channels in tracks.values() for values in channels.values() for time, _ in values)
    if len(times) > 4096: raise ExportError("more than 4096 sampled frames")
    return sorted(times)


def convert_scene(model, manifest, scene_name):
    if manifest.get("version") != 1 or manifest.get("unitsPerBlock") != 16:
        raise ExportError("sidecar must use version1 and 16 pixels per block")
    rig = Rig(model, manifest)
    mapping = manifest["animations"]
    poses, reference, spacing = {}, [], []
    seen = set()
    for animation in model.get("animations", []):
        uid = animation.get("uuid")
        if uid not in mapping: raise ExportError("animation has no sidecar runtime mapping: " + str(animation.get("name", uid)))
        if uid in seen: raise ExportError("duplicate animation UUID")
        seen.add(uid)
        meta = mapping[uid]
        key = meta["key"]
        if not KEY.fullmatch(key): raise ExportError("invalid runtime key " + key)
        if rig.unarmed and key.startswith("lock_"):
            raise ExportError("unarmed/fist poses cannot define a sword-lock contest")
        tracks, length, loop = rig.tracks(animation)
        times = sample_times(tracks, length)
        roles = ("A", "B") if key.startswith("lock_") else ("A",)
        authored_heads = {role: rig.head_authored(role, tracks) for role in roles}
        authored = {role: [] for role in roles}
        previous = {role: {} for role in roles}
        measured = []
        for time in times:
            transforms, local = rig.transforms(tracks, time)
            for role in roles:
                frame = rig.actor_frame(role, transforms, local, previous[role], authored_heads[role])
                authored[role].append({"time": round(time, 9), **frame})
            a = transforms[rig.bones["A"]][1]
            b = transforms[rig.bones["B"]][1]
            measured.append({"time": round(time, 9), "a_blocks": clean(tuple(x / 16 for x in a)),
                             "b_blocks": clean(tuple(x / 16 for x in b)),
                             "horizontal_center_distance": round(math.hypot(a[0] - b[0], a[2] - b[2]) / 16, 6),
                             "vertical_difference": round((a[1] - b[1]) / 16, 6)})
        reference_only = bool(manifest.get("referenceOnly")) or key.startswith("reference_guard_")
        for role, frames in authored.items():
            role_key = meta.get("roles", {}).get(role, key + ("_opponent" if role == "B" else ""))
            if not KEY.fullmatch(role_key): raise ExportError("invalid role key " + role_key)
            # A fully static animation needs only one keyframe; retain its authored duration/loop.
            if all({k: v for k, v in frame.items() if k != "time"} == {k: v for k, v in frames[0].items() if k != "time"} for frame in frames):
                frames = [frames[0]]
            clip = {"length": length, "loop": loop, "keyframes": frames}
            if reference_only:
                reference.append({"scene": scene_name, "animation": animation.get("name", key), "key": role_key,
                                  "reason": "scene reference only" if manifest.get("referenceOnly") else "guard/parry reference only",
                                  "pose": clip})
            else:
                if role_key in poses: raise ExportError("duplicate runtime key " + role_key)
                poses[role_key] = clip
        spacing.append({"scene": scene_name, "animation": animation.get("name", key), "key": key,
                        "reference_only": reference_only, "samples": measured,
                        "minimum_center_distance": min(item["horizontal_center_distance"] for item in measured),
                        "maximum_center_distance": max(item["horizontal_center_distance"] for item in measured)})
    return poses, reference, spacing


def export_data(source_dir=SCENES):
    poses, reference, spacing, sources = {}, [], [], []
    files = sorted(source_dir.glob("*.bbmodel"))
    if not files: raise ExportError("no .bbmodel scenes in " + str(source_dir))
    for path in files:
        sidecar = path.with_suffix(".arcanum.json")
        if not sidecar.is_file(): raise ExportError("missing sidecar: " + sidecar.name)
        raw, side = path.read_bytes(), sidecar.read_bytes()
        try:
            model, manifest = json.loads(raw), json.loads(side)
            if manifest.get("scene") != path.name: raise ExportError("sidecar scene name mismatch")
            scene_poses, scene_reference, scene_spacing = convert_scene(model, manifest, path.name)
        except (ExportError, KeyError, TypeError, json.JSONDecodeError) as error:
            raise ExportError(f"{path.name}: {error}") from error
        duplicate = poses.keys() & scene_poses.keys()
        if duplicate: raise ExportError("duplicate exported keys across scenes: " + ", ".join(sorted(duplicate)))
        poses.update(scene_poses); reference.extend(scene_reference); spacing.extend(scene_spacing)
        sources.append({"scene": path.name, "sha256": hashlib.sha256(raw).hexdigest(), "sidecar_sha256": hashlib.sha256(side).hexdigest(),
                        "style": manifest.get("style"), "weapon_items": manifest.get("weapons", {}),
                        "unarmed": manifest.get("unarmed", False),
                        "native_3d_weapon_transform": manifest.get("style") == "hammer"})
    if len(poses) > 64: raise ExportError("more than 64 runtime poses; split the export or extend the runtime limit")
    document = {"version": 1, "poses": poses}
    encoded = json.dumps(document, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    if len(encoded) > 1_048_576: raise ExportError("poses.json exceeds the runtime limit of 1 MiB")
    review = {"version": 1, "review_only": True, "applies_gameplay_settings": False,
              "distance_units": "blocks, horizontal actor-centre to actor-centre",
              "current_server_lock_spacing": 2.0,
              "note": "Root A/B positions are reviewed here only. The resource pack never moves entities or changes server range.",
              "visual_scope": "Native entity/item meshes and textures remain native; exported data controls supported bone/weapon poses only.",
              "head_scope": "Authored head_rotation/head_position are exported; untouched heads retain native looking. Requires the matching head-enabled client bridge.",
              "weapon_child_scope": "Numeric linear animation on the sprite child is baked into the weapon pose, removing its bind orientation exactly once. Scene files are never rewritten.",
              "first_person_limit": "main_grip/support_grip are not exported. First-person hand locations remain procedural; third-person pose parity does not imply first-person parity.",
              "hammer_3d_limit": "Arms/body/legs are editable. The 3D hammer keeps native blade orientation and grip position; exported weapon vectors do not override that renderer yet.",
              "sources": sources, "runtime_pose_count": len(poses), "reference_poses": reference, "spacing": spacing}
    return encoded, review


def write_export(encoded, review):
    pack = OUTPUT / "Arcanum-Combat-Poses"
    files = {pack / "assets" / "arcanum" / "combat_poses" / "poses.json": encoded,
             pack / "pack.mcmeta": json.dumps({"pack": {"pack_format": 34, "description": "Arcanum - poses editadas no Blockbench"}}, ensure_ascii=False, indent=2).encode("utf-8"),
             OUTPUT / "spacing-review.json": json.dumps(review, ensure_ascii=False, indent=2).encode("utf-8")}
    for path, data in files.items():
        if not path.resolve().is_relative_to(OUTPUT.resolve()): raise ExportError("output escaped authoring/exported")
        path.parent.mkdir(parents=True, exist_ok=True)
        temporary = path.with_name(path.name + ".tmp")
        temporary.write_bytes(data)
        temporary.replace(path)
    return pack


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="validate and convert in memory without writing the export")
    args = parser.parse_args()
    try:
        encoded, review = export_data()
        if args.check:
            print(f"CHECK PASS: {review['runtime_pose_count']} runtime poses; {len(review['reference_poses'])} reference poses; {len(encoded)} bytes")
        else:
            pack = write_export(encoded, review)
            print(f"EXPORT PASS: {review['runtime_pose_count']} runtime poses; {len(review['reference_poses'])} reference poses")
            print(pack)
            print(OUTPUT / "spacing-review.json")
    except (ExportError, OSError) as error:
        print("EXPORT FAILED: " + str(error), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
