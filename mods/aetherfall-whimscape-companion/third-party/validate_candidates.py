import collections
import hashlib
import io
import json
import zipfile
from datetime import datetime, timezone
from pathlib import Path

from PIL import Image, ImageChops

ROOT = Path(__file__).resolve().parent
PROFILE = Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0")
FORMAT = 34


def read_json(z, path):
    return json.loads(z.read(path).decode("utf-8-sig"))


def contains(r, fmt=FORMAT):
    if isinstance(r, int):
        return r == fmt
    if isinstance(r, list):
        return r[0] <= fmt <= r[-1]
    if isinstance(r, dict):
        return r.get("min_inclusive", fmt) <= fmt <= r.get("max_inclusive", fmt)
    return False


def effective(z):
    meta = read_json(z, "pack.mcmeta")
    paths = {n: n for n in z.namelist() if n.startswith("assets/") and not n.endswith("/")}
    selected = []
    for overlay in meta.get("overlays", {}).get("entries", []):
        if contains(overlay.get("formats")):
            selected.append(overlay["directory"])
            prefix = overlay["directory"] + "/"
            paths.update({n[len(prefix):]: n for n in z.namelist() if n.startswith(prefix + "assets/") and not n.endswith("/")})
    return meta, paths, selected


def png_info(data):
    image = Image.open(io.BytesIO(data))
    image.load()
    rgba = image.convert("RGBA")
    alpha = rgba.getchannel("A")
    hist = alpha.histogram()
    return rgba, {
        "dimensions": list(image.size),
        "mode": image.mode,
        "transparent_pixels": hist[0],
        "semitransparent_pixels": sum(hist[1:255]),
        "opaque_pixels": hist[255],
        "total_pixels": image.width * image.height,
        "completely_transparent": hist[0] == image.width * image.height,
    }


