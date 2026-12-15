"""Package imagegen sprites and change only each skill's iconTexture.

No generation, painting, palette reduction, background removal, or Gradle tasks.
Run only after all catalogued generated/<slug>-source.png files exist.
"""
from __future__ import annotations

from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import shutil
import textwrap
import zipfile

from PIL import Image, ImageDraw, ImageFont

PROJECT = Path(__file__).resolve().parents[1]
OUT = PROJECT / "delivery/skill-art-v1"
SOURCE = OUT / "generated"
ICONS = OUT / "icons"
ASSETS = PROJECT / "src/main/resources/assets/arcanum/textures/skill_tree/icons"
SKILLS = PROJECT / "src/main/resources/data/arcanum_visual_bridge/skills"
TEXTURE_PREFIX = "arcanum:textures/skill_tree/icons/"


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def canonical_without_icon(node: dict) -> bytes:
    unchanged = dict(node)
    unchanged.pop("iconTexture", None)
    return json.dumps(unchanged, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def atomic_write(path: Path, raw: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(path.name + ".skill-art-tmp")
    temporary.write_bytes(raw)
    temporary.replace(path)


def font(size: int) -> ImageFont.ImageFont:
    for location in ("C:/Windows/Fonts/arial.ttf", "C:/Windows/Fonts/segoeui.ttf"):
        if Path(location).is_file():
            return ImageFont.truetype(location, size)
    return ImageFont.load_default(size=size)


def gallery(icons: list[dict], images: dict[str, Image.Image], logical_size: int) -> Path:
    columns, rows = 8, 4
    cell_width, cell_height, header = 180, 168, 66
    canvas = Image.new("RGBA", (columns * cell_width, rows * cell_height + header), (12, 15, 27, 255))
    draw = ImageDraw.Draw(canvas)
    draw.text((24, 15), f"Arcanum · 32 artes próprias · detalhe a {logical_size} px", font=font(26), fill=(236, 214, 167, 255))
    draw.text((24, 45), "Ampliação por pixels; transparência e cores preservadas", font=font(16), fill=(168, 180, 199, 255))
    native_contact = Image.new("RGBA", (columns * logical_size, rows * logical_size), (0, 0, 0, 0))
    for index, entry in enumerate(icons):
        slug = entry["slug"]
        col, row = index % columns, index // columns
        left, top = col * cell_width, row * cell_height + header
        draw.rounded_rectangle((left + 5, top + 5, left + cell_width - 5, top + cell_height - 5), radius=8, fill=(19, 24, 38, 255), outline=(62, 58, 48, 255))
        tiny = images[slug].resize((logical_size, logical_size), Image.Resampling.NEAREST)
        native_contact.alpha_composite(tiny, (col * logical_size, row * logical_size))
        display = tiny.resize((96, 96), Image.Resampling.NEAREST)
        canvas.alpha_composite(display, (left + (cell_width - 96) // 2, top + 12))
        lines = textwrap.wrap(entry["name_pt_br"], width=20)[:2]
        for line_index, line in enumerate(lines):
            draw.text((left + cell_width // 2, top + 115 + 21 * line_index), line, font=font(17), fill=(220, 221, 229, 255), anchor="mt")
    target = OUT / f"gallery-{logical_size}px.png"
    canvas.save(target)
    native_contact.save(OUT / f"contact-sheet-native-{logical_size}px.png")
    return target


def main() -> None:
    catalog = json.loads((OUT / "catalog.json").read_text(encoding="utf-8-sig"))
    node_map = json.loads((OUT / "node-icon-map.json").read_text(encoding="utf-8-sig"))
    entries = catalog["icons"]
    slugs = [entry["slug"] for entry in entries]
    if len(slugs) != 32 or len(set(slugs)) != 32:
        raise ValueError("Catalog must describe exactly 32 unique icons.")
    if any(re.fullmatch(r"[a-z][a-z0-9_]*", slug) is None for slug in slugs):
        raise ValueError("Unsafe art slug in catalog.")
    if len(node_map) != 1159 or set(node_map.values()) - set(slugs):
        raise ValueError("Node map must cover 1,159 skills and only known art slugs.")

    missing = [str(SOURCE / f"{slug}-source.png") for slug in slugs if not (SOURCE / f"{slug}-source.png").is_file()]
    if missing:
        raise FileNotFoundError("Images still missing; no resources changed:\n" + "\n".join(missing))

    # Validate every source and every node before touching resources.
    image_records = []
    prepared_images = {}
    for slug in slugs:
        path = SOURCE / f"{slug}-source.png"
        raw = path.read_bytes()
        with Image.open(path) as source:
            if source.format != "PNG" or source.mode != "RGBA":
                raise ValueError(f"Expected genuine RGBA PNG: {path}; got {source.format}/{source.mode}.")
            source.load()
            alpha_min, alpha_max = source.getchannel("A").getextrema()
            if alpha_min == 255 or alpha_max == 0:
                raise ValueError(f"Transparent artwork required: {path}; alpha range {alpha_min}..{alpha_max}. Ask imagegen for transparency; this script does not remove a background.")
            resized = source.resize((32, 32), Image.Resampling.NEAREST)
            if resized.getchannel("A").getextrema()[0] == 255 or resized.getbbox() is None:
                raise ValueError(f"Artwork or transparency disappeared at 32px: {path}.")
            prepared_images[slug] = resized
            image_records.append({"slug": slug, "source_path": str(path.relative_to(PROJECT)), "source_sha256": sha(raw), "source_size": list(source.size), "source_mode": source.mode, "source_alpha_range": [alpha_min, alpha_max], "icon_size": [32, 32], "icon_alpha_range": list(resized.getchannel("A").getextrema()), "nontransparent_pixels": sum(1 for alpha in resized.getchannel("A").getdata() if alpha > 0)})

    node_plans = []
    skipped_inactive_skills = []
    actual_ids = set()
    icon_pattern = re.compile(r'("iconTexture"\s*:\s*)("(?:\\.|[^"\\])*")')
    for path in sorted(SKILLS.glob("*.json")):
        raw = path.read_bytes()
        text = raw.decode("utf-8-sig")
        node = json.loads(text)
        node_id = node["id"]
        # The map deliberately names only nodes present in the 19 active trees.
        # Legacy/inactive JSON files must retain all their original contents.
        if node_id not in node_map:
            skipped_inactive_skills.append(node_id)
            continue
        if node_id in actual_ids:
            raise ValueError(f"Duplicate skill ID: {node_id}")
        actual_ids.add(node_id)
        replacement = TEXTURE_PREFIX + node_map[node_id] + ".png"
        updated_text, replacements = icon_pattern.subn(lambda match: match.group(1) + json.dumps(replacement), text)
        if replacements != 1:
            raise ValueError(f"Expected exactly one iconTexture: {path}")
        updated = json.loads(updated_text)
        if canonical_without_icon(node) != canonical_without_icon(updated):
            raise AssertionError(f"Non-icon content changed: {path}")
        # Preserve an original UTF-8 BOM when present.
        updated_raw = (b"\xef\xbb\xbf" if raw.startswith(b"\xef\xbb\xbf") else b"") + updated_text.encode("utf-8")
        node_plans.append((path, raw, updated_raw, node_id, node["iconTexture"], replacement, sha(canonical_without_icon(node))))
    if actual_ids != set(node_map):
        raise ValueError("Map and source skills disagree: " + repr(sorted(set(node_map) - actual_ids)))

    timestamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%fZ")
    backup_root = OUT / "before-icons" / timestamp
    backup_manifest = {"created_utc": timestamp, "files": []}

    def backup(path: Path) -> None:
        relative = path.relative_to(PROJECT)
        entry = {"path": relative.as_posix(), "existed_before": path.is_file()}
        if path.is_file():
            entry["sha256"] = sha(path.read_bytes())
            target = backup_root / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(path, target)
        backup_manifest["files"].append(entry)

    ICONS.mkdir(parents=True, exist_ok=True)
    ASSETS.mkdir(parents=True, exist_ok=True)
    for record in image_records:
        slug = record["slug"]
        output = ICONS / f"{slug}.png"
        prepared_images[slug].save(output)
        raw = output.read_bytes()
        asset = ASSETS / output.name
        if not asset.exists() or asset.read_bytes() != raw:
            backup(asset)
            atomic_write(asset, raw)
        record["icon_path"] = str(output.relative_to(PROJECT))
        record["resource_path"] = str(asset.relative_to(PROJECT))
        record["icon_sha256"] = sha(raw)
        if sha(asset.read_bytes()) != record["icon_sha256"]:
            raise AssertionError(f"Packaged image differs: {asset}")

    changed_nodes = 0
    node_records = []
    for path, raw, updated_raw, node_id, old_icon, new_icon, non_icon_hash in node_plans:
        if raw != updated_raw:
            backup(path)
            atomic_write(path, updated_raw)
            changed_nodes += 1
        actual = json.loads(path.read_text(encoding="utf-8-sig"))
        if actual["iconTexture"] != new_icon or sha(canonical_without_icon(actual)) != non_icon_hash:
            raise AssertionError(f"Skill content verification failed: {node_id}")
        node_records.append({"id": node_id, "source_path": path.relative_to(PROJECT).as_posix(), "before_sha256": sha(raw), "after_sha256": sha(path.read_bytes()), "unchanged_content_sha256": non_icon_hash, "before_icon": old_icon, "after_icon": new_icon})

    backup_root.mkdir(parents=True, exist_ok=True)
    atomic_write(backup_root / "manifest.json", (json.dumps(backup_manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8"))
    galleries = [gallery(entries, prepared_images, logical_size) for logical_size in (32, 16)]
    lines = ["Arcanum — pixel arts próprias para árvores de habilidades", "", "32 imagens base; 1.159 nós; 19 seletores.", "", "As imagens foram reduzidas por NEAREST para 32×32, preservando pixels RGBA.", "Nos JSONs dos nós apenas iconTexture foi modificado.", ""]
    for index, entry in enumerate(entries, start=1):
        lines.append(f"{index:02}. {entry['name_pt_br']} ({entry['slug']}) — {entry['description_pt_br']}")
    (OUT / "lista.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    manifest = {"status": "prepared_resources_not_built_or_installed", "created_utc": timestamp, "source_image_count": 32, "tree_count": 19, "verified_skill_count": len(node_records), "changed_skill_count": changed_nodes, "skipped_inactive_skills": skipped_inactive_skills, "all_non_icon_node_content_unchanged": True, "resize_method": "NEAREST", "generated_background_removed": False, "source_colors_repainted": False, "backups": backup_root.relative_to(PROJECT).as_posix(), "galleries": [path.relative_to(PROJECT).as_posix() for path in galleries], "icons": image_records, "nodes": node_records, "selector_icon_map": catalog["selector_icon_map"], "selector_runtime_integration": "Root performs integration separately."}
    (OUT / "prepared-art-manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    files = set(OUT.glob("*.json")) | {OUT / "lista.txt"} | set(OUT.glob("gallery-*.png")) | set(OUT.glob("contact-sheet-native-*.png")) | set(ICONS.glob("*.png")) | set(SOURCE.glob("*-source.png"))
    files |= {path for path in OUT.rglob("*.json") if ("prompt" in path.name.lower() or "manifest" in path.name.lower()) and "before-icons" not in path.parts}
    with zipfile.ZipFile(OUT / "skill-art-v1.zip", "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as bundle:
        for path in sorted(files):
            bundle.write(path, path.relative_to(OUT).as_posix())
    print(f"PASS: 32 transparent RGBA icons, 1,159 node mappings verified, {changed_nodes} changed iconTexture fields; all other node contents preserved. Galleries, list, manifest, ZIP, and backups written. No build or installation performed.")


if __name__ == "__main__":
    main()
