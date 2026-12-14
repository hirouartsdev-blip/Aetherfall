# Concept robe resource contract

Version: `0.4.13-concept-robes`. This revision rebuilds Nature, Ice and Wind from
the approved concept while retaining the other eleven schools and student items.

The three new geometries use 128 × 128 atlases:

- `assets/arcanum/textures/models/armor/concept/cloth.png`
- `assets/arcanum/textures/models/armor/concept/details.png`
- `assets/arcanum/textures/models/armor/concept/cloth_gray.png`
- `assets/arcanum/textures/models/armor/concept/details_gray.png`

A bone named `concept.<channel>.<atlas>.<label>` selects `cloth` or `detail`
atlas and one of four channels: `cloth`, `trim`, `accessory` or `fixed`.
Default cloth and trim components select the colored PNG and a white vertex
tint. A different component selects its grayscale companion and the chosen
color. Accessory value `-1` keeps authored colors; any other value is a dye.
Fixed bones always select the colored PNG with a white vertex tint.

All concept bones are skipped by the original texture pass and drawn through
their own cutout pass. Native slot roots and animation hierarchy remain in use.
The other eleven schools and student pieces retain their prior texture path.

Inventory icons mirror those same choices. Each concept item has eight model
combinations controlled by per-item `main_dyed`, `detail_dyed` and
`accessory_dyed` properties. Colored default layers are not multiplied by school
tints again. Chosen channels use their rendered grayscale layer; the other
channels remain colored. The default accessory-only alternate keeps its earlier
`_accessory_dyed` name, while other combinations use `_dyed_<mask>`.

The runtime acceptance probe covers all eight combinations, default RGB values
with or without alpha, explicit white accessory dye, unchanged native sets,
crafting preservation and persistent/network-synchronized components.
