#!/usr/bin/env python3
"""Build low-poly elemental cloth variants of Iron's native wizard robes.

Input: assets/irons_spellbooks/geo/wizard_armor{,_hat}.geo.json from the
installed Iron's Spells 'n Spellbooks jar (1.21.1-3.16.3). The source bones,
animation hierarchy and native 96x96 wizard.png atlas remain compatible with
Iron's GeoArmorRenderer. This script only writes model geometry, never copies
or edits the upstream bitmap. Upstream author/source: Iron431 / Iron's Spells
'n Spellbooks, https://github.com/iron431/irons-spells-n-spellbooks .

Resized native cubes retain the source face UVs, instead of allowing box UV
coordinates to drift into other atlas regions. New cloth folds sample the
opaque cloth patch already used by the hat; trim samples its leather band.
Every addition is a small blocky fold, stole, cuff or sash, rather than plate.
The V5 accents use actual Minecraft flower and feather sprites and small
packed-ice prisms. Separate elementAccessory material bones are intercepted
by MageRobeArmorRenderer; the garment remains on the native wizard bitmap.

Run from any directory: python tools/generate_elemental_models.py
Verify tracked output: python tools/generate_elemental_models.py --check
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import json
import math
from pathlib import Path
from zipfile import ZipFile

from elemental_accessories import add_native_accessories


PROJECT = Path(__file__).resolve().parents[1]
OUTPUT = PROJECT / "src/main/resources/assets/arcanum/geo"
SOURCE_JAR = PROJECT / "local-mods/irons_spellbooks-1.21.1-3.16.3.jar"
SOURCE_HASHES = {
    "wizard_armor": "0b29ead4fe7b32f684bcc1b41e7bfa194a204c144f4bda05246562895ee42d0d",
    "wizard_armor_hat": "e8fce9c8b00d88ebdb95c8f4274890af536bec65fc229c57efe28e5e0aa6f15f",
}

# Each tuple is deliberately hand-chosen. Colors live in the school enum, while
# these differences remain visible even when a player dyes every school alike.
# hat: brim X/Z rotation, middle X/Z rotation, tip X/Z rotation, brim width,
#      middle height, tip height. hem: left/right floor, spread angle.
# shoulder: cloth fold style; collar: height; sash: placement; cuff: height.
DESIGNS = {
    "arcane": dict(hat=(-10, 0, -22, 0, -20, 0, 18, 6, 6), hem=(3.75, 3.75, 5), shoulder="paired", collar=1, sash="stole", cuff=2),
    "earth": dict(hat=(-3, 0, -9, 0, -14, 0, 19, 4, 3), hem=(5, 5, 3), shoulder="broad", collar=1, sash="wide_belt", cuff=3),
    "fire": dict(hat=(-6, 0, 4, 0, -8, 0, 16, 7, 6), hem=(3, 4, 7), shoulder="raised", collar=3, sash="split", cuff=2),
    "gravity": dict(hat=(2, 0, -34, 0, -30, 0, 19, 5, 5), hem=(2.75, 2.75, 3), shoulder="heavy", collar=2, sash="wide_belt", cuff=3),
    "holy": dict(hat=(-4, 0, 0, 0, 0, 0, 16, 7, 5), hem=(3, 3, 2), shoulder="paired", collar=3, sash="long_stole", cuff=2),
    "ice": dict(hat=(-8, 0, 10, 0, 16, 0, 17, 6, 5), hem=(4, 4, 8), shoulder="pointed", collar=3, sash="split", cuff=1),
    "lightning": dict(hat=(-5, 7, -5, 14, -14, 18, 16, 6, 5), hem=(3, 5, 6), shoulder="one_left", collar=1, sash="diagonal", cuff=1),
    "nature": dict(hat=(-4, -3, -15, -5, -20, -7, 20, 4, 4), hem=(3, 4.5, 7), shoulder="leaf_fold", collar=1, sash="side", cuff=3),
    "necromancy": dict(hat=(-1, 0, -25, 0, -38, 0, 18, 5, 4), hem=(2.5, 2.5, 3), shoulder="heavy", collar=4, sash="long_stole", cuff=2),
    "summoning": dict(hat=(-7, 0, -12, 0, -8, 0, 19, 6, 4), hem=(3.5, 3.5, 6), shoulder="broad", collar=2, sash="triple", cuff=2),
    "time": dict(hat=(-2, -4, 7, -7, -18, -9, 17, 5, 6), hem=(3.5, 5, 4), shoulder="one_right", collar=2, sash="diagonal_reverse", cuff=2),
    "void": dict(hat=(1, -5, -6, -10, -12, -15, 18, 7, 6), hem=(2.5, 3.5, 4), shoulder="back", collar=4, sash="split", cuff=1),
    "water": dict(hat=(-12, 2, -17, 3, -15, 0, 19, 5, 4), hem=(3.5, 4.5, 5), shoulder="shawl", collar=1, sash="overlap", cuff=3),
    "wind": dict(hat=(3, 4, -36, 5, -30, 4, 16, 6, 5), hem=(5, 3, 9), shoulder="one_right", collar=1, sash="scarf", cuff=1),
}


def face_uv(u: float, v: float, w: float, h: float) -> dict:
    return {"uv": [u, v], "uv_size": [w, h]}


def freeze_box_uv(cube: dict) -> None:
    """Preserve GeckoLib's box-UV rectangles before editing cube dimensions."""
    if not isinstance(cube.get("uv"), list):
        return
    u, v = cube["uv"]
    w, h, d = (math.floor(x) for x in cube["size"])
    faces = {
        "east": face_uv(u, v + d, d, h),
        "west": face_uv(u + d + w, v + d, d, h),
        "north": face_uv(u + d, v + d, w, h),
        "south": face_uv(u + d + w + d, v + d, w, h),
        "up": face_uv(u + d, v, w, d),
        "down": face_uv(u + d + w, v + d, w, -d),
    }
    # Unlike box UV, the explicit-UV baker exchanges top/bottom vertices on a
    # mirrored cube. Exchange their UV entries too to keep the native patches.
    if cube.get("mirror", False):
        faces["up"], faces["down"] = faces["down"], faces["up"]
    cube["uv"] = {key: val for key, val in faces.items() if all(val["uv_size"])}


