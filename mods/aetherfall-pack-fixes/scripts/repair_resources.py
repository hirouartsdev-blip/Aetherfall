"""Create narrow resource repairs from the user's installed, audited originals."""
from copy import deepcopy
import hashlib
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PROFILE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")
OUT = ROOT / "src/main/resources"
receipts = []


def sha(value):
    return hashlib.sha256(value).hexdigest()


def read(jar, resource):
    with zipfile.ZipFile(PROFILE / "mods" / jar) as z:
        return z.read(resource)


def emit(jar, source, destination, data, details):
    path = OUT / destination
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    receipts.append({"source_jar": jar, "source_resource": source, "resource": destination,
                     "original_sha256": sha(read(jar, source)), "patched_sha256": sha(data), **details})


def broken_vector(node):
    if isinstance(node, dict):
        return node.get("vector") == ["linear", "linear", "linear"] or any(broken_vector(x) for x in node.values())
    return isinstance(node, list) and any(broken_vector(x) for x in node)


def canonical(document):
    return (json.dumps(document, ensure_ascii=False, indent=2) + "\n").encode("utf-8")


def animations():
    jar = "Choups Drakvyrn Mod (v3.0.4) for 1.21.1.jar"
    prefix = "assets/choups_drakvyrn_mod/animations/"
    reference = json.loads(read(jar, prefix + "darkyrn.animation.json"))
    for name, expected in (("darkyrn2", 53), ("drakvyrn2", 53), ("drakvyrnreborn", 20)):
        resource = prefix + name + ".animation.json"
        before = json.loads(read(jar, resource))
        after = deepcopy(before)
        changed = []
        preserved = 0
        for anim, definition in before["animations"].items():
            for bone, channels in definition.get("bones", {}).items():
                for channel, value in channels.items():
                    if not broken_vector(value):
                        preserved += 1
                        continue
                    restored = deepcopy(reference["animations"][anim]["bones"][bone][channel])
                    # The corrupted exports replaced scalar scale channels by vectors.
                    # Normalize a uniform native scale to the equivalent three axes.
                    if channel == "scale" and isinstance(restored, (int, float)):
                        restored = [restored, restored, restored]
                    assert not broken_vector(restored)
                    after["animations"][anim]["bones"][bone][channel] = restored
                    changed.append([anim, bone, channel])
        assert len(changed) == expected, (name, len(changed))
        # Reverting only the recorded repairs must reproduce the full original.
        probe = deepcopy(after)
        for anim, bone, channel in changed:
            probe["animations"][anim]["bones"][bone][channel] = before["animations"][anim]["bones"][bone][channel]
        assert probe == before
        emit(jar, resource, resource, canonical(after), {"repaired_channels": changed, "preserved_channels": preserved,
              "reference_resource": prefix + "darkyrn.animation.json"})


def atlas():
    jar = "Antique Atlas-1.21.1-8.0.1-NeoForge.jar"
    source = "assets/antiqueatlas/atlas/texture_sets/savanna.json"
    target = "assets/antiqueatlas/atlas/texture_sets/savana.json"
    emit(jar, source, target, read(jar, source), {"repair": "Alias for the literal savana used by TileTextureMap; identical native savanna definition"})


def maps():
    jar = "IDA_v2.1.3-1.21.1.jar"
    resource = "data/integrated_api/integrated_structure_map_trades/idas_maps.json"
    before = json.loads(read(jar, resource))
    after = deepcopy(before)
    edits = []
    def walk(node, path):
        if isinstance(node, dict):
            for key, value in list(node.items()):
                if key == "mapIcon" and isinstance(value, str) and value.startswith("BANNER_"):
                    node[key] = value.lower()
                    edits.append({"path": path + [key], "before": value, "after": node[key]})
                else:
                    walk(value, path + [key])
        elif isinstance(node, list):
            for index, value in enumerate(node):
                walk(value, path + [index])
    walk(after, [])
    assert len(edits) == 14
    probe = deepcopy(after)
    for edit in edits:
        node = probe
        for part in edit["path"][:-1]: node = node[part]
        node[edit["path"][-1]] = edit["before"]
    assert probe == before
    emit(jar, resource, resource, canonical(after), {"repaired_icons": edits, "trades_removed": 0})


def recipe():
    jar = "vital_delight-4.0.0-neoforge-1.21.1.jar"
    resource = "data/vital_delight/recipe/thorn_heart_tea_recipe.json"
    before = json.loads(read(jar, resource))
    after = deepcopy(before)
    assert after["ingredients"][1]["item"] == "minecraft:razor_leaf"
    after["ingredients"][1]["item"] = "vital_herbs:razor_leaf"
    native = json.loads(read("vital_herbs-7.0.0-neoforge-1.21.1.jar", "data/vital_herbs/recipe/thorn_heart_tea_recipe.json"))
    assert native["s_i"]["item"] == after["ingredients"][1]["item"]
    assert native["t"]["id"] == after["result"]["id"]
    probe = deepcopy(after)
    probe["ingredients"][1]["item"] = "minecraft:razor_leaf"
    assert probe == before
    after["neoforge:conditions"] = [{"type": "neoforge:mod_loaded", "modid": mod}
                                    for mod in ("vital_delight", "vital_herbs", "farmersdelight")]
    emit(jar, resource, resource, canonical(after), {"repair": "Ingredient namespace matches native Vital Herbs recipe; result/cost/time unchanged"})


if __name__ == "__main__":
    animations()
    atlas()
    maps()
    recipe()
    report = ROOT / "audit/resource-repairs.json"
    report.write_text(json.dumps(receipts, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"resource_files": len(receipts), "animation_channels_repaired": sum(len(x.get("repaired_channels", [])) for x in receipts),
                      "animation_channels_preserved": sum(x.get("preserved_channels", 0) for x in receipts), "map_icons": 14, "recipe_namespace": "vital_herbs"}))
