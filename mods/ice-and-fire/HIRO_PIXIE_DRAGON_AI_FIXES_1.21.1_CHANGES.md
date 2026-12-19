# Hiro Pixie + Dragon AI fixes - 1.21.1

## Pixie / fada domada

- Added stronger command validation for tamed pixies.
- `COMMAND_SIT` now hard-locks the pixie movement: navigation is stopped, velocity is cleared and fall distance is reset.
- Generic pixie AI is blocked while the pixie is sitting, shoulder-mounted or in home mode.
- Follow-owner AI no longer starts, continues or teleports while the pixie is in home mode.
- Return-to-shoulder logic now cancels itself when the pixie is sitting or set to home mode.
- Home mode remains local to the bound pixie house; the pixie flies/wanders near the house instead of teleporting back to the owner.

## Dragon young sheep raid

- Young sheep-raiding dragons now approach from above instead of trying to walk over the sheep.
- If the raid target is invalid, dead, already mounted or unreachable, the dragon immediately leaves the area.
- Added failed-approach timers so dragons do not linger around farms after missing the sheep.
- Added a shared `forceDragonLeaveArea` helper that clears target/fire breath, switches the dragon to flee mode and sends it to a high exit route.
- Flee-mode dragons keep their high route and despawn after the scene ends if they have no target/prey.

## Carried sheep/prey safety

- Carried prey is now anchored around the dragon chest/neck area instead of below the feet.
- If the carry position intersects a block, it is nudged upward to reduce suffocation/ground clipping.
- This should stop sheep from being dragged into the ground and dying while the dragon tries to take off.

## Event balance

- Natural young sheep raid roll changed from `1/5` to `1/7` on the slow ecology tick, making the event slightly rarer without removing it as a world event.

## Files changed

- `common/src/main/java/com/iafenvoy/iceandfire/entity/PixieEntity.java`
- `common/src/main/java/com/iafenvoy/iceandfire/entity/ai/PixieAIFollowOwnerGoal.java`
- `common/src/main/java/com/iafenvoy/iceandfire/entity/DragonBaseEntity.java`
- `common/src/main/java/com/iafenvoy/iceandfire/entity/ai/DragonAIYoungSheepRaidGoal.java`
- `common/src/main/java/com/iafenvoy/iceandfire/entity/ai/HiroDragonEcologyManager.java`

## Build note

The jar was not built in this environment because the Gradle wrapper still needs to download `gradle-8.14-bin.zip` from `services.gradle.org`, and external network access is blocked here.