def patch_uv(trim: bool = False) -> dict:
    # Both patches are completely opaque in the unmodified native texture.
    patch = face_uv(66, 62, 10, 2) if trim else face_uv(66, 74, 10, 4)
    return {face: copy.deepcopy(patch) for face in ("north", "south", "east", "west", "up", "down")}


def cube(origin, size, *, rotation=None, pivot=None, trim=False) -> dict:
    result = {"origin": list(origin), "size": list(size), "uv": patch_uv(trim)}
    if rotation:
        result["rotation"] = list(rotation)
        result["pivot"] = list(pivot or origin)
    return result


def add_bone(geometry: dict, name: str, parent: str, cubes: list[dict], pivot=(0, 24, 0)) -> None:
    geometry["bones"].append({"name": name, "parent": parent, "pivot": list(pivot), "cubes": cubes})


def add_sigils(geometry: dict, hat=False) -> None:
    if hat:
        name, parent, origin, size = "elementalSigilHat", "dyeHat1", [-1.5, 31, -5.6], [3, 3, 0]
    else:
        name, parent, origin, size = "elementalSigilChest", "armorBody", [-2, 18, -3.1], [4, 4, 0]
    add_bone(geometry, name, parent, [{"origin": origin, "size": size, "uv": {"north": face_uv(0, 0, 16, 16)}}])


