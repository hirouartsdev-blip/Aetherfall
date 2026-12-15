# Passive Skill Tree review: Arcanum + Iron's Spellbooks

## Existing tree audit

The effective tree data remains in `arcanum-visual-bridge`, with 19 tree definitions and 301 skill definitions. The audit found unique IDs, no missing referenced skills, no out-of-tree connections, roots present, and all nodes reachable under PST direct/long/one-way connection semantics. Existing IDs and PST `TreeVersion` (`fd21c2a9-7ab5-4a1e-b06d-ddb87b56047f`) are unchanged. No broad graph rewrite or player migration is needed.

## Concrete data bug

Eleven learned bonuses referenced Ars Nouveau-only attributes: `core_mana_1` through `_5`, `core_regeneration_1` through `_5`, and `schools_root`. Patch `patches/0002-iron-first-tree-attributes.patch` remaps those exact attributes to the verified Iron's Spellbooks IDs `irons_spellbooks:max_mana` and `irons_spellbooks:mana_regen`, retaining the original amounts and `ADD_VALUE` operation. It also makes the existing tooltip text precise in English and Brazilian Portuguese. No Ars Nouveau dependency is added.

The IDs were verified in the local Iron's Spellbooks 1.21.1-3.16.3 runtime jar. Its mana regeneration formula multiplies maximum mana by `MANA_REGEN`, so the patch preserves the intended numeric deltas without inventing balance values.

## Isolated unlock tree addition

`skilltree:arcanum_fireball_grants` now contains two connected server-resolved grants: Fireball at base level 1, then level 2. Both require the existing `arcanum_visual_bridge:mana_access`; the resolver checks the registered/enabled Arcanum spell and its live min/max before authorizing. The second node uses the existing Fireball spell sprite and the existing transparent 19x57 tree-selection atlas. Existing player IDs/data are untouched; the two added IDs are new.

The tree audit is read-only against the effective tree checkout. The Ars-attribute fix is shipped as a patch because duplicating the 11 effective skill IDs under another data namespace would create conflicting definitions. The shared checkout was not edited.

## Reviewable visual integration patch

The visual bridge selection widget hardcodes `ars_nouveau:source_gem` for `arcanum_schools`. `patches/0003-iron-school-icons-and-branch-layout.patch` proposes replacing it with registered `irons_spellbooks:iron_spell_book`, remapping the school root sprites, and alternating discovery branch positions. All shared tree/runtime sources remain unchanged in this workspace; apply the patch through their owners for review. The patch leaves all IDs, requirements, edges, and TreeVersion data intact.

