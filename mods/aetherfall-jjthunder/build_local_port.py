"""Local-only schema backport. Keeps upstream 0.9 terrain density graphs intact."""
from pathlib import Path
import copy
import graphlib
import hashlib
import json
import zipfile

ROOT = Path(__file__).resolve().parent
VANILLA = Path(r"C:\Users\Alan\curseforge\minecraft\Install\versions\1.21.1\1.21.1.jar")
OUT = ROOT / "pack"


def build():
    old = zipfile.ZipFile(next((ROOT / "downloads").glob("*v0.6.0.zip")))
    new = zipfile.ZipFile(next((ROOT / "downloads").glob("*v0.9.0.zip")))
    vanilla = zipfile.ZipFile(VANILLA)
    upstream = {n: json.loads(new.read(n)) for n in new.namelist() if n.endswith(".json")}
    resources = copy.deepcopy(upstream)
    changes = []
    available = set(vanilla.namelist()) | set(resources)

    # 1.21.11 environment attributes did not exist in 1.21.1. The terrain's
    # full vertical range is retained using the author's older dimension schema.
    dim = "data/minecraft/dimension_type/overworld.json"
    resources[dim] = json.loads(old.read(dim))
    changes.append({"file": dim, "change": "use author 1.21.1 dimension schema, -64..2031"})

    for name, data in list(resources.items()):
        if not name.startswith("data/minecraft/worldgen/biome/"):
            continue
        if name.endswith("/pale_garden.json"):
            del resources[name]
            changes.append({"file": name, "change": "Pale Garden unavailable in 1.21.1; climate slot uses dark forest"})
            continue
        attributes = data.pop("attributes", {})
        effects = data["effects"]
        for effect, default in [("sky_color", 7907327), ("fog_color", 12638463), ("water_fog_color", 329011)]:
            effects[effect] = attributes.get("minecraft:visual/" + effect, effects.get(effect, default))
        effects.pop("dry_foliage_color", None)
        for key in ["sky_color", "fog_color", "water_color", "water_fog_color", "grass_color", "foliage_color"]:
            if isinstance(effects.get(key), str):
                effects[key] = int(effects[key].lstrip("#"), 16)
        effects["mood_sound"] = {"sound": "minecraft:ambient.cave", "tick_delay": 6000,
                                 "block_search_extent": 8, "offset": 2}
        music = attributes.get("minecraft:audio/background_music", {}).get("default")
        if music:
            effects["music"] = {**music, "replace_current_music": False}
        particles = attributes.get("minecraft:visual/ambient_particles", [])
        if particles:
            # Old schema supports one ambient-particle definition per biome.
            effects["particle"] = {"options": particles[0]["particle"],
                                   "probability": particles[0]["probability"]}
        if isinstance(data["carvers"], list):
            data["carvers"] = {"air": data["carvers"]}
        for group, entries in data["spawners"].items():
            data["spawners"][group] = [e for e in entries if e["type"] != "minecraft:parched"]
        for i, features in enumerate(data["features"]):
            keep = []
            for feature in features:
                feature_path = "data/" + feature.replace(":", "/worldgen/placed_feature/") + ".json"
                if feature_path in available:
                    keep.append(feature)
                else:
                    changes.append({"file": name, "change": "omit newer decorative placed feature", "feature": feature})
            data["features"][i] = keep

    # New versions renamed/reimplemented the surface estimator. Keep all 0.9
    # terrain, rivers, biome climate and actual final density unchanged; supply
    # the old engine's required estimator from the author's 1.21.1 build.
    noise = "data/minecraft/worldgen/noise_settings/overworld.json"
    router = resources[noise]["noise_router"]
    router.pop("preliminary_surface_level")
    router["initial_density_without_jaggedness"] = json.loads(old.read(noise))["noise_router"]["initial_density_without_jaggedness"]
    changes.append({"file": noise, "change": "replace new surface-estimator schema with 1.21.1 initial_density_without_jaggedness"})

    # Replace unavailable Pale Garden references wherever used by climate/surfaces.
    def replace(value):
        if isinstance(value, str):
            return "minecraft:dark_forest" if value == "minecraft:pale_garden" else value
        if isinstance(value, list):
            return [replace(v) for v in value]
        if isinstance(value, dict):
            return {k: replace(v) for k, v in value.items()}
        return value
    resources = {n: replace(v) for n, v in resources.items()}

    # Vanilla changed decoration ordering after 1.21.1 (for example sugar cane
    # and pumpkins swapped). Mixing old and new biome lists creates a fatal
    # FeatureSorter cycle. Keep every retained feature, but use a consistent
    # 1.21.1 topological order within each generation step.
    orders = [graphlib.TopologicalSorter() for _ in range(11)]
    for name in sorted(vanilla.namelist()):
        if name.startswith("data/minecraft/worldgen/biome/") and name.endswith(".json"):
            for step, features in enumerate(json.loads(vanilla.read(name))["features"]):
                for feature in features:
                    orders[step].add(feature)
                for previous, following in zip(features, features[1:]):
                    orders[step].add(following, previous)
    ranks = [{feature: rank for rank, feature in enumerate(order.static_order())} for order in orders]
    for name, data in resources.items():
        if name.startswith("data/minecraft/worldgen/biome/"):
            before = copy.deepcopy(data["features"])
            for step, features in enumerate(data["features"]):
                data["features"][step] = sorted(features, key=lambda f: (ranks[step].get(f, 1000000), f))
            if before != data["features"]:
                changes.append({"file": name, "change": "normalize decoration order to 1.21.1; retain all features"})

    OUT.mkdir(exist_ok=True)
    for name, data in resources.items():
        target = OUT / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(json.dumps(data, separators=(",", ":")) + "\n", encoding="utf-8")
    (OUT / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 48,
        "description": "Aetherfall: JJThunder 0.9 terrain - local 1.21.1 adaptation"}}, indent=2) + "\n", encoding="utf-8")
    (OUT / "CREDITS.txt").write_text(
        "Terrain, rivers, noise graphs and biomes: JJThunder To The Max v0.9.0 by jjthunder99.\n"
        "https://modrinth.com/datapack/jjthunder-to-the-max\n"
        "Private local adaptation of data schemas for Alan's Minecraft 1.21.1 profile.\n"
        "Uses the original v0.6.0 1.21.1 dimension schema and surface estimator.\n"
        "Upstream assets remain the original author's work and license.\n", encoding="utf-8")
    unchanged = [n for n in resources if "/density_function/" in n or "/noise/" in n]
    assert all(resources[n] == upstream[n] for n in unchanged), "Terrain function unexpectedly changed"
    assert resources[noise]["noise_router"]["final_density"] == upstream[noise]["noise_router"]["final_density"]
    report = {"source_version": "0.9.0", "target_minecraft": "1.21.1",
              "unchanged_terrain_function_files": len(unchanged), "schema_changes": changes,
              "validation": "pending Minecraft 1.21.1 registry and terrain loading"}
    (ROOT / "port-changes.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"files": len(resources), "unchanged_terrain_functions": len(unchanged), "schema_changes": len(changes)}))


if __name__ == "__main__":
    build()
