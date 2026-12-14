package dev.arcanum.irons.skilltree;

import com.google.gson.JsonObject;
import daripher.skilltree.capability.skill.PlayerSkillsProvider;
import daripher.skilltree.data.reloader.SkillsReloader;
import daripher.skilltree.skill.PassiveSkill;
import daripher.skilltree.skill.bonus.SkillBonus;
import daripher.skilltree.compat.ironsspellbooks.skill.bonus.GrantSpellSkillBonus;
import dev.arcanum.irons.tuning.TuningSpellAccess;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Server-only projection of PST spell grants into the tuning knowledge contract.
 * Learning comes from the current player's persisted learned skill IDs. The
 * grant condition affects cast authorization, never whether the spell is known.
 */
public final class PstGrantKnowledgeProvider implements TuningSpellAccess.GrantKnowledgeProvider {
    private static final String NOT_LEARNED = "not_learned";
    private static final String UNKNOWN_SPELL = "unknown_spell";
    private static final String INVALID_LEVEL = "invalid_level";
    private static final String CONDITION_UNMET = "condition_unmet";
    private static final String CONDITION_ERROR = "condition_error";
    private static final String SPELL_DISABLED = "spell_disabled";
    private static final GrantSpellSkillBonus.Serializer GRANT_SERIALIZER = new GrantSpellSkillBonus.Serializer();
    private static final Set<ResourceLocation> BUNDLED_MANAGED_SPELL_IDS =
            Set.of(ResourceLocation.parse("arcanum:fireball"));

    static Set<ResourceLocation> bundledManagedSpellIds() {
        return BUNDLED_MANAGED_SPELL_IDS;
    }

    @Override
    public TuningSpellAccess.GrantSnapshot snapshot(ServerPlayer player) {
        Map<ResourceLocation, PassiveSkill> currentDefinitions;
        try {
            currentDefinitions = new HashMap<>(SkillsReloader.getSkills());
        } catch (RuntimeException unavailableDefinitions) {
            return unavailableSnapshot();
        }
        if (currentDefinitions.isEmpty()) {
            return unavailableSnapshot();
        }

        Set<ResourceLocation> managedSpellIds;
        try {
            managedSpellIds = collectManagedSpellIds(currentDefinitions);
            // Publish the source-of-truth ID set before reading player state. If
            // that attachment is unavailable, the backend can still mark every
            // managed book spell unknown instead of treating its slot as knowledge.
            TuningSpellAccess.declareManagedSpellIds(managedSpellIds);
        } catch (RuntimeException invalidDefinitions) {
            return unavailableSnapshot();
        }

        Optional<Set<ResourceLocation>> learnedSkillIds = readLearnedSkillIds(player);
        if (learnedSkillIds.isEmpty()) {
            return unavailableSnapshot();
        }

        TuningSpellAccess.GrantSnapshot computed = buildSnapshot(currentDefinitions, learnedSkillIds.get(),
                bonus -> evaluateCondition(player, bonus), PstGrantKnowledgeProvider::resolveSpell);
        Map<ResourceLocation, TuningSpellAccess.GrantKnowledge> complete = new LinkedHashMap<>(computed.spells());
        for (ResourceLocation managedSpellId : managedSpellIds) {
            complete.putIfAbsent(managedSpellId, TuningSpellAccess.GrantKnowledge.unknown(NOT_LEARNED));
        }
        if (!complete.keySet().containsAll(managedSpellIds)) {
            return unavailableSnapshot();
        }
        return new TuningSpellAccess.GrantSnapshot(complete);
    }

    private static Set<ResourceLocation> collectManagedSpellIds(Map<ResourceLocation, PassiveSkill> currentDefinitions) {
        List<PassiveSkill> orderedSkills = validSkills(currentDefinitions);
        Set<ResourceLocation> ids = new HashSet<>(BUNDLED_MANAGED_SPELL_IDS);
        for (PassiveSkill skill : orderedSkills) {
            for (SkillBonus<?> rawBonus : skill.getBonuses()) {
                if (rawBonus instanceof GrantSpellSkillBonus grant) {
                    ids.add(readDefinition(grant).spellId());
                }
            }
        }
        return Set.copyOf(ids);
    }

