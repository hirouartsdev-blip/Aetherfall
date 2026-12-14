"""Prepare a Minecraft 1.21.1-only resourcepack by resolving active overlays.

--analyze-only reads only ZIP directory/pack.mcmeta. --build refuses while Java is
open, writes a NEW artifact under this experiment, and never edits the profile.
"""
from pathlib import Path, PurePosixPath
import argparse
import collections
import copy
import hashlib
import json
import os
import subprocess
import uuid
import zipfile

ROOT = Path(__file__).resolve().parent
DEFAULT_SOURCE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall - JJThunder\resourcepacks\Whimscape_1.20.2-1.21.11_r6.zip")


def processes():
    query = "@(Get-Process -Name java,javaw -ErrorAction SilentlyContinue | Select-Object Id,ProcessName) | ConvertTo-Json -Compress"
    result = subprocess.run(["powershell", "-NoProfile", "-NonInteractive", "-Command", query], capture_output=True, text=True, check=True)
    data = json.loads(result.stdout.strip() or "[]")
    return [data] if isinstance(data, dict) else data


def interval(value):
    if isinstance(value, int):
        return value, value
    if isinstance(value, list) and len(value) == 2 and all(isinstance(n, int) for n in value):
        return value[0], value[1]
    if isinstance(value, dict) and set(value) == {"min_inclusive", "max_inclusive"}:
        return value["min_inclusive"], value["max_inclusive"]
    raise ValueError("Unsupported formats range: " + repr(value))


def safe_name(name):
    path = PurePosixPath(name)
    if not name or "\\" in name or ":" in name or path.is_absolute() or ".." in path.parts or "." in path.parts:
        raise ValueError("Unsafe ZIP entry name: " + repr(name))
    return path.as_posix()


def analyze(source, target_format):
    with zipfile.ZipFile(source) as archive:
        entries = archive.infolist()
        by_name = {}
        for entry in entries:
            if entry.is_dir():
                continue
            name = safe_name(entry.filename)
            if name in by_name:
                raise ValueError("Ambiguous duplicate ZIP filename: " + name)
            by_name[name] = entry
        metadata = json.loads(archive.read("pack.mcmeta").decode("utf-8-sig"))
        definitions = metadata.get("overlays", {}).get("entries", [])
        active = []
        all_overlays = []
        for entry in definitions:
            directory = safe_name(entry["directory"])
            if "/" in directory:
                raise ValueError("Expected Minecraft overlay directory name, not nested path")
            all_overlays.append(directory)
            # MC1.21.1 reads `formats`, not the newer min_format/max_format fields.
            low, high = interval(entry["formats"])
            if low <= target_format <= high:
                active.append(directory)

        # Confirmed vanilla semantics: openFull retains metadata overlay order;
        # Composite reverses it and uses first result / Map.putIfAbsent.
        # Equivalent flattening writes base, then active overlays in metadata order.
        effective = {}
        selected_by_layer = collections.Counter()
        overridden_by_layer = collections.Counter()
        for layer in ["", *active]:
            prefix = layer + "/" if layer else ""
            for physical, entry in by_name.items():
                if not physical.startswith(prefix):
                    continue
                logical = physical[len(prefix):]
                if not logical.startswith(("assets/", "data/")):
                    continue
                if logical in effective:
                    overridden_by_layer[layer or "base"] += 1
                effective[logical] = physical
                selected_by_layer[layer or "base"] += 1

        # Independent oracle mirrors getResource's high-to-low first hit,
        # rather than repeating the base-to-overlay overwrite implementation.
        precedence = [*reversed(active), ""]
        for logical, physical in effective.items():
            first = next((layer + "/" if layer else "") + logical for layer in precedence if ((layer + "/" if layer else "") + logical) in by_name)
            if first != physical:
                raise AssertionError("Precedence mismatch: " + logical)

        # Metadata/root files are always delegated to the primary pack. Overlay
        # directories become implementation detail and are omitted from flat pack.
        roots = {}
        for name in by_name:
            if name.startswith(("assets/", "data/")) or name.split("/", 1)[0] in all_overlays or name == "pack.mcmeta":
                continue
            roots[name] = name
        winners = {**roots, **effective}
        namespace_counts = collections.Counter()
        winner_layers = collections.Counter()
        for logical, physical in effective.items():
            namespace_counts["/".join(logical.split("/")[:2])] += 1
            winner_layers[physical.split("/", 1)[0] if physical != logical else "base"] += 1

        flat_metadata = copy.deepcopy(metadata)
        flat_metadata.pop("overlays", None)
        flat_metadata["pack"]["pack_format"] = target_format
        flat_metadata["pack"]["supported_formats"] = [target_format, target_format]
        # These newer fields are preserved consistently although 1.21.1 ignores them.
        if "min_format" in flat_metadata["pack"]:
            flat_metadata["pack"]["min_format"] = target_format
        if "max_format" in flat_metadata["pack"]:
            flat_metadata["pack"]["max_format"] = target_format

        report = {
            "source": str(source.resolve()),
            "source_size": source.stat().st_size,
            "target_resource_pack_format": target_format,
            "source_zip_entries": len(entries),
            "active_overlays_in_metadata_order": active,
            "precedence_high_to_low": [*reversed(active), "base"],
            "original_file_pack_instances": 1 + len(active),
            "flattened_file_pack_instances": 1,
            "layer_resource_counts": dict(selected_by_layer),
            "overrides_per_layer": dict(overridden_by_layer),
            "winning_layer_counts": dict(winner_layers),
            "effective_resource_count": len(effective),
            "flat_files_including_metadata": len(winners) + 1,
            "flat_uncompressed_bytes_excluding_metadata": sum(by_name[physical].file_size for physical in winners.values()),
            "namespace_counts": dict(namespace_counts),
            "profile_modified": False,
            "assets_read_or_recompressed": False,
            "independent_reverse_first_hit_precedence_check": True,
            "bytecode_proof": [
                "OverlayMetadataSection.overlaysForVersion: stream/filter/map/toList retains metadata order",
                "FilePackResources$FileResourcesSupplier.openFull: constructs FilePackResources in metadata order",
                "CompositePackResources constructor: Lists.reverse(overlays), then primary pack",
                "CompositePackResources.getResource: first nonnull result wins",
                "CompositePackResources.listResources bootstrap#0: Map.putIfAbsent",
                "CompositePackResources.getRootResource/getMetadataSection: delegates to primary pack",
            ],
            "expected_benefit": "One ZIP scan instead of base+7 active overlay scans for the selected pack in MC1.21.1; startup improvement still requires a real client measurement",
            "installation_instruction": "After validation, replace ONLY existing options.txt resourcePacks entry at its current index; no other resourcepack order changes",
            "effective_sources": winners,
        }
        return report, flat_metadata


