"""Instala a integração FA Player / Punchy / Better Combat neste perfil local."""
from __future__ import annotations

import datetime as dt
import hashlib
import json
from pathlib import Path
import re
import shutil
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parent
INSTANCE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")
SLUGS = ("emf-compat-core", "emf-compat-better-combat")
CONFIG = {
    "configVersion": 1,
    "booleans": {
        "core.enabled": True,
        "core.smoothPoseTransitions": True,
        "core.crouchFix": True,
        "bettercombat.enabled": True,
        "bettercombat.bodyFollowArms": True,
        "bettercombat.attackLegs": True,
        "bettercombat.weaponStances": True,
        "bettercombat.rpgSeriesAnim": True,
    },
    "numbers": {},
}


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def main() -> None:
    profile = json.loads((INSTANCE / "minecraftinstance.json").read_text(encoding="utf-8-sig"))
    assert profile["gameVersion"] == "1.21.1", "Versão de Minecraft diferente"
    assert profile["baseModLoader"]["name"].startswith("neoforge-21.1."), "Loader diferente"
    staged = []
    for slug in SLUGS:
        record = json.loads((ROOT / "staging" / f"{slug}.json").read_text(encoding="utf-8"))
        version = record["version"]
        assert version["game_versions"] == ["1.21.1"]
        assert version["loaders"] == ["neoforge"]
        artifact = next(f for f in version["files"] if f["primary"])
        name = artifact["filename"]
        assert Path(name).name == name
        data = (ROOT / "staging" / name).read_bytes()
        assert hashlib.sha512(data).hexdigest() == artifact["hashes"]["sha512"]
        assert len(data) == artifact["size"]
        with zipfile.ZipFile(ROOT / "staging" / name) as archive:
            assert archive.testzip() is None
            meta = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode("utf-8"))
        mod_id = meta["mods"][0]["modId"]
        for existing in (INSTANCE / "mods").glob("*.jar"):
            with zipfile.ZipFile(existing) as archive:
                if "META-INF/neoforge.mods.toml" not in archive.namelist():
                    continue
                old_meta = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode("utf-8"))
                if any(m["modId"] == mod_id for m in old_meta.get("mods", [])):
                    assert existing.name == name and existing.read_bytes() == data, (
                        f"Outra versão já existe: {existing.name}"
                    )
        staged.append((name, data, artifact, version, mod_id))

    # A integração existente do Punchy cede o controle ao Better Combat.
    punchy = json.loads((INSTANCE / "config/punchy/punchy_config.json").read_text(encoding="utf-8"))
    assert punchy["bettercombatCompat"] is False, "Revisar prioridade nativa do Punchy"

    stamp = dt.datetime.now(dt.timezone(dt.timedelta(hours=-3))).strftime("%Y%m%d-%H%M%S")
    backup = INSTANCE / "animation-compat-backups" / stamp
    backup.mkdir(parents=True, exist_ok=False)
    monitored = [
        "options.txt", "config/punchy/punchy_config.json",
        "config/bettercombat/client.json5", "config/entity_model_features.json",
        "config/entity_texture_features.json", "config/iris.properties",
    ]
    before = {}
    for relative in monitored:
        path = INSTANCE / relative
        if path.is_file():
            data = path.read_bytes()
            before[relative] = sha(data)
            dest = backup / "before" / relative
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(data)

    config_rel = "config/emf_compat.json"
    config_path = INSTANCE / config_rel
    original = config_path.read_bytes() if config_path.exists() else None
    config = json.loads(original) if original else {"configVersion": 1, "booleans": {}, "numbers": {}}
    config.setdefault("booleans", {}).update(CONFIG["booleans"])
    config.setdefault("numbers", {})
    encoded = (json.dumps(config, indent=2) + "\n").encode("utf-8")
    changes = []
    if original != encoded:
        if original is not None:
            (backup / "before" / config_rel).parent.mkdir(parents=True, exist_ok=True)
            (backup / "before" / config_rel).write_bytes(original)
        assert (config_path.read_bytes() if config_path.exists() else None) == original
        config_path.write_bytes(encoded)
        changes.append({"path": config_rel, "sha256": sha(encoded), "previously_existed": original is not None})

    # Altera somente esta opção: preserva comentários e demais ajustes JSON5.
    bc_relative = "config/bettercombat/client.json5"
    bc_path = INSTANCE / bc_relative
    bc_original = bc_path.read_bytes()
    bc_text = bc_original.decode("utf-8")
    pattern = r'("isShowingArmsInFirstPerson"\s*:\s*)(true|false)'
    matches = list(re.finditer(pattern, bc_text))
    assert len(matches) == 1, "Opção de braços ambígua ou ausente"
    if matches[0].group(2) == "false":
        bc_updated = re.sub(pattern, r'\g<1>true', bc_text).encode("utf-8")
        assert bc_path.read_bytes() == bc_original, "Configuração alterada durante a instalação"
        bc_path.write_bytes(bc_updated)
        changes.append({
            "path": bc_relative, "sha256": sha(bc_updated), "previously_existed": True,
            "kind": "json5_boolean", "field": "isShowingArmsInFirstPerson",
            "previous_value": False, "installed_value": True,
        })

    artifacts = []
    for name, data, artifact, version, mod_id in staged:
        target = INSTANCE / "mods" / name
        if not target.exists():
            # Escrita exclusiva: nunca sobrescreve outro mod ou arquivo.
            with target.open("xb") as handle:
                handle.write(data)
            changes.append({"path": f"mods/{name}", "sha256": sha(data), "previously_existed": False})
        assert target.read_bytes() == data
        artifacts.append({
            "mod_id": mod_id, "version": version["version_number"], "file": name,
            "modrinth_version_id": version["id"], "url": artifact["url"],
            "sha512": artifact["hashes"]["sha512"], "sha256": sha(data),
        })

    changed_paths = {change["path"] for change in changes}
    unchanged = {relative: sha((INSTANCE / relative).read_bytes()) == digest
                 for relative, digest in before.items() if relative not in changed_paths}
    manifest = {
        "instance": str(INSTANCE), "backup": str(backup), "installed_at": stamp,
        "minecraft": "1.21.1", "loader": profile["baseModLoader"]["name"],
        "artifacts": artifacts, "changes": changes, "preserved_files": unchanged,
        "runtime_validation": "pending_restart_and_visual_test",
    }
    for target in (ROOT / "installation.json", backup / "installation.json"):
        target.write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    shutil.copy2(ROOT / "revert.ps1", backup / "revert.ps1")
    print(json.dumps(manifest, indent=2, ensure_ascii=True))


if __name__ == "__main__":
    main()