def make_hat(source: dict, school: str, design: dict) -> dict:
    result = copy.deepcopy(source)
    geo = result["minecraft:geometry"][0]
    geo["description"]["identifier"] = f"geometry.arcanum.{school}_robe_hat"
    geo["description"]["visible_bounds_height"] = 6
    geo["description"]["visible_bounds_width"] = 3
    bones = {b["name"]: b for b in geo["bones"]}
    bx, bz, mx, mz, tx, tz, width, middle_h, tip_h = design["hat"]
    base, middle, tip = (bones[f"dyeHat{i}"] for i in (1, 2, 3))
    base["rotation"] = [bx, 0, bz]
    middle["rotation"] = [mx, 0, mz]
    tip["rotation"] = [tx, 0, tz]
    brim = base["cubes"][0]
    freeze_box_uv(brim)
    brim["size"] = [width, 0, width]
    brim["origin"] = [-width / 2, 30.5, -width / 2]
    crown = middle["cubes"][0]
    freeze_box_uv(crown)
    crown["size"][1] = middle_h
    tip["pivot"][1] = 34.5 + middle_h
    top = tip["cubes"][0]
    freeze_box_uv(top)
    top["origin"][1] = 34.5 + middle_h
    top["size"][1] = tip_h
    # A one-block cloth cuff along the crown gives the different tip proportions
    # a clean pixel silhouette without extra gems, feathers or detailed trim.
    if school in ("earth", "nature", "water"):
        add_bone(geo, "dyeHatFold", "dyeHat2", [cube([-3.25, 34.5 + middle_h - 1, -3.75], [6.5, 1, 7.5])])
    add_native_accessories(geo, school, hat=True)
    return result


def change_hems(bones: dict[str, dict], design: dict) -> None:
    left_floor, right_floor, spread = design["hem"]
    # Extend the approved native split coat gently to the ankle; keep its
    # original cloth/detail face patches and small natural flare.
    left_floor, right_floor = 2.2, 2.4
    # Native left/right outer detail cubes and their cloth masks stay aligned.
    for armor_index, dye_index, floor, angle in ((0, 1, right_floor, -spread), (1, 2, left_floor, spread)):
        for target in (bones["armorBody"]["cubes"][armor_index], bones["dyeBody"]["cubes"][dye_index]):
            freeze_box_uv(target)
            target["origin"][1] = floor
            target["size"][1] = 13.75 - floor
            target["rotation"][2] = angle


def add_collar(geo: dict, height: int) -> None:
    # Open at the front, so the cloth never hides the player's chin or face.
    folds = [cube([-4.65, 23.5, -1.8], [1, height, 4.4]),
             cube([3.65, 23.5, -1.8], [1, height, 4.4]),
             cube([-3.65, 23.5, 1.75], [7.3, height, 0.85])]
    add_bone(geo, "dyeElementalCollar", "armorBody", folds)


def add_shoulders(geo: dict, style: str) -> None:
    # Shoulder cloth attaches to the arm bones to follow normal arm motion.
    if style in ("one_left", "one_right"):
        sides = (1,) if style == "one_left" else (-1,)
    else:
        sides = (-1, 1)
    width, height, depth, tilt = {
        "paired": (4.5, 1.5, 5.2, 4), "broad": (5.5, 2, 5.6, 0),
        "raised": (4.5, 2, 5.2, 9), "heavy": (5, 3, 5.6, 0),
        "pointed": (5.5, 1, 5.2, 14), "leaf_fold": (5, 1.5, 5.6, 12),
        "one_left": (5, 2, 5.6, 6), "one_right": (5, 2, 5.6, 6),
        "back": (4.5, 1, 5.4, 0), "shawl": (5, 2.5, 5.8, 8),
    }[style]
    for side in sides:
        label = "Left" if side == 1 else "Right"
        x = 6 * side - width / 2
        add_bone(geo, f"dyeElementalMantle{label}", f"armor{label}Arm",
                 [cube([x, 22.75, -depth / 2], [width, height, depth],
                       rotation=[0, 0, side * tilt], pivot=[side * 4, 23, 0])])
    if style in ("back", "heavy", "shawl"):
        length = 8 if style == "back" else 4
        add_bone(geo, "dyeElementalBackMantle", "armorBody",
                 [cube([-4.5, 23 - length, 2.7], [9, length, 0.7],
                       rotation=[-5, 0, 0], pivot=[0, 23, 2.7])])


