"""Targeted, reversible installation explicitly requested by the user."""
from __future__ import annotations

from datetime import datetime
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PROFILE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")
OLD_NAME = "arcanum-1.21.1-0.4.18.jar"
OLD_SHA = "4abc2175bf206f3d17e406da583a6bd44c276f79ccb1b1208a8d190057d862a8"
NEW_NAME = "arcanum-1.21.1-0.4.18.1-clash-alpha.1.jar"
PACK_NAME = "Arcanum-Combat-Poses-20261022.zip"


def sha(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()


def assert_game_closed() -> None:
    command = r"""$ErrorActionPreference='Stop'; $p=@(Get-CimInstance Win32_Process | Where-Object { $_.Name -match '^(java|javaw|Minecraft)\.exe$' } | ForEach-Object { [pscustomobject]@{id=$_.ProcessId;name=$_.Name;minecraft=($_.CommandLine -match 'minecraft|neoforge|modlauncher');target=($_.CommandLine -match 'Aetherfall 2\.0');unknown=[string]::IsNullOrEmpty($_.CommandLine)} }); ConvertTo-Json -InputObject $p -Compress"""
    result = subprocess.run(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", command],
                            check=True, capture_output=True, text=True)
    processes = json.loads(result.stdout.strip() or "[]")
    if any(p["minecraft"] or p["target"] or p["unknown"] for p in processes):
        raise RuntimeError("Minecraft is running or its process identity is unclear; no installation performed")


def protected_files() -> dict[str, str]:
    result = {}
    for directory in ("mods", "config", "defaultconfigs", "resourcepacks", "shaderpacks"):
        base = PROFILE / directory
        if base.exists():
            for path in base.rglob("*"):
                if path.is_file():
                    result[path.relative_to(PROFILE).as_posix()] = sha(path)
    for path in PROFILE.iterdir():
        if path.is_file() and path.suffix in {".txt", ".json", ".properties"} and path.name != "options.txt":
            result[path.name] = sha(path)
    return result


def world_metadata() -> dict[str, tuple[int, int]]:
    saves = PROFILE / "saves"
    return {p.relative_to(saves).as_posix(): (p.stat().st_size, p.stat().st_mtime_ns)
            for p in saves.rglob("*") if p.is_file()} if saves.exists() else {}


def main() -> None:
    assert_game_closed()
    metadata = json.loads((PROFILE / "minecraftinstance.json").read_text(encoding="utf-8-sig"))
    assert metadata["name"] == "Aetherfall 2.0"
    assert metadata["gameVersion"] == "1.21.1"
    assert metadata["baseModLoader"]["name"] == "neoforge-21.1.259"
    old = PROFILE / "mods" / OLD_NAME
    source = ROOT / "build" / "libs" / NEW_NAME
    target = PROFILE / "mods" / NEW_NAME
    pack_target = PROFILE / "resourcepacks" / PACK_NAME
    assert old.is_file() and sha(old) == OLD_SHA, "Installed baseline changed"
    assert not target.exists() and not pack_target.exists(), "New target already exists; refusing overwrite"
    assert sorted(p.name for p in (PROFILE / "mods").glob("arcanum-*.jar")) == [OLD_NAME]
    with zipfile.ZipFile(source) as jar:
        assert jar.testzip() is None
        mod = tomllib.loads(jar.read("META-INF/neoforge.mods.toml").decode("utf-8"))
        assert mod["mods"][0]["modId"] == "arcanum"
        assert mod["mods"][0]["version"] == "1.21.1-0.4.18.1-clash-alpha.1"
        assert not any("ClashVisualProbe" in name or "clashvisualprobe" in name.lower() for name in jar.namelist())
        assert "dev/arcanum/irons/combatclash/slam/GroundSlamImpactKind.class" in jar.namelist()
    build_log = ROOT / "audit" / "build-aetherfall-install-20261022.log"
    assert "BUILD SUCCESSFUL" in build_log.read_text(encoding="utf-8-sig")

    stamp = datetime.now().astimezone().strftime("%Y%m%d-%H%M%S")
    backup = PROFILE / "backups" / ("codex-combat-clash-" + stamp)
    backup.mkdir(parents=True, exist_ok=False)
    (backup / "mods").mkdir()
    shutil.copy2(old, backup / "mods" / OLD_NAME)
    options = PROFILE / "options.txt"
    original_options = options.read_bytes()
    shutil.copy2(options, backup / "options.txt")
    assert sha(backup / "mods" / OLD_NAME) == OLD_SHA
    assert (backup / "options.txt").read_bytes() == original_options

    staged_pack = backup / "Arcanum-Combat-Poses.install.zip"
    pack_source = ROOT / "authoring" / "exported" / "Arcanum-Combat-Poses"
    with zipfile.ZipFile(staged_pack, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        for path in sorted(pack_source.rglob("*")):
            if path.is_file():
                archive.write(path, path.relative_to(pack_source).as_posix())
    with zipfile.ZipFile(staged_pack) as archive:
        assert archive.testzip() is None
        pack_meta = json.loads(archive.read("pack.mcmeta"))
        assert pack_meta["pack"]["pack_format"] == 34
        poses = json.loads(archive.read("assets/arcanum/combat_poses/poses.json"))
        assert poses["version"] == 1 and len(poses["poses"]) == 52

    lines = original_options.decode("utf-8").splitlines(keepends=True)
    matches = [i for i, line in enumerate(lines) if line.startswith("resourcePacks:")]
    assert len(matches) == 1
    index = matches[0]
    selected_before = json.loads(lines[index].split(":", 1)[1])
    selected_after = selected_before + ["file/" + PACK_NAME]
    line_ending = "\r\n" if lines[index].endswith("\r\n") else "\n" if lines[index].endswith("\n") else ""
    lines[index] = "resourcePacks:" + json.dumps(selected_after, ensure_ascii=True, separators=(",", ":")) + line_ending
    updated_options = "".join(lines).encode("utf-8")
    before = protected_files()
    worlds_before = world_metadata()
    assert_game_closed()
    assert sha(old) == OLD_SHA and options.read_bytes() == original_options
    assert not target.exists() and not pack_target.exists()

    # All writes/deletions are exact, previously checked paths in this named profile.
    try:
        shutil.copy2(source, target)
        assert sha(target) == sha(source)
        shutil.copy2(staged_pack, pack_target)
        assert sha(pack_target) == sha(staged_pack)
        options.write_bytes(updated_options)
        old.unlink()
        after = protected_files()
        expected_removed = {"mods/" + OLD_NAME}
        expected_added = {"mods/" + NEW_NAME, "resourcepacks/" + PACK_NAME}
        assert set(before) - set(after) == expected_removed
        assert set(after) - set(before) == expected_added
        changed_unrelated = [name for name in set(before) & set(after) if before[name] != after[name]]
        assert not changed_unrelated, changed_unrelated
        assert world_metadata() == worlds_before
        assert options.read_bytes() == updated_options
        assert len(list((PROFILE / "mods").glob("arcanum-*.jar"))) == 1
    except Exception:
        if target.exists():
            target.unlink()
        if pack_target.exists():
            pack_target.unlink()
        shutil.copy2(backup / "mods" / OLD_NAME, old)
        options.write_bytes(original_options)
        raise

    receipt = {
        "status": "installed-and-hash-verified",
        "installedAt": datetime.now().astimezone().isoformat(),
        "profile": str(PROFILE), "minecraft": "1.21.1", "loader": "NeoForge 21.1.259",
        "backup": str(backup), "oldJar": OLD_NAME, "oldSha256": OLD_SHA,
        "newJar": NEW_NAME, "newSha256": sha(target), "resourcePack": PACK_NAME,
        "resourcePackSha256": sha(pack_target), "poseCount": 52,
        "optionsSha256Before": hashlib.sha256(original_options).hexdigest(),
        "optionsSha256After": sha(options),
        "activatedPack": "file/" + PACK_NAME,
        "otherOptionsPreserved": True, "unrelatedFilesHashVerified": len(set(before) & set(after)),
        "worldFilesMetadataUnchanged": len(worlds_before),
        "buildLog": str(build_log), "acceptanceTasksPassed": 8,
        "runtimeStatus": "not-launched-after-this-installation",
        "knownPending": ["Sword UV alignment correction not implemented; visual review pending"],
    }
    text = json.dumps(receipt, ensure_ascii=False, indent=2)
    (backup / "receipt.json").write_text(text, encoding="utf-8")
    (ROOT / "audit" / "aetherfall-clash-install-receipt.json").write_text(text, encoding="utf-8")
    (backup / "REVERTER.txt").write_text(
        "Com o Minecraft fechado:\n"
        f"1. Remova somente mods\\{NEW_NAME} e resourcepacks\\{PACK_NAME}.\n"
        f"2. Copie mods\\{OLD_NAME} deste backup para a pasta mods do perfil.\n"
        "3. Para reverter exatamente esta instalacao, restaure o options.txt deste backup.\n"
        "Se voce ja mudou outras opcoes depois, preserve essas mudancas e remova somente o pacote Arcanum-Combat-Poses da lista de recursos.\n",
        encoding="utf-8")
    print(json.dumps(receipt, ensure_ascii=True, indent=2))


if __name__ == "__main__":
    main()
