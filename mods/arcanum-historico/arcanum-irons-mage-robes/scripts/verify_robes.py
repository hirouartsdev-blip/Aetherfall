"""Focused resource and Iron's 3.16.3 contract checks for this source-only module."""
import json
import re
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
IRON = ROOT.parent / "arcanum-irons-core/local-mods/irons_spellbooks-1.21.1-3.16.3.jar"
failures = []

client_java = (ROOT / "src/main/java/dev/arcanum/irons/robes/MageRobesClient.java").read_text(encoding="utf-8")
if "BuildCreativeModeTabContentsEvent" in client_java or "registerCreativeTab" in client_java:
    failures.append("robes must not add a second creative-tab listener; the host registry enumeration owns tab contents")

pieces_java = (ROOT / "src/main/java/dev/arcanum/irons/robes/item/MageRobePiece.java").read_text(encoding="utf-8")
piece_paths = re.findall(r'^\s*[A-Z]+\(ArmorItem\.Type\.\w+,\s*"([a-z]+)"\)', pieces_java, re.M)
items_java = (ROOT / "src/main/java/dev/arcanum/irons/robes/item/MageRobesItems.java").read_text(encoding="utf-8")
if '"student_robe_" + piece.path()' not in items_java or 'school.path() + "_robe_" + piece.path()' not in items_java:
    failures.append("robe item registry ID construction changed; review expected student/school paths")
robe_ids = [f"student_robe_{piece}" for piece in piece_paths]

java = (ROOT / "src/main/java/dev/arcanum/irons/robes/item/MageRobeSchool.java").read_text(encoding="utf-8")
schools = re.findall(r'^\s*([A-Z]+)\("([a-z]+)",\s*"[^"]+",\s*0x([A-Fa-f0-9]+)\)', java, re.M)
if len(schools) != 14:
    failures.append(f"expected 14 school enum entries, found {len(schools)}")
robe_ids += [f"{school}_robe_{piece}" for _, school, _ in schools for piece in piece_paths]
if len(robe_ids) != 60 or len(set(robe_ids)) != 60:
    failures.append(f"expected 60 unique item IDs from 14 schools + 4 student pieces, found {len(robe_ids)} IDs/{len(set(robe_ids))} unique")
if "student_robe_hat" not in robe_ids or "ice_robe_hat" not in robe_ids:
    failures.append("expected the student wizard hat and ice-school hat IDs")
tree_dir = ROOT.parent / "arcanum-visual-bridge/src/main/resources/data/arcanum_visual_bridge/skills"
if not tree_dir.exists():
    failures.append(f"live skill tree source not found: {tree_dir}")
else:
    roots = {p.stem.removeprefix("school_").removesuffix("_root"): p for p in tree_dir.glob("school_*_root.json")}
    if set(roots) != {school for _, school, _ in schools}:
        failures.append("MageRobeSchool paths do not match the live school root IDs")
    for _, school, tint in schools:
        path = roots.get(school)
        if path:
            actual = str(json.loads(path.read_text(encoding="utf-8")).get("titleColor", "")).upper().removeprefix("#")
            if actual != tint.upper():
                failures.append(f"default tint for {school} differs from skill root titleColor ({actual} != {tint})")

json_files = list(RES.rglob("*.json"))
for path in json_files:
    try:
        json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:
        failures.append(f"invalid JSON {path.relative_to(ROOT)}: {exc}")

recipe_dir = RES / "data/arcanum/recipe"
expected_recipes = {"robe_layer_dye.json", "wizard_robe_conversion.json"}
actual_recipes = {p.name for p in recipe_dir.glob("*.json")} if recipe_dir.exists() else set()
if actual_recipes != expected_recipes:
    failures.append(f"recipe files must be under data/arcanum/recipe/: {sorted(actual_recipes)}")
if (RES / "data/arcanum/recipes").exists():
    failures.append("Minecraft 1.21.1 recipe resources belong under singular data/arcanum/recipe/")

models = RES / "assets/arcanum/models/item"
lang_en = json.loads((RES / "assets/arcanum/lang/en_us.json").read_text(encoding="utf-8"))
lang_pt = json.loads((RES / "assets/arcanum/lang/pt_br.json").read_text(encoding="utf-8"))
pieces = {
    "hat": "wizard_helmet_hat",
    "chestplate": "wizard_chestplate",
    "leggings": "wizard_leggings",
    "boots": "wizard_boots",
}
for _, school, _ in schools:
    for piece in pieces:
        item = f"{school}_robe_{piece}"
        path = models / f"{item}.json"
        if not path.exists():
            failures.append(f"missing item model {path.relative_to(ROOT)}")
        elif json.loads(path.read_text(encoding="utf-8")).get("parent") != f"arcanum:item/mage_robe_{piece}":
            failures.append(f"wrong parent for {item}")
        key = f"item.arcanum.{item}"
        if key not in lang_en or key not in lang_pt:
            failures.append(f"missing bilingual label {key}")
