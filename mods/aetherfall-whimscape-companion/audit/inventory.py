"""Read-only inventory of profile resources. Writes reports only to this directory."""
from __future__ import annotations
import collections
import datetime
import io
import json
from pathlib import Path
import re
import struct
import tomllib
import zipfile
from PIL import Image

PROFILE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")
OUT = Path(__file__).resolve().parent
FORMAT = 34
FOCUS = ("iceandfire", "irons_spellbooks", "create")
errors = []

def save(name, data):
    (OUT/name).write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")

def read_json(z, name):
    try:
        return json.loads(z.read(name).decode("utf-8-sig"))
    except Exception as e:
        if name in z.NameToInfo:
            errors.append({"source": z.filename, "path": name, "error": str(e)})
        return {}

def category(path):
    p = path.lower()
    stem = Path(p).stem
    if stem.endswith(("_n", "_s", "_e")):
        return "pbr_or_emissive_auxiliary"
    if any(s in p for s in ("/gui/", "/screen/", "/screens/", "/mob_effect/", "/font/", "/map/", "/icons/")):
        return "ui"
    if any(s in p for s in ("/particle/", "/particles/", "/effect/", "/effects/", "/spell/", "/spells/", "/vfx/")):
        return "particles_or_spell_fx"
    if any(s in p for s in ("noise", "/colormap/", "/misc/", "lightmap", "/shaders/")):
        return "utility_or_fx"
    if any(s in p for s in ("/models/armor/", "/armor/", "/armors/", "/entity/equipment/")):
        return "armor_and_clothing"
    if any(s in p for s in ("/block/", "/blocks/")):
        return "world_blocks"
    if any(s in p for s in ("/item/", "/items/")):
        return "item_icons"
    if any(s in p for s in ("/entity/", "/entities/", "/models/")):
        return "entities_and_models"
    if "/textures/" in p:
        return "other_textures"
    return "other_png"

def png_record(z, name, logical, source, pack_id=None):
    raw = z.read(name)
    dimension_source = "Pillow"
    try:
        im = Image.open(io.BytesIO(raw))
        width, height = im.size
        mode = im.mode
        im.close()
    except Exception as e:
        errors.append({"source": source, "path": name, "error": str(e)})
        width = height = None
        mode = None
        if raw[:8] == b"\x89PNG\r\n\x1a\n" and raw[12:16] == b"IHDR":
            width, height = struct.unpack(">II", raw[16:24])
            dimension_source = "PNG IHDR only; Pillow decoder rejected file"
    meta = read_json(z, name + ".mcmeta")
    parts = logical.split("/")
    record = {"source_file": source, "archive_path": name, "resource_path": logical,
              "namespace": parts[1] if len(parts) > 2 else "__non_namespace__", "width": width,
              "height": height, "mode": mode, "dimension_source": dimension_source, "bytes": z.getinfo(name).file_size,
              "category": category(logical), "has_mcmeta": name + ".mcmeta" in z.NameToInfo,
              "animated": "animation" in meta}
    if record["animated"]:
        record["animation"] = meta["animation"]
    if pack_id:
        record["pack_id"] = pack_id
    return record

def metadata(z):
    found = []
    manifest = {}
    if "META-INF/MANIFEST.MF" in z.namelist():
        for line in z.read("META-INF/MANIFEST.MF").decode("utf-8", errors="replace").splitlines():
            if ": " in line:
                k, v = line.split(": ", 1)
                manifest[k] = v
    for name in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml"):
        if name not in z.namelist():
            continue
        try:
            data = tomllib.loads(z.read(name).decode("utf-8-sig"))
            for mod in data.get("mods", []):
                version = str(mod.get("version", ""))
                if version == "${file.jarVersion}":
                    version = manifest.get("Implementation-Version", version)
                found.append({"id": mod.get("modId"), "name": mod.get("displayName"),
                              "version": version, "license": data.get("license"), "metadata": name})
        except Exception as e:
            errors.append({"source": z.filename, "path": name, "error": str(e)})
    if "fabric.mod.json" in z.namelist():
        data = read_json(z, "fabric.mod.json")
        found.append({"id": data.get("id"), "name": data.get("name"), "version": data.get("version"),
                      "license": data.get("license"), "metadata": "fabric.mod.json"})
    return found

def format_matches(spec):
    if spec is None:
        return False
    if isinstance(spec, int):
        return FORMAT == spec
    if isinstance(spec, list):
        return spec[0] <= FORMAT <= spec[-1]
    if isinstance(spec, dict):
        return spec.get("min_inclusive", 0) <= FORMAT <= spec.get("max_inclusive", 99999)
    return False

