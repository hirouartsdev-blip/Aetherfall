OFFLINE ARMOR / UV REVIEW — local working artifacts, not a resource pack

Open armor-preview.html directly in a browser. Everything is embedded, so no
server, network, install or profile modification is needed. Choose an armor,
switch original/candidate, load a PNG, drag to orbit and use zoom. The model
geometry stays unchanged. The atlas panel shows source UV outlines.

Data source:
C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0\mods\irons_spellbooks-1.21.1-3.16.3.jar
Source paths and SHA-256 hashes are recorded in uv-audit.json.

Built geometry:
- pyromancer_armor.geo.json: 18 bones, 19 cubes, 100 faces.
- cryomancer_armor.geo.json: 16 bones, 19 cubes, 99 faces.
- wizard_armor.geo.json: 25 bones, 23 cubes, 138 faces.
- wizard_armor_hat.geo.json: 6 bones, 5 cubes, 30 faces.
All three original atlas images are 96 x 96, with binary alpha (0 or 255).

Alpha constraints:
- Pyromancer: 1,944 opaque and 7,272 transparent pixels.
- Cryomancer: 2,528 opaque and 6,688 transparent pixels.
- Wizard, also used by its separate hat: 3,014 opaque / 6,202 transparent.
Transparent portions reveal the inner layers and wearer. Filling them changes
the visible silhouette. Negative UV sizes mirror many arm/leg faces and map
undersides. Shared UV islands cannot be repainted independently per body side.
Pyromancer has two zero-height hat-brim cubes. Wizard hat has one flat brim;
its single out-of-bounds south UV is a zero-height, degenerate side face.

Implementation:
- GEO model JSON is read directly from the installed JAR, unmodified.
- Box UV and explicit face UV, signed sizes and mirror flags are supported.
- Cube inflate, bone hierarchy, pivots, cube rotation and bone rotation are
  applied using GeckoLib coordinate and transform order conventions.
- GeckoLib 4.9.3 installed GeoQuad and BakedModelFactory.Builtin bytecode was
  inspected. It matches the relevant conventions from local 4.7.7 source.
- Orthographic software rasterizer, nearest atlas sampling, depth buffer,
  alpha cutoff > 25/255, both sides of faces, simple neutral lighting.
- Normalized UV sampling displays a differently sized candidate without
  rewriting it; this is explicitly reported as a mismatch, not acceptance.
- Installed PyromancerArmorItem supplies GenericCustomArmorRenderer. Its
  inherited GeoArmorRenderer uses armorCutoutNoCull. The installed vanilla
  1.21.1 JAR shader rendertype_armor_cutout_no_cull.fsh discards alpha < 0.1.
  This verifies the default cutout path, not custom shader-pack parity.

Proof boundary / exclusions:
This is static geometry review, NOT a Minecraft/GeckoLib runtime validation.
No item equip-slot visibility, player animation, GeckoLib live behavior,
skin texture, Wizard dye colors, shader behavior, glint, cape layer, EMF,
Better Combat or in-game rendering parity is established. All model bones
are shown together at rest. The mannequin is an illustrative neutral solid.
Pyromancer's separate cape texture/render layer is outside this GEO model.
Wizard hat is shown separately from its hood model, not merged into one outfit.
Partial-alpha candidate values are treated as a cutoff, not true blending.

First candidate:
generated/pyromancer-v1.png is 1254 x 1254, not the native 96 x 96. The preview
shows broken cutouts and misaligned hat/trim when its complete atlas is sampled
against the original UV geometry. It is not production-ready and is not installed.
Its rejected comparison and audit are retained with v1.rejected in the filename.

Second candidate:
generated/pyromancer-v2.png keeps the UV layout when sampled to 96 x 96.
At the default alpha cutoff, zero originally visible pixels are removed.
Three added visible pixels at (20,64), (63,80), and (47,81) are outside all
Pyromancer geometry UV rectangles. Alpha 1..8 noise is below default cutout.
Sampled original opaque areas have candidate alpha 246..255. See the candidate
audit JSON and four-view sheet. This is a structural and offline visual result;
the exact final exported image must be audited separately, and in-game visual
behavior is still unverified.

Final Pyromancer export checked:
generated/pyromancer-final.png is 96 x 96 and is embedded as the candidate in
armor-preview.html. Its default-cutout mask is identical on every UV-used pixel:
0 missing pixels, and the same 3 additions outside all UV rectangles.
The exact export was rendered from front, 3/4, side and back; its visible
silhouette and texture registration pass this offline review. High alpha values
are 247..255. This result does not establish real-game or shader-pack behavior.

Cryomancer first candidate rejected:
generated/cryomancer-final.png has 66 missing and 1,481 added visible atlas
pixels at alpha cutoff 25. Of the additions, 536 occur in actual model UV
rectangles, including the front face of the hood. Do not install this candidate.
The rejection evidence is cryomancer-final.candidate-audit.json and its view sheet.

Other files:
- *.geo.json / *.original.png: exact working copies from the installed JAR.
- *.render.png / *.comparison.png: software-rendered inspection images.
- pyromancer.registration-reference.png: full source atlas enlarged 12x on an
  external coordinate frame. Checker marks transparency; do not use as a texture.
- build_preview.py / preview.template.html: reproducible preview builder.
- models.json: baked offline geometry and embedded atlas data.

Rebuild (writes only this preview directory):
python build_preview.py --candidate ../generated/pyromancer-v1.png

Original mod artwork is included here only for local comparison. This preview
directory must not be included wholesale in a distributable resource pack.