    private static Optional<Set<ResourceLocation>> readLearnedSkillIds(ServerPlayer player) {
        if (player == null) {
            return Optional.empty();
        }
        try {
            if (!PlayerSkillsProvider.hasSkills(player)) {
                return Optional.empty();
            }
            var learned = PlayerSkillsProvider.get(player).getPlayerSkills();
            if (learned == null) {
                return Optional.empty();
            }
            if (learned.isEmpty()) {
                return Optional.of(Set.of());
            }
            Set<ResourceLocation> ids = new HashSet<>();
            learned.forEach(skill -> {
                if (skill != null && skill.getId() != null) {
                    ids.add(skill.getId());
                }
            });
            return Optional.of(Set.copyOf(ids));
        } catch (RuntimeException unavailableAttachment) {
            return Optional.empty();
        }
    }

    private static TuningSpellAccess.GrantSnapshot unavailableSnapshot() {
        return new TuningSpellAccess.GrantSnapshot(Map.of(), false);
    }

    private static ConditionResult evaluateCondition(ServerPlayer player, GrantSpellSkillBonus bonus) {
        if (player == null || bonus == null || bonus.getPlayerCondition() == null) {
            return ConditionResult.ERROR;
        }
        try {
            return bonus.getPlayerCondition().test(player) ? ConditionResult.MATCH : ConditionResult.NO_MATCH;
        } catch (RuntimeException invalidCondition) {
            return ConditionResult.ERROR;
        }
    }

    private static Optional<SpellMetadata> resolveSpell(ResourceLocation id) {
        AbstractSpell spell = SpellRegistry.REGISTRY.getOptional(id).orElse(null);
        if (spell == null || !id.equals(spell.getSpellResource())) {
            return Optional.empty();
        }
        return Optional.of(new SpellMetadata(spell.getSpellResource(), spell.getMinLevel(),
                spell.getMaxLevel(), spell.isEnabled()));
    }

    /**
     * Pure aggregation seam used by focused tests with actual PST skill/bonus
     * objects and an injected live spell registry view.
     */
    static TuningSpellAccess.GrantSnapshot buildSnapshot(
            Map<ResourceLocation, PassiveSkill> currentDefinitions,
            Collection<ResourceLocation> learnedSkillIds,
            ConditionEvaluator conditionEvaluator,
            Function<ResourceLocation, Optional<SpellMetadata>> spellLookup) {
        Objects.requireNonNull(currentDefinitions, "currentDefinitions");
        Objects.requireNonNull(learnedSkillIds, "learnedSkillIds");
        Objects.requireNonNull(conditionEvaluator, "conditionEvaluator");
        Objects.requireNonNull(spellLookup, "spellLookup");

        Set<ResourceLocation> learned = new HashSet<>(learnedSkillIds);
        List<PassiveSkill> orderedSkills = validSkills(currentDefinitions);
        Map<ResourceLocation, MutableKnowledge> managed = new LinkedHashMap<>();
        Map<ResourceLocation, Optional<SpellMetadata>> spellCache = new HashMap<>();
        for (PassiveSkill skill : orderedSkills) {
            boolean learnedSkill = learned.contains(skill.getId());
            for (SkillBonus<?> rawBonus : skill.getBonuses()) {
                if (!(rawBonus instanceof GrantSpellSkillBonus grant)) {
                    continue;
                }

                GrantDefinition definition = readDefinition(grant);
                MutableKnowledge state = managed.computeIfAbsent(definition.spellId(), ignored -> new MutableKnowledge());
                if (!learnedSkill) {
                    continue;
                }

                state.sawLearnedGrant = true;
                Optional<SpellMetadata> maybeSpell = spellCache.computeIfAbsent(definition.spellId(), id -> {
                    Optional<SpellMetadata> resolved = spellLookup.apply(id);
                    return resolved == null ? Optional.empty() : resolved;
                });
                if (maybeSpell.isEmpty()) {
                    state.sawUnknownSpell = true;
                    continue;
                }
                SpellMetadata spell = maybeSpell.get();
                if (!definition.spellId().equals(spell.id()) || spell.minLevel() < 1
                        || spell.maxLevel() < spell.minLevel() || definition.level() < spell.minLevel()
                        || definition.level() > spell.maxLevel()) {
                    continue;
                }

                state.learnedBaseLevel = Math.max(state.learnedBaseLevel, definition.level());
                if (!spell.enabled()) {
                    state.sawDisabledSpell = true;
                    continue;
                }

                state.sawEnabledSpell = true;
                ConditionResult condition = conditionEvaluator.evaluate(grant);
                if (condition == ConditionResult.MATCH) {
                    state.authorizedBaseLevel = Math.max(state.authorizedBaseLevel, definition.level());
                } else if (condition == ConditionResult.NO_MATCH) {
                    state.sawConditionUnmet = true;
                } else {
                    state.sawConditionError = true;
                }
            }
        }

        Map<ResourceLocation, TuningSpellAccess.GrantKnowledge> result = new LinkedHashMap<>();
        for (var entry : managed.entrySet()) {
            MutableKnowledge state = entry.getValue();
            if (!state.sawLearnedGrant) {
                result.put(entry.getKey(), TuningSpellAccess.GrantKnowledge.unknown(NOT_LEARNED));
            } else if (state.learnedBaseLevel < 1) {
                String reason = state.sawUnknownSpell ? UNKNOWN_SPELL : INVALID_LEVEL;
                result.put(entry.getKey(), TuningSpellAccess.GrantKnowledge.unknown(reason));
            } else {
                String reason = state.authorizedBaseLevel > 0 ? ""
                        : state.sawConditionError ? CONDITION_ERROR
                        : state.sawConditionUnmet ? CONDITION_UNMET
                        : state.sawDisabledSpell && !state.sawEnabledSpell ? SPELL_DISABLED
                        : INVALID_LEVEL;
                result.put(entry.getKey(), new TuningSpellAccess.GrantKnowledge(
                        TuningSpellAccess.GrantKnowledgeStatus.KNOWN,
                        state.learnedBaseLevel,
                        state.authorizedBaseLevel,
                        reason));
            }
        }
        return new TuningSpellAccess.GrantSnapshot(result);
    }

