"""Render the equipped elemental geometry into faithful 32x32 inventory sprites.

Each item has cloth, garment trim, fixed decoration and independently dyeable
decoration layers. Every pass draws the entire visible slot mesh, using opaque
black for other groups; removing that black afterward keeps real occlusion.
The alternate accessory layer uses untinted material pixels for custom dyes.
The external Iron Wizard atlas and accessory materials are read only;
these assets are model renders.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

import preview_elemental_robes as preview

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/arcanum"
PIECES = ("hat", "chestplate", "leggings", "boots")
GROUPS = ("cloth", "detail", "fixed", "accessories")
CONCEPT_SCHOOLS = frozenset(("nature", "ice", "wind"))
CONCEPT_ATLASES = ("cloth.png", "details.png", "cloth_gray.png", "details_gray.png")
SLOT_ROOTS = {
    "chestplate": {"armorBody", "armorLeftArm", "armorRightArm", "armorTorsoExtension"},
    "leggings": {"armorLeftLeg", "armorRightLeg", "armorLeggingTorsoLayer"},
    "boots": {"armorLeftBoot", "armorRightBoot"},
}


def texture_digest(source: str) -> str:
    if "!" in source:
        jar, resource = source.split("!", 1)
        with zipfile.ZipFile(jar) as archive:
            content = archive.read(resource)
    else:
        content = Path(source).read_bytes()
    return hashlib.sha256(content).hexdigest()


def slot_bones(school: str, piece: str) -> set[str]:
    part = "hat" if piece == "hat" else "armor"
    _, bones, _ = preview.geometry_bones(ASSETS / "geo" / f"{school}_robe_{part}.geo.json")
    if piece == "hat":
        return set(bones)
    allowed = set()
    for name, bone in bones.items():
        cursor = name
        while cursor:
            if cursor in SLOT_ROOTS[piece]:
                allowed.add(name)
                break
            cursor = bones[cursor].get("parent")
    return allowed


def face_group(name: str, materials: dict) -> str:
    if name.startswith("concept."):
        channel = name.split(".", 3)[1]
        return {"cloth": "cloth", "trim": "detail", "accessory": "accessories", "fixed": "fixed"}[channel]
    if name.startswith("elementAccessory."):
        return "accessories" if materials[name.split(".")[1]]["dyeable"] else "fixed"
    if name.startswith("elementalSigil"):
        return "fixed"
    if name.startswith("dye"):
        return "cloth"
    return "detail"


def render_slot(faces, target: str | None, materials: dict, yaw: float, pitch: float) -> Image.Image:
    if not faces:
        raise ValueError("Equipped slot has no visible geometry")
    pass_faces = []
    for vertices, uv, texture, tint, name in faces:
        if target is None or face_group(name, materials) == target:
            pass_faces.append((vertices, uv, texture, tint, name))
        else:
            occluder = texture.copy()
            occluder[:, :, :3] = 0
            pass_faces.append((vertices, uv, occluder, np.ones(3), name))
    # The shared rasterizer has six pixels of padding. Cropping four preserves
    # two inventory pixels around a 28-pixel silhouette in the final 32x32 PNG.
    rendered = preview.rasterize(pass_faces, yaw=yaw, pitch=pitch, width=40, height=40).crop((4, 4, 36, 36))
    pixels = np.array(rendered)
    if target is not None:
        pixels[np.all(pixels[:, :, :3] == 0, axis=2)] = 0
    return Image.fromarray(pixels)


def composite(layers: dict[str, Image.Image], main: int, detail: int, custom=-1) -> Image.Image:
    result = Image.new("RGBA", (32, 32))
    for group in GROUPS:
        pixels = np.array(layers[group])
        tint = main if group == "cloth" else detail if group == "detail" else custom if group == "accessories" else -1
        if tint != -1:
            pixels[:, :, :3] = (pixels[:, :, :3] * preview.rgb(tint) / 255).astype(np.uint8)
        result = Image.alpha_composite(result, Image.fromarray(pixels))
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=ROOT / "inspection/elemental-robes-v6")
    parser.add_argument("--yaw", type=float, default=22)
    parser.add_argument("--pitch", type=float, default=12)
    parser.add_argument("--texture", type=Path, help="Optional external Wizard texture override")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    texture_dir = ASSETS / "textures/item/robes"
    texture_dir.mkdir(parents=True, exist_ok=True)
    model_dir = ASSETS / "models/item"
    native_image, texture_source = preview.find_native_texture(args.texture)
    if native_image.size != (96, 96):
        raise ValueError(f"Expected the native 96x96 Wizard UV atlas, got {native_image.size}")
    texture = np.array(native_image)
    materials = preview.accessory_materials()
    main_tints, detail_tints = preview.school_tints()
    manifest = {"output_size": [32, 32], "garment_texture": texture_source,
                "garment_texture_sha256": texture_digest(texture_source),
                "materials_sha256": hashlib.sha256((ASSETS / "robe_accessory_materials.json").read_bytes()).hexdigest(),
                "concept_atlas_hashes": {f"assets/arcanum/textures/models/armor/concept/{filename}":
                                         hashlib.sha256((ASSETS / "textures/models/armor/concept" / filename).read_bytes()).hexdigest()
                                         for filename in CONCEPT_ATLASES},
                "concept_schools": sorted(CONCEPT_SCHOOLS),
                "school_tints": {school: {"main": f"{main_tints[school]:06X}", "detail": f"{detail_tints[school]:06X}"}
                                 for school in preview.SCHOOLS},
                "geometry_hashes": {f"assets/arcanum/geo/{school}_robe_{part}.geo.json":
                                    hashlib.sha256((ASSETS / "geo" / f"{school}_robe_{part}.geo.json").read_bytes()).hexdigest()
                                    for school in preview.SCHOOLS for part in ("armor", "hat")},
                "projection": {"yaw": args.yaw, "pitch": args.pitch},
                "layers": {"layer0": "cloth", "layer1": "garment trim", "layer2": "fixed decoration and seals",
                           "layer3": "dyeable decoration; default materials or untinted alternate"},
                "predicates": ["arcanum:main_dyed", "arcanum:detail_dyed", "arcanum:accessory_dyed"], "items": {}}
    card_w, card_h, margin = 212, 210, 20
    sheet = Image.new("RGB", (7 * card_w + 2 * margin, 2 * card_h + 116), "#12151c")
    draw = ImageDraw.Draw(sheet)
    draw.text((24, 17), "ARCANO · ÍCONES DOS MODELOS", font=preview.font(28, True), fill="#f2eadc")
    draw.text((25, 60), "Cada peça usa a própria geometria e quatro camadas de cor", font=preview.font(17), fill="#c2c8d3")
    for school_index, school in enumerate(preview.SCHOOLS):
        concept = school in CONCEPT_SCHOOLS
        natural_faces = preview.collect_faces(school, texture, main_tints[school] if concept else 0xFFFFFF,
                                              detail_tints[school] if concept else 0xFFFFFF, -1)
        neutral_faces = preview.collect_faces(school, texture, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF)
        if concept and not any(face[4].startswith("concept.") for face in natural_faces):
            raise RuntimeError(f"The final concept geometry is not ready: {school}")
        x, y = margin + school_index % 7 * card_w, 104 + school_index // 7 * card_h
        draw.rounded_rectangle((x + 3, y, x + card_w - 5, y + card_h - 12), radius=9, fill="#20252f", outline="#3a4050")
        draw.text((x + 13, y + 13), preview.LABELS[school], font=preview.font(20, True), fill="#f4edde")
        for piece_index, piece in enumerate(PIECES):
            allowed = slot_bones(school, piece)
            faces = [face for face in natural_faces if face[4] in allowed and not face[4].startswith("previewMannequin")]
            dyed_faces = [face for face in neutral_faces if face[4] in allowed and not face[4].startswith("previewMannequin")]
            layers = {group: render_slot(faces, group, materials, args.yaw, args.pitch) for group in GROUPS}
            dyed_layers = {group: render_slot(dyed_faces, group, materials, args.yaw, args.pitch)
                          for group in (("cloth", "detail", "accessories") if concept else ("accessories",))}
            texture_prefix = f"{school}_{piece}"
            for group, image in layers.items():
                image.save(texture_dir / f"{texture_prefix}_{group}.png")
            for group, image in dyed_layers.items():
                image.save(texture_dir / f"{texture_prefix}_{group}_dyed.png")
            textures = {f"layer{index}": f"arcanum:item/robes/{texture_prefix}_{group}"
                        for index, group in enumerate(GROUPS)}
            item_id = f"{school}_robe_{piece}"
            overrides = []
            for mask in (range(1, 8) if concept else (4,)):
                alternate_id = item_id + ("_accessory_dyed" if mask == 4 else f"_dyed_{mask}")
                alternate_textures = dict(textures)
                predicate = {}
                for bit, layer, group, property_name in ((1, "layer0", "cloth", "main_dyed"),
                                                          (2, "layer1", "detail", "detail_dyed"),
                                                          (4, "layer3", "accessories", "accessory_dyed")):
                    if mask & bit:
                        predicate[f"arcanum:{property_name}"] = 1
                        alternate_textures[layer] = f"arcanum:item/robes/{texture_prefix}_{group}_dyed"
                overrides.append({"predicate": predicate, "model": f"arcanum:item/{alternate_id}"})
                alternate_model = {"parent": "minecraft:item/generated", "textures": alternate_textures}
                (model_dir / f"{alternate_id}.json").write_text(json.dumps(alternate_model, indent=2) + "\n", encoding="utf-8")
            normal_model = {"parent": "minecraft:item/generated", "textures": textures, "overrides": overrides}
            (model_dir / f"{item_id}.json").write_text(json.dumps(normal_model, indent=2) + "\n", encoding="utf-8")

            icon = composite(layers, -1 if concept else main_tints[school], -1 if concept else detail_tints[school])
            icon.save(args.output / f"{item_id}-inventory.png")
            # Compare the split passes with one complete rasterization: this
            # catches near accessories leaking behind nearer cloth in a pass.
            full = render_slot(faces, None, materials, args.yaw, args.pitch)
            untinted = composite(layers, 0xFFFFFF, 0xFFFFFF)
            a, b = np.array(full), np.array(untinted)
            discarded_black = np.all(a[:, :, :3] == 0, axis=2) & (a[:, :, 3] != 0)
            mismatch = int(np.sum(np.any(a != b, axis=2) & ~discarded_black))
            if mismatch:
                raise AssertionError(f"Layer occlusion differs from the complete mesh for {item_id}: {mismatch} pixels")
            icon = icon.resize((48, 48), Image.Resampling.NEAREST)
            sheet.paste(icon, (x + 8 + piece_index * 48, y + 54), icon)
            custom_layers = dict(layers, accessories=dyed_layers["accessories"])
            custom_icon = composite(custom_layers, -1 if concept else main_tints[school],
                                    -1 if concept else detail_tints[school], 0x76A9DA).resize((48, 48), Image.Resampling.NEAREST)
            sheet.paste(custom_icon, (x + 8 + piece_index * 48, y + 113), custom_icon)
            manifest["items"][item_id] = {"slot": piece, "face_count": len(faces), "bone_names": sorted({face[4] for face in faces}),
                                          "concept": concept, "model_variants": 8 if concept else 2,
                                          "layer_occlusion_mismatches": mismatch,
                                          "discarded_black_pixels": int(np.sum(discarded_black)),
                                          "textures": {group: hashlib.sha256((texture_dir / f"{texture_prefix}_{group}.png").read_bytes()).hexdigest()
                                                       for group in (*GROUPS, *(f"{group}_dyed" for group in dyed_layers))}}
        draw.text((x + 13, y + 174), "Acessórios: original / azul", font=preview.font(12), fill="#c2c8d3")
    for name, expected in manifest["geometry_hashes"].items():
        current = hashlib.sha256((ROOT / "src/main/resources" / name).read_bytes()).hexdigest()
        if current != expected:
            raise RuntimeError(f"Geometry changed during icon generation; rerender the final asset: {name}")
    if texture_digest(texture_source) != manifest["garment_texture_sha256"]:
        raise RuntimeError("Garment atlas changed during icon generation; rerender the final asset")
    if hashlib.sha256((ASSETS / "robe_accessory_materials.json").read_bytes()).hexdigest() != manifest["materials_sha256"]:
        raise RuntimeError("Accessory materials changed during icon generation; rerender the final asset")
    for name, expected in manifest["concept_atlas_hashes"].items():
        if hashlib.sha256((ROOT / "src/main/resources" / name).read_bytes()).hexdigest() != expected:
            raise RuntimeError(f"Concept atlas changed during icon generation: {name}")
    final_main, final_detail = preview.school_tints()
    if (final_main, final_detail) != (main_tints, detail_tints):
        raise RuntimeError("School colors changed during icon generation; rerender the final asset")
    sheet.save(args.output / "elemental-model-item-icons.png")
    (args.output / "item-icon-render-manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"items": len(manifest["items"]), "textures": sum(len(item["textures"]) for item in manifest["items"].values()),
                      "contact_sheet": str(args.output / "elemental-model-item-icons.png")}, ensure_ascii=False))


if __name__ == "__main__":
    main()
