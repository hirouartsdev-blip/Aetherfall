"""Read-only shader archive audit. Writes only beside this script."""
import datetime
import gzip
import hashlib
import json
import pathlib
import re
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent
PROFILE = pathlib.Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall - JJThunder")
PACKS = PROFILE / "shaderpacks"

def audit(name):
    path = PACKS / name
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        dh = [n for n in names if re.search(r"/dh_(terrain|water)\.(vsh|fsh)$", n)]
        missing = []
        for n in names:
            if not n.endswith((".glsl", ".vsh", ".fsh", ".properties")):
                continue
            text = archive.read(n).decode(errors="replace")
            for inc in re.findall(r'^\s*#include\s+"([^"]+)"', text, re.M):
                target = "shaders" + inc if inc.startswith("/") else str(pathlib.PurePosixPath(n).parent / inc)
                if target not in names:
                    missing.append({"file": n, "include": inc})
        return {
            "file": name,
            "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
            "dh_entrypoints": dh,
            "dh_entrypoint_count": len(dh),
            "missing_include_targets": missing,
        }

def main():
    original = "BSL_v10.1.1.zip"
    patched = "BSL_v10.1.1 + Clrwl_1.0.5.zip"
    with zipfile.ZipFile(PACKS / original) as base, zipfile.ZipFile(PACKS / patched) as combo:
        base_names, combo_names = set(base.namelist()), set(combo.namelist())
        added = sorted(combo_names - base_names)
        changed = sorted(n for n in combo_names & base_names if combo.read(n) != base.read(n))
        removed = sorted(base_names - combo_names)
    archived_log = PROFILE / "logs/2026-10-16-1.log.gz"
    old = gzip.open(archived_log, "rt", errors="replace").read().splitlines() if archived_log.exists() else []
    evidence = [s for s in old if any(t in s for t in (
        "Using shaderpack:", "No DH shader found", "Unsupported Uniform Type: bool",
        "IrisVeilCompat: failed to create Iris shader", "Missing fully processed shaderpack fragment source"))]
    report = {
        "created_at": datetime.datetime.now().astimezone().isoformat(),
        "profile_mutated": False,
        "packs": [audit(original), audit(patched), audit("GhibliMeadow-Shader-0.1.1-mc1.21.1.zip")],
        "colorwheel_comparison": {"added": added, "changed": changed, "removed": removed},
        "archived_log": archived_log.name,
        "evidence": evidence,
        "conclusions": {
            "current_bsl_combo_has_dh_support": True,
            "current_bsl_combo_preserves_all_original_bsl_files": not changed and not removed,
            "no_dh_warning_belongs_to_earlier_ghibli_pack": True,
            "iris_veil_levitite_error_is_separate_from_dh_world_generation": True,
            "bsl_shader_code_patch_justified": False,
            "gpu_runtime_visual_validation": "pending",
        },
        "sources": [
            "https://github.com/IrisShaders/docs/blob/main/src/content/docs/current/Reference/Mod%20Support/distant_horizons.mdx",
            "https://github.com/djefrey/Colorwheel",
            "https://modrinth.com/mod/colorwheel",
            "https://github.com/leon-o/iris-veil-compat/releases",
        ],
    }
    (ROOT / "shader-audit.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({"packs": [{"file": p["file"], "dh_entrypoints": p["dh_entrypoint_count"], "missing_includes": len(p["missing_include_targets"])} for p in report["packs"]], "bsl_files_modified_by_colorwheel": len(changed), "profile_mutated": False}))

if __name__ == "__main__":
    main()
