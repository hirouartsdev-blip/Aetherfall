"""Install the validated local artifact into the separate JJThunder profile only."""
from pathlib import Path
import datetime
import hashlib
import json
import os
import shutil
import zipfile
import tomllib
import io
from build_fusion import ROOT, INSTANCE, SOURCES

profile = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall - JJThunder").resolve()
assert profile != INSTANCE.resolve()
assert profile.name == "Aetherfall - JJThunder"
report = json.loads((ROOT / "build-report.json").read_text())
artifact = Path(report["artifact"])
digest = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
assert digest(artifact) == report["artifact_sha256"]
content = json.loads((ROOT / "content-verification.json").read_text())
assert content["artifact_sha256"] == report["artifact_sha256"]
assert content["all_source_content_paths_preserved"] and content["original_non_atlas_assets_unchanged"] and content["all_atlas_sources_preserved"]
runtime = ROOT / "audit/fusion-runtime.log"
assert runtime.stat().st_mtime > artifact.stat().st_mtime
assert "FUSION_PROBE_PASSED" in runtime.read_text(errors="replace")
assert "/ERROR]" not in runtime.read_text(errors="replace")
probe_path = ROOT / "test-server/fusion-probe-result.json"
assert probe_path.stat().st_mtime > artifact.stat().st_mtime
probe = json.loads(probe_path.read_text())
assert probe["original_relief_and_river"] == "passed"
for source in report["sources"]:
    assert digest(INSTANCE / "mods" / source["file"]) == source["sha256"]

mods = profile / "mods"
old_names = set(SOURCES) | {"aetherfall-unified-world-1.21.1-0.2.0.jar", "aetherfall-jjthunder-0.9-local-port-1.21.1-0.1.0.jar"}
replaced = sorted(p for p in mods.glob("*.jar") if p.name in old_names)
ids = {"minecraft", "neoforge", "java"}; requirements = []
def inventory(data):
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        for name in ["META-INF/neoforge.mods.toml", "META-INF/mods.toml"]:
            if name in archive.namelist():
                info = tomllib.loads(archive.read(name).decode())
                ids.update(m["modId"] for m in info.get("mods", []))
                for owner, entries in info.get("dependencies", {}).items():
                    requirements.extend((owner, e["modId"]) for e in entries if e.get("type") == "required" or e.get("mandatory") is True)
                break
        if "META-INF/jarjar/metadata.json" in archive.namelist():
            for embedded in json.loads(archive.read("META-INF/jarjar/metadata.json")).get("jars", []):
                inventory(archive.read(embedded["path"]))
for path in [p for p in mods.glob("*.jar") if p.name not in old_names] + [artifact]:
    inventory(path.read_bytes())
missing = [(owner, dependency) for owner, dependency in requirements if dependency not in ids]
assert not missing, missing
assert not (mods / "fusion-probe.jar").exists()
assert not (mods / artifact.name).exists(), "Already installed; inspect before updating"
metadata_path = profile / "minecraftinstance.json"
metadata_bytes = metadata_path.read_bytes()
metadata = json.loads(metadata_bytes.decode("utf-8-sig"))
worlds_before = sorted(p.name for p in (profile / "saves").iterdir())
untouched = {str(p.relative_to(profile)): digest(p) for folder in ["resourcepacks", "shaderpacks"] for p in (profile / folder).rglob("*") if p.is_file()}
untouched.update({str(p.relative_to(profile)): digest(p) for p in [profile / "options.txt", profile / "config/iris.properties"] if p.exists()})
stamp = datetime.datetime.now().strftime("%Y%m%d-%H%M%S")
backup = profile / "unified-world-backups" / stamp
backup.mkdir(parents=True)
shutil.copy2(metadata_path, backup / (metadata_path.name + ".backup"))
(backup / "visual-files-before.json").write_text(json.dumps(untouched, indent=2))
staged = mods / (artifact.name + ".staged")
shutil.copy2(artifact, staged)
assert digest(staged) == report["artifact_sha256"]
moved = []
try:
    for file in replaced:
        assert file.resolve().is_relative_to(profile)
        target = backup / file.name
        assert target.resolve().is_relative_to(profile)
        file.rename(target)
        moved.append(file)
    staged.rename(mods / artifact.name)
    metadata["installedAddons"] = [addon for addon in metadata["installedAddons"] if addon.get("fileNameOnDisk") not in old_names and addon.get("installedFile", {}).get("fileName") not in old_names]
    assert metadata_path.read_bytes() == metadata_bytes, "Launcher changed metadata during installation"
    temp = profile / "minecraftinstance.unified.tmp"
    temp.write_text(json.dumps(metadata, ensure_ascii=False, indent=2), encoding="utf-8")
    os.replace(temp, metadata_path)
except Exception:
    for file in moved:
        (backup / file.name).rename(file)
    installed = mods / artifact.name
    if installed.exists(): installed.rename(backup / (artifact.name + ".failed"))
    raise

checks = {
    "all_required_dependency_ids_present": not missing,
    "installed_artifact_matches_validated_build": digest(mods / artifact.name) == report["artifact_sha256"],
    "separate_source_jars_absent": all(not (mods / name).exists() for name in old_names),
    "visual_files_unchanged": all(digest(profile / name) == expected for name, expected in untouched.items()),
    "world_folders_unchanged": worlds_before == sorted(p.name for p in (profile / "saves").iterdir()),
    "original_source_mods_unchanged": all(digest(INSTANCE / "mods" / s["file"]) == s["sha256"] for s in report["sources"]),
    "test_probe_not_installed": not (mods / "fusion-probe.jar").exists(),
}
result = {"profile": str(profile), "profile_guid": metadata["guid"], "artifact": str(mods / artifact.name),
          "sha256": report["artifact_sha256"], "backup": str(backup), "replaced_files": [p.name for p in replaced],
          "checks": checks, "all_passed": all(checks.values()), "runtime_probe": probe,
          "full_client_render_and_play_test": "pending", "internal_component_ids": report["internal_mod_ids"],
          "external_libraries": ["GlitchCore", "TerraBlender", "Lithostitched", "Quark", "Zeta"],
          "installed_at": datetime.datetime.now().astimezone().isoformat()}
for path in [ROOT / "installation.json", profile / "UNIFIED-WORLD-VERIFICATION.json"]:
    path.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
report["status"] = "installed; modded registry, recipes, trees, biome ordering, sampled relief and river passed; full client visual test pending"
(ROOT / "build-report.json").write_text(json.dumps(report, indent=2) + "\n")
assert result["all_passed"]
print(json.dumps({k: v for k, v in result.items() if k != "runtime_probe"}, indent=2))