school_models = [p for p in models.glob("*.json") if any(p.stem.startswith(f"{school}_robe_") for _, school, _ in schools)]
if len(school_models) != 56:
    failures.append("expected exactly 56 school item models")
for piece, native_name in pieces.items():
    shared = json.loads((models / f"mage_robe_{piece}.json").read_text(encoding="utf-8"))
    textures = shared.get("textures", {})
    if textures.get("layer0") != f"irons_spellbooks:item/{native_name}" or textures.get("layer1") != f"irons_spellbooks:item/{native_name}_overlay":
        failures.append(f"wrong native Iron's icon textures in mage_robe_{piece}.json")
    item = f"student_robe_{piece}"
    path = models / f"{item}.json"
    if not path.exists() or json.loads(path.read_text(encoding="utf-8")).get("parent") != f"arcanum:item/mage_robe_{piece}":
        failures.append(f"missing or incorrect white student model {item}")
    key = f"item.arcanum.{item}"
    if key not in lang_en or key not in lang_pt:
        failures.append(f"missing bilingual label {key}")
if any(p.relative_to(RES).parts[:2] == ("assets", "irons_spellbooks") for p in RES.rglob("*")):
    failures.append("Iron's assets must be referenced, not copied")

if not IRON.exists():
    failures.append(f"Iron's 3.16.3 JAR not found: {IRON}")
else:
    with zipfile.ZipFile(IRON) as jar:
        names = set(jar.namelist())
        required = [
            "assets/irons_spellbooks/models/item/wizard_helmet_hat.json",
            "assets/irons_spellbooks/models/item/wizard_chestplate.json",
            "assets/irons_spellbooks/models/item/wizard_leggings.json",
            "assets/irons_spellbooks/models/item/wizard_boots.json",
            "assets/irons_spellbooks/textures/item/wizard_helmet_hat.png",
            "assets/irons_spellbooks/textures/item/wizard_helmet_hat_overlay.png",
            "assets/irons_spellbooks/textures/item/wizard_chestplate.png",
            "assets/irons_spellbooks/textures/item/wizard_chestplate_overlay.png",
            "assets/irons_spellbooks/textures/item/wizard_leggings.png",
            "assets/irons_spellbooks/textures/item/wizard_leggings_overlay.png",
            "assets/irons_spellbooks/textures/item/wizard_boots.png",
            "assets/irons_spellbooks/textures/item/wizard_boots_overlay.png",
            "assets/irons_spellbooks/geo/wizard_armor.geo.json",
            "assets/irons_spellbooks/geo/wizard_armor_hat.geo.json",
            "assets/irons_spellbooks/textures/models/armor/wizard.png",
            "io/redspace/ironsspellbooks/item/armor/WizardArmorItem.class",
            "io/redspace/ironsspellbooks/entity/armor/DyeableArmorRenderer.class",
            "io/redspace/ironsspellbooks/entity/armor/GenericArmorModel.class",
        ]
        for name in required:
            if name not in names:
                failures.append(f"missing Iron's native resource/class: {name}")
        geometries = {
            "assets/irons_spellbooks/geo/wizard_armor.geo.json": {"dyeBody", "dyeHead", "dyeRightArm", "dyeLeftArm", "dyeLeftLeg", "dyeRightLeg", "dyeArmorLeggingTorsoLayer", "armorBody"},
            "assets/irons_spellbooks/geo/wizard_armor_hat.geo.json": {"dyeHat1", "dyeHat2", "dyeHat3", "belt"},
        }
        for path, expected in geometries.items():
            if path not in names:
                continue
            root = json.loads(jar.read(path))
            bones = {bone["name"] for geo in root["minecraft:geometry"] for bone in geo["bones"]}
            for bone in expected - bones:
                failures.append(f"native geometry {path} lacks expected bone {bone}")

if failures:
    raise SystemExit("FAILED:\n- " + "\n- ".join(failures))
print(f"PASS: {len(schools)} schools, {len(robe_ids)} unique robe IDs, no duplicate creative-tab listener, 56 school models plus 4 white student models, {len(json_files)} valid JSON files, Iron's 3.16.3 item/mesh/texture references and tint masks.")