def add_cuffs(geo: dict, height: int) -> None:
    for side in (-1, 1):
        label = "Left" if side == 1 else "Right"
        # A simple loose sleeve fold, slightly wider than the native sleeve.
        x = side * 6 - 2.65
        add_bone(geo, f"dyeElementalCuff{label}", f"armor{label}Arm",
                 [cube([x, 11.65, -2.65], [5.3, height, 5.3])])


def add_sash(geo: dict, style: str) -> None:
    folds: list[dict] = []
    trims: list[dict] = []
    if style in ("stole", "long_stole"):
        length = 16 if style == "long_stole" else 11
        for side in (-1, 1):
            folds.append(cube([side * 2.35 - 0.65, 23 - length, -2.8], [1.3, length, 0.45]))
    elif style == "wide_belt":
        folds.append(cube([-4.6, 13, -2.7], [9.2, 2.5, 5.4]))
        trims.append(cube([-3.8, 10, -2.85], [2, 5, 0.5], trim=True))
    elif style == "split":
        for side in (-1, 1):
            folds.append(cube([side * 1.75 - 1.1, 5, -2.85], [2.2, 9, 0.5],
                              rotation=[0, 0, side * 6], pivot=[side * 1.75, 14, -2.85]))
    elif style in ("diagonal", "diagonal_reverse"):
        direction = 1 if style == "diagonal" else -1
        folds.append(cube([-0.8, 15, -2.8], [1.6, 10, 0.5],
                          rotation=[0, 0, direction * 32], pivot=[0, 20, -2.8]))
        folds.append(cube([direction * 2.8 - 0.7, 7, -2.85], [1.4, 8, 0.5]))
    elif style == "side":
        folds.append(cube([2.5, 6, -2.85], [1.5, 10, 0.5],
                          rotation=[0, 0, -8], pivot=[3.25, 16, -2.85]))
    elif style == "triple":
        for x, length in ((-3.2, 7), (-0.75, 10), (1.7, 7)):
            folds.append(cube([x, 14 - length, -2.85], [1.5, length, 0.5]))
    elif style == "overlap":
        folds.append(cube([-2.5, 5, -2.85], [3, 9, 0.5], rotation=[0, 0, 8], pivot=[-1, 14, -2.85]))
        folds.append(cube([0.5, 7, -2.9], [3, 7, 0.5], rotation=[0, 0, -6], pivot=[2, 14, -2.9]))
    elif style == "scarf":
        folds.append(cube([-3.7, 17, -2.85], [1.4, 7, 0.5]))
        folds.append(cube([2.4, 14, 2.8], [1.6, 9, 0.5], rotation=[-12, 0, -10], pivot=[3.2, 23, 2.8]))
    else:
        raise ValueError(f"Unknown sash: {style}")
    if folds:
        add_bone(geo, "dyeElementalSash", "armorBody", folds)
    if trims:
        add_bone(geo, "armorElementalSashTrim", "armorBody", trims)


def make_armor(source: dict, school: str, design: dict) -> dict:
    result = copy.deepcopy(source)
    geo = result["minecraft:geometry"][0]
    geo["description"]["identifier"] = f"geometry.arcanum.{school}_robe_armor"
    bones = {b["name"]: b for b in geo["bones"]}
    change_hems(bones, design)
    add_collar(geo, min(2, design["collar"]))
    add_shoulders(geo, design["shoulder"])
    add_cuffs(geo, design["cuff"])
    add_sash(geo, design["sash"])
    add_native_accessories(geo, school)
    return result


