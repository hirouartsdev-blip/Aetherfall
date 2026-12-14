"""Install only the audited add-on JAR, preserving every existing profile file."""
from __future__ import annotations
from datetime import datetime, timezone, timedelta
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PROFILE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")
JAR_NAME = "aetherfall-pack-fixes-1.21.1-0.1.0.jar"


def sha(path):
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""): h.update(block)
    return h.hexdigest()


def dump(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def game_closed():
    # Do not print a Java command line: it can contain authentication tokens.
    command = r"""$g=@(Get-CimInstance Win32_Process | Where-Object { ($_.Name -in @('java.exe','javaw.exe')) -and ($_.CommandLine -notmatch 'GradleDaemon|GradleWorkerMain|jdt\.ls|javap') -and ($_.CommandLine -match 'cpw\.mods\.bootstraplauncher\.BootstrapLauncher|net\.minecraft\.client\.main\.Main|net\.neoforged\.devlaunch\.Main') }); if($g.Count -gt 0){Write-Output 'GAME_ACTIVE';exit 2};Write-Output 'GAME_CLOSED'"""
    result = subprocess.run(["powershell", "-NoProfile", "-Command", command], capture_output=True, text=True)
    if result.returncode != 0 or result.stdout.strip() != "GAME_CLOSED":
        raise RuntimeError("Minecraft is active; the add-on is prepared but no profile files were changed.")


def inventory():
    result = {}
    for name in ("mods", "config", "defaultconfigs", "shaderpacks", "resourcepacks"):
        for path in sorted((PROFILE / name).rglob("*")):
            if path.is_file(): result[path.relative_to(PROFILE).as_posix()] = sha(path)
    for name in ("options.txt", "minecraftinstance.json", "essential/Essential (neoforge_1.21.1).jar"):
        path = PROFILE / name
        if path.is_file(): result[name] = sha(path)
    return result


def main():
    game_closed()
    validation = json.loads((ROOT / "delivery/validation.json").read_text(encoding="utf-8"))
    if validation["status"] != "PASS": raise RuntimeError("Validation has not passed")
    source = ROOT / "delivery" / JAR_NAME
    if sha(source) != validation["jar_sha256"]: raise RuntimeError("Delivery JAR changed after validation")
    baseline = json.loads((ROOT / "audit/inventory/baseline.json").read_text(encoding="utf-8"))
    records = {row["file"]: row for row in baseline["top_level_jars"]}
    targets = {repair["source_jar"] for repair in json.loads((ROOT / "audit/resource-repairs.json").read_text(encoding="utf-8"))}
    targets.update({"Create-Structures-Arise-1.21.1-NeoForge-176.49.49.jar", "geckolib-neoforge-1.21.1-4.9.3.jar", "vital_herbs-7.0.0-neoforge-1.21.1.jar"})
    for name in targets:
        path = PROFILE / "mods" / name
        if not path.is_file() or sha(path) != records[name]["sha256"]:
            raise RuntimeError("An audited dependency changed; do not install stale resource repairs: " + name)
    instance = json.loads((PROFILE / "minecraftinstance.json").read_text(encoding="utf-8-sig"))
    if instance["gameVersion"] != "1.21.1" or instance["baseModLoader"]["forgeVersion"] != "21.1.259":
        raise RuntimeError("The Minecraft/NeoForge profile version changed")
    with zipfile.ZipFile(source) as z:
        if z.testzip() is not None: raise RuntimeError("Damaged add-on archive")
        if any("smoke" in n.lower() for n in z.namelist()): raise RuntimeError("A test harness leaked into the delivery JAR")
    target = PROFILE / "mods" / JAR_NAME
    if target.exists():
        if sha(target) == validation["jar_sha256"]:
            print("The validated add-on is already installed.")
            return
        raise RuntimeError("A different add-on with the same name is already present")
    older = list((PROFILE / "mods").glob("aetherfall-pack-fixes-*.jar"))
    if older: raise RuntimeError("An older add-on is present; review its update/backup separately")
    before = inventory()
    stamp = datetime.now(timezone(timedelta(hours=-3))).strftime("%Y%m%d-%H%M%S")
    backup = PROFILE / "backups/aetherfall-pack-fixes" / stamp
    backup.mkdir(parents=True, exist_ok=False)
    # These backups document the visual settings; installation never replaces them.
    for rel in ("options.txt", "config/iris.properties", "config/DistantHorizons.toml", "minecraftinstance.json"):
        dest = backup / "preserved" / rel
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(PROFILE / rel, dest)
    receipt = {"profile": str(PROFILE), "created_brt": stamp, "added_jar": "mods/" + JAR_NAME,
               "jar_sha256": validation["jar_sha256"], "backup": str(backup), "preserved_sha256": before,
               "production_worlds_written": False, "runtime_fps": "NOT_MEASURED"}
    dump(backup / "installation.json", receipt)
    shutil.copy2(ROOT / "scripts/Reverter.ps1", backup / "Reverter.ps1")
    game_closed()
    temp = target.with_suffix(".jar.pending")
    try:
        shutil.copy2(source, temp)
        if sha(temp) != validation["jar_sha256"]: raise RuntimeError("JAR copy integrity failed")
        temp.replace(target)
        after = inventory()
        added = after.pop("mods/" + JAR_NAME, None)
        if added != validation["jar_sha256"] or before != after:
            raise RuntimeError("An existing profile file changed during installation")
    except Exception:
        if target.is_file() and sha(target) == validation["jar_sha256"]: target.unlink()
        if temp.is_file(): temp.unlink()
        raise
    receipt["installed"] = True
    receipt["preserved_files_verified"] = len(before)
    dump(backup / "installation.json", receipt)
    dump(ROOT / "delivery/installation.json", receipt)
    print(json.dumps({"installed": str(target), "sha256": validation["jar_sha256"], "preserved_files": len(before), "backup": str(backup)}, ensure_ascii=False))


if __name__ == "__main__": main()