    private static List<PassiveSkill> validSkills(Map<ResourceLocation, PassiveSkill> currentDefinitions) {
        List<PassiveSkill> orderedSkills = new ArrayList<>();
        currentDefinitions.values().stream()
                .filter(Objects::nonNull)
                .filter(skill -> skill.getId() != null)
                .filter(skill -> !skill.isInvalid())
                .filter(skill -> currentDefinitions.get(skill.getId()) == skill)
                .sorted(Comparator.comparing(skill -> skill.getId().toString()))
                .forEach(orderedSkills::add);
        return orderedSkills;
    }

    private static GrantDefinition readDefinition(GrantSpellSkillBonus bonus) {
        try {
            // PST exposes the grant identity through its serializer; getSpellData()
            // resolves unknown IDs to Iron's placeholder and would lose that ID.
            JsonObject encoded = new JsonObject();
            GRANT_SERIALIZER.serialize(encoded, bonus);
            ResourceLocation id = ResourceLocation.parse(encoded.get("spell_id").getAsString());
            int level = encoded.get("spell_level").getAsInt();
            if (id.toString().length() > 256) {
                throw new IllegalStateException("PST grant ID exceeds tuning bounds");
            }
            return new GrantDefinition(id, level);
        } catch (RuntimeException invalidGrant) {
            // Omitting an unreadable grant could turn its book slot into UNGATED.
            // Fail the provider so the backend rejects the request instead.
            throw new IllegalStateException("Unable to read PST spell grant identity", invalidGrant);
        }
    }

    enum ConditionResult { MATCH, NO_MATCH, ERROR }

    @FunctionalInterface
    interface ConditionEvaluator {
        ConditionResult evaluate(GrantSpellSkillBonus bonus);
    }

    record SpellMetadata(ResourceLocation id, int minLevel, int maxLevel, boolean enabled) {
        SpellMetadata {
            Objects.requireNonNull(id, "id");
        }
    }

    private record GrantDefinition(ResourceLocation spellId, int level) {}

    private static final class MutableKnowledge {
        private boolean sawLearnedGrant;
        private boolean sawUnknownSpell;
        private boolean sawEnabledSpell;
        private boolean sawDisabledSpell;
        private boolean sawConditionUnmet;
        private boolean sawConditionError;
        private int learnedBaseLevel;
        private int authorizedBaseLevel;
    }

    public PstGrantKnowledgeProvider() {}
}
