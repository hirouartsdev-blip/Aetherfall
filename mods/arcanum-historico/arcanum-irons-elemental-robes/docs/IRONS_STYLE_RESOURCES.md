# Native Iron robe resource contract

Version: `0.4.12-irons-style`.

All fourteen elemental sets and the four student pieces use the external
`irons_spellbooks:textures/models/armor/wizard.png` atlas and Iron's Wizard armor
animation. The elemental model only chooses its local geometry; texture
selection is inherited from `GenericArmorModel("irons_spellbooks", "wizard")`.
No upstream bitmap is embedded or edited.

The simple wearable geometry retains the native animation and slot roots.
`dye*` bones receive the main-cloth tint; `armor*` and `belt` receive detail tint.
`elementAccessory.<material>.<name>` bones select their external Minecraft
texture from `robe_accessory_materials.json`. On dyeable materials, accessory
tint `-1` preserves their natural colors; an explicit white value is a valid dye.

The petals material uses Minecraft's actual oxeye-daisy image. Frost details use
the actual packed-ice block texture. Other materials retain their shared natural
palette, including dark brown leather for pouches, belts and boots where used.

Inventory sprites are 32 × 32 renders of the actual equipped-slot geometry.
Their cloth, detail, fixed decorations and dyeable decorations use four model
layers. A per-item `arcanum:accessory_dyed` property selects untinted material
pixels for a chosen accessory color. All passes retain full slot occlusion and
identical projection bounds.

The icon manifest records hashes of all 28 geometry files, the external Wizard
atlas, material definitions and all 280 PNG layers, plus the current school
colors. These checks catch stale previews after a visual revision. The current
images live in `inspection/elemental-robes-v5/`.

This visual revision preserves item IDs, armor attributes, elemental bonuses,
dye behavior, crafting, serialization and skill-tree data. The superseded V4
tailoring sources are archived under `inspection/elemental-robes-v4/`.
