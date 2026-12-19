from pathlib import Path
import hashlib
import json
import zipfile
from build_fusion import ROOT, INSTANCE

report = json.loads((ROOT / "build-report.json").read_text())
missing = []; changed_assets = []; climates = []; atlases = []
with zipfile.ZipFile(report["artifact"]) as destination:
    names = set(destination.namelist())
    for source in report["sources"]:
        with zipfile.ZipFile(INSTANCE / "mods" / source["file"]) as original:
            for name in original.namelist():
                if name.endswith("/"): continue
                if name.startswith(("assets/", "trees/")) or "/recipe/" in name or name.endswith(".class"):
                    if name not in names: missing.append(name)
                if name.startswith("assets/") and "/atlases/" not in name and original.read(name) != destination.read(name):
                    changed_assets.append(name)
                if name.startswith("assets/") and "/atlases/" in name and name.endswith(".json"):
                    expected = json.loads(original.read(name)).get("sources", [])
                    actual = json.loads(destination.read(name)).get("sources", [])
                    assert all(item in actual for item in expected), name
                    atlases.append(name)
                if "/worldgen/biome/" in name and "/tags/" not in name and name.startswith(tuple("data/" + ns + "/" for ns in ["biomesoplenty", "terralith", "regions_unexplored", "natures_spirit"])):
                    import json5
                    expected = json5.loads(original.read(name).decode())
                    actual = json.loads(destination.read(name))
                    assert actual.get("temperature") == expected.get("temperature"), name
                    climates.append(name)
    counts = {"classes": sum(n.endswith(".class") for n in names),
              "recipe_files": sum("/recipe/" in n for n in names),
              "asset_files": sum(n.startswith("assets/") for n in names),
              "tree_resources": sum(n.startswith("trees/") for n in names)}
assert not missing and not changed_assets
result = {"artifact_sha256": report["artifact_sha256"], "all_source_content_paths_preserved": not missing,
          "original_non_atlas_assets_unchanged": not changed_assets, "all_atlas_sources_preserved": True,
          "original_biome_climate_preserved": len(climates), "counts": counts}
(ROOT / "content-verification.json").write_text(json.dumps(result, indent=2) + "\n")
print(json.dumps(result, indent=2))
