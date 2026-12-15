"""User-authorized exact restoration of the original UV transparency, 2026-10-22.

No profile mutation. ImageGen supplies artwork; this fixes its structural mask.
"""
from pathlib import Path
import argparse, hashlib, json
import numpy as np
from PIL import Image

ROOT=Path(__file__).resolve().parent
parser=argparse.ArgumentParser()
parser.add_argument('--candidate',default='cryomancer-final.png')
parser.add_argument('--output',default='cryomancer-cutouts-fixed.png')
args=parser.parse_args()
assert Path(args.candidate).name==args.candidate and Path(args.output).name==args.output
source=ROOT/'references/iron-cryomancer.png'
candidate=ROOT/'generated'/args.candidate
output=ROOT/'generated'/args.output
original=np.asarray(Image.open(source).convert('RGBA'))
art=np.asarray(Image.open(candidate).convert('RGBA')).copy()
assert original.shape==art.shape==(96,96,4)
visible=original[:,:,3]>0
lost=visible & (art[:,:,3]<26)
art[lost,:3]=original[lost,:3]
# Keep the native inner-head face beneath the hood completely unchanged.
art[8:16,44:52,:3]=original[8:16,44:52,:3]
art[:,:,3]=original[:,:,3]
# Transparent texel RGB is unused; preserve source values to avoid stray tint data.
art[~visible,:3]=original[~visible,:3]
Image.fromarray(art).save(output)
check=np.asarray(Image.open(output).convert('RGBA'))
assert np.array_equal(check[:,:,3],original[:,:,3])
assert np.array_equal(check[8:16,44:52],original[8:16,44:52])
report={'user_authorization':'Sim, preserve exatamente os recortes originais',
 'source':str(source),'candidate':str(candidate),'output':str(output),
 'dimensions':[96,96],'alpha_identical':True,
 'transparent_pixels':int((check[:,:,3]==0).sum()),'opaque_pixels':int((check[:,:,3]==255).sum()),
 'original_opaque_pixels_recovered_using_source_rgb':int(lost.sum()),
 'inner_face_preserved_rectangle_xyxy':[44,8,52,16],
 'sha256':hashlib.sha256(output.read_bytes()).hexdigest(),'runtime_tested':False}
(ROOT/'audit'/(output.stem+'-repair-receipt.json')).write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(report,ensure_ascii=True))
