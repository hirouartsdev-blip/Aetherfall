"""Audit the 14 equipped elemental robe sets and all their shipped resources.

Exit 0 only when the expected 56 item models, 56 attunement recipes, 56 recipe
unlocks, 28 geometry resources, 14 badge atlases and 14 inventory badges pass.
This static resource check complements the Java behavioral acceptance checks.
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import re
import sys
import zipfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
RESOURCES = ROOT / "src/main/resources"
ASSETS = RESOURCES / "assets/arcanum"
SCHOOLS = ("arcane", "earth", "fire", "gravity", "holy", "ice", "lightning",
           "nature", "necromancy", "summoning", "time", "void", "water", "wind")
PIECES = ("hat", "chestplate", "leggings", "boots")
CONCEPT_SCHOOLS = ("nature", "ice", "wind")
ERRORS: list[str] = []
CHECKS = 0
ACCESSORY_MATERIALS = {}
ACCESSORY_BONES = {school: [] for school in SCHOOLS}
GEOMETRY_CUBES = {}
CONCEPT_BONES = {school: [] for school in CONCEPT_SCHOOLS}


def check(condition: bool, message: str):
    global CHECKS
    CHECKS += 1
    if not condition:
        ERRORS.append(message)


def read_json(path: Path):
    check(path.is_file(), f"Missing JSON: {path.relative_to(ROOT)}")
    if not path.is_file():
        return None
    try:
        return json.loads(path.read_text(encoding="utf-8-sig"))
    except (UnicodeError, json.JSONDecodeError) as exc:
        check(False, f"Invalid JSON {path.relative_to(ROOT)}: {exc}")
        return None


def resource_path(identifier: str, folder: str, suffix: str):
    namespace, name = identifier.split(":", 1) if ":" in identifier else ("minecraft", identifier)
    return RESOURCES / "assets" / namespace / folder / (name + suffix)


def dependency_assets():
    resource = ROOT.parent / "references/irons-spells-n-spellbooks-1.21/src/main/resources/assets/irons_spellbooks"
    names = {str(path.relative_to(resource)).replace("\\", "/") for path in resource.rglob("*") if path.is_file()}
    jar_names = set()
    jars = sorted((ROOT / "local-mods").glob("irons_spellbooks*.jar")) or sorted((ROOT.parent / "arcanum-irons-core/local-mods").glob("irons_spellbooks*.jar"))
    if jars:
        with zipfile.ZipFile(jars[-1]) as archive:
            prefix = "assets/irons_spellbooks/"
            jar_names = {name[len(prefix):] for name in archive.namelist() if name.startswith(prefix)}
    return names | jar_names


def minecraft_resource_jar():
    cache = Path.home() / ".gradle/caches"
    candidates = [cache / "neoformruntime/artifacts/minecraft_1.21.1_client.jar",
                  cache / "fabric-loom/1.21.1/minecraft-client.jar",
                  cache / "fabric-loom/1.21.1/neoforge/21.1.201/client-extra.jar"]
    candidates.extend((ROOT / "build/moddev/artifacts").glob("*-client-extra-aka-minecraft-resources.jar"))
    for path in candidates:
        if path.is_file():
            with zipfile.ZipFile(path) as archive:
                if "assets/minecraft/textures/block/white_wool.png" in archive.namelist():
                    return path
    return None


def check_accessory_materials():
    global ACCESSORY_MATERIALS
    path = ASSETS / "robe_accessory_materials.json"
    data = read_json(path)
    if data is None:
        return
    check(isinstance(data, dict) and bool(data), "Accessory materials must be a nonempty mapping")
    if not isinstance(data, dict):
        return
    ACCESSORY_MATERIALS = data
    jar = minecraft_resource_jar()
    check(jar is not None, "External Minecraft 1.21.1 texture resources could not be found")
    if not jar:
        return
    with zipfile.ZipFile(jar) as archive:
        names = set(archive.namelist())
        for name, material in data.items():
            check(bool(re.fullmatch(r"[a-z_]+", name)), f"Invalid accessory material identifier: {name}")
            check(set(material) == {"texture", "tint", "dyeable"}, f"Invalid accessory material fields: {name}")
            texture = material.get("texture", "")
            check(bool(re.fullmatch(r"minecraft:textures/(block|item)/[a-z0-9_]+\.png", texture)),
                  f"Accessory texture must reference an external vanilla PNG: {name}")
            tint = material.get("tint", "")
            check((isinstance(tint, str) and bool(re.fullmatch(r"#?[a-fA-F0-9]{6}", tint))) or
                  (isinstance(tint, int) and 0 <= tint <= 0xFFFFFF), f"Invalid accessory RGB tint: {name}")
            check(isinstance(material.get("dyeable"), bool), f"Accessory dyeable flag must be boolean: {name}")
            resource = "assets/" + texture.replace(":", "/", 1)
            check(resource in names, f"Unresolved external vanilla accessory texture: {texture}")
            if resource in names:
                try:
                    png = Image.open(io.BytesIO(archive.read(resource)))
                    check(png.format == "PNG" and png.width > 0 and png.height > 0,
                          f"Invalid vanilla accessory PNG: {texture}")
                except Exception as exc:
                    check(False, f"Cannot decode accessory PNG {texture}: {exc}")


def check_item_model(identifier: str, native_assets: set[str], chain=()):
    check(identifier not in chain, f"Cyclic item model chain: {' -> '.join(chain + (identifier,))}")
    if identifier in chain:
        return
    namespace, name = identifier.split(":", 1)
    if namespace == "minecraft":
        check(name in ("item/generated", "item/handheld"), f"Unexpected vanilla model terminal: {identifier}")
        return
    if namespace == "irons_spellbooks":
        check(f"models/{name}.json" in native_assets, f"Missing native parent model: {identifier}")
        return
    check(namespace == "arcanum", f"Unexpected model namespace: {identifier}")
    path = resource_path(identifier, "models", ".json")
    model = read_json(path)
    if model is None:
        return
    parent = model.get("parent")
    check(bool(parent), f"Item model has no parent: {path.relative_to(ROOT)}")
    if parent:
        if ":" not in parent:
            parent = "minecraft:" + parent
        check_item_model(parent, native_assets, chain + (identifier,))
    for override in model.get("overrides", []):
        target = override.get("model")
        check(bool(target), f"Missing model override target: {identifier}")
        if target:
            check_item_model(target, native_assets, chain + (identifier,))
    for layer, texture in model.get("textures", {}).items():
        if texture.startswith("#"):
            continue
        namespace, name = texture.split(":", 1) if ":" in texture else ("minecraft", texture)
        if namespace == "irons_spellbooks":
            check(f"textures/{name}.png" in native_assets, f"Missing Iron item texture: {texture}")
        elif namespace == "arcanum":
            check(resource_path(texture, "textures", ".png").is_file(), f"Missing local item texture: {texture}")
        else:
            check(namespace == "minecraft", f"Unexpected item texture namespace: {texture}")


def check_geometry(school: str, kind: str):
    path = ASSETS / "geo" / f"{school}_robe_{kind}.geo.json"
    data = read_json(path)
    if data is None:
        return None, None
    check(data.get("format_version") == "1.12.0", f"Unexpected geometry format: {path.name}")
    geos = data.get("minecraft:geometry", [])
    check(len(geos) == 1, f"Expected one geometry: {path.name}")
    if not geos:
        return None, None
    geo = geos[0]
    description = geo.get("description", {})
    width, height = description.get("texture_width"), description.get("texture_height")
    expected_size = (128, 128) if school in CONCEPT_SCHOOLS else (96, 96)
    check((width, height) == expected_size, f"Expected {expected_size} atlas dimensions: {path.name}")
    prefix = "concept_" if school in CONCEPT_SCHOOLS else ""
    check(description.get("identifier") == f"geometry.arcanum.{prefix}{school}_robe_{kind}",
          f"Geometry identifier does not identify the school: {path.name}")
    bones = geo.get("bones", [])
    names = [bone.get("name") for bone in bones]
    check(len(names) == len(set(names)), f"Duplicate bone names: {path.name}")
    parents = {bone["name"]: bone.get("parent") for bone in bones if "name" in bone}
    cube_count = 0
    for bone in bones:
        name = bone.get("name")
        parent = bone.get("parent")
        if name.startswith("concept."):
            parts = name.split(".", 3)
            check(school in CONCEPT_SCHOOLS, f"Unapproved concept geometry in legacy school: {school}/{name}")
            check(len(parts) == 4 and parts[1] in ("cloth", "trim", "accessory", "fixed")
                  and parts[2] in ("cloth", "detail") and bool(parts[3]), f"Invalid concept texture channel: {name}")
            if school in CONCEPT_BONES:
                CONCEPT_BONES[school].append(name)
            if len(parts) == 4 and parts[1] in ("accessory", "fixed"):
                ACCESSORY_BONES[school].append(name)
            check(bool(bone.get("cubes")), f"Concept bone has no geometry: {path.name}/{name}")
        elif school in CONCEPT_SCHOOLS:
            check(not bone.get("cubes"), f"Legacy native cubes remain under a concept atlas: {path.name}/{name}")
        if name.startswith("elementAccessory."):
            parts = name.split(".")
            check(len(parts) >= 3 and bool(parts[-1]), f"Invalid accessory bone naming: {path.name}/{name}")
            if len(parts) >= 3:
                check(parts[1] in ACCESSORY_MATERIALS, f"Unknown accessory material {parts[1]}: {path.name}/{name}")
                ACCESSORY_BONES[school].append(name)
            check(bool(bone.get("cubes")), f"Accessory bone has no geometry: {path.name}/{name}")
        check(parent is None or parent in names, f"Missing parent {parent} for {name}: {path.name}")
        visited = set()
        current = name
        while current:
            check(current not in visited, f"Cyclic bone hierarchy at {current}: {path.name}")
            if current in visited:
                break
            visited.add(current)
            current = parents.get(current)
        for vector in ("pivot", "rotation"):
            if vector in bone:
                check(len(bone[vector]) == 3 and all(isinstance(v, (int, float)) for v in bone[vector]),
                      f"Invalid bone {vector}: {path.name}/{name}")
        for index, cube in enumerate(bone.get("cubes", [])):
            cube_count += 1
            location = f"{path.name}/{name}/cube {index}"
            size = cube.get("size", [])
            check(len(size) == 3 and all(isinstance(v, (int, float)) and v >= 0 for v in size),
                  f"Invalid cube dimensions: {location}")
            check(len(cube.get("origin", [])) == 3, f"Invalid cube origin: {location}")
            uv = cube.get("uv")
            if school in CONCEPT_SCHOOLS and len(size) == 3 and size[2] == 0:
                check(isinstance(uv, dict) and set(uv) == {"north"},
                      f"NoCull concept cutouts require one north face to avoid mirrored coplanar duplication: {location}")
            if isinstance(uv, list) and len(uv) == 2 and len(size) == 3:
                u, v = uv
                w, h, d = size
                check(0 <= u <= width and 0 <= v <= height and u + 2 * (w + d) <= width + 1e-5
                      and v + d + h <= height + 1e-5, f"Box UV exceeds texture bounds: {location}")
            elif isinstance(uv, dict):
                for face, value in uv.items():
                    check(face in ("north", "south", "east", "west", "up", "down"),
                          f"Invalid UV face {face}: {location}")
                    coords, extent = value.get("uv", []), value.get("uv_size", [])
                    check(len(coords) == 2 and len(extent) == 2, f"Missing explicit face UV: {location}/{face}")
                    if len(coords) == len(extent) == 2:
                        u, v = coords
                        du, dv = extent
                        check(min(u, u + du) >= -1e-5 and max(u, u + du) <= width + 1e-5
                              and min(v, v + dv) >= -1e-5 and max(v, v + dv) <= height + 1e-5,
                              f"Face UV exceeds texture bounds: {location}/{face}")
            else:
                check(False, f"Missing or invalid cube UV: {location}")
    check(cube_count > 3, f"Incomplete geometry: {path.name}")
    GEOMETRY_CUBES[path.name] = cube_count
    badge = "elementalSigilHat" if kind == "hat" else "elementalSigilChest"
    if badge in names:
        badge_bone = next(bone for bone in bones if bone["name"] == badge)
        if badge_bone.get("cubes"):
            uv = badge_bone["cubes"][0].get("uv", {})
            check(isinstance(uv, dict) and uv.get("north") == {"uv": [0, 0], "uv_size": [16, 16]},
                  f"Badge UV must use the atlas top-left 16×16: {path.name}")
        else:
            check(any(name.startswith(("elementAccessory.", "concept.")) for name in names),
                  f"Empty badge geometry must be replaced by sculpted accessories: {path.name}")
    digest = hashlib.sha256(json.dumps(bones, sort_keys=True).encode()).hexdigest()
    return description.get("identifier"), digest


def check_png(path: Path, size: tuple[int, int], badge_atlas=False, allow_empty=False):
    check(path.is_file(), f"Missing PNG: {path.relative_to(ROOT)}")
    if not path.is_file():
        return None
    try:
        image = Image.open(path)
        check(image.format == "PNG", f"Resource is not a PNG: {path.name}")
        check(image.size == size, f"Incorrect PNG dimensions {image.size}; expected {size}: {path.name}")
        check(image.mode == "RGBA", f"Expected RGBA transparency: {path.name}")
        rgba = image.convert("RGBA")
        alpha = rgba.getchannel("A")
        low, high = alpha.getextrema()
        check(low == 0 and (allow_empty or high >= 128), f"PNG must contain visible and transparent pixels: {path.name}")
        if badge_atlas and image.size == size:
            check(alpha.getbbox() is not None and alpha.getbbox()[2] <= 16 and alpha.getbbox()[3] <= 16,
                  f"Badge pixels exceed the top-left 16×16 area: {path.name}")
        return hashlib.sha256(rgba.tobytes()).hexdigest()
    except Exception as exc:
        check(False, f"Cannot decode PNG {path.name}: {exc}")
        return None


def file_hash(path: Path):
    return hashlib.sha256(path.read_bytes()).hexdigest() if path.is_file() else None


def check_concept_atlases():
    folder = ASSETS / "textures/models/armor/concept"
    for base in ("cloth", "details"):
        color_path, gray_path = folder / (base + ".png"), folder / (base + "_gray.png")
        check(color_path.is_file() and gray_path.is_file(), f"Missing concept atlas pair: {base}")
        if not color_path.is_file() or not gray_path.is_file():
            continue
        color, gray = Image.open(color_path), Image.open(gray_path)
        for name, image in ((base, color), (base + "_gray", gray)):
            check(image.format == "PNG" and image.mode == "RGBA" and image.size == (128, 128),
                  f"Concept atlas must be a 128×128 RGBA PNG: {name}")
        check(color.getchannel("A").tobytes() == gray.getchannel("A").tobytes(),
              f"Dye companion must preserve the exact concept cutout silhouette: {base}")
        check(all(r == g == b for r, g, b, a in gray.get_flattened_data()),
              f"Dye companion must be neutral grayscale: {base}")
        low, high = color.getchannel("A").getextrema()
        check(high >= 128 and (base != "details" or low == 0), f"Concept atlas has no required visible/cutout pixels: {base}")


def native_texture_bytes():
    resource = "assets/irons_spellbooks/textures/models/armor/wizard.png"
    for jar in sorted((ROOT / "local-mods").glob("irons_spellbooks*.jar")):
        with zipfile.ZipFile(jar) as archive:
            if resource in archive.namelist():
                return archive.read(resource)
    local = ROOT.parent / "references/irons-spells-n-spellbooks-1.21/src/main/resources" / resource
    if local.is_file():
        return local.read_bytes()
    for jar in sorted((ROOT.parent / "arcanum-irons-core/local-mods").glob("irons_spellbooks*.jar")):
        with zipfile.ZipFile(jar) as archive:
            if resource in archive.namelist():
                return archive.read(resource)
    return None


def check_icon_provenance():
    path = ROOT / "inspection/elemental-robes-v6/item-icon-render-manifest.json"
    manifest = read_json(path)
    if manifest is None:
        return
    expected = {f"assets/arcanum/geo/{school}_robe_{kind}.geo.json"
                for school in SCHOOLS for kind in ("armor", "hat")}
    recorded = manifest.get("geometry_hashes", {})
    check(set(recorded) == expected, "Item icon manifest must record all 28 source geometries")
    for resource in expected:
        check(recorded.get(resource) == file_hash(RESOURCES / resource), f"Inventory icon source geometry is stale: {resource}")
    native = native_texture_bytes()
    check(native is not None and manifest.get("garment_texture_sha256") == hashlib.sha256(native or b"").hexdigest(),
          "Inventory icons were rendered from a different native Iron texture")
    check(manifest.get("materials_sha256") == file_hash(ASSETS / "robe_accessory_materials.json"),
          "Inventory accessory colors differ from the current material definitions")
    atlas_hashes = manifest.get("concept_atlas_hashes", {})
    for filename in ("cloth.png", "details.png", "cloth_gray.png", "details_gray.png"):
        resource = "assets/arcanum/textures/models/armor/concept/" + filename
        check(atlas_hashes.get(resource, atlas_hashes.get(filename)) == file_hash(RESOURCES / resource),
              f"Inventory concept atlas is stale: {filename}")
    source = (ROOT / "src/main/java/dev/arcanum/irons/robes/item/MageRobeSchool.java").read_text(encoding="utf-8")
    mains = {school: tint.upper().zfill(6) for school, tint in
             re.findall(r'\w+\("([^"\n]+)",\s*"[^"\n]+",\s*0x([\da-fA-F]+)', source)}
    switch = re.search(r'public\s+int\s+detailTint\(\)\s*\{(.*?)\n\s*\}', source, re.DOTALL)
    details = {name.lower(): tint.upper().zfill(6) for name, tint in
               re.findall(r'case\s+(\w+)\s*->\s*0x([\da-fA-F]+)', switch.group(1) if switch else "")}
    tints = {s: {"main": mains.get(s), "detail": details.get(s)} for s in SCHOOLS}
    check(manifest.get("school_tints") == tints, "Inventory icon catalog preview palette differs from the current school colors")
    items = manifest.get("items", {})
    check(set(items) == {f"{s}_robe_{p}" for s in SCHOOLS for p in PIECES}, "Inventory icon manifest must record all 56 pieces")
    for school in SCHOOLS:
        for piece in PIECES:
            item = f"{school}_robe_{piece}"
            data = items.get(item, {})
            check(data.get("slot") == piece and data.get("face_count", 0) > 0, f"Inventory icon has no actual slot geometry: {item}")
            check(data.get("layer_occlusion_mismatches") == 0, f"Inventory icon layers fail to reproduce geometry occlusion: {item}")
            textures = data.get("textures", {})
            kinds = ("cloth", "detail", "fixed", "accessories", "accessories_dyed") + (("cloth_dyed", "detail_dyed") if school in CONCEPT_SCHOOLS else ())
            for kind in kinds:
                png = ASSETS / "textures/item/robes" / f"{school}_{piece}_{kind}.png"
                check(textures.get(kind) == file_hash(png), f"Inventory icon PNG differs from its verified render: {png.name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--report", type=Path, default=ROOT / "inspection/elemental-robes/resource-verification.json")
    args = parser.parse_args()
    native = dependency_assets()
    check_accessory_materials()
    check_concept_atlases()
    check("textures/models/armor/wizard.png" in native, "External native wizard.png could not be resolved")
    native_bytes = native_texture_bytes()
    check(native_bytes is not None, "Missing original external wizard texture for the robes")
    if native_bytes:
        atlas = Image.open(io.BytesIO(native_bytes))
        check(atlas.format == "PNG" and atlas.size == (96, 96) and atlas.mode == "RGBA",
              "Native wizard texture must be a 96×96 RGBA PNG")
        check(atlas.getchannel("A").getextrema() == (0, 255), "Native cloth/detail masks must retain transparency")
    model_source = (ROOT / "src/main/java/dev/arcanum/irons/robes/client/ElementalRobeModel.java").read_text(encoding="utf-8")
    check('super("irons_spellbooks", "wizard")' in model_source and "elemental_tailoring.png" not in model_source,
          "Elemental model must retain the native Iron wizard texture binding")
    languages = {locale: read_json(ASSETS / "lang" / (locale + ".json")) or {} for locale in ("pt_br", "en_us")}
    identifiers, geo_hashes = [], {"armor": [], "hat": []}
    badge_hashes, item_badge_hashes = [], []
    for school in SCHOOLS:
        for kind in ("armor", "hat"):
            identifier, digest = check_geometry(school, kind)
            if identifier:
                identifiers.append(identifier)
            if digest:
                geo_hashes[kind].append(digest)
        badge_hashes.append(check_png(ASSETS / "textures/models/armor/sigils" / (school + ".png"), (96, 96), True))
        item_badge_hashes.append(check_png(ASSETS / "textures/item" / ("elemental_" + school + "_sigil.png"), (16, 16)))
        for piece in PIECES:
            item = f"{school}_robe_{piece}"
            recipe_id = f"arcanum:elemental_{item}"
            model_id = "arcanum:item/" + item
            check_item_model(model_id, native)
            model = read_json(ASSETS / "models/item" / (item + ".json"))
            if model:
                expected = {"layer" + str(index): f"arcanum:item/robes/{school}_{piece}_{kind}"
                            for index, kind in enumerate(("cloth", "detail", "fixed", "accessories"))}
                check(model.get("textures") == expected, f"Wrong four-layer geometry inventory textures: {item}")
                masks = range(1, 8) if school in CONCEPT_SCHOOLS else (4,)
                overrides = []
                for mask in masks:
                    suffix = "_accessory_dyed" if mask == 4 else f"_dyed_{mask}"
                    predicate = {f"arcanum:{channel}_dyed": 1 for bit, channel in
                                 ((1, "main"), (2, "detail"), (4, "accessory")) if mask & bit}
                    overrides.append({"predicate": predicate, "model": f"arcanum:item/{item}{suffix}"})
                    dyed = read_json(ASSETS / "models/item" / (item + suffix + ".json"))
                    if dyed:
                        expected_dyed = expected.copy()
                        for bit, layer, kind in ((1, "layer0", "cloth"), (2, "layer1", "detail"), (4, "layer3", "accessories")):
                            if mask & bit:
                                expected_dyed[layer] = f"arcanum:item/robes/{school}_{piece}_{kind}_dyed"
                        check(dyed.get("textures") == expected_dyed, f"Wrong concept dye texture combination {mask}: {item}")
                        check(not dyed.get("overrides"), f"Dye variant must be terminal: {item}{suffix}")
                check(model.get("overrides") == overrides, f"Wrong dye override mapping/order: {item}")
                visible = False
                kinds = ("cloth", "detail", "fixed", "accessories", "accessories_dyed") + (("cloth_dyed", "detail_dyed") if school in CONCEPT_SCHOOLS else ())
                for kind in kinds:
                    path = ASSETS / "textures/item/robes" / f"{school}_{piece}_{kind}.png"
                    check_png(path, (32, 32), allow_empty=True)
                    if path.is_file() and kind != "accessories_dyed":
                        visible |= Image.open(path).convert("RGBA").getchannel("A").getextrema()[1] >= 128
                check(visible, f"Inventory item has no visible geometry across its four layers: {item}")
            check_png(ASSETS / "textures/item" / f"elemental_{school}_{piece}_seal.png", (16, 16))
            recipe = read_json(RESOURCES / "data/arcanum/recipe" / (f"elemental_{item}.json"))
            if recipe:
                check(recipe.get("type") == "arcanum:elemental_robe_attunement", f"Wrong recipe type: {item}")
                check(recipe.get("category") == "equipment", f"Wrong recipe category: {item}")
                check(recipe.get("school") == school and recipe.get("piece") == piece, f"Wrong attunement mapping: {item}")
            advancement = read_json(RESOURCES / "data/arcanum/advancement/recipes/elemental_robes" / f"{school}_{piece}.json")
            if advancement:
                criteria = advancement.get("criteria", {})
                check(criteria.get("has_student", {}).get("conditions", {}).get("items") ==
                      [{"items": f"arcanum:student_robe_{piece}"}], f"Wrong recipe-unlock source item: {item}")
                check(criteria.get("has_the_recipe", {}).get("conditions", {}).get("recipe") == recipe_id,
                      f"Wrong recipe-unlock criterion: {item}")
                check(advancement.get("rewards", {}).get("recipes") == [recipe_id], f"Wrong recipe reward: {item}")
                check(advancement.get("requirements") == [["has_student", "has_the_recipe"]], f"Wrong recipe unlock OR: {item}")
            for locale, language in languages.items():
                check(bool(language.get("item.arcanum." + item)), f"Missing {locale} item name: {item}")
                check(bool(language.get("tooltip.arcanum.elemental_robe." + school)), f"Missing {locale} elemental tooltip: {school}")
    check(len(identifiers) == len(set(identifiers)) == 28, "Geometry identifiers must be unique across all 28 resources")
    for kind, hashes in geo_hashes.items():
        check(len(hashes) == len(set(hashes)) == 14, f"Each elemental {kind} geometry must be distinct")
    for school, bones in ACCESSORY_BONES.items():
        check(bool(bones), f"Elemental set has no actual accessory geometry: {school}")
        total_cubes = sum(GEOMETRY_CUBES.get(f"{school}_robe_{kind}.geo.json", 0) for kind in ("armor", "hat"))
        if school not in CONCEPT_SCHOOLS:
            check(total_cubes <= 90, f"Legacy robe contains the rejected dense geometry ({total_cubes} cubes): {school}")
        else:
            check(bool(CONCEPT_BONES[school]), f"Approved concept school has no concept geometry: {school}")
    check(None not in badge_hashes and len(set(badge_hashes)) == 14, "All 14 equipped elemental badges must be distinct")
    check(None not in item_badge_hashes and len(set(item_badge_hashes)) == 14, "All 14 inventory elemental badges must be distinct")
    check(len(list((ASSETS / "geo").glob("*_robe_armor.geo.json"))) == 14, "Expected exactly 14 robe armor geometries")
    check(len(list((ASSETS / "geo").glob("*_robe_hat.geo.json"))) == 14, "Expected exactly 14 robe hat geometries")
    check(len(list((RESOURCES / "data/arcanum/recipe").glob("elemental_*_robe_*.json"))) == 56, "Expected exactly 56 elemental recipes")
    check(len(list((RESOURCES / "data/arcanum/advancement/recipes/elemental_robes").glob("*.json"))) == 56,
          "Expected exactly 56 elemental recipe unlocks")
    check(len(list((ASSETS / "textures/item/robes").glob("*.png"))) == 304, "Expected exactly 304 inventory geometry layer PNGs")
    check(len(list((ASSETS / "models/item").glob("*_robe_*_accessory_dyed.json"))) == 56,
          "Expected exactly 56 inventory accessory-dye model variants")
    check(sum(1 for p in (ASSETS / "models/item").glob("*_robe_*_dyed_*.json")) == 72,
          "Expected exactly 72 additional concept dye-combination model variants")
    check(not (RESOURCES / "assets/irons_spellbooks").exists(), "Iron dependency resources must remain external")
    check(not (RESOURCES / "assets/minecraft").exists(), "Vanilla dependency textures must remain external")
    check(not list(RESOURCES.rglob("*.jar")), "No dependency JAR may be embedded into resources")
    check(not (ASSETS / "textures/models/armor/wizard.png").exists(), "The original Iron wizard texture must remain external")
    check_icon_provenance()
    # Inspect constants used by Java item registration; none of the fourteen schools may silently disappear.
    source = (ROOT / "src/main/java/dev/arcanum/irons/robes/item/MageRobeSchool.java").read_text(encoding="utf-8")
    enum_schools = re.findall(r'\w+\("([^"\n]+)",\s*"[^"\n]+",\s*0x', source)
    check(tuple(enum_schools) == SCHOOLS, "Java school enumeration differs from the 14 exported sets")
    report = {"ok": not ERRORS, "checks": CHECKS, "errors": ERRORS,
              "counts": {"schools": 14, "pieces": 56, "geometries": 28, "attunement_recipes": 56,
                         "recipe_unlocks": 56, "equipped_badge_atlases": 14, "inventory_badges": 14},
              "inventory_geometry": {"normal_item_models": 56, "accessory_dye_variants": 56,
                                     "concept_dye_combinations": 72, "layer_pngs": 304, "resolution": [32, 32]},
              "accessories": {"materials": len(ACCESSORY_MATERIALS),
                              "bone_count": sum(map(len, ACCESSORY_BONES.values())),
                              "bones_per_school": {s: len(b) for s, b in ACCESSORY_BONES.items()}},
              "geometry_cube_counts": GEOMETRY_CUBES,
              "concept_geometry": {s: len(names) for s, names in CONCEPT_BONES.items()},
              "concept_atlases": ["cloth.png", "details.png", "cloth_gray.png", "details_gray.png"],
              "cloth_texture": "irons_spellbooks:textures/models/armor/wizard.png",
              "scope": "Static coverage, model chains, dependency references, UV bounds, hierarchy, alpha, recipe unlocks and real accessory material geometry."}
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False))
    return 0 if not ERRORS else 1


if __name__ == "__main__":
    sys.exit(main())
