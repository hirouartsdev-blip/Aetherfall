# Iron's mana color staging

This isolated Iron-first staging project prepares server-owned personal mana color and visual adapters. It has no Ars Nouveau imports or dependencies. The patch remains review-only until the integrator adds its new mixin config and client cleanup hook to the next core batch.

## First adapter

Native Iron `MagicFireball` is captured before `FireballSpell.onCast` adds it to the world. The optional color snapshot travels through Iron's existing `AbstractMagicProjectile` complex-spawn payload and entity NBT. The native `FireballRenderer` still chooses the same body/frame textures and renders the same model; a bounded dynamic-texture cache remaps only the fire's red/orange chromatic band for a matching owner. Missing color, missing owner, or a different entity type returns the original texture location.

The server store is `ManaColorProfileStore`, SavedData ID `arcanum_mana_colors`, with `setColor(UUID, rgb)`, `clearColor(UUID)`, and `colorFor(UUID)`. It imports only `player` and `color` from `world/data/arcanum_mana_origins.dat`; it never loads the legacy class or calls `ensure`. No field fallback is used when the profile is absent.

## Reusable palette

`ManaColorRenderHook.recolorFrame` preserves the existing warm fire family for the Fireball adapter. `recolorChromaticFrame` maps existing red, green, violet, and other saturated source pixels into the caster's mana hue family for later renderer adapters. Both retain the pixel value and alpha and leave neutral highlights/shadows and transparent texels untouched.

## Coverage and handoff

See [renderer coverage audit](docs/COVERAGE.md) for the inspected Iron and Arcanum render families, concrete source/texture paths, and pending adapters. See [integration handoff](delivery/INTEGRATION.md) for API signatures and the exact hook list owned by the integrator.

## Local validation

`src/test/java/dev/arcanum/irons/manacolor/ManaColorAcceptance.java` verifies caster separation, cast codec and SavedData round-trips, isolated render hook behavior, hue-family remapping, and alpha/value/neutral preservation. With the Iron reference assets available, it checks all four active flame frames and `fireball_core.png` and generates `previews/fireball-mana-color-preview.png`.

No gameplay or Minecraft visual QA has been run. The 0.4.0 installed profile, world data, and shared core sources were left untouched.
