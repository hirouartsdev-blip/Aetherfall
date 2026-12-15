"""Stage/apply a narrow, reversible Aetherfall configuration preset."""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import tempfile
import tomllib
from datetime import datetime, timezone, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parent
PROFILE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")
BSL = "BSL_v10.1.1 + Clrwl_1.0.5.zip"
RUN = ROOT / "run.json"


def sha(data):
    return hashlib.sha256(data).hexdigest()


def dump(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def game_guard():
    # Do not expose a Java command line: it can contain authentication tokens.
    # Some launchers put --gameDir inside an argument file. Match the Java main
    # class too, and stop for any active Minecraft client when its path is hidden.
    command = r"""$g=@(Get-CimInstance Win32_Process | Where-Object { ($_.Name -in @('java.exe','javaw.exe')) -and ($_.CommandLine -notmatch 'GradleDaemon|GradleWorkerMain|jdt\.ls|javap') -and ($_.CommandLine -match 'cpw\.mods\.bootstraplauncher\.BootstrapLauncher|net\.minecraft\.client\.main\.Main|net\.fabricmc\.loader.*KnotClient|--launchTarget\s+(neo)?forgeclient') }); if($g.Count -gt 0){ Write-Output 'GAME_ACTIVE'; exit 2 } else { Write-Output 'GAME_CLOSED' }"""
    r = subprocess.run(["powershell", "-NoProfile", "-Command", command], capture_output=True, text=True)
    if r.returncode != 0 or r.stdout.strip() != "GAME_CLOSED":
        raise RuntimeError("Minecraft may be active. Configuration writes stopped.")


def replace_line(text, key, value, sep="=", append=False):
    pattern = re.compile(r"(?m)^(?P<prefix>[ \t]*" + re.escape(key) + r"[ \t]*" + re.escape(sep) + r"[ \t]*)(?P<value>[^\r\n]*)(?P<cr>\r?)$")
    hits = list(pattern.finditer(text))
    if not hits and append:
        newline = "\r\n" if "\r\n" in text else "\n"
        return text.rstrip("\r\n") + newline + key + sep + value + newline
    if len(hits) != 1:
        raise ValueError(f"Expected exactly one key {key}, found {len(hits)}")
    return pattern.sub(lambda m: m["prefix"] + value + m["cr"], text)


def replace_json_scalar(text, key, value):
    pattern = re.compile(r'("' + re.escape(key) + r'"\s*:\s*)(true|false|null|\d+|"(?:[^"\\]|\\.)*")')
    if len(list(pattern.finditer(text))) != 1:
        raise ValueError(f"Expected unique JSON key {key}")
    return pattern.sub(lambda m: m[1] + json.dumps(value), text)


def protected_inventory(excluded):
    found = {}
    for dirname in ("mods", "resourcepacks", "shaderpacks", "config", "defaultconfigs"):
        for path in sorted((PROFILE / dirname).rglob("*")):
            if path.is_file():
                rel = path.relative_to(PROFILE).as_posix()
                if rel not in excluded:
                    found[rel] = sha(path.read_bytes())
    return found


def stage(refresh=False, restore_packs=False):
    if RUN.exists() and not refresh:
        raise RuntimeError("An existing run is present; inspect it instead of replacing its baseline.")
    # Staging only reads the profile and writes review files in this workspace.
    # apply() checks the game process and every source hash before any profile write.
    saved_packs = None
    if restore_packs:
        saved_packs = json.loads(RUN.read_text(encoding="utf-8"))["resourcePacks"]
        for pack in json.loads(saved_packs):
            if pack.startswith("file/"):
                pack_path = PROFILE / "resourcepacks" / pack.removeprefix("file/")
                if not pack_path.is_file():
                    raise RuntimeError(f"Previously selected texture pack is missing: {pack}")
    stamp = datetime.now(timezone(timedelta(hours=-3))).strftime("%Y%m%d-%H%M%S")
    if refresh:
        history = ROOT / "history" / stamp
        history.mkdir(parents=True, exist_ok=False)
        for name in ("run.json", "plan.json", "last-attempt.json"):
            if (ROOT / name).exists():
                shutil.copy2(ROOT / name, history / name)
    changes = {}
    plan = {}

    def modify(rel, settings, kind="properties", append=False):
        raw = (PROFILE / rel).read_bytes()
        text = raw.decode("utf-8-sig")
        old_text = text
        for key, value in settings.items():
            if kind == "json":
                text = replace_json_scalar(text, key, value)
            else:
                text = replace_line(text, key, value, ":" if kind == "options" else "=", append)
        result = (b"\xef\xbb\xbf" if raw.startswith(b"\xef\xbb\xbf") else b"") + text.encode("utf-8")
        if result == raw:
            return
        if kind == "json":
            before = json.loads(old_text)
            after = json.loads(text)
            for key in settings:
                before.pop(key)
                after.pop(key)
            assert before == after, "Unintended instance metadata changes"
        elif rel.endswith(".toml"):
            tomllib.loads(text)
        target = ROOT / "staged" / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(result)
        changes[rel] = {"before_sha256": sha(raw), "after_sha256": sha(result)}
        plan[rel] = settings

    modify("minecraftinstance.json", {"isMemoryOverride": True, "allocatedMemory": 8192}, "json")
    option_settings = {"renderDistance": "6", "simulationDistance": "6", "particles": "1",
                       "maxFps": "60", "enableVsync": "false"}
    if saved_packs is not None:
        option_settings["resourcePacks"] = saved_packs
    modify("options.txt", option_settings, "options")
    modify("config/iris.properties", {"enableShaders": "true", "shaderPack": BSL})
    modify("shaderpacks/" + BSL + ".txt", {
        "AO": "false", "LIGHT_SHAFT": "false", "SHADOW": "true",
        "SHADOW_COLOR": "false", "SHADOW_FILTER": "false",
        "shadowMapResolution": "1024", "shadowDistance": "128.0",
        "CLOUDS": "1", "REFLECTION": "1", "REFLECTION_TRANSLUCENT": "false",
        "REFLECTION_LOD": "0", "ADVANCED_MATERIALS": "false", "PARALLAX": "false",
        "WATER_PARALLAX": "false", "MULTICOLORED_BLOCKLIGHT": "false",
        "DOF": "false", "MOTION_BLUR": "false", "FXAA": "true", "TAA": "false",
        "DYNAMIC_HANDLIGHT": "2",
    }, append=True)
    modify("config/DistantHorizons.toml", {
        "numberOfThreads": "2", "threadRunTimeRatio": '"0.5"',
        "lodChunkRenderDistanceRadius": "50", "horizontalQuality": '"MEDIUM"',
        "verticalQuality": '"MEDIUM"', "maxHorizontalResolution": '"TWO_BLOCKS"',
        "lodBiomeBlending": "0", "vanillaFadeMode": '"SINGLE_PASS"',
    })
    modify("config/sodiumdynamiclights-client.toml", {"mode": '"FAST"', "self": "false"})
    modify("config/sound_physics_remastered/soundphysics.properties", {
        "environment_evaluation_ray_count": "16", "environment_evaluation_ray_bounces": "2",
    })
    modify("config/particular-common.toml", {"fallingLeaves": "false"})
    original_options = dict(line.split(":", 1) for line in (PROFILE / "options.txt").read_text(encoding="utf-8").splitlines() if ":" in line)
    manifest = {
        "profile": str(PROFILE), "target": {"cpu": "Ryzen 5 3500", "ram_gb": 16, "gpu": "RX 560 4 GB"},
        "created_brt": stamp, "backup": str(PROFILE / "performance-backups" / (stamp + "-rx560")),
        "changes": changes, "settings": plan,
        "protected": protected_inventory(set(changes)),
        "resourcePacks": saved_packs if saved_packs is not None else original_options["resourcePacks"],
        "runtime_test": "NOT_RUN; host hardware differs from target",
    }
    dump(RUN, manifest)
    dump(ROOT / "plan.json", {"target": manifest["target"], "settings": plan, "protected_files": len(manifest["protected"])})
    print(json.dumps({"stage": "PASS", "files_to_change": len(changes), "protected_files": len(manifest["protected"]), "plan": str(ROOT / "plan.json")}, ensure_ascii=False))


def atomic_write(path, data):
    with tempfile.NamedTemporaryFile(dir=path.parent, prefix=path.name + ".rx560-", delete=False) as temp:
        temp.write(data)
        temp_name = temp.name
    Path(temp_name).replace(path)


def apply():
    game_guard()
    manifest = json.loads(RUN.read_text(encoding="utf-8"))
    backup = Path(manifest["backup"])
    if backup.exists():
        # A failed, restored attempt retains its audit trail. A later attempt
        # receives a new backup directory; never overwrite that audit trail.
        stamp = datetime.now(timezone(timedelta(hours=-3))).strftime("%Y%m%d-%H%M%S")
        backup = PROFILE / "performance-backups" / (stamp + "-rx560")
        if backup.exists():
            raise RuntimeError("Backup already exists; will not overwrite an earlier installation.")
        manifest["backup"] = str(backup)
        dump(RUN, manifest)
    for rel, info in manifest["changes"].items():
        if sha((PROFILE / rel).read_bytes()) != info["before_sha256"]:
            raise RuntimeError(f"File changed after staging: {rel}")
        if sha((ROOT / "staged" / rel).read_bytes()) != info["after_sha256"]:
            raise RuntimeError(f"Staged file changed: {rel}")
    for rel in manifest["changes"]:
        dest = backup / rel
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(PROFILE / rel, dest)
        assert sha(dest.read_bytes()) == manifest["changes"][rel]["before_sha256"]
    dump(backup / "receipt.json", manifest)
    modified = []
    try:
        for rel in manifest["changes"]:
            atomic_write(PROFILE / rel, (ROOT / "staged" / rel).read_bytes())
            modified.append(rel)
        verify()
    except Exception as error:
        for rel in reversed(modified):
            atomic_write(PROFILE / rel, (backup / rel).read_bytes())
        dump(ROOT / "last-attempt.json", {"status": "RESTORED_AFTER_VALIDATION_FAILURE", "error": str(error), "backup": str(backup)})
        raise
    shutil.copy2(ROOT / "revert.ps1", backup / "revert.ps1")
    dump(ROOT / "last-attempt.json", {"status": "INSTALLED_STATIC_VALIDATION_PASS", "backup": str(backup), "runtime_fps": "NOT_MEASURED"})
    print(json.dumps({"installed": True, "backup": str(backup), "modified_files": len(modified)}, ensure_ascii=False))


def verify():
    manifest = json.loads(RUN.read_text(encoding="utf-8"))
    for rel, info in manifest["changes"].items():
        assert sha((PROFILE / rel).read_bytes()) == info["after_sha256"], rel
    after_protected = protected_inventory(set(manifest["changes"]))
    assert after_protected == manifest["protected"], "An untouched mod/texture/shader/config changed"
    for rel in manifest["changes"]:
        text = (PROFILE / rel).read_text(encoding="utf-8-sig")
        if rel.endswith(".toml"):
            tomllib.loads(text)
        elif rel.endswith(".json"):
            json.loads(text)
    opts = dict(line.split(":", 1) for line in (PROFILE / "options.txt").read_text(encoding="utf-8").splitlines() if ":" in line)
    assert opts["resourcePacks"] == manifest["resourcePacks"]
    assert opts["renderDistance"] == "6" and opts["simulationDistance"] == "6"
    dh = tomllib.loads((PROFILE / "config/DistantHorizons.toml").read_text(encoding="utf-8"))
    q = dh["client"]["advanced"]["graphics"]["quality"]
    assert q["lodChunkRenderDistanceRadius"] >= 50
    assert dh["common"]["worldGenerator"]["generatorPlan"] == "SURFACE_THEN_CHUNKS"
    assert dh["common"]["worldGenerator"]["chunkGeneratorMode"] == "FEATURES"
    mi = json.loads((PROFILE / "minecraftinstance.json").read_text(encoding="utf-8-sig"))
    assert mi["isMemoryOverride"] is True and mi["allocatedMemory"] == 8192
    result = {"static_validation": "PASS", "modified_files": len(manifest["changes"]),
              "protected_files_sha256_unchanged": len(after_protected), "resource_pack_order_preserved": True,
              "dh_chunks": q["lodChunkRenderDistanceRadius"], "memory_mb": mi["allocatedMemory"],
              "worlds_or_lod_databases_written": False, "runtime_fps": "NOT_MEASURED"}
    dump(ROOT / "verification.json", result)
    print(json.dumps(result, ensure_ascii=False))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=("stage", "refresh", "repair", "apply", "verify"))
    action = parser.parse_args().action
    {"stage": stage, "refresh": lambda: stage(refresh=True),
     "repair": lambda: stage(refresh=True, restore_packs=True),
     "apply": apply, "verify": verify}[action]()
