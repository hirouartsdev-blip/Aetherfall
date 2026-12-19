# PST spell grant bridge

## Existing tree and data

The effective Arcanum tree is supplied by `arcanum_visual_bridge`: 19 trees and
301 existing skills use the stable `arcanum_visual_bridge:*` IDs. Their
`TreeVersion` lives in PST's `PlayerSkills` attachment. This module leaves all
existing IDs, learned-skill data, and `TreeVersion` alone. The original set had
no `skilltree:grant_spell` bonuses.

The isolated `skilltree:arcanum_fireball_grants` tree adds two new stable node
IDs. `skilltree:fireball_unlock_1` grants registered `arcanum:fireball` base
level 1; its connected `skilltree:fireball_unlock_2` node grants base level 2.
Both require the existing `arcanum_visual_bridge:mana_access` attribute. The
server resolver additionally requires the live Arcanum spell to be registered,
enabled, and configured to allow the granted level. It returns the highest
active learned-node grant. It does not write to a book, add a slot, or change
the canonical book pages.

## Resolver contract

`ArcanumIronsSkillTreeMod` registers `PstUnlockedSpellLevelResolver::resolve`
with NEXT 1.2's `TuningSpellAccess.registerUnlockedLevelResolver`, whose
callback contract is `(ServerPlayer, ResourceLocation) -> OptionalInt`. The
resolver:

* reads only the server's `PlayerSkillsProvider` attachment;
* looks up each learned skill ID in the current server `SkillsReloader` data;
* inspects only that skill's `GrantSpellSkillBonus` values, never the broad
  `SkillBonusProvider` list that also includes status effects and equipment;
* evaluates each bonus's `playerCondition` against the `ServerPlayer` and fails
  closed if it throws;
* requires a registered, enabled spell and a level within that spell's current
  min/max level; if multiple learned nodes authorize the same spell, returns
  the highest active level.

An empty resolver result is the default and means no grant. A catalog response
or client-supplied level is never authorization. NEXT 1.2's
`TuningSpellAccess` resolves a real `ISpellContainer` slot first and uses this
resolver only when no real slot exists. `TuningService.prepareCast` and
`validateFinish` both re-resolve access and preserve identity checks for the
same physical equipped book object, book UUID, revision, player, and cast
snapshot. If authorization changes mid-cast, that cast is rejected; it does
not fall back from a removed slot to a grant or vice versa.

The integration hunk is in `patches/0001-register-pst-unlocked-level-resolver.patch`.
The add-on depends on Arcanum, so it loads after that API. The module compiles
against the frozen NEXT 1.2 backend library and is not compatible with the
currently installed 0.4.0 core until that backend delta is integrated. It does
not patch `TuningStatePayload.pages` or any shared checkout.

## Reviewable visual patch

`patches/0003-iron-school-icons-and-branch-layout.patch` proposes changes for the owning shared checkouts; they remain unchanged in this workspace. It replaces the Ars Nouveau school-selection item with the registered Iron's Spellbooks iron spell book, maps 13 school roots to verified Iron spell icons, and alternates each school's three discovery branches left/right/left. The water root keeps its existing water-bucket icon because this Iron's Spellbooks version has no water-school sprite. The patch preserves skill IDs, requirements, connections, and tree versions; only root icon paths and side-branch X positions change.

Catalog pagination and player-persisted logical ordering are not part of this module. The PST adapter exposes server-validated learned tree grants for cast authorization only; it does not expose a general spell-knowledge catalogue or an ordering mutation API. `SkillsReloader.getSkills()` identifies spells declared by tree grants; player `PlayerSkills` plus the current definitions, true conditions, and live spell/level validation identify active knowledge. An empty grant resolver is ambiguous between a non-tree spell and a tree-gated spell the player has not learned. A transferred book slot is not evidence of player knowledge. Any “Magia incompreendida” gate must be book-only and limited to tree-granted IDs until backend owners establish a source or migration for other spell IDs; scroll casts remain outside that rule.

## Validation limits

The icon is a generated, transparent 19x57 three-state atlas matching the PST
tree-selection widget. A focused `compileJava` and resource JSON/ID validation
are intended; game-world visual QA is not included, and no profile or save was
opened.