def pack_inventory(z, source, pack_id, prefix=""):
    meta = read_json(z, prefix + "pack.mcmeta")
    prefixes = [prefix]
    overlays = []
    for overlay in meta.get("overlays", {}).get("entries", []):
        matches = format_matches(overlay.get("formats"))
        if "formats" not in overlay:
            matches = overlay.get("min_format", 0) <= FORMAT <= overlay.get("max_format", 99999)
        overlays.append({"directory": overlay.get("directory"), "applies_to_34": matches})
        if matches:
            prefixes.append(prefix + overlay["directory"].rstrip("/") + "/")
    effective = {}
    all_png_count = sum(1 for name in z.namelist() if name.startswith(prefix) and name.endswith(".png"))
    for root in prefixes:
        for name in z.namelist():
            if name.startswith(root + "assets/") and name.lower().endswith(".png"):
                logical = name[len(root):]
                effective[logical] = png_record(z, name, logical, source, pack_id)
    return {"id": pack_id, "source_file": source, "prefix": prefix,
            "metadata": meta, "overlays": overlays, "all_png_count": all_png_count,
            "effective_png_count_for_mc_1_21_1": len(effective),
            "effective_namespace_counts": dict(collections.Counter(r["namespace"] for r in effective.values()))}, effective

OUT.mkdir(parents=True, exist_ok=True)
selected = []
for line in (PROFILE/"options.txt").read_text(encoding="utf-8-sig").splitlines():
    if line.startswith("resourcePacks:"):
        selected = json.loads(line.split(":", 1)[1])

mods = []
assets = []
base = {}
builtins = []
mod_ids = {}
for file in sorted((PROFILE/"mods").glob("*.jar")):
    with zipfile.ZipFile(file) as z:
        meta = metadata(z)
        for m in meta:
            mod_ids.setdefault(m["id"], []).append(file)
        records = []
        for name in z.namelist():
            if name.startswith("assets/") and name.lower().endswith(".png"):
                r = png_record(z, name, name, file.name)
                records.append(r)
                base[name] = r
        assets.extend(records)
        bundled = [name for name in z.namelist() if name.endswith("pack.mcmeta") and name != "pack.mcmeta"]
        builtins.extend({"source_file": file.name, "path": p, "mods": meta} for p in bundled)
        mods.append({"file": file.name, "bytes": file.stat().st_size, "metadata": meta,
                     "png_asset_count": len(records), "namespaces": dict(collections.Counter(r["namespace"] for r in records)),
                     "category_counts": dict(collections.Counter(r["category"] for r in records)),
                     "builtin_pack_metadata_paths": bundled,
                     "nested_jars": [name for name in z.namelist() if name.endswith(".jar")]})

packs = []
pack_effective = {}
pack_assets = []
for file in sorted((PROFILE/"resourcepacks").iterdir()):
    if not file.is_file() or file.suffix.lower() != ".zip":
        continue
    pack_id = "file/" + file.name
    with zipfile.ZipFile(file) as z:
        p, effective = pack_inventory(z, file.name, pack_id)
    p["selected"] = pack_id in selected
    packs.append(p)
    pack_effective[pack_id] = effective
    pack_assets.extend(effective.values())

unresolved = []
for pack_id in selected:
    if pack_id.startswith("mod/") and ":" in pack_id:
        mod_id, prefix = pack_id[4:].split(":", 1)
        found = False
        for file in mod_ids.get(mod_id, []):
            with zipfile.ZipFile(file) as z:
                if prefix.rstrip("/") + "/pack.mcmeta" not in z.namelist():
                    continue
                p, effective = pack_inventory(z, file.name, pack_id, prefix.rstrip("/") + "/")
                p["selected"] = True
                packs.append(p)
                pack_effective[pack_id] = effective
                pack_assets.extend(effective.values())
                found = True
        if not found:
            unresolved.append(pack_id)
    elif pack_id not in pack_effective and pack_id not in ("vanilla", "fabric", "mod_resources"):
        unresolved.append(pack_id)

effective_overrides = {}
for pack_id in selected:
    effective_overrides.update(pack_effective.get(pack_id, {}))

coverage = []
for ns in sorted({r["namespace"] for r in base.values()}):
    rows = [r for r in base.values() if r["namespace"] == ns]
    covered = [r for r in rows if r["resource_path"] in effective_overrides]
    uncovered = [r for r in rows if r["resource_path"] not in effective_overrides]
    coverage.append({"namespace": ns, "base_unique_png_count": len(rows),
                     "selected_pack_override_count": len(covered), "unmatched_count": len(uncovered),
                     "base_categories": dict(collections.Counter(r["category"] for r in rows)),
                     "unmatched_categories": dict(collections.Counter(r["category"] for r in uncovered)),
                     "active_override_providers": dict(collections.Counter(effective_overrides[r["resource_path"]]["pack_id"] for r in covered))})

