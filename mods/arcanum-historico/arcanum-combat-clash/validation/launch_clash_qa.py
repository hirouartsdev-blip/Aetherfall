"""Prepare, or explicitly launch, the installed Minecraft shader QA world.

No installer, downloader, account store, or authentication API is used.  The
library's documented development identity is deliberately used only for local
single-player rendering QA.  With no --launch flag this only validates files and
writes a reviewable launch plan under validation/runtime-install.
"""
from __future__ import annotations

import argparse
from contextlib import contextmanager
import ctypes
from datetime import datetime
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
from types import SimpleNamespace
import uuid
import zipfile

ROOT = Path(__file__).resolve().parents[1]
INSTALL = Path(r"C:\Users\Alan\curseforge\minecraft\Install")
INSTANCE = Path('D:\\ALTERAÇÕES DE MODS\\mine magic\\arcanum-combat-clash\\runs\\clash-qa')
VERSION = "neoforge-21.1.259"
CACHE = ROOT / "validation" / "clash-runtime"
DEPS = ROOT.parent / "ghibli-meadow/validation/runtime-deps"
sys.path.insert(0, str(DEPS))

from minecraft_launcher_lib import command as mc_command  # noqa: E402
from minecraft_launcher_lib import _helper as mc_helper  # noqa: E402
from minecraft_launcher_lib.utils import generate_test_options  # noqa: E402


def without_nulls(value):
    """CurseForge manifests can carry null optional keys at any nesting level."""
    if isinstance(value, dict):
        return {k: without_nulls(v) for k, v in value.items() if v is not None}
    if isinstance(value, list):
        return [without_nulls(v) for v in value if v is not None]
    return value


@contextmanager
def sanitized_manifest_reader():
    # Replace only the two library modules' JSON references, not json.load
    # globally, and never edit the real installed version manifests.
    originals = (mc_command.json, mc_helper.json)
    reader = SimpleNamespace(load=lambda stream: without_nulls(json.load(stream)))
    mc_command.json = reader
    mc_helper.json = reader
    try:
        yield
    finally:
        mc_command.json, mc_helper.json = originals


def merged_manifest():
    path = INSTALL / "versions" / VERSION / f"{VERSION}.json"
    data = without_nulls(json.loads(path.read_text(encoding="utf-8")))
    with sanitized_manifest_reader():
        if data.get("inheritsFrom"):
            data = mc_helper.inherit_json(data, str(INSTALL))
    return data


def java_argument(value: str) -> str:
    # Java launcher @argfile syntax (not shell quoting).
    return '"' + value.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n").replace("\r", "\\r") + '"'


