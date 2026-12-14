"""Explicit heavy comparison. Refuses to run while a Java game/app is open."""
from pathlib import Path
import subprocess, json, shutil, statistics, datetime, argparse

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parent.parent
SERVER = PROJECT / "test-server"

def require_idle():
    check = subprocess.run(["powershell", "-NoProfile", "-Command", "@(Get-Process java,javaw -ErrorAction SilentlyContinue).Count"], capture_output=True, text=True, check=True)
    if int(check.stdout.strip()) != 0:
        raise SystemExit("Comparison postponed: close Minecraft/Java apps first. No benchmark started.")

def run_case(label, artifact, output):
    require_idle()
    target = SERVER / "mods/aetherfall-unified-world-1.21.1-0.2.1.jar"
    shutil.copy2(artifact, target)
    command = ["java", "-Xmx4G", "-XX:ActiveProcessorCount=2", "-Daetherfall.probe.hashes=true", "@libraries/net/neoforged/neoforge/21.1.259/win_args.txt", "nogui"]
    with (output / (label + ".log")).open("wb") as log:
        process = subprocess.run(command, cwd=SERVER, stdout=log, stderr=subprocess.STDOUT, timeout=300)
    assert process.returncode == 0, label
    assert "FUSION_PROBE_PASSED" in (output / (label + ".log")).read_text(errors="replace")
    result = json.loads((SERVER / "fusion-probe-result.json").read_text())
    (output / (label + ".json")).write_text(json.dumps(result, indent=2) + "\n")
    return result

if __name__ == "__main__":
    require_idle()
    output = HERE / "runs" / datetime.datetime.now().strftime("%Y%m%d-%H%M%S")
    output.mkdir(parents=True, exist_ok=False)
    subprocess.run(["python", str(PROJECT / "prepare_probe.py")], check=True)
    subprocess.run(["python", str(HERE / "prepare_variants.py")], check=True)
    baseline = PROJECT / "build/aetherfall-unified-world-1.21.1-0.2.1.jar"
    target = SERVER / "mods" / baseline.name
    try:
        before = run_case("baseline", baseline, output)
        after = run_case("cache2d", HERE / "density-cache2d.jar", output)
    finally:
        shutil.copy2(baseline, target)
    same = before["sampled_biomes"] == after["sampled_biomes"] and before["height_samples"] == after["height_samples"]
    for a, b in zip(before["chunk_noise_surface_timings"], after["chunk_noise_surface_timings"]):
        same &= a["block_sha256"] == b["block_sha256"] and a["biome_sha256"] == b["biome_sha256"]
    means = lambda data: {phase: statistics.mean(x[phase] for x in data["chunk_noise_surface_timings"]) for phase in ["biomes_ms", "noise_ms", "surface_ms"]}
    report = {"same_sampled_blocks_biomes_and_heights": same, "baseline_means": means(before), "cache2d_means": means(after),
              "scope": "three real noise/surface chunks; complete structures, carvers, trees and light require the separate full-world fixture", "installed": False}
    (output / "comparison.json").write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps(report, indent=2))
    assert same, "Do not install this candidate: sampled output differs"
