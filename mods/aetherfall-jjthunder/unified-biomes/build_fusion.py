from pathlib import Path
import collections
import copy
import hashlib
import json
import json5
import re
import subprocess
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parent
INSTANCE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")
INSTALL = Path(r"C:\Users\Alan\curseforge\minecraft\Install")
SOURCES = [
    "BiomesOPlenty-neoforge-1.21.1-21.1.0.14.jar", "Terralith_1.21.x_v2.6.2.jar",
    "regions-unexplored-0.6.2-neoforge-21.1.jar", "natures_spirit-2.2.5-1.21.1.jar",
    "dynamictrees-neoforge-1.21.1-1.7.2.jar", "DynamicTreesPlus-neoforge-1.21.1-1.3.2.jar",
    "DenseTrees-1.21.1-8.2.0.jar", "DynamicTrees-DenseTrees-1.21.1-1.1.1.jar",
    "dtbop-3.4.0.jar", "dtru-1.1.2.jar", "dtterralith-1.3.0.jar",
    "Dynamic Trees for Nature's Spirit-1.21.1-neoforge-1.3.jar", "dtquark-2.6.1.jar",
]


def literal(value):
    if isinstance(value, bool): return str(value).lower()
    if isinstance(value, (int, float)): return str(value)
    if isinstance(value, list): return "[" + ", ".join(literal(v) for v in value) + "]"
    return json.dumps(value, ensure_ascii=False)


def dump_toml(value, path=(), header=True):
    lines = []
    if path and header: lines.append("[" + ".".join(path) + "]")
    for k, v in value.items():
        if not isinstance(v, dict) and not (isinstance(v, list) and v and isinstance(v[0], dict)) and v is not None:
            lines.append(json.dumps(k) + "=" + literal(v))
    for k, v in value.items():
        child = (*path, json.dumps(k))
        if isinstance(v, dict): lines.extend(dump_toml(v, child))
        elif isinstance(v, list) and v and isinstance(v[0], dict):
            for item in v:
                lines.append("[[" + ".".join(child) + "]]")
                lines.extend(dump_toml(item, child, False))
    return lines


def classify(name, biome):
    if any(w in name for w in ["cave", "underground", "fungal_abyss", "prismachasm", "bioshroom_caves", "ashen_woodland"]): return "cave"
    if any(w in name for w in ["ocean", "reef"]): return "ocean"
    if any(w in name for w in ["beach", "shore", "coast", "strand"]): return "coast"
    if any(w in name for w in ["mushroom", "fungal", "mycotoxic"]): return "fungal"
    if any(w in name for w in ["swamp", "marsh", "bog", "wetland", "bayou", "mangrove", "fen"]): return "wetland"
    if any(w in name for w in ["badland", "canyon", "outback", "red_rock", "mesa"]): return "badlands"
    if any(w in name for w in ["desert", "dune", "arid", "saguaro", "oasis", "salt_flat", "xeric"]): return "desert"
    if any(w in name for w in ["jungle", "tropic", "rainforest", "bamboo"]): return "tropical"
    if any(w in name for w in ["snow", "frozen", "icy", "ice_", "glacier", "cold", "tundra"]) or biome.get("temperature", 0.8) < 0.15: return "cold"
    if any(w in name for w in ["peak", "mountain", "alpine", "highland", "volcan", "skyland", "cliff", "crag", "caldera"]): return "alpine"
    if any(w in name for w in ["taiga", "conifer", "pine", "fir_", "spruce", "redwood", "cedar", "boreal", "sequoia"]): return "conifer"
    if any(w in name for w in ["savanna", "steppe", "prairie", "dryland", "bushland", "shrubland"]): return "savanna"
    if any(w in name for w in ["forest", "wood", "orchard", "grove", "thicket", "wisteria", "sakura", "bloom", "jacaranda"]): return "forest"
    return "meadow"


