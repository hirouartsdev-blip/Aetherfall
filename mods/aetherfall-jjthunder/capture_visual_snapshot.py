from pathlib import Path
import datetime as dt
import hashlib
import json

root = Path(__file__).resolve().parent
report = json.loads((root / "profile-build.json").read_text(encoding="utf-8"))
source = Path(report["source"])
target = Path(report["physical_destination"])
snapshot = {"captured_at": dt.datetime.now(dt.timezone(dt.timedelta(hours=-3))).isoformat(timespec="seconds"), "files": {}}

def copy(relative):
    data = (source / relative).read_bytes()
    destination = target / relative
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes(data)
    assert destination.read_bytes() == data
    snapshot["files"][str(relative).replace("\\", "/")] = hashlib.sha256(data).hexdigest()

for folder in ["shaderpacks", "resourcepacks"]:
    for file in sorted((source / folder).rglob("*")):
        if file.is_file():
            copy(file.relative_to(source))
copy(Path("options.txt"))
copy(Path("config/iris.properties"))
properties = {}
for line in (target / "config/iris.properties").read_text().splitlines():
    if line and not line.startswith("#") and "=" in line:
        key, value = line.split("=", 1)
        properties[key] = value
snapshot["active_shader"] = properties["shaderPack"]
assert (target / "shaderpacks" / snapshot["active_shader"]).exists()
snapshot["shaders_enabled"] = properties["enableShaders"]
(root / "visual-snapshot.json").write_text(json.dumps(snapshot, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
report["visual_snapshot"] = {k: v for k, v in snapshot.items() if k != "files"}
for path in [root / "profile-build.json", target / "JJTHUNDER-INSTALLATION.json"]:
    path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report["visual_snapshot"], indent=2))
