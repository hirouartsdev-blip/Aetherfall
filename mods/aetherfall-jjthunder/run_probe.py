from pathlib import Path
import json
import subprocess
import zipfile

root = Path(__file__).resolve().parent
install = Path(r"C:\Users\Alan\curseforge\minecraft\Install")
metadata = json.loads((install / "versions/1.21.1/1.21.1.json").read_text())
# Remapping changes class bytes; original Mojang signatures no longer describe
# this private test artifact. Original game/library files are never modified.
mapped = root / "audit/vanilla-1.21.1-mapped.jar"
test_jar = root / "audit/vanilla-1.21.1-mapped-test.jar"
if not test_jar.exists() or test_jar.stat().st_mtime < mapped.stat().st_mtime:
    with zipfile.ZipFile(mapped) as source, zipfile.ZipFile(test_jar, "w", zipfile.ZIP_DEFLATED) as target:
        for name in source.namelist():
            upper = name.upper()
            if upper.startswith("META-INF/") and (upper.endswith((".SF", ".RSA", ".DSA")) or upper == "META-INF/MANIFEST.MF"):
                continue
            target.writestr(name, source.read(name))
classpath = [str(test_jar), str(root / "audit/classes")]
for library in metadata["libraries"]:
    artifact = library.get("downloads", {}).get("artifact")
    if artifact:
        path = install / "libraries" / artifact["path"]
        if path.exists():
            classpath.append(str(path))
cp = ";".join(classpath)
packs = root / "audit/datapacks"
packs.mkdir(exist_ok=True)
with zipfile.ZipFile(packs / "AetherfallTerrain.zip", "w", zipfile.ZIP_DEFLATED) as z:
    for f in (root / "pack").rglob("*"):
        if f.is_file():
            z.write(f, f.relative_to(root / "pack").as_posix())
classes = root / "audit/classes"
classes.mkdir(exist_ok=True)
compile_result = subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp,
                                 "-d", str(classes), str(root / "audit/TerrainProbe.java")], capture_output=True)
print(compile_result.stdout.decode(errors="replace"), compile_result.stderr.decode(errors="replace"), flush=True)
compile_result.check_returncode()
with (root / "audit/terrain-probe.log").open("wb") as log:
    result = subprocess.run(["java", "-Xmx3G", "-Djava.awt.headless=true", "-cp", cp, "TerrainProbe",
                             str(packs), str(root / "audit/terrain-probe.json")], stdout=log, stderr=subprocess.STDOUT, cwd=root / "audit", timeout=240)
print("Probe exit:", result.returncode)
print((root / "audit/terrain-probe.log").read_text(encoding="utf-8", errors="replace")[-12000:])
raise SystemExit(result.returncode)
