"""Prepare an isolated offline FULL chunk fixture; never runs Minecraft."""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import shlex
import shutil
import subprocess
import uuid
import zipfile

ROOT = Path(__file__).resolve().parent
PROJECT = ROOT.parents[1]
BASE = PROJECT / "test-server"


def prepare(fusion, label):
    fusion = fusion.resolve()
    if not fusion.is_file():
        raise FileNotFoundError(fusion)
    runtime = ROOT / "runs" / (label + "-" + uuid.uuid4().hex[:8])
    runtime.mkdir(parents=True)
    assert runtime.resolve().is_relative_to(ROOT.resolve())
    (runtime / "FULL_WORLD_TEST_ONLY.txt").write_text("AETHERFALL_PRIVATE_OFFLINE_FIXTURE\n", encoding="utf-8")
    mods = runtime / "mods"
    mods.mkdir()
    # Source fixtures only. Never copy original profile worlds, auth or launcher data.
    for source in (BASE / "mods").glob("*.jar"):
        if "probe" in source.name.lower() or "aetherfall-unified" in source.name.lower():
            continue
        shutil.copy2(source, mods / source.name)
    shutil.copy2(fusion, mods / fusion.name)
    for folder in ["config", "defaultconfigs"]:
        if (BASE / folder).is_dir():
            shutil.copytree(BASE / folder, runtime / folder)

    spec = importlib.util.spec_from_file_location("aetherfall_fusion_builder", PROJECT / "build_fusion.py")
    builder = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(builder)
    server_jar = BASE / "libraries/net/neoforged/neoforge/21.1.259/neoforge-21.1.259-server.jar"
    libraries = [server_jar, *builder.libraries()]
    classes = runtime / "classes"
    classes.mkdir()
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", ";".join(map(str, libraries)), "-d", str(classes), *map(str, (ROOT / "src").rglob("*.java"))], check=True)
    with zipfile.ZipFile(mods / "full-world-probe.jar", "w", zipfile.ZIP_DEFLATED) as z:
        for file in classes.rglob("*.class"):
            z.write(file, file.relative_to(classes).as_posix())
        z.writestr("META-INF/neoforge.mods.toml", '''modLoader="javafml"
loaderVersion="[4,)"
license="Private isolated test harness"
[[mixins]]
config="aetherfall-full-world.mixins.json"
[[mods]]
modId="aetherfall_full_world_probe"
version="1.0.0"
displayName="PRIVATE Offline Full World Probe"
[[dependencies.aetherfall_full_world_probe]]
modId="aetherfall_jjthunder"
type="required"
versionRange="*"
ordering="AFTER"
side="BOTH"
''')
        z.writestr("aetherfall-full-world.mixins.json", json.dumps({"required": True, "minVersion": "0.8", "package": "dev.aetherfall.fullprobe.mixin", "compatibilityLevel": "JAVA_21", "mixins": ["OfflineEntry", "NoNetwork", "NoEula"], "injectors": {"defaultRequire": 1}}))

    tokens = shlex.split((BASE / "libraries/net/neoforged/neoforge/21.1.259/win_args.txt").read_text(), posix=True)
    libpath = (BASE / "libraries").resolve().as_posix()
    def java_quote(token):
        return '"' + token.replace('\\', '\\\\').replace('"', '\\"') + '"'
    tokens = [token.replace("libraries/", libpath + "/") for token in tokens]
    tokens = ["-DlibraryDirectory=" + libpath if token.startswith("-DlibraryDirectory=") else token for token in tokens]
    (runtime / "launch.args").write_text("\n".join(java_quote(token) for token in tokens) + "\n", encoding="utf-8")
    manifest = {"runtime": str(runtime.resolve()), "fusion": str(fusion), "fusion_sha256": hashlib.sha256(fusion.read_bytes()).hexdigest(), "mods": [f.name for f in mods.glob("*.jar")], "prepared_only": True}
    (runtime / "fixture-manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(json.dumps(manifest, indent=2))
    return runtime


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--fusion", type=Path, default=PROJECT / "build/aetherfall-unified-world-1.21.1-0.2.1.jar")
    parser.add_argument("--label", default="full-world")
    args = parser.parse_args()
    if not args.label or any(c not in "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_" for c in args.label):
        parser.error("label must contain letters, digits, dash or underscore")
    prepare(args.fusion, args.label)