def make_plan(world: str, instance: Path = INSTANCE, trace_wrist: bool = False):
    instance = instance.resolve()
    if Path(world).name != world or world != "Arcanum-Clash-QA":
        raise ValueError("Only the separate guard diagnostic world may be launched")
    world_path = instance / "saves" / world
    if not (world_path / "level.dat").is_file():
        raise FileNotFoundError(f"World not ready: {world_path}")

    java_home = INSTALL / "runtime/java-runtime-delta/windows-x64/java-runtime-delta"
    javaw = java_home / "bin/javaw.exe"
    if not javaw.is_file():
        raise FileNotFoundError(javaw)
    release = (java_home / "release").read_text(encoding="utf-8")
    java_version = next(line.split("=", 1)[1].strip('"') for line in release.splitlines() if line.startswith("JAVA_VERSION="))
    if not java_version.startswith("21."):
        raise RuntimeError(f"Java 21 required, found {java_version}")

    run_dir = CACHE / datetime.now().strftime("%Y%m%d-%H%M%S-%f")
    run_dir.mkdir(parents=True)
    natives = CACHE / "natives-1.21.1-x64"
    natives.mkdir(parents=True, exist_ok=True)
    options = generate_test_options()
    # Stable fictional identity, unrelated to the user's actual account UUID.
    name = "ArcanumClashQA"
    digest = bytearray(hashlib.md5(f"OfflinePlayer:{name}".encode()).digest())
    test_uuid = str(uuid.UUID(bytes=bytes(digest), version=3))
    options.update(
        username=name, uuid=test_uuid, token="",
        executablePath=str(javaw), gameDirectory=str(instance),
        nativesDirectory=str(natives), jvmArguments=["-Darcanum.clashVisualProbe=true", "-Dmixin.debug.export=true", "-Dmixin.debug.export.filter=net.minecraft.client.Minecraft", "-Xms1G", "-Xmx6G", "-XX:ActiveProcessorCount=4"],
        launcherName="ArcanumLocalClashQA", launcherVersion="1",
        quickPlayPath=str(run_dir / "quickplay.json"), quickPlaySingleplayer=world,
        customResolution=True, resolutionWidth="1280", resolutionHeight="720",
        disableMultiplayer=True,
    )
    if trace_wrist:
        options["jvmArguments"].append("-Darcanum.combatClash.traceWrist=true")
    with sanitized_manifest_reader():
        command = mc_command.get_minecraft_command(VERSION, str(INSTALL), options)
    # minecraft-launcher-lib 8.0 does not replace these newer optional identity
    # placeholders.  Supply fictional values, without reading any account data.
    replacements = {"${clientid}": test_uuid, "${auth_xuid}": "0"}
    command = [replacements.get(arg, arg) for arg in command]
    if any("${" in arg for arg in command):
        raise RuntimeError("Unresolved launch placeholder")

    classpath = command[command.index("-cp") + 1].split(os.pathsep)
    modulepath = command[command.index("-p") + 1].split(os.pathsep)
    missing = [path for path in classpath + modulepath if not Path(path).is_file()]
    if missing:
        raise FileNotFoundError("Installed Java libraries missing: " + repr(missing))
    # Modern Minecraft carries natives as individual classified libraries.
    # Reuse their installed DLLs in an isolated cache; do not reinstall anything.
    native_sources = []
    for path in classpath:
        jar = Path(path)
        if not jar.name.endswith("-natives-windows.jar"):
            continue
        native_sources.append(str(jar))
        with zipfile.ZipFile(jar) as archive:
            for entry in archive.infolist():
                if entry.filename.lower().endswith(".dll"):
                    target = natives / Path(entry.filename).name
                    content = archive.read(entry)
                    if not target.exists() or target.read_bytes() != content:
                        target.write_bytes(content)
    required = ["glfw.dll", "lwjgl.dll", "lwjgl_opengl.dll", "lwjgl_stb.dll", "OpenAL.dll"]
    if any(not (natives / name).is_file() for name in required):
        raise FileNotFoundError("Required installed LWJGL native libraries are unavailable")

    data = merged_manifest()
    index_id = data["assetIndex"]["id"]
    index_path = INSTALL / "assets/indexes" / f"{index_id}.json"
    assets = json.loads(index_path.read_text(encoding="utf-8"))["objects"]
    missing_assets = [name for name, obj in assets.items() if not (INSTALL / "assets/objects" / obj["hash"][:2] / obj["hash"]).is_file()]
    if missing_assets:
        raise FileNotFoundError(f"{len(missing_assets)} asset files missing; no downloading is performed")
    # Validate NeoForge's sidecar jars too: BootstrapLauncher locates these later.
    neoforge = INSTALL / "libraries/net/neoforged/neoforge/21.1.259"
    required_sidecars = ["neoforge-21.1.259-client.jar", "neoforge-21.1.259-universal.jar"]
    absent = [name for name in required_sidecars if not (neoforge / name).is_file()]
    if absent:
        raise FileNotFoundError(f"NeoForge sidecar jars missing: {absent}")

    argfile = run_dir / "java-arguments.txt"
    # The Windows Java launcher decodes @argfiles with its native ANSI code
    # page, even when Java's later default text charset is UTF-8 (JEP 400).
    # Python's own UTF-8 mode must not determine this file's encoding.
    argument_encoding = f"cp{ctypes.windll.kernel32.GetACP()}" if os.name == "nt" else "utf-8"
    argument_text = "\n".join(java_argument(arg) for arg in command[1:]) + "\n"
    argfile.write_text(argument_text, encoding=argument_encoding, errors="strict")
    if argfile.read_text(encoding=argument_encoding) != argument_text:
        raise RuntimeError("Java argument file failed native-encoding round trip")
    report = {
        "prepared_at": datetime.now().astimezone().isoformat(),
        "launched": False, "version": VERSION, "inherits": "1.21.1",
        "java": str(javaw), "java_version": java_version, "max_heap": "6G",
        "instance": str(instance), "world": world, "world_path": str(world_path),
        "identity": "fictional local development identity; empty access token",
        "trace_wrist": trace_wrist,
        "classpath_entries": len(classpath), "modulepath_entries": len(modulepath),
        "assets_index": index_id, "asset_objects": len(assets), "missing_assets": 0,
        "natives_directory": str(natives), "native_sources": native_sources,
        "native_dlls": sorted(path.name for path in natives.glob("*.dll")),
        "argument_file": str(argfile), "argument_file_encoding": argument_encoding,
        "stdout_log": str(run_dir / "process.log"),
        "command": command,
    }
    (run_dir / "launch.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    return command, run_dir, report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--world", default="Arcanum-Clash-QA")
    parser.add_argument("--instance", type=Path, default=INSTANCE, help="Existing diagnostic game directory; defaults to the installed instance")
    parser.add_argument("--launch", action="store_true", help="Start the validated local test client; otherwise prepare only")
    parser.add_argument("--trace-wrist", action="store_true", help="Trace actual held-item wrist transforms in this diagnostic client")
    args = parser.parse_args()
    command, run_dir, report = make_plan(args.world, args.instance, args.trace_wrist)
    if args.launch:
        with (run_dir / "process.log").open("wb") as log:
            process = subprocess.Popen(
                [command[0], "@" + str(run_dir / "java-arguments.txt")],
                cwd=report["instance"], stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT,
                creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
            )
        report.update(launched=True, pid=process.pid)
        (run_dir / "minecraft.pid").write_text(str(process.pid), encoding="ascii")
        (run_dir / "launch.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    (CACHE / "latest.json").write_text(json.dumps({"run_directory": str(run_dir), "launched": report["launched"], "pid": report.get("pid")}, indent=2), encoding="utf-8")
    print(json.dumps({"ready": True, "launched": report["launched"], "pid": report.get("pid"), "run_directory": str(run_dir), "assets": report["asset_objects"], "classpath_entries": report["classpath_entries"], "native_dlls": report["native_dlls"]}, ensure_ascii=True))


if __name__ == "__main__":
    main()
