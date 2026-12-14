# Fireball unification integration

All work belongs to arcanum-grimoire-all-spells-review. The primary integration source and real Minezinho profile were not modified.

## Runtime change

There is one registered Fireball: irons_spellbooks:fireball. Arcanum no longer registers its own spell/projectile or renderer and its previous cast controller, spell body and projectile body are removed. A narrowly scoped mixin maps the exact retired ID arcanum:fireball to the native spell before Iron's registry lookup. Iron's 3.16.3 SpellData and SpellContainer saved/wire readers call that lookup, so old components do not become NoneSpell after the registration is removed. Re-saving decoded slots writes the native ID. Both string and ResourceLocation reader paths are covered.

Current-schema BookSpellTuning migrates in the shared constructor used by both codecs. An old-only key is renamed to the native key with the exact SpellParameters instance, preserving UUID, revision, unknown numeric fields, malformed-for-runtime but codec-valid fields, and the component entry count. If old and native settings coexist, native settings stay active and the old entry remains a read-only backup under its retired key. No individual fields are merged, clamped, or overwritten. Future schema IDs and maps remain unchanged. A full 64-entry map and an exhausted revision migrate safely because decoding is not an editor transaction.

Container conflicts keep both original slots, levels, indices, locks and container flags. This preserves physical-book data; the central editor must emit one page per canonical ID and cast resolution must choose a slot matching the effective level being cast. Root owns those central changes.

## Temporary color compatibility

No color-family file was changed. To compile the independently maintained FireballManaColorEligibility, two inert deprecated source shells remain:

- spells/ArcanumEntities.java: a supplier referring to the existing native entity type; no register method.
- spells/ArcanumFireballEntity.java: abstract Projectile type marker; no factory, motion, attack, renderer or cast behavior.

When merging with final colors, remove the two imports for those classes from manacolor/FireballManaColorEligibility.java and replace its supported predicate with:

    boolean supported = entity instanceof MagicFireball
            && entity.getType() == EntityRegistry.MAGIC_FIREBALL.get();

Then delete those two shells (their original files were backed up). The string-only retired name in client/color/spell/SpellManaRenderEligibility.java may also be removed, although it has no runtime effect. This cleanup must be performed by the colors owner; it is intentionally not in this branch's source edits.

## Validation supplied

LegacyFireballMigrationAcceptance: executable checks of exact alias scope, current/future schemas, entry-limit and revision-limit behavior, conflicting setups, unknown saved fields, NBT and old-wire round trips.

NativeBookRuntimeProbe: preserved native one-event/one-debit/reentry/payment cancellation/scroll assertions, plus actual saved ItemStack and Iron component decode, native re-save, old wire SpellData decode, conflict slot metadata, no retired spell/projectile registration, and a paid native cast from the migrated physical book that proves size/speed/range reach the native entity. Color checks now use only native Fireballs.

StartupProbe: asserts the retired spell is absent and its lookup resolves to native.

The root build owner must add/run a JavaExec task with mainClass dev.arcanum.irons.tuning.LegacyFireballMigrationAcceptance, and run the isolated dedicated startup with -PstartupProbe=true -PnativeBookProbe=true. Test results are recorded separately after execution; source review alone is not a PASS.

## Merge discipline

Apply only paths in FIREBALL-UNIFICATION-MANIFEST.json. Preserve final color-family sources. Merge the single bootstrap call/import removals into ArcanumCore/ArcanumClient instead of overwriting those files when their current versions have later color changes. Replace ArcanumSpellIconMixin in arcanum.mixins.json with LegacyFireballRegistryMixin. The independent backup under migration-backup/fireball-unification is reference material and must not be packaged in the final jar.
