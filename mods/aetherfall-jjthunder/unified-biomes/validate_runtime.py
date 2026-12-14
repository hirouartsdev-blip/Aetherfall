from pathlib import Path
import subprocess
import json

root = Path(__file__).resolve().parent
for script in ["build_fusion.py", "prepare_probe.py"]:
    with (root / "audit" / ("latest-" + script + ".log")).open("wb") as log:
        subprocess.run(["python", str(root / script)], stdout=log, stderr=subprocess.STDOUT, check=True)
with (root / "audit/fusion-runtime.log").open("wb") as log:
    process = subprocess.run(["java", "-Xmx4G", "-XX:ActiveProcessorCount=2", "@libraries/net/neoforged/neoforge/21.1.259/win_args.txt", "nogui"],
                             cwd=root / "test-server", stdout=log, stderr=subprocess.STDOUT, timeout=300)
print("Probe exit", process.returncode)
assert process.returncode == 0
log = (root / "audit/fusion-runtime.log").read_text(errors="replace")
assert "FUSION_PROBE_PASSED" in log
assert "/ERROR]" not in log, "Review runtime errors before installation"
result = json.loads((root / "test-server/fusion-probe-result.json").read_text())
print(json.dumps({k: v for k, v in result.items() if k not in ["tree_species", "sampled_biomes"]}, indent=2))
print("Tree species:", len(result["tree_species"]), "Sampled biomes:", len(result["sampled_biomes"]))