def libraries():
    profile = json.loads((INSTANCE / "minecraftinstance.json").read_text(encoding="utf-8-sig"))
    vanilla = json.loads((INSTALL / "versions/1.21.1/1.21.1.json").read_text())
    raw_loader = profile["baseModLoader"].get("versionJson")
    if raw_loader is None:
        raw_loader = next(v for v in profile["baseModLoader"].values() if isinstance(v, str) and v.startswith('{"') and 'libraries' in v)
    loader = json.loads(raw_loader) if isinstance(raw_loader, str) else raw_loader
    result = [INSTALL / "libraries/net/neoforged/neoforge/21.1.259/neoforge-21.1.259-client.jar",
              INSTALL / "libraries/net/neoforged/neoforge/21.1.259/neoforge-21.1.259-universal.jar",
              ROOT.parent / "audit/vanilla-1.21.1-mapped-test.jar"]
    for library in vanilla["libraries"] + loader["libraries"]:
        artifact = library.get("downloads", {}).get("artifact")
        if artifact:
            p = INSTALL / "libraries" / artifact["path"]
            if p.exists() and "natives-" not in p.name: result.append(p)
    result.extend(INSTANCE / "mods" / n for n in SOURCES)
    result.extend(INSTANCE / "mods" / n for n in ["TerraBlender-neoforge-1.21.1-4.1.0.8.jar"])
    return list(dict.fromkeys(result))


