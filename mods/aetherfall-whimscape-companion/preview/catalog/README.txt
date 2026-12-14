ALL INSTALLED WEARABLE ARMOR — OFFLINE GEOMETRY / UV WORKBENCH

all-original-families.png: source contact sheet, default item dye colors.
all-armor-preview.html: self-contained viewer for all 18 model/texture variants.
catalog.json: resource paths, logical atlas dimensions, PNG dimensions, hashes.
protected-face-rectangles.json: concise guide for front-of-head cutouts.
audit/*.json: full pixel masks and per-model geometry evidence.

Coverage:
12 complete suits: Pyromancer, Cryomancer, Electromancer, Archevoker, Priest,
Shadowwalker, Cultist, Plagued, Wandering Magician, Pumpkin, Netherite Mage,
Wizard. Five single-slot pieces: Tarnished Helmet, Gold Crown, Infernal
Sorcerer Chestplate, Paladin Chestplate, Boots of Speed. Wizard Hat is the
18th model variant and shares wizard.png.

Accessories display only their registered slot bones. The original geometry
may include invisible data for other slots; that geometry is not shown here.
Source bone_crown.png, test_layer_1.png, battlemage_armor.geo.json,
vanilla_armor.geo.json and armor_stand.geo.json are not counted as independent
registered wearable families. Runtime inventory was checked in
../../audit/irons-armor-inventory.json.

Dye handling:
Wizard and Wizard Hat default to RGB184,229,243 (#b8e5f3).
Netherite Mage defaults to RGB140,65,65 (#8c4141).
Only bones whose names start with "dye" receive the item color multiplier.
Both the Python renderer and new catalog HTML apply this multiplier at render
time. The atlas bytes remain unchanged. The HTML color picker can inspect
other dye colors; it does not alter any item in the profile.

Cape handling:
../cape_preview.py renders separate Pyromancer/Electromancer cape textures
using the native 10x16x1 cuboid and effective64x32 vanilla UV map. It can
combine a candidate armor and candidate cape in one depth-buffered preview.
The static neutral attachment is approximate; motion, player-cape precedence,
Angel Wings, crouching and custom shaders are not exercised. Original cape
comparisons and geometry records are in reviews/*-cape.original.*.
The general catalog HTML does not include the separate cape layer.

Protected face transparency:
Use exact source transparent pixels, NOT whole rectangular bounds. A listed
rectangle may enclose both cloth and empty pixels. Full source-alpha
preservation is the reliable structural rule. The per-model audit stores
each protected pixel and each connected component. It considers front-facing
head/hood quads over the neutral wearer's head. It is a precaution for alpha
filling, not a complete animated skin-occlusion proof. Priest's hood is
altArmorHood; Pumpkin additionally uses armorBodyHeadLayer. Their static
geometry is represented, but head/body animation synchronization is untested.

Reusable commands (run from preview/ or pass absolute paths):
python armor_catalog.py build
python armor_catalog.py render archevoker --candidate ../generated/example.png
python armor_catalog.py render wizard --candidate ../generated/wizard.png --dye b8e5f3
python cape_preview.py pyromancer --candidate ../generated/cape.png --armor-candidate ../generated/armor.png

Candidate rendering refuses dimensions different from the native PNG.
Each review includes front, three-quarter, side and back; the JSON records
exact candidate hash, added/missing visible pixels and filled protected
head pixels. These are structural diagnostics, never artistic approval.

STYLE REJECTION:
The first armor-batch garment candidates were rejected by the user as too
realistic compared with Whimscape and the approved first Pyromancer. Files
named first4-style-rejected-diagnosis.* retain the exact four candidate hashes
and a visual diagnosis. Their repaired alpha does not make the art approved.
Do not install or present those candidates as finished.

Proof boundary:
All images are static offline software renders, with simple lighting and
neutral mannequin. Actual Minecraft equip, animation, shaders, glint, dyes on
real items and resource-pack priority are unverified. HTML JavaScript syntax
has been checked; the catalog browser interactions have not been exercised.
No profile files are written by these tools. This folder contains original
mod assets for local review and must not be copied into a distributable pack.
