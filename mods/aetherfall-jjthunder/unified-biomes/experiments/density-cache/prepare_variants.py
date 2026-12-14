"""Prove Y independence before adding exact-coordinate 2D memoization.

Never edits an installed profile. Unknown builtins remain unoptimized.
"""
from pathlib import Path
import json, zipfile, hashlib, sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
SOURCE = ROOT / "build/aetherfall-unified-world-1.21.1-0.2.1.jar"
with zipfile.ZipFile(SOURCE) as archive:
    files = {name: archive.read(name) for name in archive.namelist() if "--analyze-only" not in sys.argv or "/worldgen/density_function/" in name}
functions = {}
paths = {}
for name, data in files.items():
    if name.startswith("data/") and "/worldgen/density_function/" in name and name.endswith(".json"):
        namespace = name.split("/")[1]
        key = namespace + ":" + name.split("/worldgen/density_function/", 1)[1][:-5]
        functions[key] = json.loads(data)
        paths[key] = name
memo = {}; visiting = set()
def independent(value):
    if isinstance(value, (int, float)): return True
    if isinstance(value, str):
        if value in memo: return memo[value]
        if value not in functions or value in visiting: return False
        visiting.add(value)
        result = independent(functions[value])
        visiting.remove(value)
        memo[value] = result
        return result
    if not isinstance(value, dict): return False
    kind = value.get("type", "")
    if kind == "minecraft:noise": return value.get("y_scale") == 0
    if kind == "minecraft:shifted_noise":
        return value.get("y_scale") == 0 and all(independent(value[k]) for k in ["shift_x", "shift_y", "shift_z"])
    if kind in ["minecraft:flat_cache"]: return True
    if kind in ["minecraft:cache_2d", "minecraft:cache_once", "minecraft:interpolated", "minecraft:abs", "minecraft:square", "minecraft:cube", "minecraft:half_negative", "minecraft:quarter_negative", "minecraft:squeeze", "minecraft:clamp"]:
        return independent(value["argument"])
    if kind in ["minecraft:add", "minecraft:mul", "minecraft:min", "minecraft:max"]:
        return independent(value["argument1"]) and independent(value["argument2"])
    if kind == "minecraft:range_choice":
        return all(independent(value[k]) for k in ["input", "when_in_range", "when_out_of_range"])
    if kind == "minecraft:spline": return spline_independent(value["spline"])
    return False
def spline_independent(spline):
    if isinstance(spline, (int, float)): return True
    return independent(spline["coordinate"]) and all(spline_independent(point["value"]) for point in spline["points"])

eligible = [key for key, value in functions.items() if key.startswith("minecraft:") and independent(key)
            and isinstance(value, dict) and value.get("type") not in ["minecraft:flat_cache", "minecraft:cache_2d"]]
if "--analyze-only" in sys.argv:
    print(json.dumps({"eligible_count": len(eligible), "eligible": eligible}, indent=2))
    raise SystemExit(0)
for key in eligible:
    files[paths[key]] = json.dumps({"type": "minecraft:cache_2d", "argument": functions[key]}, separators=(",", ":")).encode()
target = HERE / "density-cache2d.jar"
with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as archive:
    for name, data in files.items(): archive.writestr(name, data)
report = {"source": str(SOURCE), "source_sha256": hashlib.sha256(SOURCE.read_bytes()).hexdigest(),
          "artifact": str(target), "sha256": hashlib.sha256(target.read_bytes()).hexdigest(),
          "provably_y_independent_functions": eligible,
          "status": "experimental, not installed; block identity validation required"}
(HERE / "variant.json").write_text(json.dumps(report, indent=2) + "\n")
print("Prepared conservative 2D-cache variant:", len(eligible), "functions")
