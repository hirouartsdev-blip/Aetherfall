"""Import generated art into the exact 128px Minecraft atlas contract.
This is format/resolution preparation, not an alternative art generator.
"""
from pathlib import Path
import argparse
import json
import hashlib
import shutil
from PIL import Image, ImageOps

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/assets/arcanum/textures/models/armor/concept"
ARCHIVE = ROOT / "inspection/elemental-concepts-v6"
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--cloth",type=Path,required=True)
    ap.add_argument("--details",type=Path,required=True)
    args=ap.parse_args()
    OUT.mkdir(parents=True,exist_ok=True)
    ARCHIVE.mkdir(parents=True,exist_ok=True)
    manifest={}
    for name,source in (("cloth",args.cloth),("details",args.details)):
        shutil.copy2(source,ARCHIVE/f"{name}-imagegen-source.png")
        im=Image.open(source).convert("RGBA").resize((128,128),Image.Resampling.NEAREST)
        if name=="details":
            im.putalpha(im.getchannel("A").point(lambda a:255 if a>=26 else 0))
        else:
            im.putalpha(255)
        im.save(OUT/f"{name}.png")
        gray=ImageOps.grayscale(im).convert("RGBA")
        gray.putalpha(im.getchannel("A"))
        gray.save(OUT/f"{name}_gray.png")
        im.resize((768,768),Image.Resampling.NEAREST).save(ARCHIVE/f"{name}-128-preview.png")
        manifest[name]={"source":str(source),"source_sha256":hashlib.sha256(source.read_bytes()).hexdigest(),"width":128,"height":128,"resampling":"nearest","alpha_cutoff":26 if name=="details" else None}
    (ARCHIVE/"atlas-provenance.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
    print(json.dumps(manifest))
if __name__=="__main__":main()

