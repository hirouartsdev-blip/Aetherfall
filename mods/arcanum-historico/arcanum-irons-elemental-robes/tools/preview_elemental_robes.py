"""Render the shipped Bedrock/GeckoLib robe geometry and its real UV texture.

This preview is an orthographic software rasterization of the resource geometry,
not an illustration. Bone hierarchy, pivots, rotations, cube inflation, UVs,
transparent layers, native Iron wizard texture, and school tints are all used.
Run with a Python that provides Pillow and numpy. No Blender is required.
"""
from __future__ import annotations

import argparse
import io
import json
import math
import re
import zipfile
from functools import lru_cache
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/arcanum"
SCHOOLS = ("arcane", "earth", "fire", "gravity", "holy", "ice", "lightning",
           "nature", "necromancy", "summoning", "time", "void", "water", "wind")
CONCEPT_SCHOOLS = ("nature", "ice", "wind")
LABELS = {"arcane": "Arcano", "earth": "Terra", "fire": "Fogo", "gravity": "Gravidade",
          "holy": "Sagrado", "ice": "Gelo", "lightning": "Raio", "nature": "Natureza",
          "necromancy": "Necromancia", "summoning": "Invocação", "time": "Tempo",
          "void": "Vazio", "water": "Água", "wind": "Vento"}
FALLBACK_MAIN = dict(zip(SCHOOLS, (0xB7A1EA, 0xBD9671, 0xE57357, 0x9F9BAD, 0xE4CF77,
                      0x83CFF3, 0xE5DC6D, 0x88BD70, 0xC4C2B1, 0xA5D19C, 0xDABCF1,
                      0xB994DD, 0x64ACDD, 0xD7E6EF)))
FALLBACK_DETAIL = dict(zip(SCHOOLS, (0xD6C3F0, 0xDAC793, 0xF5BD67, 0xC9B5DC, 0xFFF0B1,
                        0xE5F8FF, 0xFFF5AF, 0xD3DEA1, 0x94B59E, 0xE3CCAC, 0xF2DFA8,
                        0xCF91BC, 0x92DAD7, 0xB5CFD6)))


def rgb(value: int) -> np.ndarray:
    return np.array([(value >> 16) & 255, (value >> 8) & 255, value & 255], dtype=float)


def color_value(value) -> int:
    return value if isinstance(value, int) else int(str(value).removeprefix("#").removeprefix("0x"), 16)


@lru_cache(maxsize=1)
def accessory_materials():
    path = ASSETS / "robe_accessory_materials.json"
    return json.loads(path.read_text(encoding="utf-8")) if path.is_file() else {}


@lru_cache(maxsize=1)
def minecraft_resource_jar() -> Path:
    cache = Path.home() / ".gradle/caches"
    candidates = [cache / "neoformruntime/artifacts/minecraft_1.21.1_client.jar",
                  cache / "fabric-loom/1.21.1/minecraft-client.jar",
                  cache / "fabric-loom/1.21.1/neoforge/21.1.201/client-extra.jar"]
    candidates.extend((ROOT / "build/moddev/artifacts").glob("*-client-extra-aka-minecraft-resources.jar"))
    for candidate in candidates:
        if candidate.is_file():
            with zipfile.ZipFile(candidate) as archive:
                if "assets/minecraft/textures/block/white_wool.png" in archive.namelist():
                    return candidate
    raise FileNotFoundError("Minecraft 1.21.1 resource JAR not found in the existing Gradle cache")


@lru_cache(maxsize=1)
def school_tints() -> tuple[dict[str, int], dict[str, int]]:
    source = ROOT / "src/main/java/dev/arcanum/irons/robes/item/MageRobeSchool.java"
    text = source.read_text(encoding="utf-8")
    main, detail = FALLBACK_MAIN.copy(), FALLBACK_DETAIL.copy()
    for school, color, trim in re.findall(
            r'\w+\("([^"\n]+)",\s*"[^"\n]+",\s*0x([\da-fA-F]+)(?:,\s*0x([\da-fA-F]+))?', text):
        if school in SCHOOLS:
            main[school] = int(color, 16)
            if trim:
                detail[school] = int(trim, 16)
    # The production enum declares trim colors in detailTint()'s school switch.
    trim_switch = re.search(r'public\s+int\s+detailTint\(\)\s*\{(.*?)\n\s*\}', text, re.DOTALL)
    if trim_switch:
        for name, color in re.findall(r'case\s+(\w+)\s*->\s*0x([\da-fA-F]+)', trim_switch.group(1)):
            if name.lower() in SCHOOLS:
                detail[name.lower()] = int(color, 16)
    return main, detail


