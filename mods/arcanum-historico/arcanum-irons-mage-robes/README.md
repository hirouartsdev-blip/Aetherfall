# Arcanum Iron's Mage Robes

Isolated source patch for Arcanum's Minecraft 1.21.1 / NeoForge 21.1.257 host. It declares no `@Mod`; the stable 0.4.0 core stays the only bootstrap.

## Contract

Register the module once on the existing `arcanum` mod bus:

```java
MageRobesModule.register(modBus);
```

The review-only insertion point is immediately after `ArcanumSpellRegistry.register(modBus)` in `ArcanumCore`. Do not apply it until the integrator opens the post-0.4.0 integration window. See [CORE_HOOK.patch](docs/CORE_HOOK.patch).

All Arcanum-owned Java sources are under `dev.arcanum.irons.robes`. Resources and registry IDs use the `arcanum` namespace. Iron's and GeckoLib are compile-only external dependencies; no Iron's assets or jars are copied into this module.

## Confirmed Iron's source assets

The real base set is Iron's `WizardArmorItem` / `irons_spellbooks:wizard_helmet`, `wizard_chestplate`, `wizard_leggings`, and `wizard_boots`, registered from `ItemRegistry.WIZARD_*`. The Arcanum items subclass that class and inherit the actual `ArmorMaterialRegistry.SCHOOL` material, slot geometry, and native Wizard attributes (+125 mana and +0.05 spell power). No additional attributes are added by this module. Four neutral `arcanum:student_robe_*` items keep both tints white as the reusable dyeable student set; the requested hat is `arcanum:student_robe_hat`.

The white garment icons are `irons_spellbooks:item/wizard_chestplate`, `wizard_leggings`, and `wizard_boots`, with their matching `*_overlay` icons. For the requested student hat, the real head-slot item is `irons_spellbooks:wizard_helmet`; its hat icon is `irons_spellbooks:item/wizard_helmet_hat`, and its native clothing component is `irons_spellbooks:clothing_variant="hat"`. Its renderer selects `irons_spellbooks:geo/wizard_armor_hat.geo.json` over the shared `wizard_armor.geo.json` mesh.

The native 96×96 wizard mesh provides disjoint color groups. `dye*` bones (including `dyeBody`, `dyeHead`, arm, boot and leg groups) are the main-cloth mask. The `armor*` bones and hat `belt` are the detail mask. The Iron's renderer and texture stay in their original mod; the robe renderer applies component tint 0 only to the cloth group and component tint 1 only to the detail group. Item icons reference Iron's two existing item-model layers and are tinted by the same two stack components.

## Verified Arcanum school defaults

The 14 elemental/school sets (56 pieces) are the live `school_<path>_root` nodes under `arcanum_visual_bridge` (`src/main/resources/data/arcanum_visual_bridge/skills`). Each root's exact `titleColor` is the default cloth tint: Arcane `B7A1EA`, Earth `BD9671`, Fire `E57357`, Gravity `9F9BAD`, Holy `E4CF77`, Ice `83CFF3`, Lightning `E5DC6D`, Nature `88BD70`, Necromancy `C4C2B1`, Summoning `A5D19C`, Time `DABCF1`, Void `B994DD`, Water `64ACDD`, Wind `D7E6EF`. The detail tint starts white so Iron's own gold/stone texture detail remains unchanged.

## Behavior

- One source-piece + one vanilla dye in the crafting grid. A dye immediately left or right changes only the main cloth component. A dye directly below changes only the detail component. Other placements, extra items, and stacked duplicate inputs do not match.
- Each successful recipe returns a single copy of the robe and changes one tint component; all other stack components remain on the copy.
- A second 1:1 conversion recipe turns the corresponding native Iron's Wizard item into the matching white student robe. It carries the original component patch, including custom name, enchantments, damage, and dye color, and consumes that single source item. The 14 school sets are precolored creative variants and can also be reached by dyeing the student set.
- The two color values live on each `ItemStack` as persistent, network-synchronized data components. Renderers are created per robe item/stack and never cache colors per player, so worn robes on remote players use their own synchronized colors.
- Reused geometry means there is no new 3D model to install. Because the inherited native mesh has a fixed hood/hat variant, this patch defaults the new head piece to the verified hat variant.

## Build and check

Run `gradlew.bat build` from this module. `python scripts/verify_robes.py` checks school/item/model parity, JSON syntax, Iron's referenced assets in the local JAR, and the native dye/detail bone masks. `scripts/generate_resources.py` deterministically generates the item model and bilingual name set. The patch JAR is a source fragment for the `arcanum` host and is not independently loadable: it intentionally has no mod descriptor or `@Mod` class.

The module adds no separate survival recipe/cost for school-specific cosmetic defaults. After integration, the four white student pieces and all 56 school pieces appear in Arcanum's existing creative tab. The core hook is review-only; this module is not installed or registered in 0.4.0.