def main():
    build = ROOT / "build"; build.mkdir(exist_ok=True)
    files = {}; merged = {"modLoader": "javafml", "loaderVersion": "[4,)",
        "license": "Original content retains each author's license; private local integration", "mods": [], "dependencies": {}, "mixins": []}
    collisions = []; source_info = []; transformers = []; jarjar = []; palettes = collections.defaultdict(list); class_owners = {}
    terralith_surface = None
    for source in SOURCES:
        with zipfile.ZipFile(INSTANCE / "mods" / source) as z:
            meta = tomllib.loads(z.read("META-INF/neoforge.mods.toml").decode())
            manifest = z.read("META-INF/MANIFEST.MF").decode(errors="replace")
            version = re.search(r"Implementation-Version:\s*([^\r\n]+)", manifest)
            for mod in meta["mods"]:
                if "${file.jarVersion}" in mod.get("version", ""):
                    fallback = {"dtbop": "3.4.0", "dtquark": "2.6.1", "dtnatures_spirit": "1.3"}
                    assert version or mod["modId"] in fallback, source
                    mod["version"] = version.group(1).strip() if version else fallback[mod["modId"]]
                merged["mods"].append(mod)
            for owner, dependencies in meta.get("dependencies", {}).items():
                merged["dependencies"].setdefault(owner, []).extend(dependencies)
            merged["mixins"].extend(meta.get("mixins", []))
            ids = [m["modId"] for m in meta["mods"]]
            source_info.append({"file": source, "mod_ids": ids, "sha256": hashlib.sha256((INSTANCE / "mods" / source).read_bytes()).hexdigest()})
            excluded_biomes = set()
            for name in z.namelist():
                if name.startswith("data/") and "/tags/worldgen/biome/" in name and name.endswith(("/is_nether.json", "/is_end.json")):
                    for value in json.loads(z.read(name)).get("values", []):
                        if isinstance(value, dict): value = value.get("id")
                        if isinstance(value, str) and not value.startswith("#"): excluded_biomes.add(value)
            aliases = {}
            if "terralith" in ids:
                for name in z.namelist():
                    for folder in ["density_function", "noise"]:
                        prefix = f"data/minecraft/worldgen/{folder}/"
                        if name.startswith(prefix) and name.endswith(".json"):
                            aliases["minecraft:" + name[len(prefix):-5]] = "aetherfall_terralith:" + name[len(prefix):-5]
                terralith_surface = json.loads(z.read("data/minecraft/worldgen/noise_settings/overworld.json"))["surface_rule"]
            def rewrite(value):
                if isinstance(value, str): return aliases.get(value, value)
                if isinstance(value, list): return [rewrite(v) for v in value]
                if isinstance(value, dict): return {k: rewrite(v) for k, v in value.items()}
                return value
            for name in z.namelist():
                if name.endswith("/"): continue
                if name == "META-INF/neoforge.mods.toml" or name == "META-INF/MANIFEST.MF": continue
                if name == "META-INF/accesstransformer.cfg": transformers.append(z.read(name)); continue
                if name == "META-INF/jarjar/metadata.json": jarjar.extend(json.loads(z.read(name)).get("jars", [])); continue
                if name.upper().startswith("META-INF/") and name.upper().endswith((".SF", ".RSA", ".DSA")): continue
                data = z.read(name)
                if name.endswith(".class"): class_owners[name] = ids[0]
                if any(part in name.lower() for part in ["license", "copying", "notice"]) and "/" not in name.rstrip("/"):
                    files["licenses/" + source + "/" + name] = data
                if "terralith" in ids and name.startswith("data/minecraft/") and any(s in name for s in ["/dimension/", "/dimension_type/", "/world_preset/", "/noise_settings/"]): continue
                if "terralith" in ids and name.startswith("data/minecraft/worldgen/") and any(s in name for s in ["/density_function/", "/noise/"]): name = name.replace("data/minecraft/", "data/aetherfall_terralith/", 1)
                if name.endswith(".json") and name.startswith("data/"):
                    try:
                        obj = rewrite(json.loads(data))
                    except json.JSONDecodeError:
                        # Some original tree resources use the engine's lenient
                        # JSON/JSON5 reader. Preserve their exact original bytes.
                        if "/worldgen/biome/" in name and "/tags/" not in name:
                            obj = rewrite(json5.loads(data.decode("utf-8")))
                        else:
                            if name in files and files[name] != data: collisions.append({"path": name, "source": source, "merge": "original lenient JSON retained"})
                            files[name] = data
                            continue
                    if "/worldgen/biome/" in name and "/tags/" not in name:
                        ns = name.split('/')[1]; short = name.split('/worldgen/biome/', 1)[1][:-5]; biome_id = ns + ':' + short
                        if ns in ["biomesoplenty", "terralith", "regions_unexplored", "natures_spirit"] and biome_id not in excluded_biomes:
                            group = classify(short, obj)
                            palettes[group].append(biome_id)
                            # Preserve native climate: tree growth, rain and snow
                            # depend on these values as well as terrain height.
                    data = (json.dumps(obj, separators=(",", ":")) + "\n").encode()
                if name in files and files[name] != data:
                    if name.startswith("assets/") and "/atlases/" in name and name.endswith(".json"):
                        previous, current = json.loads(files[name]), json.loads(data)
                        unique = {json.dumps(v, sort_keys=True): v for v in previous.get("sources", []) + current.get("sources", [])}
                        data = json.dumps({**previous, **current, "sources": list(unique.values())}).encode()
                    elif name.startswith("data/") and "/data_maps/" in name and name.endswith(".json"):
                        previous, current = json.loads(files[name]), json.loads(data)
                        data = json.dumps({**previous, **current, "values": {**previous.get("values", {}), **current.get("values", {})}}).encode()
                    elif name.startswith("trees/") and name.endswith(".json"):
                        previous, current = json5.loads(files[name].decode()), json5.loads(data.decode())
                        data = json.dumps({**previous, **current}).encode()
                    elif name.startswith("data/") and "/tags/" in name and name.endswith(".json"):
                        previous, current = json.loads(files[name]), json.loads(data)
                        values = previous.get("values", []) + current.get("values", [])
                        unique = {json.dumps(v, sort_keys=True): v for v in values}
                        data = json.dumps({**previous, **current, "values": list(unique.values())}).encode()
                    elif name.startswith("META-INF/services/"):
                        data = files[name].rstrip() + b"\n" + data
                    collisions.append({"path": name, "source": source})
                files[name] = data
    # Update old add-on names to the installed Dynamic Trees 1.7 registry.
    for path, changes in {
        "trees/dtru/species/willow.json": {"type": "dynamictrees:swamp"},
        "trees/dtru/species/oak_poplar.json": {"type": "dynamictrees:species"},
        "trees/dtquark/families/azalea.json": {"common_species": "dynamictrees:azalea"},
    }.items():
        obj = json5.loads(files[path].decode())
        if changes.get("type") == "dynamictrees:species":
            obj.pop("type", None)  # Original missing custom type already fell back to standard Species.
        else:
            obj.update(changes)
        files[path] = json.dumps(obj).encode()
    # The verified 0.9 port takes final precedence over source vanilla overrides.
    for file in (ROOT.parent / "pack").rglob("*"):
        if file.is_file():
            name = file.relative_to(ROOT.parent / "pack").as_posix()
            data = file.read_bytes()
            if name in files and "/tags/" in name and name.endswith(".json"):
                previous, current = json.loads(files[name]), json.loads(data)
                unique = {json.dumps(v, sort_keys=True): v for v in previous.get("values", []) + current.get("values", [])}
                data = json.dumps({**previous, **current, "values": list(unique.values())}).encode()
            files[name] = data
    palettes = {k: sorted(set(v)) for k, v in palettes.items()}
    # Engine bootstrap and integrations retain holders for these Terralith
    # climate keys even when the active terrain router comes from JJThunder.
    for climate_key in ["temperature", "vegetation"]:
        files[f"data/minecraft/worldgen/density_function/overworld/{climate_key}.json"] = json.dumps({"type": "minecraft:add", "argument1": 0, "argument2": f"aetherfall_terralith:overworld/{climate_key}"}).encode()
    files["aetherfall-unified-palettes.json"] = json.dumps(palettes, indent=2).encode()
    files["aetherfall-class-owners.properties"] = ("\n".join(name + "=" + owner for name, owner in sorted(class_owners.items())) + "\n").encode()
    dimension_path = "data/minecraft/dimension/overworld.json"
    dimension = json.loads(files[dimension_path]); base = dimension["generator"]["biome_source"]
    dimension["generator"]["biome_source"] = {"type": "aetherfall_jjthunder:unified", "base": base, "palettes": palettes}
    files[dimension_path] = json.dumps(dimension).encode()
    noise_path = "data/minecraft/worldgen/noise_settings/overworld.json"
    noise = json.loads(files[noise_path]); original_surface = noise["surface_rule"]
    if terralith_surface:
        terrain_biomes = [b for group in palettes.values() for b in group if b.startswith("terralith:")]
        original_surface = {"type": "minecraft:sequence", "sequence": [
            {"type": "minecraft:condition", "if_true": {"type": "minecraft:biome", "biome_is": terrain_biomes}, "then_run": terralith_surface}, original_surface]}
    noise["surface_rule"] = {"type": "aetherfall_jjthunder:content_surfaces", "base": original_surface}
    files[noise_path] = json.dumps(noise).encode()
    own = {"modId": "aetherfall_jjthunder", "version": "0.2.1", "displayName": "Aetherfall Unified World",
           "authors": "Local integration for Alan; original content by its credited authors",
           "description": "Unified JJThunder relief and rivers, incorporated biome content and Dynamic Trees. Private local integration."}
    merged["mods"].append(own)
    merged["dependencies"]["aetherfall_jjthunder"] = [{"modId": x, "type": "required", "versionRange": "*", "ordering": "AFTER", "side": "BOTH"} for x in ["biomesoplenty", "terralith", "regions_unexplored", "natures_spirit", "dynamictrees"]]
    text = "\n".join(dump_toml(merged)) + "\n"
    assert len(tomllib.loads(text)["mods"]) == 14
    files["META-INF/neoforge.mods.toml"] = text.encode()
    files["META-INF/MANIFEST.MF"] = b"Manifest-Version: 1.0\nImplementation-Title: Aetherfall Unified World\nImplementation-Version: 0.2.1\n\n"
    files["META-INF/accesstransformer.cfg"] = b"\n".join(transformers)
    if jarjar: files["META-INF/jarjar/metadata.json"] = json.dumps({"jars": jarjar}).encode()
    cp = ";".join(str(p) for p in libraries())
    classes = build / "classes"; classes.mkdir(exist_ok=True)
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *map(str, (ROOT / "src").rglob("*.java"))], check=True)
    for file in classes.rglob("*.class"): files[file.relative_to(classes).as_posix()] = file.read_bytes()
    raw = build / "unified-raw.jar"
    with zipfile.ZipFile(raw, "w", zipfile.ZIP_DEFLATED) as z:
        for name, data in files.items(): z.writestr(name, data)
    asm = next(p for p in libraries() if p.name.startswith("asm-") and p.parent.parent.name == "asm")
    subprocess.run(["javac", "-proc:none", "-cp", str(asm), "-d", str(classes), str(ROOT / "FusionTransform.java")], check=True)
    jar = build / "aetherfall-unified-world-1.21.1-0.2.1.jar"
    subprocess.run(["java", "-cp", str(classes) + ";" + str(asm), "FusionTransform", str(raw), str(jar)], check=True)
    report = {"artifact": str(jar), "artifact_sha256": hashlib.sha256(jar.read_bytes()).hexdigest(), "sources": source_info,
              "internal_mod_ids": [m["modId"] for m in merged["mods"]], "palette_sizes": {k: len(v) for k, v in palettes.items()},
              "resource_collisions": collisions, "status": "built, not installed; runtime validation pending",
              "distribution": "One installable artifact, original component identities preserved internally; not a from-scratch rewrite"}
    (ROOT / "build-report.json").write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps({k: v for k, v in report.items() if k not in ["sources", "resource_collisions"]}, indent=2))


if __name__ == "__main__": main()