def validate(model: dict, source: dict) -> tuple[int, int]:
    geo = model["minecraft:geometry"][0]
    bones = geo["bones"]
    names = [bone["name"] for bone in bones]
    assert len(names) == len(set(names)), "Duplicate bone names"
    source_names = {bone["name"] for bone in source["minecraft:geometry"][0]["bones"]}
    assert source_names.issubset(names), "Native armor animation/visibility bone missing"
    assert geo["description"]["texture_width"] == geo["description"]["texture_height"] == 96
    cube_count = 0
    for bone in bones:
        if "parent" in bone:
            assert bone["parent"] in names, f"Unknown parent: {bone['name']}"
        visited = {bone["name"]}
        current = bone
        while "parent" in current:
            assert current["parent"] not in visited, f"Bone cycle: {bone['name']}"
            visited.add(current["parent"])
            current = next(item for item in bones if item["name"] == current["parent"])
        for item in bone.get("cubes", []):
            cube_count += 1
            assert all(math.isfinite(value) for value in item["origin"] + item["size"])
            assert all(value >= 0 for value in item["size"]), "Negative cube size"
            if isinstance(item["uv"], dict):
                uv_faces = item["uv"]
            else:
                frozen = copy.deepcopy(item)
                freeze_box_uv(frozen)
                uv_faces = frozen["uv"]
            for face in uv_faces.values():
                for start, size in zip(face["uv"], face["uv_size"]):
                    assert 0 <= min(start, start + size) <= max(start, start + size) <= 96, "UV outside native atlas"
    return len(bones), cube_count


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-jar", type=Path, default=SOURCE_JAR)
    parser.add_argument("--output", type=Path, default=OUTPUT)
    parser.add_argument("--check", action="store_true", help="Validate exact generated output without changing files")
    parser.add_argument("--schools", nargs="+", choices=tuple(DESIGNS), help="Generate selected schools for a focused visual review")
    args = parser.parse_args()
    sources = {}
    with ZipFile(args.source_jar) as jar:
        for name, expected in SOURCE_HASHES.items():
            data = jar.read(f"assets/irons_spellbooks/geo/{name}.geo.json")
            actual = hashlib.sha256(data).hexdigest()
            if actual != expected:
                raise ValueError(f"Upstream {name} differs from the reviewed 3.16.3 model: {actual}")
            sources[name] = json.loads(data)
    if not args.check:
        args.output.mkdir(parents=True, exist_ok=True)
    signatures = set()
    for school, design in DESIGNS.items():
        if args.schools and school not in args.schools:
            continue
        counts = []
        for suffix, factory, source_name in (("armor", make_armor, "wizard_armor"), ("hat", make_hat, "wizard_armor_hat")):
            model = factory(sources[source_name], school, design)
            counts.append(validate(model, sources[source_name]))
            data = json.dumps(model, indent=2, ensure_ascii=False) + "\n"
            target = args.output / f"{school}_robe_{suffix}.geo.json"
            if args.check:
                if not target.is_file() or target.read_text(encoding="utf-8") != data:
                    raise ValueError(f"Generated geometry is stale or missing: {target}")
            else:
                target.write_text(data, encoding="utf-8", newline="\n")
        signature = json.dumps(design, sort_keys=True)
        assert signature not in signatures, f"Repeated silhouette: {school}"
        signatures.add(signature)
        print(f"{school:11} body {counts[0][0]} bones/{counts[0][1]} cubes; hat {counts[1][0]} bones/{counts[1][1]} cubes; {design['shoulder']} mantle, {design['sash']} sash")
    selected_count = len(args.schools) if args.schools else len(DESIGNS)
    print(f"Validated {selected_count} distinct school silhouettes, {selected_count * 2} models; native bones, finite dimensions, parent hierarchy and 96x96 face UV bounds OK.")


if __name__ == "__main__":
    main()
