# Elemental tailoring resource contract

Historical V4 experiment, superseded by `IRONS_STYLE_RESOURCES.md` and archived
in `inspection/elemental-robes-v4/source-before-native-pivot.zip`.

Version: `0.4.12-elemental-tailoring`.

The fourteen elemental sets use the local atlas
`arcanum:textures/models/armor/elemental_tailoring.png`. It is a 96 × 96 RGBA
texture with dedicated cloth, folds and trim regions. Its surface uses a small
grayscale palette, coarse pixels and restrained patterns. The four student items still use Iron's
external Wizard texture and geometry. All pieces continue using Iron's existing
armor animation and equipped-slot bone roots.

## Geometry and color groups

- `dye*` bones use the stack's main-cloth tint.
- `armor*` bones and `belt` use the stack's detail tint.
- `elementalSigil*` bones use the school's separate symbol texture.
- `elementAccessory.<material>.<name>` bones use the material texture and tint
  from `assets/arcanum/robe_accessory_materials.json`.
- On a dyeable material, an accessory component other than `-1` replaces its
  natural material tint. An explicit white value remains a valid chosen color.

Chest layers must descend from `armorBody`, `armorLeftArm` or `armorRightArm`.
Leggings descend from `armorLeftLeg`, `armorRightLeg` or
`armorLeggingTorsoLayer`; boots descend from `armorLeftBoot` or
`armorRightBoot`. Head gear lives in each school's separate hat geometry.
These roots preserve the native renderer's slot visibility and player animation.
Coat tails belong to the chest mesh even when they extend below the waist.

## Inventory icons

`tools/render_elemental_item_icons.py` reads the final elemental atlas and actual
equipped-slot geometry. It produces five 32 × 32 transparent PNGs per elemental
piece: cloth, native trim, fixed decorations, naturally colored dyeable
decorations, and the untinted alternate for chosen accessory colors.

The item model has four layers. Its `arcanum:accessory_dyed=1` override swaps only
the accessory layer. This property is registered per robe item on deferred
client setup; `-1` selects the natural materials, any other component value
selects the chosen color. Every layer pass includes the complete slot geometry
as an occluder, so accessories hidden behind nearer cloth stay hidden.

The render manifest records the atlas hash, projection, visible bone names and
occlusion verification for all 56 items. It accompanies the inventory preview
in `inspection/elemental-robes-v4/`.

This revision changes the visible resources and their texture selection. Item
IDs, inherited armor attributes, elemental bonuses, dye behavior, crafting,
component serialization and skill-tree data retain their existing contracts.
