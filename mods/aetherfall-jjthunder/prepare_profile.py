"""Create an independent local profile; never modify the source instance."""
from pathlib import Path
import datetime as dt
import hashlib
import json
import shutil
import tomllib
import uuid
import zipfile

ROOT = Path(__file__).resolve().parent
SOURCE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")
DEST = ROOT / "profile"
NAME = "Aetherfall - JJThunder"
VISIBLE_PATH = SOURCE.parent / NAME
REMOVE = {"biomesoplenty", "terralith", "regions_unexplored", "natures_spirit"}


def mods_metadata():
    result = []
    for jar in (SOURCE / "mods").glob("*.jar"):
        with zipfile.ZipFile(jar) as z:
            name = next((n for n in ["META-INF/neoforge.mods.toml", "META-INF/mods.toml"] if n in z.namelist()), None)
            data = tomllib.loads(z.read(name).decode()) if name else {}
            ids = {m["modId"] for m in data.get("mods", [])}
            result.append((jar, ids, data))
    return result


def main():
    assert not DEST.exists(), "Destino já existe; não será sobrescrito"
    assert not VISIBLE_PATH.exists(), "Nome de perfil já existe"
    metadata = mods_metadata()
    removed = set(REMOVE)
    # Follow required dependencies so no orphaned tree integration is loaded.
    while True:
        before = set(removed)
        for jar, ids, meta in metadata:
            for owner, dependencies in meta.get("dependencies", {}).items():
                if any(d.get("type") == "required" or d.get("mandatory") is True
                       for d in dependencies if d["modId"] in removed):
                    removed.update(ids)
        if before == removed:
            break
    removed_files = []
    retained = []
    DEST.mkdir()
    (DEST / "mods").mkdir()
    for jar, ids, meta in metadata:
        if ids & removed:
            removed_files.append({"file": jar.name, "mod_ids": sorted(ids),
                                  "reason": "Overworld biome generator or required integration"})
        else:
            shutil.copy2(jar, DEST / "mods" / jar.name)
            retained.append(jar.name)
    folders = ["config", "defaultconfigs", "resourcepacks", "shaderpacks", "cosmetics",
               "data", "datapacks", "moonlight-global-datapacks", "patchouli_books",
               "trees", "armourers_workshop", "schematics"]
    copied = []
    for folder in folders:
        if (SOURCE / folder).is_dir():
            shutil.copytree(SOURCE / folder, DEST / folder)
            copied.append(folder)
    shutil.copy2(SOURCE / "options.txt", DEST / "options.txt")
    (DEST / "saves").mkdir()
    source_meta = json.loads((SOURCE / "minecraftinstance.json").read_text(encoding="utf-8-sig"))
    new_guid = str(uuid.uuid4())

    def remap(value):
        if isinstance(value, str):
            return value.replace(str(SOURCE), str(VISIBLE_PATH)).replace(source_meta["guid"], new_guid)
        if isinstance(value, dict):
            return {k: remap(v) for k, v in value.items()}
        if isinstance(value, list):
            return [remap(v) for v in value]
        return value

    new_meta = remap(source_meta)
    new_meta.update({"name": NAME, "guid": new_guid, "installPath": str(VISIBLE_PATH) + "\\",
                     "lastPlayed": "0001-01-01T00:00:00", "playedCount": 0, "timePlayed": 0,
                     "cachedScans": [], "wasNameManuallyChanged": True,
                     "installDate": dt.datetime.now(dt.timezone.utc).isoformat()})
    retained_addons = []
    for addon in new_meta.get("installedAddons", []):
        if Path(addon.get("modFolderPath", "")).name.lower() == "mods" and addon.get("fileNameOnDisk") not in retained:
            continue
        addon["instanceID"] = str(uuid.uuid4())
        retained_addons.append(addon)
    new_meta["installedAddons"] = retained_addons
    (DEST / "minecraftinstance.json").write_text(json.dumps(new_meta, ensure_ascii=False, indent=2), encoding="utf-8")
    (DEST / ".curseclient").write_text(new_guid, encoding="utf-8")
    report = {"source": str(SOURCE), "physical_destination": str(DEST), "profile_path": str(VISIBLE_PATH),
              "profile_name": NAME, "profile_guid": new_guid, "retained_mod_count": len(retained),
              "removed_mod_ids": sorted(removed), "removed_files": removed_files,
              "copied_folders": copied, "existing_worlds_copied": False,
              "shared_mod_files": False, "source_instance_modified": False,
              "stage": "copied; terrain package and launcher registration pending"}
    (ROOT / "profile-build.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
