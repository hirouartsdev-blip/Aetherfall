# Mage robes integration support

This directory is a source fragment owned by the robes package. It is not installed, independently bootstrapped, or wired into the frozen Arcanum 0.4.0 core.

## Common and client registration

The sole public integration entry point is `dev.arcanum.irons.robes.MageRobesModule.register(IEventBus)`. It registers the robes' persistent/network-synchronized tint components, item DeferredRegister, and custom recipe serializers on the existing `arcanum` mod bus. It installs only the per-item color handler on the client; the client listener class is not registered on a dedicated server. The host already adds `MageRobeArmorItem` instances to its Arcanum creative tab through `ArcanumItems.displayItems` registry enumeration. Do not add a second `BuildCreativeModeTabContentsEvent` listener for robes: it inserts duplicate stacks and crashes when the creative inventory opens. Invoke the entry point once, after `ArcanumSpellRegistry.register(modBus)`, during a separately approved integration window. `docs/CORE_HOOK.patch` is review-only and must not be applied to the 0.4.0 baseline.

For the reported duplicate creative-tab stack, `docs/CREATIVE_TAB_DUPLICATE_FIX.patch` removes only that redundant listener from `MageRobesClient`; it keeps item color registration and all robe registrations/resources intact. Merge/apply this narrow patch to the integration copy of that module source, then rebuild the host artifact. Do not edit the staging copy from this package owner worktree.

The armor item supplies its own Iron's `DyeableArmorRenderer` subclass. That renderer reuses Iron's native wizard mesh and texture and reads both colors from the currently rendered `ItemStack`. No global player or armor renderer, `ArcanumItems`, build/bootstrap file, or client-wide color handler is modified by this patch.

## Data and recipes

- `arcanum:mage_robe_main_tint` and `arcanum:mage_robe_detail_tint` are integer RGB data components. Both have persistent codecs and network codecs; color is stack-local and synchronized.
- `arcanum:robe_layer_dye` is a custom serializer-backed crafting recipe with positional validation. One registered robe plus one vanilla dye immediately left/right applies the dye to the main cloth; directly below applies it to detail. Above, diagonal, row-wrap, unrelated items, and duplicate dyes/robes reject. One result is copied from the robe and changes only the selected component.
- `arcanum:wizard_robe_conversion` converts exactly one of Iron's native wizard armor items to the matching neutral student piece, copying the source component patch and mapping native `DYED_COLOR` to the cloth tint.
- Minecraft 1.21.1 recipe JSONs must be at `data/arcanum/recipe/` (singular); the verifier enforces this path.
- No extra school gear recipe or mana/profile integration is introduced. The 56 school-color pieces use live skill-tree root colors and the four white student pieces are the dyeable starting set.

Check the exact native Iron item/model/texture `ResourceLocation`s in [NATIVE_RESOURCES.md](NATIVE_RESOURCES.md). Iron's assets remain external; this source fragment does not copy them into its jar. The robe items extend Iron's `WizardArmorItem`, so they inherit its SCHOOL material and native attributes (+125 mana, +0.05 spell power); this module adds no further combat or spell-stat bonuses.

## Integrator checklist

1. Add the `MageRobesModule` import and call from the approved host only after `ArcanumSpellRegistry.register(modBus)`.
2. Confirm there are no recipe serializer/recipe ID collisions for `arcanum:robe_layer_dye` and `arcanum:wizard_robe_conversion` in the integration target.
3. Include all Java sources under `src/main/java/dev/arcanum/irons/robes/**` and resources under `src/main/resources/assets/arcanum/**` and `src/main/resources/data/arcanum/**` in the existing Arcanum artifact. Do not add an `@Mod` entrypoint or merge this module's standalone build file into the host build.
4. Keep Iron's Spellbooks 3.16.3, GeckoLib, and other declared runtime mods as external dependencies; do not copy their assets or jars.
5. After integration, verify client registration, item icons, armor render (including a remote player's robe), the two crafting placements, conversion component preservation, and dedicated-server startup in game. The current compile and JUnit checks do not certify runtime client or multiplayer rendering.

## Build and test status

Use `gradlew.bat test build` in this fragment. The focused JUnit tests cover horizontal vs. below placement, rejection of above/diagonal/row-wrap placements and duplicate/extra ingredients, and preservation of the unmodified tint, custom name, damage, arbitrary component data, source stack, and single-item result. `scripts/verify_robes.py` validates the school roots, generated item models/localization, external native resource references, and Iron's geometry masks. No survival save/profile is involved.