def animation_check(meta, size):
    if not meta or "animation" not in meta:
        return None
    anim = meta["animation"]
    w, h = size
    fw = anim.get("width", w)
    fh = anim.get("height", w)
    issues = []
    if fw <= 0 or fh <= 0 or w % fw or h % fh:
        issues.append("frame_dimensions_do_not_evenly_tile_png")
        count = 0
    else:
        count = (w // fw) * (h // fh)
    if anim.get("frametime", 1) <= 0:
        issues.append("invalid_default_frametime")
    for frame in anim.get("frames", []):
        index = frame if isinstance(frame, int) else frame.get("index", -1)
        if index < 0 or index >= count:
            issues.append("frame_index_out_of_bounds")
        if isinstance(frame, dict) and frame.get("time", anim.get("frametime", 1)) <= 0:
            issues.append("invalid_frame_time")
    return {"png_dimensions": list(size), "frame_dimensions": [fw, fh], "available_frame_count": count, "declared_frame_entries": len(anim.get("frames", [])), "issues": sorted(set(issues))}


manifest = json.loads((ROOT / "manifest.json").read_text(encoding="utf-8-sig"))
archives = {}
needed = set()
for candidate in manifest["candidates"]:
    z = zipfile.ZipFile(ROOT / candidate["file"]["filename"])
    meta, paths, overlays = effective(z)
    archives[candidate["slug"]] = (z, meta, paths, overlays)
    needed.update(paths)
    needed.update(n + ".mcmeta" for n in paths if n.endswith(".png"))

source_assets = {}
for jar in sorted((PROFILE / "mods").glob("*.jar")):
    with zipfile.ZipFile(jar) as z:
        for name in needed.intersection(z.namelist()):
            source_assets[name] = (jar.name, z.read(name))

results = []
for candidate in manifest["candidates"]:
    z, meta, paths, overlays = archives[candidate["slug"]]
    supported = meta["pack"].get("supported_formats", meta["pack"]["pack_format"])
    failures = []
    pngs = []
    animations = []
    dimensions_changed = []
    alpha_reviews = []
    lower_metadata = []
    missing_sources = []
    json_failures = []
    for name in z.namelist():
        if name.endswith((".json", ".mcmeta")):
            try:
                read_json(z, name)
            except Exception as exc:
                json_failures.append({"path": name, "error": str(exc)})
    for path, raw in paths.items():
        if not path.endswith(".png"):
            continue
        try:
            image, info = png_info(z.read(raw))
        except Exception as exc:
            failures.append({"path": path, "error": str(exc)})
            continue
        entry = {"path": path, "candidate": info}
        own_meta = read_json(z, paths[path + ".mcmeta"]) if path + ".mcmeta" in paths else None
        check = animation_check(own_meta, image.size)
        if check is not None:
            animations.append({"path": path, "metadata_source": "candidate", **check})
        if path in source_assets:
            jar, data = source_assets[path]
            source_img, source_info = png_info(data)
            entry["source"] = {"jar": jar, **source_info}
            if source_img.size != image.size:
                dimensions_changed.append({"path": path, "source": list(source_img.size), "candidate": list(image.size), "uniform_scale": image.width * source_img.height == image.height * source_img.width})
            source_meta = json.loads(source_assets[path + ".mcmeta"][1].decode("utf-8-sig")) if path + ".mcmeta" in source_assets else None
            if source_meta and not own_meta:
                lower_metadata.append({"path": path, "source_metadata": source_meta, "candidate_dimensions": list(image.size), "source_dimensions": list(source_img.size), "candidate_if_source_animation_applies": animation_check(source_meta, image.size)})
            reasons = []
            if source_info["transparent_pixels"] > 0 and info["transparent_pixels"] == 0:
                reasons.append("source_has_transparent_cutouts_but_candidate_is_fully_opaque")
            if not source_info["completely_transparent"] and info["completely_transparent"]:
                reasons.append("candidate_is_entirely_transparent")
            if source_img.size == image.size:
                src_mask = source_img.getchannel("A").point(lambda a: 255 if a else 0)
                candidate_mask = image.getchannel("A").point(lambda a: 255 if a else 0)
                changed = sum(ImageChops.difference(src_mask, candidate_mask).histogram()[1:])
                entry["transparent_cutout_mask_changed_pixels"] = changed
            if reasons:
                alpha_reviews.append({"path": path, "reasons": reasons, "source": source_info, "candidate": info})
        else:
            missing_sources.append(path)
        pngs.append(entry)
    result = {
        "slug": candidate["slug"],
        "filename": candidate["file"]["filename"],
        "zip_crc_test": z.testzip(),
        "pack_metadata": meta,
        "format_34_declared_compatible": contains(supported),
        "selected_overlays_at_format_34": overlays,
        "unselected_overlays": [x["directory"] for x in meta.get("overlays", {}).get("entries", []) if x["directory"] not in overlays],
        "json_parse_failures": json_failures,
        "png_decode_failures": failures,
        "png_count": len(pngs),
        "source_match_count": sum("source" in x for x in pngs),
        "png_dimensions_changed": dimensions_changed,
        "own_animation_metadata_checks": animations,
        "source_metadata_missing_from_candidate": lower_metadata,
        "alpha_semantics_review": alpha_reviews,
        "pngs_without_installed_mod_source": missing_sources,
        "png_analysis": pngs,
    }
    results.append(result)

explore, _, explore_paths, _ = archives["whimscape-exploration"]
base_name = "Whimscape_1.20.2-1.21.11_r6.zip"
collision_comparisons = []
with zipfile.ZipFile(PROFILE / "resourcepacks" / base_name) as base:
    base_meta, base_paths, base_overlays = effective(base)
    for path in sorted(set(base_paths).intersection(explore_paths)):
        eb = explore.read(explore_paths[path])
        bb = base.read(base_paths[path])
        detail = {"path": path, "base_archive_path": base_paths[path], "exploration_archive_path": explore_paths[path], "bytes_identical": eb == bb, "base_sha256": hashlib.sha256(bb).hexdigest(), "exploration_sha256": hashlib.sha256(eb).hexdigest()}
        if path.endswith(".png"):
            ei, ef = png_info(eb)
            bi, bf = png_info(bb)
            detail.update({"base": bf, "exploration": ef, "rgba_pixels_identical": ei.size == bi.size and ei.tobytes() == bi.tobytes()})
        elif path.endswith(".json"):
            detail.update({"base_json": json.loads(bb), "exploration_json": json.loads(eb)})
        collision_comparisons.append(detail)

validation = {
    "schema_version": 1,
    "checked_utc": datetime.now(timezone.utc).isoformat(),
    "profile_modified": False,
    "minecraft_version": "1.21.1",
    "format": FORMAT,
    "methodology": "Offline archive CRC, JSON parse, PNG decode and alpha/dimension comparison against installed top-level mod JAR asset bytes. Metadata from lower packs is reported as a compatibility case, not presumed inherited. PNG silhouette differences may be intentional artwork and do not alone imply a defect. No in-game resource reload, animation or visual validation performed.",
    "animation_format_reference": "https://docs.neoforged.net/docs/1.21.1/resources/client/textures/",
    "base_whimscape_selected_overlays": base_overlays,
    "exploration_base_collisions": collision_comparisons,
    "summary": {
        "all_five_declare_format_34": all(x["format_34_declared_compatible"] for x in results),
        "all_archives_crc_valid": all(x["zip_crc_test"] is None for x in results),
        "pngs_decoded": sum(x["png_count"] for x in results),
        "pngs_matching_installed_mod_paths": sum(x["source_match_count"] for x in results),
        "animation_metadata_entries_checked": sum(len(x["own_animation_metadata_checks"]) for x in results),
        "animation_validation_issue_count": sum(len(y["issues"]) for x in results for y in x["own_animation_metadata_checks"]),
        "json_parse_failure_count": sum(len(x["json_parse_failures"]) for x in results),
        "png_decode_failure_count": sum(len(x["png_decode_failures"]) for x in results),
        "source_metadata_omission_count": sum(len(x["source_metadata_missing_from_candidate"]) for x in results),
        "alpha_semantics_review_count": sum(len(x["alpha_semantics_review"]) for x in results),
        "dimension_changes": [y for x in results for y in x["png_dimensions_changed"]],
    },
    "installation_recommendation": {
        "direction": "options.txt resourcePacks list: earlier means lower priority; resource pack menu: top means higher priority",
        "exploration": "Insert Whimscape x Exploration v2.1 immediately before the existing Whimscape_1.20.2-1.21.11_r6.zip entry, leaving current base above Exploration. Preserve all other existing relative pack order.",
        "other_four_addons": "Append Create r12, Sophisticated 2.0, Curios 1.0.0 and Doc's Even More Delight after existing packs, so their intentional mod textures/GUI win. These four have no collisions with current base Whimscape. Any local authored companion for missing mod textures should be above these only when its overlap is deliberate.",
        "reason": "Exploration 2.1 (2025-08-03) bundles 16 old Waystones PNGs now integrated in current Whimscape r6. Fourteen differ in RGBA pixels; two blank buttons are pixel-identical. Retain the installed current base as authority for those paths. This is a version/ownership consistency recommendation, not a claim that every new pixel is aesthetically superior.",
        "ui_effect": "Sophisticated replaces 8 existing Immersive Interfaces Modded asset paths; Curios replaces all 20 Curios asset paths there. These intended changes bring those mod menus into Whimscape style while retaining the rest of the user's interface pack.",
        "atlas_collision": "assets/minecraft/atlases/blocks.json uses merged source lists across packs. Exploration adds lootr:chest and lootr:steve; it does not erase base boat/minecart atlas sources. This JSON collision is not a reason to modify either official ZIP.",
        "atlas_merge_reference": "https://www.minecraft.net/fr-ca/article/minecraft-snapshot-22w46a",
        "dimension_review": "Artifacts umbrella is a uniform 2x downscale. Sophisticated XP fluid PNGs use 16 frames instead of source 32, with valid companion metadata and the same 16x16 per-frame size. These are intentional-looking asset variations, requiring runtime appearance review but not structurally invalid.",
        "runtime_status": "NOT_TESTED",
    },
    "candidates": results,
}
(ROOT / "validation.json").write_text(json.dumps(validation, ensure_ascii=False, indent=2), encoding="utf-8")
for result in results:
    print(json.dumps({k: result[k] for k in ("slug", "format_34_declared_compatible", "selected_overlays_at_format_34", "png_count", "source_match_count", "png_dimensions_changed", "own_animation_metadata_checks", "source_metadata_missing_from_candidate", "alpha_semantics_review", "json_parse_failures", "png_decode_failures", "zip_crc_test")}, ensure_ascii=True))
print("EXPLORATION_COLLISIONS", json.dumps([{k: v for k, v in x.items() if k in ("path", "bytes_identical", "rgba_pixels_identical")} for x in collision_comparisons]))
for z, *_ in archives.values():
    z.close()
