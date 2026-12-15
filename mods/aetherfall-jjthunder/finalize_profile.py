"""Package the verified local port and add a new Minecraft Launcher profile."""
from pathlib import Path
import copy
import datetime as dt
import hashlib
import json
import os
import shutil
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parent
INSTALL = Path(r"C:\Users\Alan\curseforge\minecraft\Install")


def main():
    report = json.loads((ROOT / "profile-build.json").read_text(encoding="utf-8"))
    probe = json.loads((ROOT / "audit/terrain-probe.json").read_text())
    assert probe["registry_load"] == "passed"
    assert probe["river_positions"], "Rivers not reached in the test"
    destination = Path(report["physical_destination"])
    visible = Path(report["profile_path"])
    assert visible.is_dir() and visible.resolve() == destination.resolve(), "Perfil precisa do vínculo de diretório correto"
    metadata = '''modLoader="lowcodefml"
loaderVersion="[4,)"
license="Upstream JJThunder assets: All Rights Reserved; private local adaptation"
showAsResourcePack=false

[[mods]]
modId="aetherfall_jjthunder"
version="0.1.0"
displayName="Aetherfall: JJThunder 0.9 - Local 1.21.1"
authors="Terrain by jjthunder99; local integration for Alan"
displayURL="https://modrinth.com/datapack/jjthunder-to-the-max"
description="Private local schema adaptation of JJThunder To The Max 0.9.0 terrain and rivers for Aetherfall on Minecraft 1.21.1. Not an official JJThunder release. New worlds only."

[[dependencies.aetherfall_jjthunder]]
modId="minecraft"
type="required"
versionRange="[1.21.1]"
ordering="NONE"
side="BOTH"

[[dependencies.aetherfall_jjthunder]]
modId="neoforge"
type="required"
versionRange="[21.1.259,)"
ordering="NONE"
side="BOTH"
'''
    for incompatible in ["terralith", "biomesoplenty", "regions_unexplored", "natures_spirit"]:
        metadata += f'''\n[[dependencies.aetherfall_jjthunder]]
modId="{incompatible}"
type="incompatible"
versionRange="*"
ordering="NONE"
side="BOTH"
'''
    tomllib.loads(metadata)
    jar_name = "aetherfall-jjthunder-0.9-local-port-1.21.1-0.1.0.jar"
    jar = ROOT / jar_name
    with zipfile.ZipFile(jar, "w", zipfile.ZIP_DEFLATED) as archive:
        for f in sorted((ROOT / "pack").rglob("*")):
            if f.is_file():
                archive.write(f, f.relative_to(ROOT / "pack").as_posix())
        archive.writestr("META-INF/neoforge.mods.toml", metadata)
    with zipfile.ZipFile(jar) as archive:
        assert archive.testzip() is None
        assert not any(n.endswith(".class") for n in archive.namelist())
    shutil.copy2(jar, destination / "mods" / jar_name)

    # Copy only the latest presentation configuration, without overwriting any
    # gameplay changes made specifically for the new profile.
    source = Path(report["source"])
    for relative in ["options.txt", "config/iris.properties"]:
        shutil.copy2(source / relative, destination / relative)

    launcher_file = INSTALL / "launcher_profiles.json"
    original_bytes = launcher_file.read_bytes()
    launcher = json.loads(original_bytes)
    old_profiles = copy.deepcopy(launcher["profiles"])
    assert report["profile_name"] not in old_profiles, "Já existe uma instalação com este nome"
    original = next(p for p in old_profiles.values() if p.get("gameDir", "").rstrip("\\/") == str(source))
    entry = copy.deepcopy(original)
    entry["name"] = report["profile_name"]
    entry["gameDir"] = str(visible) + "\\"
    source_guid = json.loads((source / "minecraftinstance.json").read_text(encoding="utf-8-sig"))["guid"]
    entry["javaArgs"] = original.get("javaArgs", "").replace(str(source), str(visible)).replace(source_guid, report["profile_guid"])
    now = dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")
    entry["created"] = now
    entry["lastUsed"] = now
    launcher["profiles"][report["profile_name"]] = entry
    (ROOT / "audit/launcher_profiles.before.json").write_bytes(original_bytes)
    assert launcher_file.read_bytes() == original_bytes, "Launcher alterado em paralelo; tente o registro novamente"
    temp = launcher_file.with_name("launcher_profiles.aetherfall-jjthunder.tmp")
    with temp.open("xb") as handle:
        handle.write((json.dumps(launcher, indent=2, ensure_ascii=False) + "\n").encode("utf-8"))
    os.replace(temp, launcher_file)
    actual = json.loads(launcher_file.read_bytes())
    assert all(actual["profiles"][key] == value for key, value in old_profiles.items())
    assert actual["profiles"][report["profile_name"]] == entry
    report.update({"stage": "installed and registered in Minecraft Launcher",
                   "terrain_package": jar_name, "terrain_package_sha256": hashlib.sha256(jar.read_bytes()).hexdigest(),
                   "terrain_package_version": "0.9.0 terrain, local 1.21.1 adaptation 0.1.0",
                   "launcher_registered": True, "original_launcher_profiles_preserved": True,
                   "ui_verification": "Windows capture unavailable; file registration verified",
                   "vanilla_registry_and_terrain_probe": "passed",
                   "full_modded_client_visual_test": "pending"})
    (ROOT / "profile-build.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    (destination / "JJTHUNDER-INSTALLATION.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({k:report[k] for k in ["profile_name", "profile_path", "stage", "terrain_package", "launcher_registered", "full_modded_client_visual_test"]}, indent=2))


if __name__ == "__main__":
    main()
