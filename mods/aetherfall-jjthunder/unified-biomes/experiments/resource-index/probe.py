"""Compile only by default. --run refuses while any other java/javaw process is open."""
from pathlib import Path
import argparse
import importlib.util
import json
import subprocess
import sys

ROOT = Path(__file__).resolve().parent
PROJECT = ROOT.parents[1]
INSTANCE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall - JJThunder")


def active_java():
    command = "@(Get-Process -Name java,javaw -ErrorAction SilentlyContinue | Select-Object Id,ProcessName) | ConvertTo-Json -Compress"
    result = subprocess.run(["powershell", "-NoProfile", "-NonInteractive", "-Command", command], capture_output=True, text=True, check=True)
    data = json.loads(result.stdout.strip() or "[]")
    return [data] if isinstance(data, dict) else data


def classpath():
    spec = importlib.util.spec_from_file_location("aetherfall_builder", PROJECT / "build_fusion.py")
    builder = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(builder)
    modernfix = next((INSTANCE / "mods").glob("modernfix-neoforge-5.27.26+mc1.21.1.jar"))
    return [ROOT / "classes", modernfix, *builder.libraries()]


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--run", action="store_true", help="Explicitly run standalone probe, only if all Java games are closed")
    parser.add_argument("--zip", type=Path, action="append")
    args = parser.parse_args()
    cp = ";".join(map(str, classpath()))
    (ROOT / "classes").mkdir(exist_ok=True)
    subprocess.run(["javac", "-J-Xmx512m", "-J-XX:ActiveProcessorCount=1", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(ROOT / "classes"), str(ROOT / "ZipIndexProbe.java")], check=True)
    print("Standalone probe compiled; Minecraft/benchmark not started.", flush=True)
    if not args.run:
        sys.exit(0)
    running = active_java()
    if running:
        print("Refusing to benchmark while java/javaw is open:", json.dumps(running), flush=True)
        sys.exit(3)
    files = args.zip or [INSTANCE / "resourcepacks/Whimscape_1.20.2-1.21.11_r6.zip", INSTANCE / "resourcepacks/FA+Player-v1.1.zip"]
    if not all(file.is_file() for file in files):
        raise FileNotFoundError("A requested ZIP does not exist")
    subprocess.run(["java", "-Xmx512m", "-XX:ActiveProcessorCount=1", "-Djava.awt.headless=true", "-cp", cp, "dev.aetherfall.resourceprobe.ZipIndexProbe", str(ROOT / "zip-index-result.json"), *map(str, files)], cwd=ROOT, check=True, timeout=60)
