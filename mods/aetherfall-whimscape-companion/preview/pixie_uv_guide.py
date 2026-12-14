"""Technical blank UV layout for the fairy model. This is not final artwork."""
from pathlib import Path
import json
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'references' / 'pixie-remaster'
OUT.mkdir(parents=True, exist_ok=True)
im = Image.new('RGBA', (128, 64), (0, 0, 0, 0))
draw = ImageDraw.Draw(im)
faces = []


def box(name, u, v, w, h, d, color):
    entries = [('right', u, v+d, d, h), ('front', u+d, v+d, w, h),
               ('left', u+d+w, v+d, d, h), ('back', u+2*d+w, v+d, w, h),
               ('top', u+d, v, w, d), ('bottom', u+d+w, v, w, d)]
    for side, x, y, width, height in entries:
        if not width or not height:
            continue
        draw.rectangle((x, y, x+width-1, y+height-1), fill=color)
        faces.append({'part': name, 'face': side, 'xywh': [x,y,width,height]})


box('head', 0, 0, 8, 8, 8, '#c9baaa')
box('torso', 0, 24, 8, 12, 4, '#aba6ba')
box('sleeve_and_hand', 32, 24, 3, 12, 4, '#a6b6ba')
box('trouser_and_boot', 56, 24, 4, 12, 4, '#b7afa0')
box('hair_overlay', 80, 32, 8, 8, 8, '#9c9690')
# Front hair overlay remains open over the player's eyes, cheeks and mouth.
draw.rectangle((89,43,94,47), fill=(0,0,0,0))
draw.rectangle((88,45,95,47), fill=(0,0,0,0))
box('mage_skirt', 0, 48, 9, 8, 5, '#b3a4b0')
box('upper_wing', 48, 0, 8, 16, 0, '#a1bac0')
box('lower_wing', 80, 0, 6, 12, 0, '#acbcb4')
im.save(OUT / 'fairy-uv-layout-128x64.png')
im.resize((2048,1024), Image.Resampling.NEAREST).save(OUT / 'fairy-uv-layout-guide.png')
(OUT / 'fairy-uv-layout.json').write_text(json.dumps({'width':128, 'height':64, 'faces':faces},indent=2),encoding='utf-8')
print(OUT)
