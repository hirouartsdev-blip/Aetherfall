from pathlib import Path
import importlib.util
import json
import subprocess

ROOT = Path(__file__).resolve().parent
project = ROOT.parents[1]
spec = importlib.util.spec_from_file_location("fusion", project / "build_fusion.py")
fusion = importlib.util.module_from_spec(spec)
spec.loader.exec_module(fusion)
dh = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall - JJThunder\mods\DistantHorizons-3.3.3-1.21.1-fabric-neoforge.jar")
classes = ROOT / "build/classes"
classes.mkdir(parents=True, exist_ok=True)
cp = ";".join(str(p) for p in [*fusion.libraries(), dh])
result = subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp,
    "-d", str(classes), *map(str, (ROOT / "src").rglob("*.java"))], capture_output=True, text=True)
(ROOT / "build/compile.log").write_text(result.stdout + result.stderr)
report = {"compile_passed": result.returncode == 0,
    "dh_version": "3.3.3-1.21.1-fabric-neoforge", "runtime_tested": False,
    "installed": False, "sources": len(list((ROOT / "src").rglob("*.java")))}
(ROOT / "build/api-proof.json").write_text(json.dumps(report, indent=2))
print(json.dumps(report, indent=2))
if result.returncode:
    print(result.stderr)
    raise SystemExit(result.returncode)
smoke = subprocess.run(["java", "-cp", str(classes) + ";" + cp,
    "dev.aetherfall.experiment.dh.CacheSmokeTest", str(ROOT / "build/smoke-cache")],
    capture_output=True, text=True)
(ROOT / "build/smoke.log").write_text(smoke.stdout + smoke.stderr)
print(smoke.stdout + smoke.stderr)
report["cache_persistence_smoke_passed"] = smoke.returncode == 0
(ROOT / "build/api-proof.json").write_text(json.dumps(report, indent=2))
if smoke.returncode: raise SystemExit(smoke.returncode)