focus = {}
for ns in FOCUS:
    rows = [r for r in base.values() if r["namespace"] == ns]
    focus[ns] = {"coverage": next((r for r in coverage if r["namespace"] == ns), None),
                 "mods": [m for m in mods if ns in m["namespaces"]],
                 "textures": [{**r, "active_override": effective_overrides.get(r["resource_path"])} for r in rows]}

limits = [
    "Static resource-path inventory, not an in-game visual or runtime test.",
    "Source PNG inventory counts top-level JAR assets; nested JAR paths are listed but not recursively inventoried.",
    "Vanilla client JAR was not inventoried. minecraft namespace here includes resources contributed by mods only.",
    "Selected file packs and resolvable built-in packs are applied in options.txt order, including matching format-34 overlays.",
    "Generated packs and unresolved built-in packs are not reconstructed; their actual runtime coverage can differ.",
    "Exact PNG-path matches count as coverage, irrespective of style or whether a JSON model references a different texture.",
    "Pack filters, OptiFine/CIT/ETF/CEM predicates, model redirects and runtime-generated textures are not fully evaluated.",
    "Categories are path heuristics; auxiliary emissive and particle textures should not be treated as ordinary art canvases.",
    "Multiple JAR resources at the same path are collapsed in filename sort order solely for counting; mod runtime precedence is not asserted.",
]
summary = {"created_local": datetime.datetime.now().astimezone().isoformat(), "profile": str(PROFILE),
           "minecraft_resource_format": FORMAT, "mod_jar_count": len(mods),
           "mod_png_records": len(assets), "unique_mod_png_paths": len(base),
           "base_categories": dict(collections.Counter(r["category"] for r in base.values())),
           "resourcepack_zip_count": sum(1 for p in packs if p["id"].startswith("file/")),
           "selected_packs_low_to_high_priority": selected, "unresolved_selected_packs": unresolved,
           "unique_mod_png_paths_with_selected_pack_override": sum(p in effective_overrides for p in base),
           "unique_mod_png_paths_without_selected_pack_override": sum(p not in effective_overrides for p in base),
           "focus": {ns: focus[ns]["coverage"] for ns in FOCUS}, "limits": limits, "errors": errors}
save("summary.json", summary)
save("mods.json", mods)
save("mod_texture_assets.json", assets)
save("resourcepacks.json", packs)
save("active_effective_overrides.json", list(effective_overrides.values()))
save("resourcepack_texture_assets.json", pack_assets)
save("namespace_coverage.json", sorted(coverage, key=lambda r: r["unmatched_count"], reverse=True))
save("focus_texture_layouts.json", focus)
save("builtin_resourcepacks.json", builtins)
save("unmatched_mod_textures.json", [r for p, r in base.items() if p not in effective_overrides])

lines = ["Aetherfall Whimscape companion: read-only resource audit", "",
         f"Installed mod JARs: {len(mods)}",
         f"PNG records in top-level JAR assets: {len(assets)}",
         f"Unique PNG resource paths: {len(base)}",
         f"Paths matched by selected pack overrides: {summary['unique_mod_png_paths_with_selected_pack_override']}",
         f"Paths unmatched by selected pack overrides: {summary['unique_mod_png_paths_without_selected_pack_override']}",
         "", "Focus namespaces:"]
for ns in FOCUS:
    f = focus[ns]
    c = f["coverage"]
    lines.append(f"- {ns}: {c['base_unique_png_count']} PNGs; {c['selected_pack_override_count']} matched, {c['unmatched_count']} unmatched")
    lines.append("  Categories: " + json.dumps(c["base_categories"], ensure_ascii=False))
    lines.append("  Override providers: " + json.dumps(c["active_override_providers"], ensure_ascii=False))
    for m in f["mods"]:
        lines.append("  " + m["file"] + " " + json.dumps(m["metadata"], ensure_ascii=False))
lines.extend(["", "Unresolved selected resource layers: " + ", ".join(unresolved), "", "Largest unmatched namespaces:"])
for c in sorted(coverage, key=lambda r: r["unmatched_count"], reverse=True)[:25]:
    lines.append(f"- {c['namespace']}: {c['unmatched_count']}/{c['base_unique_png_count']}")
lines.extend(["", "Scope limits:"] + ["- " + x for x in limits])
lines.extend(["", "Errors: " + str(len(errors))])
(OUT/"report.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
print(json.dumps(summary, ensure_ascii=False, indent=2))
