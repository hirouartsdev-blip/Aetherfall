"""Deterministic original pixel textures for the rare blue Arcane Crystal."""
from pathlib import Path
from PIL import Image, ImageDraw
import random

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'src/main/resources/assets/arcane_ward/textures'
(ASSETS / 'block').mkdir(parents=True, exist_ok=True)
(ASSETS / 'item').mkdir(parents=True, exist_ok=True)

# Work on Minecraft's native 16px grid and export at 32px with crisp pixels.
for dark, name in ((False, 'arcane_crystal_ore'), (True, 'deepslate_arcane_crystal_ore')):
    rng = random.Random(706 if dark else 704)
    image = Image.new('RGBA', (16, 16))
    draw = ImageDraw.Draw(image)
    for y in range(16):
        for x in range(16):
            shade = (67 if dark else 121) + rng.randrange(-12, 13)
            if dark:
                shade += (y % 4 - 2) * 4
            draw.point((x, y), fill=(shade, shade + (1 if dark else 0), shade + (5 if dark else 2), 255))
    if dark:
        for y in (3, 7, 11, 15):
            for x in range(16):
                if rng.random() > .3:
                    draw.point((x, y), fill=(42, 44, 49, 255))
    # Mineral pockets use angular blue facets rather than painted blue noise.
    for x, y in ((3, 3), (10, 2), (7, 8), (2, 12), (12, 12)):
        draw.polygon([(x, y - 1), (x + 2, y), (x + 2, y + 2), (x, y + 3), (x - 1, y + 1)], fill='#183f79')
        draw.polygon([(x, y), (x + 1, y), (x + 1, y + 2), (x, y + 2)], fill='#247ce3')
        draw.point((x, y), fill='#a8edff')
        draw.point((x + 1, y + 1), fill='#5abfff')
        draw.point((x, y + 2), fill='#31a9e8')
    image.resize((32, 32), Image.Resampling.NEAREST).save(ASSETS / 'block' / f'{name}.png')

# A broken mineral fragment is visibly smaller and asymmetric beside the whole gem.
shard = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
draw = ImageDraw.Draw(shard)
draw.polygon([(9, 2), (12, 7), (10, 12), (5, 14), (3, 10), (6, 4)], fill='#163270')
draw.polygon([(9, 3), (11, 7), (9, 12), (5, 13), (4, 10), (7, 5)], fill='#2b76d0')
draw.polygon([(9, 3), (7, 8), (5, 9), (7, 5)], fill='#b6efff')
draw.polygon([(9, 3), (11, 7), (8, 8)], fill='#65b8ff')
draw.polygon([(7, 8), (8, 8), (8, 11), (5, 13), (5, 9)], fill='#82dfff')
draw.polygon([(8, 8), (11, 7), (9, 12), (8, 11)], fill='#2756b1')
draw.line([(4, 10), (5, 10), (6, 11), (8, 11)], fill='#49adf2')
draw.point((8, 5), fill='#efffff')
draw.point((6, 9), fill='#defaff')
shard.save(ASSETS / 'item/arcane_crystal_shard.png')

image = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
draw = ImageDraw.Draw(image)
draw.polygon([(8, 0), (13, 6), (12, 11), (8, 15), (3, 11), (2, 6)], fill='#163270')
draw.polygon([(8, 1), (12, 6), (11, 11), (8, 14), (4, 11), (3, 6)], fill='#2b76d0')
draw.polygon([(8, 1), (6, 7), (3, 6)], fill='#b6efff')
draw.polygon([(8, 1), (12, 6), (9, 7)], fill='#65b8ff')
draw.polygon([(8, 1), (9, 7), (6, 7)], fill='#defaff')
draw.polygon([(3, 6), (6, 7), (6, 11), (4, 11)], fill='#49adf2')
draw.polygon([(6, 7), (9, 7), (9, 11), (6, 11)], fill='#82dfff')
draw.polygon([(9, 7), (12, 6), (11, 11), (9, 11)], fill='#2756b1')
draw.polygon([(4, 11), (6, 11), (8, 14)], fill='#237bd1')
draw.polygon([(6, 11), (9, 11), (8, 14)], fill='#51bbff')
draw.polygon([(9, 11), (11, 11), (8, 14)], fill='#254789')
draw.point((7, 5), fill='white')
draw.point((6, 8), fill='#efffff')
image.resize((32, 32), Image.Resampling.NEAREST).save(ASSETS / 'item/arcane_crystal.png')

# Refined crystal retains the mined gem's blue facets and adds a protective silver setting.
refined = image.copy()
draw = ImageDraw.Draw(refined)
draw.line([(1, 6), (1, 11), (4, 14)], fill='#a1b9d4')
draw.line([(14, 6), (14, 11), (11, 14)], fill='#486484')
draw.point((0, 8), fill='#5abfff')
draw.point((15, 8), fill='#5abfff')
draw.line([(5, 7), (5, 9), (7, 9)], fill='#efffff')
draw.point((10, 5), fill='#efffff')
refined.resize((32, 32), Image.Resampling.NEAREST).save(ASSETS / 'item/defense_crystal.png')

# Empty stepped stone frame: the center stays transparent until the final crafting stage.
frame = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
draw = ImageDraw.Draw(frame)
draw.rectangle((2, 14, 13, 15), fill='#3a3c46')
draw.rectangle((3, 12, 12, 13), fill='#51545f')
draw.line((3, 12, 12, 12), fill='#798091')
draw.rectangle((4, 10, 11, 11), fill='#464957')
draw.line((4, 10, 11, 10), fill='#727987')
for left in (4, 10):
    draw.rectangle((left, 4, left+1, 10), fill='#373b49')
    draw.line((left, 4, left, 9), fill='#828999')
    for y in (5, 7, 9):
        draw.point((left+1, y), fill='#5f677b')
draw.rectangle((2, 3, 13, 4), fill='#424553')
draw.line((2, 3, 13, 3), fill='#858c9e')
draw.rectangle((3, 1, 12, 2), fill='#535868')
draw.line((3, 1, 12, 1), fill='#8b94a4')
draw.rectangle((5, 0, 10, 0), fill='#626979')
frame.resize((32, 32), Image.Resampling.NEAREST).save(ASSETS / 'item/stone_totem.png')
print('Created original blue fragment, whole crystal, refined defense crystal, stone frame, and two ore textures.')
