"""Read-only profile inventory, including nested mod metadata and protected hashes."""
from pathlib import Path
import hashlib
import io
import json
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PROFILE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")


def digest(path):
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()


def metadata(z, origin):
    found = []
    names = set(z.namelist())
    for name in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml"):
        if name in names:
            document = tomllib.loads(z.read(name).decode("utf-8-sig"))
            for mod in document.get("mods", []):
                found.append({"id": mod.get("modId"), "version": mod.get("version"),
                              "name": mod.get("displayName"), "origin": origin,
                              "dependencies": document.get("dependencies", {}).get(mod.get("modId"), [])})
            break
    if not found and "fabric.mod.json" in names:
        document = json.loads(z.read("fabric.mod.json"))
        found.append({"id": document.get("id"), "version": document.get("version"),
                      "name": document.get("name"), "origin": origin})
    return found


def main():
    target = ROOT / "audit" / "inventory"
    target.mkdir(parents=True, exist_ok=True)
    mods, errors, top = [], [], []
    for path in sorted((PROFILE / "mods").glob("*.jar")):
        row = {"file": path.name, "size": path.stat().st_size, "sha256": digest(path)}
        try:
            with zipfile.ZipFile(path) as z:
                row["mods"] = metadata(z, path.name)
                mods.extend(row["mods"])
                if "META-INF/jarjar/metadata.json" in z.namelist():
                    nested = json.loads(z.read("META-INF/jarjar/metadata.json"))
                    for entry in nested.get("jars", []):
                        inner = entry.get("path")
                        if inner and inner in z.namelist():
                            with zipfile.ZipFile(io.BytesIO(z.read(inner))) as nz:
                                mods.extend(metadata(nz, path.name + "!/" + inner))
        except Exception as error:
            errors.append({"file": path.name, "error": str(error)})
        top.append(row)
    by_id = {}
    for mod in mods:
        by_id.setdefault(mod["id"], []).append(mod)
    duplicates = {key: value for key, value in by_id.items() if len(value) > 1}
    protected = {}
    for folder in ("mods", "config", "defaultconfigs", "resourcepacks", "shaderpacks"):
        for path in sorted((PROFILE / folder).rglob("*")):
            if path.is_file():
                protected[path.relative_to(PROFILE).as_posix()] = digest(path)
    for name in ("options.txt", "minecraftinstance.json"):
        protected[name] = digest(PROFILE / name)
    document = {"profile": str(PROFILE), "top_level_jars": top, "mods_including_nested": mods,
                "duplicate_metadata_ids": duplicates, "errors": errors, "protected_sha256": protected}
    (target / "baseline.json").write_text(json.dumps(document, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"jars": len(top), "mod_metadata_entries": len(mods), "duplicate_ids": list(duplicates),
                      "metadata_errors": errors, "protected_files": len(protected)}))


if __name__ == "__main__":
    main()