def find_native_texture(texture_path: Path | None) -> tuple[Image.Image, str]:
    if texture_path:
        return Image.open(texture_path).convert("RGBA"), str(texture_path)
    resource = "assets/irons_spellbooks/textures/models/armor/wizard.png"
    for jar in sorted((ROOT / "local-mods").glob("irons_spellbooks*.jar")):
        with zipfile.ZipFile(jar) as archive:
            if resource in archive.namelist():
                return Image.open(io.BytesIO(archive.read(resource))).convert("RGBA"), str(jar) + "!" + resource
    local = ROOT.parent / "references/irons-spells-n-spellbooks-1.21/src/main/resources" / resource
    if local.is_file():
        return Image.open(local).convert("RGBA"), str(local)
    for jar in sorted((ROOT.parent / "arcanum-irons-core/local-mods").glob("irons_spellbooks*.jar")):
        with zipfile.ZipFile(jar) as archive:
            if resource in archive.namelist():
                return Image.open(io.BytesIO(archive.read(resource))).convert("RGBA"), str(jar) + "!" + resource
    raise FileNotFoundError("The external Iron wizard.png dependency texture was not found.")


def find_robe_texture(texture_path: Path | None = None) -> tuple[Image.Image, str]:
    return find_native_texture(texture_path)


def concept_bone(name: str):
    parts = name.split(".", 3)
    if len(parts) == 4 and parts[0] == "concept":
        channel, atlas, label = parts[1:]
        if channel not in ("cloth", "trim", "accessory", "fixed") or atlas not in ("cloth", "detail"):
            raise ValueError("Invalid concept bone: " + name)
        return channel, atlas, label
    return None


def concept_texture(school: str, name: str, main: int, detail: int, accessory_tint=-1):
    channel, atlas, _ = concept_bone(name)
    defaults_main, defaults_detail = school_tints()
    chosen = (main if main != defaults_main[school] else None) if channel == "cloth" else (
             detail if detail != defaults_detail[school] else None) if channel == "trim" else (
             accessory_tint if accessory_tint != -1 else None) if channel == "accessory" else None
    base = "cloth" if atlas == "cloth" else "details"
    filename = base + ("_gray" if chosen is not None else "") + ".png"
    path = "arcanum:textures/models/armor/concept/" + filename
    texture = np.array(load_asset_texture(path))
    if texture.shape[:2] != (128, 128):
        raise ValueError("Concept texture must be 128×128: " + path)
    return texture, np.ones(3) if chosen is None else rgb(chosen) / 255


def rotation_matrix(rotation: list[float], pivot: list[float]) -> np.ndarray:
    x, y, z = map(math.radians, rotation)
    rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    result = np.eye(4)
    result[:3, :3] = rz @ ry @ rx
    p = np.array(pivot, dtype=float)
    result[:3, 3] = p - result[:3, :3] @ p
    return result


def geometry_bones(path: Path) -> tuple[dict, dict[str, dict], dict[str, np.ndarray]]:
    geo = json.loads(path.read_text(encoding="utf-8"))["minecraft:geometry"][0]
    bones = {bone["name"]: bone for bone in geo["bones"]}
    matrices: dict[str, np.ndarray] = {}

    def matrix(name: str) -> np.ndarray:
        if name not in matrices:
            bone = bones[name]
            local = rotation_matrix(bone.get("rotation", [0, 0, 0]), bone.get("pivot", [0, 0, 0]))
            matrices[name] = matrix(bone["parent"]) @ local if bone.get("parent") else local
        return matrices[name]

    for name in bones:
        matrix(name)
    return geo, bones, matrices


