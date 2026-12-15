from pathlib import Path
import json
import math
import hashlib
import shutil
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
TEXTURES = ROOT / 'assets/arcanum_visual_bridge/textures/item'
TEXTURES.mkdir(parents=True, exist_ok=True)
GENERATED = ROOT / '_work/generated'
GENERATED.mkdir(parents=True, exist_ok=True)

PALETTE_HEX = ['#202B37', '#39454D', '#4A555C', '#71817A', '#9CAA7D',
               '#A77A43', '#C4995B', '#D6BA7F', '#E8DFBE']
PALETTE = [tuple(bytes.fromhex(h[1:])) for h in PALETTE_HEX]

ITEMS = [
    ('glyph_grounding', 'Fundação', 'Grounding · âncora no chão', 'controle'),
    ('glyph_fault', 'Fratura', 'Fault · percurso da fissura', 'controle'),
    ('glyph_uplift', 'Erguimento', 'Uplift · elevação de camadas', 'controle'),
    ('glyph_fracture', 'Ruptura', 'Fracture · impacto de pressão', 'ação'),
    ('glyph_stone_spires', 'Espinhos de Pedra', 'Stone Spires · pontas ofensivas', 'ação'),
    ('glyph_bastion', 'Bastião', 'Bastion · barreira em meia-lua', 'arte para etapa futura'),
]

def color_distance(c, p):
    return 2 * (c[0] - p[0]) ** 2 + 3 * (c[1] - p[1]) ** 2 + (c[2] - p[2]) ** 2

def finish_one(asset_id, source):
    raw = Image.open(source).convert('RGBA')
    mask = raw.getchannel('A').point(lambda a: 255 if a >= 128 else 0)
    bbox = mask.getbbox()
    if bbox is None:
        raise ValueError(f'{asset_id}: empty alpha')
    raw = raw.crop(bbox)
    scale = min(14 / raw.width, 14 / raw.height)
    dims = (max(1, round(raw.width * scale)), max(1, round(raw.height * scale)))
    if asset_id == 'glyph_fault':
        # Preserve a broad path, with enough vertical pixels for both banks and the seam.
        dims = (14, 7)
    sprite = raw.resize(dims, Image.Resampling.NEAREST)
    canvas = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    x0, y0 = (16 - dims[0]) // 2, (16 - dims[1]) // 2
    for y in range(sprite.height):
        for x in range(sprite.width):
            r, g, b, a = sprite.getpixel((x, y))
            if a >= 128:
                p = min(PALETTE, key=lambda p: color_distance((r, g, b), p))
                canvas.putpixel((x0 + x, y0 + y), (*p, 255))
    target = TEXTURES / f'{asset_id}.png'
    if target.exists():
        raise FileExistsError(f'Will not overwrite {target}')
    canvas.save(target, optimize=True)
    shutil.copy2(source, GENERATED / f'{asset_id}.png')
    return canvas

def font(size, bold=False):
    paths = ['C:/Windows/Fonts/seguisb.ttf' if bold else 'C:/Windows/Fonts/segoeui.ttf',
             'C:/Windows/Fonts/arialbd.ttf' if bold else 'C:/Windows/Fonts/arial.ttf']
    for p in paths:
        if Path(p).exists():
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()

def build_contact_sheet():
    sheet = Image.new('RGB', (1180, 900), '#1c1e27')
    draw = ImageDraw.Draw(sheet)
    draw.text((28, 18), 'Arcanum — Geomancia de Fratura · Set04', font=font(30, True), fill='#eee8d9')
    draw.text((30, 62), 'Seis sprites originais · PNG RGBA 16×16 · ampliação sem suavização', font=font(18), fill='#b7c0b8')
    for index, (asset_id, name, subtitle, status) in enumerate(ITEMS):
        col, row = index % 3, index // 3
        left, top = 30 + col * 390, 112 + row * 380
        image = Image.open(TEXTURES / f'{asset_id}.png').convert('RGBA')
        preview = image.resize((256, 256), Image.Resampling.NEAREST)
        checker = Image.new('RGBA', (256, 256), '#777983')
        cd = ImageDraw.Draw(checker)
        for y in range(0, 256, 16):
            for x in range(0, 256, 16):
                if (x // 16 + y // 16) % 2 == 0:
                    cd.rectangle((x, y, x+15, y+15), fill='#52555f')
        checker.alpha_composite(preview)
        sheet.paste(checker.convert('RGB'), (left, top))
        draw.rectangle((left-1, top-1, left+256, top+256), outline='#9ba487', width=1)
        draw.text((left, top+269), name, font=font(23, True), fill='#eee8d9')
        draw.text((left, top+300), subtitle, font=font(15), fill='#bbc4bc')
        draw.text((left, top+324), status, font=font(15), fill='#d6ba7f')
        # Native size and the 19px UI rendering are included for honest scale review.
        native_x = left + 289
        for ox, width in [(0, 16), (34, 19)]:
            sample = image.resize((width, width), Image.Resampling.NEAREST)
            sheet.paste(sample, (native_x + ox, top + 228), sample)
        draw.text((native_x-5, top+256), '16 / 19 px', font=font(12), fill='#bbc4bc')
    draw.text((30, 866), 'Arte pronta para integração. Bastião ainda depende da etapa de gameplay; aparência em jogo não validada.',
              font=font(15), fill='#bbc4bc')
    sheet.save(ROOT / 'set04_contact_sheet.png', optimize=True)

def manifest():
    records = []
    for asset_id, name, subtitle, status in ITEMS:
        path = TEXTURES / f'{asset_id}.png'
        im = Image.open(path).convert('RGBA')
        pixels = list(im.get_flattened_data())
        alpha = sorted(set(p[3] for p in pixels))
        record = {'id': f'arcanum_visual_bridge:{asset_id}', 'name_pt': name,
                  'role': status, 'texture': f'arcanum_visual_bridge:item/{asset_id}',
                  'file': str(path.relative_to(ROOT)).replace('\\', '/'),
                  'size': list(im.size), 'mode': im.mode, 'alpha_values': alpha,
                  'opaque_pixels': sum(p[3] == 255 for p in pixels),
                  'colors': len(set(p[:3] for p in pixels if p[3])),
                  'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}
        if im.size != (16, 16) or im.mode != 'RGBA' or alpha != [0, 255]:
            raise ValueError(f'Invalid format: {asset_id}')
        if any(im.getpixel(p)[3] for p in [(0,0),(15,0),(0,15),(15,15)]):
            raise ValueError(f'Nontransparent corners: {asset_id}')
        records.append(record)
    result = {'set': 'Set04 — Geomancia de Fratura', 'date': '2026-10-11',
              'origin': 'original built-in image generation; pixel finalization locally authorized by the art brief',
              'palette': PALETTE_HEX, 'integrated_in_game': False,
              'game_visual_validation': 'pending', 'assets': records}
    (ROOT / 'manifest.json').write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    return result

if __name__ == '__main__':
    sources = json.loads((ROOT / '_work/sources.json').read_text(encoding='utf-8-sig'))
    for asset_id, *_ in ITEMS:
        if asset_id in sources and not (TEXTURES / f'{asset_id}.png').exists():
            finish_one(asset_id, sources[asset_id])
    if all((TEXTURES / f'{asset_id}.png').exists() for asset_id, *_ in ITEMS):
        build_contact_sheet()
        print(json.dumps(manifest(), ensure_ascii=False))
    else:
        print(json.dumps({'ready': [p.name for p in TEXTURES.glob('*.png')]}, ensure_ascii=False))