def build(source, target_format, output):
    running = processes()
    if running:
        raise RuntimeError("Build refused while java/javaw is open: " + json.dumps(running))
    output = output.resolve()
    if not output.is_relative_to(ROOT.resolve()):
        raise ValueError("Output must remain beneath the resource-index experiment folder")
    if output.exists():
        raise FileExistsError("Refusing to overwrite an existing artifact: " + str(output))
    report, metadata = analyze(source, target_format)
    output.parent.mkdir(parents=True, exist_ok=True)
    temporary = output.with_name(output.name + ".partial-" + uuid.uuid4().hex)
    expected_hashes = {}
    with zipfile.ZipFile(source) as original, zipfile.ZipFile(temporary, "x", zipfile.ZIP_DEFLATED, compresslevel=6) as flat:
        for logical, physical in sorted(report["effective_sources"].items()):
            data = original.read(physical)
            expected_hashes[logical] = hashlib.sha256(data).hexdigest()
            flat.writestr(logical, data)
        flat.writestr("pack.mcmeta", json.dumps(metadata, ensure_ascii=False, indent=2).encode("utf-8"))
    with zipfile.ZipFile(temporary) as flat:
        actual_names = {n for n in flat.namelist() if not n.endswith("/")}
        if actual_names != set(expected_hashes) | {"pack.mcmeta"}:
            raise AssertionError("Unexpected flat resource list")
        for name, expected in expected_hashes.items():
            if hashlib.sha256(flat.read(name)).hexdigest() != expected:
                raise AssertionError("Resource bytes differ: " + name)
        flat_metadata = json.loads(flat.read("pack.mcmeta"))
        assert "overlays" not in flat_metadata
        assert flat_metadata["pack"]["description"] == metadata["pack"]["description"]
    # Never overwrite; Windows rename fails if destination exists.
    temporary.rename(output)
    report.update({"artifact": str(output), "artifact_sha256": hashlib.sha256(output.read_bytes()).hexdigest(), "all_effective_resource_bytes_verified": True, "verified_file_count": len(expected_hashes), "assets_read_or_recompressed": True, "installed": False})
    report["resource_sha256"] = expected_hashes
    (output.with_suffix(".verification.json")).write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--analyze-only", action="store_true")
    group.add_argument("--build", action="store_true")
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE)
    parser.add_argument("--format", type=int, default=34)
    parser.add_argument("--output", type=Path, default=ROOT / "build/Whimscape_1.21.1_flat_format34.zip")
    args = parser.parse_args()
    if args.analyze_only:
        report, metadata = analyze(args.source, args.format)
        (ROOT / "flatten-analysis.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    else:
        report = build(args.source, args.format, args.output)
    summary = {k: v for k, v in report.items() if k not in {"effective_sources", "resource_sha256"}}
    print(json.dumps(summary, ensure_ascii=True, indent=2))