def cube_faces(cube: dict) -> list[tuple[np.ndarray, np.ndarray]]:
    """Bedrock box UV unfolding; vertices run TL, TR, BR, BL on each face."""
    origin = np.array(cube["origin"], dtype=float)
    size = np.array(cube["size"], dtype=float)
    inflate = cube.get("inflate", 0)
    lo, hi = origin - inflate, origin + size + inflate
    x0, y0, z0 = lo
    x1, y1, z1 = hi
    positions = {
        "north": [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)],
        "south": [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)],
        "west": [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)],
        "east": [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
        "up": [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
        "down": [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
    }
    uv = cube.get("uv", [0, 0])
    if isinstance(uv, list):
        u, v = uv
        w, h, d = size
        rectangles = {"west": (u, v + d, d, h), "north": (u + d, v + d, w, h),
                      "east": (u + d + w, v + d, d, h),
                      "south": (u + 2 * d + w, v + d, w, h),
                      "up": (u + d, v, w, d), "down": (u + d + w, v, w, d)}
    else:
        rectangles = {name: (*data["uv"], *data.get("uv_size", [size[0], size[1]]))
                      for name, data in uv.items()}
    output = []
    for face, rectangle in rectangles.items():
        u, v, w, h = rectangle
        if not w or not h:
            continue
        points = np.array(positions[face], dtype=float)
        coords = np.array([(u, v), (u + w, v), (u + w, v + h), (u, v + h)], dtype=float)
        if cube.get("mirror"):
            coords = coords[[1, 0, 3, 2]]
        output.append((points, coords))
    return output


def collect_faces(school: str, texture: np.ndarray, main: int, detail: int, accessory_tint=-1):
    faces = []
    for part in ("armor", "hat"):
        path = ASSETS / "geo" / f"{school}_robe_{part}.geo.json"
        geo, bones, matrices = geometry_bones(path)
        sigil_path = ASSETS / "textures/models/armor/sigils" / f"{school}.png"
        sigil = np.array(Image.open(sigil_path).convert("RGBA"))
        for name, bone in bones.items():
            # Helmet geo is equipped in place of the native cloth hood.
            ancestor = bone
            hidden = False
            while ancestor.get("parent"):
                if part == "armor" and ancestor["parent"] in ("armorHead", "bipedHead"):
                    hidden = True
                ancestor = bones[ancestor["parent"]]
            if hidden or (part == "armor" and name in ("armorHead", "bipedHead")):
                continue
            if name.startswith("concept."):
                tex, tint = concept_texture(school, name, main, detail, accessory_tint)
            elif name.startswith("elementAccessory."):
                material = accessory_materials()[name.split(".")[1]]
                size = (geo["description"]["texture_width"], geo["description"]["texture_height"])
                tex = np.array(load_asset_texture(material["texture"]).resize(size, Image.Resampling.NEAREST))
                value = color_value(material["tint"])
                if material["dyeable"] and accessory_tint != -1:
                    value = accessory_tint
                tint = rgb(value) / 255
            else:
                tex = sigil if name.startswith("elementalSigil") else texture
                tint = (np.ones(3) if name.startswith("elementalSigil") else
                        rgb(main) / 255 if name.startswith("dye") else
                        rgb(detail) / 255 if name.startswith("armor") or name == "belt" else np.ones(3))
            for cube in bone.get("cubes", []):
                transform = matrices[name] @ rotation_matrix(cube.get("rotation", [0, 0, 0]),
                                                              cube.get("pivot", [0, 0, 0]))
                for vertices, uv in cube_faces(cube):
                    homogeneous = np.concatenate([vertices, np.ones((4, 1))], axis=1)
                    transformed = (transform @ homogeneous.T).T[:, :3]
                    faces.append((transformed, uv, tex, tint, name))
    # Full neutral mannequin remains visible through open vests and sleeveless armor.
    mannequin = [("Head", [-4, 24, -4], [8, 8, 8], (188, 159, 128, 255)),
                 ("Body", [-4, 12, -2], [8, 12, 4], (121, 115, 108, 255)),
                 ("RightArm", [-8, 12, -2], [4, 12, 4], (188, 159, 128, 255)),
                 ("LeftArm", [4, 12, -2], [4, 12, 4], (188, 159, 128, 255)),
                 ("RightLeg", [-4, 0, -2], [4, 12, 4], (101, 101, 107, 255)),
                 ("LeftLeg", [0, 0, -2], [4, 12, 4], (101, 101, 107, 255))]
    mannequin_faces = []
    for name, origin, size, color in mannequin:
        neutral = np.array(Image.new("RGBA", (64, 64), color))
        for vertices, uv in cube_faces({"origin": origin, "size": size, "uv": [0, 0]}):
            mannequin_faces.append((vertices, uv, neutral, np.ones(3), "previewMannequin" + name))
    # Minecraft draws its player base before equipment; equal-depth armor faces
    # therefore replace the mannequin's pixels, while deeper gear stays occluded.
    return mannequin_faces + faces


def rasterize(faces, yaw: float, pitch: float, width=180, height=300) -> Image.Image:
    yaw, pitch = math.radians(yaw), math.radians(pitch)
    camera = np.array([[math.cos(yaw), 0, math.sin(yaw)],
                       [-math.sin(yaw) * math.sin(pitch), math.cos(pitch), math.cos(yaw) * math.sin(pitch)],
                       [math.sin(yaw) * math.cos(pitch), math.sin(pitch), -math.cos(yaw) * math.cos(pitch)]])
    projected = [vertices @ camera.T for vertices, *_ in faces]
    points = np.concatenate(projected)
    bounds = (points[:, :2].min(axis=0), points[:, :2].max(axis=0))
    span = bounds[1] - bounds[0]
    scale = min((width - 12) / span[0], (height - 12) / span[1])
    center = (bounds[0] + bounds[1]) / 2
    rgba = np.zeros((height, width, 4), dtype=np.uint8)
    depth = np.full((height, width), -np.inf)
    light = np.array([-0.25, 0.8, -0.6]); light /= np.linalg.norm(light)
    for points, (vertices, uv, tex, tint, name) in zip(projected, faces):
        normal = np.cross(vertices[1] - vertices[0], vertices[2] - vertices[0])
        norm = np.linalg.norm(normal)
        if norm < 1e-8:
            continue
        normal /= norm
        # Render both sides for native zero-thickness brims and sigil planes.
        shade = 0.80 + 0.20 * abs(np.dot(normal, light))
        screen = points.copy()
        screen[:, 0] = (points[:, 0] - center[0]) * scale + width / 2
        screen[:, 1] = height / 2 - (points[:, 1] - center[1]) * scale
        for indices in ((0, 1, 2), (0, 2, 3)):
            p = screen[list(indices)]
            t = uv[list(indices)]
            x0 = max(0, int(math.floor(p[:, 0].min())))
            x1 = min(width - 1, int(math.ceil(p[:, 0].max())))
            y0 = max(0, int(math.floor(p[:, 1].min())))
            y1 = min(height - 1, int(math.ceil(p[:, 1].max())))
            if x0 > x1 or y0 > y1:
                continue
            denominator = ((p[1, 1] - p[2, 1]) * (p[0, 0] - p[2, 0]) +
                           (p[2, 0] - p[1, 0]) * (p[0, 1] - p[2, 1]))
            if abs(denominator) < 1e-8:
                continue
            yy, xx = np.mgrid[y0:y1+1, x0:x1+1]
            xx, yy = xx + .5, yy + .5
            a = ((p[1, 1] - p[2, 1]) * (xx - p[2, 0]) + (p[2, 0] - p[1, 0]) * (yy - p[2, 1])) / denominator
            b = ((p[2, 1] - p[0, 1]) * (xx - p[2, 0]) + (p[0, 0] - p[2, 0]) * (yy - p[2, 1])) / denominator
            c = 1 - a - b
            inside = (a >= -1e-5) & (b >= -1e-5) & (c >= -1e-5)
            z = a * p[0, 2] + b * p[1, 2] + c * p[2, 2]
            sample_uv = a[:, :, None] * t[0] + b[:, :, None] * t[1] + c[:, :, None] * t[2]
            tx = np.floor(sample_uv[:, :, 0]).astype(int).clip(0, tex.shape[1] - 1)
            ty = np.floor(sample_uv[:, :, 1]).astype(int).clip(0, tex.shape[0] - 1)
            pixels = tex[ty, tx].copy()
            pixels[:, :, :3] = np.clip(pixels[:, :, :3] * tint * shade, 0, 255).astype(np.uint8)
            local_depth = depth[y0:y1+1, x0:x1+1]
            # Minecraft 1.21.1 entity_cutout_no_cull discards alpha < 0.1,
            # and uses no blending. Accepted fragments are therefore opaque
            # in this transparent inspection image, rather than softly pasted.
            take = inside & (pixels[:, :, 3] >= 26) & (z >= local_depth - 1e-5)
            pixels[:, :, 3] = 255
            rgba[y0:y1+1, x0:x1+1][take] = pixels[take]
            local_depth[take] = z[take]
    return Image.fromarray(rgba)


def font(size: int, bold=False):
    candidates = [Path("C:/Windows/Fonts/segoeuib.ttf" if bold else "C:/Windows/Fonts/segoeui.ttf"),
                  Path("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")]
    for candidate in candidates:
        if candidate.is_file():
            return ImageFont.truetype(str(candidate), size)
    return ImageFont.load_default()


@lru_cache(maxsize=128)
def load_asset_texture(identifier: str) -> Image.Image:
    namespace, path = identifier.split(":", 1)
    path = path.removeprefix("textures/").removesuffix(".png")
    if namespace == "arcanum":
        return Image.open(ASSETS / "textures" / (path + ".png")).convert("RGBA")
    if namespace == "minecraft":
        with zipfile.ZipFile(minecraft_resource_jar()) as archive:
            return Image.open(io.BytesIO(archive.read(f"assets/minecraft/textures/{path}.png"))).convert("RGBA")
    resource = f"assets/{namespace}/textures/{path}.png"
    for jar in sorted((ROOT / "local-mods").glob("irons_spellbooks*.jar")):
        with zipfile.ZipFile(jar) as archive:
            if resource in archive.namelist():
                return Image.open(io.BytesIO(archive.read(resource))).convert("RGBA")
    native = ROOT.parent / "references/irons-spells-n-spellbooks-1.21/src/main/resources/assets" / namespace / "textures" / (path + ".png")
    if native.is_file():
        return Image.open(native).convert("RGBA")
    resource = f"assets/{namespace}/textures/{path}.png"
    for jar in sorted((ROOT.parent / "arcanum-irons-core/local-mods").glob("irons_spellbooks*.jar")):
        with zipfile.ZipFile(jar) as archive:
            if resource in archive.namelist():
                return Image.open(io.BytesIO(archive.read(resource))).convert("RGBA")
    raise FileNotFoundError(identifier)


def item_texture(school: str, piece: str, main: int, detail: int) -> Image.Image:
    model = json.loads((ASSETS / "models/item" / f"{school}_robe_{piece}.json").read_text(encoding="utf-8"))
    textures = {}
    chain = [model]
    while model.get("parent", "").startswith("arcanum:"):
        parent = model["parent"].split(":", 1)[1]
        model = json.loads((ASSETS / "models" / (parent + ".json")).read_text(encoding="utf-8"))
        chain.append(model)
    for inherited in reversed(chain):
        textures.update(inherited.get("textures", {}))
    output = None
    for layer in sorted(textures):
        pixels = np.array(load_asset_texture(textures[layer]))
        tint = rgb(main) / 255 if layer == "layer0" else rgb(detail) / 255 if layer == "layer1" else np.ones(3)
        pixels[:, :, :3] = (pixels[:, :, :3] * tint).astype(np.uint8)
        image = Image.fromarray(pixels)
        if output is None:
            output = Image.new("RGBA", image.size)
        if image.size != output.size:
            raise ValueError(f"Inconsistent inventory layer dimensions for {school}/{piece}: {image.size} vs {output.size}")
        output = Image.alpha_composite(output, image)
    return output if output is not None else Image.new("RGBA", (32, 32))


def texture_contact_sheet(output_path: Path, native_texture: Image.Image, main_tints, detail_tints):
    card_w, card_h, margin = 214, 231, 20
    sheet = Image.new("RGB", (7 * card_w + 2 * margin, 2 * card_h + 326), "#12151c")
    draw = ImageDraw.Draw(sheet)
    draw.text((margin + 4, 17), "ARCANO · TEXTURAS ELEMENTAIS", font=font(29, True), fill="#f2eadc")
    draw.text((margin + 5, 60), "Selos em pixel art · chapéus, túnicas, calças e botas", font=font(17), fill="#c2c8d3")
    for index, school in enumerate(SCHOOLS):
        x, y = margin + index % 7 * card_w, 103 + index // 7 * card_h
        draw.rounded_rectangle((x + 3, y, x + card_w - 5, y + card_h - 12), radius=9, fill="#20252f", outline="#3a4050")
        draw.text((x + 13, y + 13), LABELS[school], font=font(20, True), fill="#f4edde")
        badge = load_asset_texture(f"arcanum:item/elemental_{school}_sigil").resize((80, 80), Image.Resampling.NEAREST)
        sheet.paste(badge, (x + 65, y + 46), badge)
        for column, piece in enumerate(("hat", "chestplate", "leggings", "boots")):
            icon = item_texture(school, piece, main_tints[school], detail_tints[school]).resize((48, 48), Image.Resampling.NEAREST)
            sheet.paste(icon, (x + 9 + column * 48, y + 147), icon)
        draw.rectangle((x + 15, y + 208, x + 90, y + 211), fill=tuple(map(int, rgb(main_tints[school]))))
        draw.rectangle((x + 95, y + 208, x + 170, y + 211), fill=tuple(map(int, rgb(detail_tints[school]))))
    y = 2 * card_h + 102
    draw.rounded_rectangle((margin + 3, y, sheet.width - margin - 4, sheet.height - 16), radius=9, fill="#20252f", outline="#3a4050")
    atlas = native_texture.resize((192, 192), Image.Resampling.NEAREST)
    sheet.paste(atlas, (margin + 18, y + 15), atlas)
    materials = accessory_materials()
    if materials:
        draw.text((margin + 225, y + 28), "Textura das roupas", font=font(21, True), fill="#f2eadc")
        draw.text((margin + 225, y + 64), "Irons Spells · 96 × 96 pixels", font=font(16), fill="#c2c8d3")
        draw.text((margin + 225, y + 114), "Materiais dos acessórios →", font=font(20, True), fill="#f2eadc")
        labels = {"wool": "Lã", "leather": "Couro", "leaves": "Folhas", "petals": "Pétalas",
                  "netherwart": "Fungo", "netherrack": "Netherrack", "obsidian": "Obsidiana",
                  "gold": "Ouro", "bone": "Osso", "crystal": "Cristal", "clock": "Relógio",
                  "glass": "Vidro", "feather": "Pena", "soul": "Espírito", "squid": "Tentáculo",
                  "scroll": "Pergaminho", "dark": "Escuro", "violet": "Violeta", "moss": "Musgo"}
        for index, (name, material) in enumerate(materials.items()):
            x = 600 + index % 10 * 88
            material_y = y + 15 + index // 10 * 103
            pixels = np.array(load_asset_texture(material["texture"]))
            pixels[:, :, :3] = (pixels[:, :, :3] * rgb(color_value(material["tint"])) / 255).astype(np.uint8)
            swatch = Image.fromarray(pixels).resize((60, 60), Image.Resampling.NEAREST)
            sheet.paste(swatch, (x + 10, material_y), swatch)
            draw.text((x + 5, material_y + 68), labels.get(name, name), font=font(12), fill="#c2c8d3")
    else:
        draw.text((margin + 235, y + 55), "Textura-base do Irons Spells", font=font(26, True), fill="#f2eadc")
        draw.text((margin + 236, y + 98), "Pixel art original de 96 × 96 pixels, compartilhada pelos conjuntos.", font=font(19), fill="#c2c8d3")
        draw.text((margin + 236, y + 131), "As cores das roupas e dos detalhes mudam conforme o elemento.", font=font(19), fill="#c2c8d3")
    path = output_path / "elemental-item-textures-contact-sheet.png"
    sheet.save(path)
    return path


def tinted_atlas(school: str, native: Image.Image, main: int, detail: int):
    """Preview the texture modulation of native UV regions, leaving alpha intact."""
    masks = {"cloth": np.zeros((96, 96), dtype=bool), "trim": np.zeros((96, 96), dtype=bool)}
    for kind in ("armor", "hat"):
        _, bones, _ = geometry_bones(ASSETS / "geo" / f"{school}_robe_{kind}.geo.json")
        for name, bone in bones.items():
            group = "cloth" if name.startswith("dye") else "trim" if name.startswith("armor") or name == "belt" else None
            if group is None:
                continue
            for cube in bone.get("cubes", []):
                for _, uv in cube_faces(cube):
                    lower = np.floor(uv.min(axis=0)).astype(int).clip(0, 96)
                    upper = np.ceil(uv.max(axis=0)).astype(int).clip(0, 96)
                    masks[group][lower[1]:upper[1], lower[0]:upper[0]] = True
    source = np.array(native)
    output = source.copy()
    for group, value in (("cloth", main), ("trim", detail)):
        mask = masks[group]
        output[mask, :3] = (source[mask, :3] * rgb(value) / 255).astype(np.uint8)
    return Image.fromarray(output)


def atlas_contact_sheet(output_path: Path, native_texture: Image.Image, main_tints, detail_tints):
    card_w, card_h, margin = 214, 258, 20
    sheet = Image.new("RGB", (7 * card_w + 2 * margin, 2 * card_h + 116), "#12151c")
    draw = ImageDraw.Draw(sheet)
    draw.text((margin + 4, 17), "ARCANO · ATLAS DAS ROUPAS", font=font(29, True), fill="#f2eadc")
    draw.text((margin + 5, 60), "Texturas em pixel art · 96 × 96 pixels · cores dos 14 elementos", font=font(17), fill="#c2c8d3")
    for index, school in enumerate(SCHOOLS):
        x, y = margin + index % 7 * card_w, 104 + index // 7 * card_h
        draw.rounded_rectangle((x + 3, y, x + card_w - 5, y + card_h - 13), radius=9, fill="#20252f", outline="#3a4050")
        draw.text((x + 13, y + 13), LABELS[school], font=font(20, True), fill="#f4edde")
        atlas = tinted_atlas(school, native_texture, main_tints[school], detail_tints[school])
        atlas.save(output_path / f"{school}-uv-atlas.png")
        enlarged = atlas.resize((192, 192), Image.Resampling.NEAREST)
        sheet.paste(enlarged, (x + 11, y + 45), enlarged)
    path = output_path / "elemental-uv-atlases-contact-sheet.png"
    sheet.save(path)
    return path


def accessory_details_sheet(output_path: Path, texture, main_tints, detail_tints,
                            schools=("nature", "fire", "time", "necromancy"), secondary=False):
    card_w, card_h, margin = 350, 570, 20
    sheet = Image.new("RGB", (4 * card_w + 2 * margin, card_h + 116), "#12151c")
    draw = ImageDraw.Draw(sheet)
    draw.text((24, 17), "ARCANO · ACESSÓRIOS ELEMENTAIS", font=font(29, True), fill="#f2eadc")
    caption = "Detalhes dos modelos · " + ", ".join(LABELS[s] for s in schools)
    draw.text((25, 60), caption, font=font(17), fill="#c2c8d3")
    for index, school in enumerate(schools):
        x, y = margin + index * card_w, 104
        draw.rounded_rectangle((x + 3, y, x + card_w - 5, y + card_h - 13), radius=9, fill="#20252f", outline="#3a4050")
        faces = collect_faces(school, texture, main_tints[school], detail_tints[school])
        yaw = -26 if school in ("nature", "fire", "water", "wind") else 158 if school == "gravity" else 19
        outfit = rasterize(faces, yaw=yaw, pitch=8, width=286, height=530)
        closeup = outfit.crop((0, 0, 286, 434)).resize((314, 476), Image.Resampling.NEAREST)
        closeup.save(output_path / f"{school}-accessory-detail.png")
        sheet.paste(closeup, (x + 19, y + 9), closeup)
        draw.text((x + 16, y + 510), LABELS[school], font=font(26, True), fill="#f4edde")
    path = output_path / ("elemental-accessories-details-extra-v3.png" if secondary else "elemental-accessories-details-v3.png")
    sheet.save(path)
    return path


def accessory_dye_demo(output_path: Path, texture, main_tints, detail_tints):
    school = "nature"
    cases = [("Cores originais", main_tints[school], -1),
             ("Tecido azul", 0x5084CD, -1),
             ("Tecido azul · acessórios dourados", 0x5084CD, 0xE7B953)]
    card_w, card_h, margin = 370, 584, 20
    sheet = Image.new("RGB", (3 * card_w + 2 * margin, card_h + 116), "#12151c")
    draw = ImageDraw.Draw(sheet)
    draw.text((24, 17), "NATUREZA · CORES INDEPENDENTES", font=font(29, True), fill="#f2eadc")
    draw.text((25, 60), "O tecido e os acessórios podem receber cores diferentes", font=font(17), fill="#c2c8d3")
    for index, (label, cloth, decoration) in enumerate(cases):
        x, y = margin + index * card_w, 104
        draw.rounded_rectangle((x + 3, y, x + card_w - 5, y + card_h - 13), radius=9, fill="#20252f", outline="#3a4050")
        faces = collect_faces(school, texture, cloth, detail_tints[school], decoration)
        outfit = rasterize(faces, yaw=-26, pitch=12, width=330, height=507)
        sheet.paste(outfit, (x + 20, y + 10), outfit)
        draw.text((x + 15, y + 535), label, font=font(18, True), fill="#f4edde")
    path = output_path / "elemental-accessory-dye-demo-v6.png"
    sheet.save(path)
    return path


def turnaround_board(school: str, faces, output_path: Path):
    board = Image.new("RGB", (1080, 712), "#10131a")
    draw = ImageDraw.Draw(board)
    draw.text((24, 18), "ARCANO · " + LABELS[school].upper(), font=font(31, True), fill="#f2eadc")
    for index, (view, angle, pitch, label) in enumerate((("front", 0, 0, "Frente"),
            ("isometric", -27 if school in ("nature", "fire") else 27, 7, "Três quartos"),
            ("back", 180, 0, "Costas"))):
        x = 16 + index * 352
        draw.rounded_rectangle((x, 79, x + 344, 691), radius=8, fill="#1b212b", outline="#3d4553")
        rendered = rasterize(faces, angle, pitch, width=328, height=550)
        board.paste(rendered, (x + 8, 89), rendered)
        draw.text((x + 18, 654), label, font=font(20, True), fill="#adb8c8")
    path = output_path / f"{school}-turnaround-v6.png"
    board.save(path)
    return path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--texture", type=Path, help="Optional tailoring atlas override")
    parser.add_argument("--output", type=Path, default=ROOT / "inspection/elemental-robes-v6")
    parser.add_argument("--accessory-tint", type=color_value, default=-1, help="Optional accessory component override, RGB hex")
    parser.add_argument("--quick-school", choices=SCHOOLS, help="Render one fast geometry turnaround for design QA")
    parser.add_argument("--first-three", action="store_true", help="Render Nature, Ice and Wind comparison before exporting all 14")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    image, texture_source = find_robe_texture(args.texture)
    if image.size != (96, 96):
        raise ValueError(f"Expected the native 96×96 wizard atlas; got {image.size}")
    texture = np.array(image)
    main_tints, detail_tints = school_tints()
    if args.first_three:
        board = Image.new("RGB", (1152, 728), "#10131a")
        draw = ImageDraw.Draw(board)
        draw.text((24, 18), "ARCANO · PRIMEIROS MODELOS", font=font(31, True), fill="#f2eadc")
        for index, school in enumerate(("nature", "ice", "wind")):
            faces = collect_faces(school, texture, main_tints[school], detail_tints[school], args.accessory_tint)
            x = 18 + index * 374
            draw.rounded_rectangle((x, 79, x + 364, 706), radius=8, fill="#1b212b", outline="#3d4553")
            rendered = rasterize(faces, -20 if school == "nature" else 20, 8, width=342, height=582)
            board.paste(rendered, (x + 11, 89), rendered)
            draw.text((x + 18, 668), LABELS[school], font=font(24, True), fill="#f4edde")
            turnaround_board(school, faces, args.output)
        path = args.output / "nature-ice-wind-v6.png"
        board.save(path)
        print(json.dumps({"first_three": str(path), "concept_atlas_folder": str(ASSETS / "textures/models/armor/concept")}, ensure_ascii=False))
        return
    if args.quick_school:
        school = args.quick_school
        faces = collect_faces(school, texture, main_tints[school], detail_tints[school], args.accessory_tint)
        path = turnaround_board(school, faces, args.output)
        print(json.dumps({"quick_preview": str(path), "school": school,
                          "concept_atlas_folder": str(ASSETS / "textures/models/armor/concept") if school in CONCEPT_SCHOOLS else None}, ensure_ascii=False))
        return
    # V6 is deliberately scoped to the three approved concepts. The remaining
    # eleven native sets stay on disk but are not presented as new concept work.
    selected_schools = CONCEPT_SCHOOLS
    card_w, card_h, margin = 374, 672, 24
    sheets = {}
    for view, label in (("isometric", "Natureza, Gelo e Vento · modelos em 3D"),
                        ("front", "Vista de frente · Natureza, Gelo e Vento"), ("back", "Vista das costas · Natureza, Gelo e Vento")):
        sheet = Image.new("RGB", (3 * card_w + 2 * margin, card_h + 128), "#10131a")
        draw = ImageDraw.Draw(sheet)
        draw.text((margin + 4, 18), "ARCANO · VESTES ELEMENTAIS", font=font(33, True), fill="#f2eadc")
        draw.text((margin + 5, 64), label, font=font(19), fill="#adb8c8")
        sheets[view] = sheet
    faces_by_school = {}
    for index, school in enumerate(selected_schools):
        faces = collect_faces(school, texture, main_tints[school], detail_tints[school], args.accessory_tint)
        faces_by_school[school] = faces
        yaw = -19 if school in ("nature", "fire") else 19
        for view, angle, pitch in (("isometric", yaw, 8), ("front", 0, 0), ("back", 180, 0)):
            rendered = rasterize(faces, yaw=angle, pitch=pitch, width=348, height=580)
            rendered.resize((696, 1160), Image.Resampling.NEAREST).save(args.output / f"{school}-{view}-v6.png")
            x, y = margin + index * card_w, 116
            sheet = sheets[view]
            draw = ImageDraw.Draw(sheet)
            draw.rounded_rectangle((x + 3, y, x + card_w - 5, y + card_h - 13), radius=8, fill="#1b212b", outline="#3d4553")
            draw.ellipse((x + 74, y + 574, x + 288, y + 591), fill="#10141b")
            sheet.paste(rendered, (x + 12, y + 10), rendered)
            draw.text((x + 16, y + 618), LABELS[school], font=font(27, True), fill="#f4edde")
    contacts = {}
    for view, sheet in sheets.items():
        path = args.output / f"elemental-robes-{view}-v6.png"
        sheet.save(path)
        contacts[view] = path
    contact = contacts["isometric"]
    texture_contact = atlas_contact = None
    accessory_bones = sum(1 for s in selected_schools for part in ("armor", "hat")
                          for name in geometry_bones(ASSETS / "geo" / f"{s}_robe_{part}.geo.json")[1]
                          if name.startswith(("elementAccessory.", "concept.")))
    heroes = []
    dye_demo = None
    if accessory_bones:
        dye_demo = accessory_dye_demo(args.output, texture, main_tints, detail_tints)
        for school in selected_schools:
            heroes.append(turnaround_board(school, faces_by_school[school], args.output))
        # Four larger portraits retain the actual geometry at a readable pixel scale.
        board = Image.new("RGB", (1128, 728), "#10131a")
        draw = ImageDraw.Draw(board)
        draw.text((24, 18), "ARCANO · DETALHES DAS VESTES", font=font(31, True), fill="#f2eadc")
        for index, school in enumerate(selected_schools):
            x = 20 + index * 369
            draw.rounded_rectangle((x, 79, x + 359, 706), radius=8, fill="#1b212b", outline="#3d4553")
            rendered = rasterize(faces_by_school[school], -20 if school in ("nature", "fire") else 20, 6, width=342, height=582)
            board.paste(rendered, (x + 9, 89), rendered)
            draw.text((x + 18, 668), LABELS[school], font=font(24, True), fill="#f4edde")
        hero_contact = args.output / "elemental-robes-heroes-v6.png"
        board.save(hero_contact)
    manifest = {"renderer": "Orthographic software rasterization of actual Bedrock cubes and UVs",
                "legacy_texture_fallback": texture_source,
                "concept_textures": {name: "assets/arcanum/textures/models/armor/concept/" + name
                                     for name in ("cloth.png", "details.png", "cloth_gray.png", "details_gray.png")},
                "texture_size": [128, 128],
                "accessory_materials": accessory_materials(), "accessory_bones": accessory_bones,
                "accessory_tint": None if args.accessory_tint == -1 else f"#{args.accessory_tint:06X}",
                "geometry": [f"assets/arcanum/geo/{s}_robe_{p}.geo.json" for s in selected_schools for p in ("armor", "hat")],
                "notes": ["Full armor outfit shown, body helmet/hood hidden in favor of equipped hat.",
                          "A full neutral block mannequin is included under the equipped armor.",
                          "Nearest-neighbor texture sampling; simple orthographic shading.",
                          "Accessory UVs use external Minecraft textures with the runtime material tint; a custom dye replaces the default tint on dyeable materials.",
                          "Concept bones use colored 128×128 atlases by default and their grayscale companion only for a custom dye.",
                          "Front, three-quarter and back views use the same real equipped geometry, without added illustration or post-painted ornaments.",
                          "UV atlas previews show the shipped texture with cloth/detail region tint modulation; exported only as inspection images.",
                          "Actual game lighting and player animation may differ."],
                "schools": {s: {"label": LABELS[s], "cloth_tint": f"#{main_tints[s]:06X}",
                                 "detail_tint": f"#{detail_tints[s]:06X}"} for s in selected_schools}}
    (args.output / "preview-manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({"contact_sheet": str(contact), "texture_contact_sheet": str(texture_contact),
                      "uv_atlas_contact_sheet": str(atlas_contact), "school_count": len(selected_schools),
                      "views": {v: str(p) for v, p in contacts.items()}, "hero_turnarounds": list(map(str, heroes)),
                      "accessory_dye_demo": str(dye_demo),
                      "concept_atlas_folder": str(ASSETS / "textures/models/armor/concept")}, ensure_ascii=False))


if __name__ == "__main__":
    main()
