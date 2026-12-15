"""Import the generated texture into Minecraft's declared UV resolution.

This performs only format conversion and nearest-neighbor resampling. The
texture art was produced by image_gen; its exact prompt and original are saved.
"""
from pathlib import Path
import hashlib
import json
import shutil
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SOURCE = Path('C:/Users/Alan/.codex/generated_images/01a13751-bbe9-7431-81e0-283b4070872f/exec-4554b66a-a93e-4de0-9826-fbbd4d16bc58.png')
REVIEW = ROOT / 'inspection/reference-tailoring'
OUT = ROOT / 'src/main/resources/assets/arcanum/textures/models/armor/elemental_tailoring.png'
REVIEW.mkdir(parents=True, exist_ok=True)
saved = REVIEW / 'imagegen-tailoring-simple-source.png'
if SOURCE.is_file():
    shutil.copy2(SOURCE, saved)
elif not saved.is_file():
    raise FileNotFoundError('The original ImageGen texture must be present.')
source = Image.open(saved)
levels = (160, 185, 210, 235, 255)
palette_lut = [min(levels, key=lambda level: abs(level - value)) for value in range(256)]
atlas = source.convert('L').resize((96, 96), Image.Resampling.NEAREST).point(palette_lut).convert('RGBA')
OUT.parent.mkdir(parents=True, exist_ok=True)
atlas.save(OUT)
atlas.resize((768, 768), Image.Resampling.NEAREST).save(REVIEW / 'tailoring-atlas-8x.png')
manifest = {'source_size': list(source.size), 'output_size': list(atlas.size),
    'transforms': ['grayscale mode conversion', 'nearest-neighbor downsample', 'five-tone palette conversion without dithering', 'opaque RGBA encoding'],
    'grayscale_palette': list(levels),
    'source_sha256': hashlib.sha256(saved.read_bytes()).hexdigest(),
    'output_sha256': hashlib.sha256(OUT.read_bytes()).hexdigest(),
    'prompt': 'docs/TAILORING_TEXTURE_PROMPT.txt', 'generator': 'built-in image_gen'}
(REVIEW / 'texture-import.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8')
print(json.dumps(manifest))
