# Iron's Spellbooks 3.16.3 native resource map

Validated against `arcanum-irons-core/local-mods/irons_spellbooks-1.21.1-3.16.3.jar` (local compile-only dependency; not copied into this patch).

| Arcanum piece / slot | Iron registry item | Iron model texture layers | Iron worn mesh / texture |
| --- | --- | --- | --- |
| Hat / HEAD | `irons_spellbooks:wizard_helmet` (`ItemRegistry.WIZARD_HELMET`) | `irons_spellbooks:item/wizard_helmet_hat`, `irons_spellbooks:item/wizard_helmet_hat_overlay` | `irons_spellbooks:geo/wizard_armor_hat.geo.json` |
| Robe / CHEST | `irons_spellbooks:wizard_chestplate` (`ItemRegistry.WIZARD_CHESTPLATE`) | `irons_spellbooks:item/wizard_chestplate`, `irons_spellbooks:item/wizard_chestplate_overlay` | `irons_spellbooks:geo/wizard_armor.geo.json` |
| Leggings / LEGS | `irons_spellbooks:wizard_leggings` (`ItemRegistry.WIZARD_LEGGINGS`) | `irons_spellbooks:item/wizard_leggings`, `irons_spellbooks:item/wizard_leggings_overlay` | `irons_spellbooks:geo/wizard_armor.geo.json` |
| Boots / FEET | `irons_spellbooks:wizard_boots` (`ItemRegistry.WIZARD_BOOTS`) | `irons_spellbooks:item/wizard_boots`, `irons_spellbooks:item/wizard_boots_overlay` | `irons_spellbooks:geo/wizard_armor.geo.json` |

All four use the shared native armor texture `irons_spellbooks:textures/models/armor/wizard.png`, native `WizardArmorItem`, and native `ArmorMaterialRegistry.SCHOOL`. The hat's default stack component is `irons_spellbooks:clothing_variant="hat"`; its icon model selects the same hat texture pair above. The item model JSONs reference these ResourceLocations directly and tint model layers 0 and 1 through Minecraft's per-item color handler. No Iron's PNG, Geo JSON, or model is embedded here.

The reusable white set is `arcanum:student_robe_hat`, `student_robe_chestplate`, `student_robe_leggings`, and `student_robe_boots`. Both components default to `FFFFFF`, preserving the white cloth and original gold/stone overlay; the helmet item keeps the hat clothing variant. The conversion recipe maps each native Wizard item to its matching student piece.

## Verified worn-mesh masks

In `wizard_armor.geo.json`, `dye*` bones include cloth sections `dyeBody`, `dyeHead`, arm, leg, boot, and `dyeArmorLeggingTorsoLayer`; they map to `arcanum:mage_robe_main_tint` (item color index 0). The disjoint `armor*` layer bones keep native detail geometry and map to `arcanum:mage_robe_detail_tint` (index 1). `wizard_armor_hat.geo.json` contains `dyeHat1`, `dyeHat2`, `dyeHat3`, and `belt`; the first three are cloth, `belt` is detail. This split is based on actual Iron's bone names and the `DyeableArmorRenderer` implementation in 3.16.3.

The new item stack components use integer RGB codecs plus integer network codecs. Color lives on the item stack, survives serialization, and synchronizes with the stack; no player-global or shared-renderer color state is used. The module does not read mana-color/profile components and adds no dependency on a future profile or mana-color integration.

## Scope of visual validation

The model/texture locations and Geo bone names were checked against the local JAR and the patch compiles. Runtime screenshots were not captured: these assets reuse Iron's original wizard silhouette, including its fixed hat-vs-hood model choice. School variation is the two stack tints, not fourteen new geometries. Client rendering and remote-player rendering still need an in-game integration check after the approved core hook is applied.
