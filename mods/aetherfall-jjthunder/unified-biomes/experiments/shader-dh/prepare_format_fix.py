"""Prepare a one-property shader correction outside the playable profile."""
from pathlib import Path
import zipfile, hashlib, json, re, shutil

HERE = Path(__file__).resolve().parent
PROFILE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall - JJThunder")
SOURCE = PROFILE / "shaderpacks/BSL_v10.1.1 + Clrwl_1.0.5.zip"
TARGET = HERE / "artifacts/BSL_v10.1.1 + Clrwl_1.0.5 - Aetherfall-format-fix.zip"

if __name__ == "__main__":
    before = hashlib.sha256(SOURCE.read_bytes()).hexdigest()
    TARGET.parent.mkdir(exist_ok=True)
    with zipfile.ZipFile(SOURCE) as source, zipfile.ZipFile(TARGET, "w") as output:
        for info in source.infolist():
            data = source.read(info.filename)
            if info.filename == "shaders/colorwheel.properties":
                data, count = re.subn(rb"(?m)^(oit\.gbuffers\.colortex8\.format\s*=\s*)RGBA86\s*$", rb"\g<1>RGBA8", data)
                assert count == 1, "Source shader changed; review instead of guessing"
            output.writestr(info, data)
    assert hashlib.sha256(SOURCE.read_bytes()).hexdigest() == before
    with zipfile.ZipFile(SOURCE) as source, zipfile.ZipFile(TARGET) as target:
        changed = [name for name in source.namelist() if source.read(name) != target.read(name)]
        assert changed == ["shaders/colorwheel.properties"]
        assert source.namelist() == target.namelist()
    options = SOURCE.with_name(SOURCE.name + ".txt")
    if options.exists(): shutil.copy2(options, TARGET.with_name(TARGET.name + ".txt"))
    report = {"source": str(SOURCE), "source_sha256": before, "candidate": str(TARGET),
              "changed_files": changed, "correction": "Invalid RGBA86 texture format to RGBA8; original BSL RGB channels retained",
              "installed": False, "activated": False, "shader_compilation_and_visual_check": "pending"}
    (HERE / "format-fix.json").write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps(report, indent=2))
