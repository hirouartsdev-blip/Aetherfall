from pathlib import Path
import hashlib
import json
import zipfile

root = Path(__file__).resolve().parent
report = json.loads((root / "profile-build.json").read_text(encoding="utf-8"))
profile = Path(report["physical_destination"])
source = Path(report["source"])
probe = json.loads((root / "audit/terrain-probe.json").read_text())
snapshot = json.loads((root / "visual-snapshot.json").read_text(encoding="utf-8"))
checks = {}
checks["copied_visual_snapshot_intact"] = all(hashlib.sha256((profile / name).read_bytes()).hexdigest() == digest for name, digest in snapshot["files"].items())
checks["retained_mods_identical"] = all(hashlib.sha256(f.read_bytes()).digest() == hashlib.sha256((source / "mods" / f.name).read_bytes()).digest() for f in (profile / "mods").glob("*.jar") if f.name != report["terrain_package"])
checks["no_original_worlds_copied"] = not any((profile / "saves").iterdir())
checks["independent_profile_guid"] = json.loads((profile / "minecraftinstance.json").read_text(encoding="utf-8"))["guid"] != json.loads((source / "minecraftinstance.json").read_text(encoding="utf-8-sig"))["guid"]
checks["profile_directory_resolves"] = Path(report["profile_path"]).resolve() == profile.resolve()
checks["excluded_worldgen_preserved_in_original_only"] = all(not (profile / "mods" / f["file"]).exists() and (source / "mods" / f["file"]).exists() for f in report["removed_files"])
checks["all_required_dependency_ids_present"] = not json.loads((root / "audit/profile-dependencies.json").read_text())["missing_required_ids"]
checks["terrain_registry_test_passed"] = probe["registry_load"] == "passed" and probe["biome_feature_order"] == "passed"
checks["river_biomes_detected"] = len(probe["river_positions"]) >= 1
with zipfile.ZipFile(profile / "mods" / report["terrain_package"]) as z:
    checks["packaged_terrain_matches_tested_data"] = all(z.read(f.relative_to(root / "pack").as_posix()) == f.read_bytes() for f in (root / "pack").rglob("*") if f.is_file())
launcher = json.loads(Path(r"C:\Users\Alan\curseforge\minecraft\Install\launcher_profiles.json").read_text(encoding="utf-8"))
checks["launcher_registration_present"] = launcher["profiles"][report["profile_name"]]["gameDir"].rstrip("\\/") == report["profile_path"]
result = {"checks": checks, "all_passed": all(checks.values()),
          "installed_mod_jars": len(list((profile / "mods").glob("*.jar"))),
          "full_modded_client_visual_test": "pending", "visual_snapshot": report["visual_snapshot"],
          "river_examples": probe["river_positions"][:3]}
for path in [root / "verification.json", profile / "JJTHUNDER-VERIFICATION.json"]:
    path.write_text(json.dumps(result, indent=2) + "\n")
print(json.dumps(result, indent=2))
assert result["all_passed"]
