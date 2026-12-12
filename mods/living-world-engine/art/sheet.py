"""Monta uma prancha com as capturas (recorta o centro de cada uma)."""
import sys, glob, os
from PIL import Image, ImageDraw
src, out, prefix = sys.argv[1], sys.argv[2], sys.argv[3]
cols = int(sys.argv[4]) if len(sys.argv) > 4 else 4
files = sorted(glob.glob(os.path.join(src, prefix + "*.png")), key=os.path.getmtime)
tiles = []
for f in files:
    im = Image.open(f).convert("RGB")
    w, h = im.size
    cw, ch = int(w * 0.40), int(h * 0.92)
    im = im.crop(((w - cw) // 2, int(h * 0.02), (w + cw) // 2, int(h * 0.02) + ch)).resize((400, int(400 * ch / cw)))
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, 400, 16), fill=(0, 0, 0))
    d.text((4, 2), os.path.basename(f)[:-4], fill=(255, 255, 255))
    tiles.append(im)
th = tiles[0].height
rows = (len(tiles) + cols - 1) // cols
sheet = Image.new("RGB", (cols * 400, rows * th), (30, 30, 30))
for i, t in enumerate(tiles):
    sheet.paste(t, ((i % cols) * 400, (i // cols) * th))
sheet.save(out, quality=85)
print(out, len(tiles))
