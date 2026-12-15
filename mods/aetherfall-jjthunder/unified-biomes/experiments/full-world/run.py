"""Explicitly run a prepared fixture. One real FULL chunk may need many neighboring chunks."""
from pathlib import Path
import argparse
import json
import subprocess

ROOT = Path(__file__).resolve().parent

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("runtime", type=Path)
    parser.add_argument("--chunks", default="0,-256", help="Chunk coordinates, e.g. 0,-256;1,-256")
    parser.add_argument("--initialize-only", action="store_true", help="Apply biome modifiers and verify feature order without requesting chunks")
    parser.add_argument("--seed", type=int, default=-3598614849250764633)
    parser.add_argument("--timeout", type=int, default=600)
    parser.add_argument("--memory", default="4G")
    parser.add_argument("--processors", type=int, default=3)
    args = parser.parse_args()
    idle = subprocess.run(["powershell", "-NoProfile", "-Command", "@(Get-Process java,javaw -ErrorAction SilentlyContinue).Count"], capture_output=True, text=True, check=True)
    if int(idle.stdout.strip()) != 0:
        parser.error("Minecraft/Java is open. Heavy tests are postponed while the user plays.")
    runtime = args.runtime.resolve()
    if not runtime.is_relative_to((ROOT / "runs").resolve()) or (runtime / "FULL_WORLD_TEST_ONLY.txt").read_text() != "AETHERFALL_PRIVATE_OFFLINE_FIXTURE\n":
        parser.error("runtime must be a fixture prepared beneath full-world/runs")
    if (runtime / "eula.txt").exists():
        parser.error("Fixture must not contain eula.txt")
    command = ["java", "-Xmx" + args.memory, "-XX:ActiveProcessorCount=" + str(args.processors), "-Djava.awt.headless=true", "-Daetherfall.full.root=" + str(runtime), "-Daetherfall.full.chunks=" + args.chunks, "-Daetherfall.full.seed=" + str(args.seed), "-Daetherfall.full.initializeOnly=" + str(args.initialize_only).lower(), "@launch.args", "nogui"]
    print("Starting offline fixture:", runtime, flush=True)
    with (runtime / "runtime.log").open("wb") as log:
        try:
            result = subprocess.run(command, cwd=runtime, stdout=log, stderr=subprocess.STDOUT, timeout=args.timeout)
            code = result.returncode
        except subprocess.TimeoutExpired:
            code = 124
            print("Fixture timed out. Partial world and report are preserved for inspection.", flush=True)
    if (runtime / "eula.txt").exists():
        raise RuntimeError("Unexpected EULA file appeared in private fixture")
    print("Exit code:", code)
    if (runtime / "full-world-result.json").exists():
        report = json.loads((runtime / "full-world-result.json").read_text())
        print(json.dumps(report, indent=2))
    print("Runtime log:", runtime / "runtime.log")
    raise SystemExit(code)
