package dev.arcanum.irons.skilltree;

import daripher.skilltree.skill.PassiveSkill;
import daripher.skilltree.compat.ironsspellbooks.skill.bonus.GrantSpellSkillBonus;
import dev.arcanum.irons.tuning.TuningSpellAccess;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PstGrantKnowledgeProviderTest {
    private static final ResourceLocation FIREBALL = ResourceLocation.parse("arcanum:fireball");

    @Test
    void emitsEveryTreeManagedSpellAsUnknownUntilOneOfItsNodesIsLearned() {
        PassiveSkill fireballOne = skill("skilltree:fireball_one", new GrantSpellSkillBonus(FIREBALL, 1));
        PassiveSkill fireballTwo = skill("skilltree:fireball_two", new GrantSpellSkillBonus(FIREBALL, 2));
        PassiveSkill blizzard = skill("skilltree:blizzard", new GrantSpellSkillBonus(
                ResourceLocation.parse("irons_spellbooks:blizzard"), 1));

        TuningSpellAccess.GrantSnapshot snapshot = collect(Set.of(),
                fireballOne, fireballTwo, blizzard);

        assertEquals(Set.of(FIREBALL, ResourceLocation.parse("irons_spellbooks:blizzard")), snapshot.spells().keySet());
        assertUnknown(snapshot, FIREBALL, "not_learned");
        assertUnknown(snapshot, ResourceLocation.parse("irons_spellbooks:blizzard"), "not_learned");
    }

    @Test
    void learnedGrantStaysKnownWhenItsTemporaryConditionIsFalse() {
        PassiveSkill fireball = skill("skilltree:fireball", new GrantSpellSkillBonus(FIREBALL, 2));

        TuningSpellAccess.GrantSnapshot snapshot = collect(Set.of(fireball.getId()), bonus ->
                PstGrantKnowledgeProvider.ConditionResult.NO_MATCH, fireball);
        TuningSpellAccess.GrantKnowledge state = snapshot.spells().get(FIREBALL);

        assertEquals(TuningSpellAccess.GrantKnowledgeStatus.KNOWN, state.status());
        assertEquals(2, state.learnedBaseLevel());
        assertEquals(0, state.authorizedBaseLevel());
        assertEquals("condition_unmet", state.reason());
    }

    @Test
    void authorizedLevelUsesOnlyLearnedGrantsWithTrueConditions() {
        GrantSpellSkillBonus levelOne = new GrantSpellSkillBonus(FIREBALL, 1);
        GrantSpellSkillBonus levelTwo = new GrantSpellSkillBonus(FIREBALL, 2);
        PassiveSkill one = skill("skilltree:fireball_one", levelOne);
        PassiveSkill two = skill("skilltree:fireball_two", levelTwo);

        TuningSpellAccess.GrantSnapshot snapshot = collect(Set.of(one.getId(), two.getId()), bonus ->
                bonus == levelTwo ? PstGrantKnowledgeProvider.ConditionResult.NO_MATCH
                        : PstGrantKnowledgeProvider.ConditionResult.MATCH, one, two);
        TuningSpellAccess.GrantKnowledge state = snapshot.spells().get(FIREBALL);

        assertEquals(TuningSpellAccess.GrantKnowledgeStatus.KNOWN, state.status());
        assertEquals(2, state.learnedBaseLevel());
        assertEquals(1, state.authorizedBaseLevel());
    }

    @Test
    void conditionEvaluationFailureFailsClosedWithoutErasingLearning() {
        PassiveSkill fireball = skill("skilltree:fireball", new GrantSpellSkillBonus(FIREBALL, 1));

        TuningSpellAccess.GrantKnowledge state = collect(Set.of(fireball.getId()), bonus ->
                PstGrantKnowledgeProvider.ConditionResult.ERROR, fireball).spells().get(FIREBALL);

        assertEquals(TuningSpellAccess.GrantKnowledgeStatus.KNOWN, state.status());
        assertEquals(1, state.learnedBaseLevel());
        assertEquals(0, state.authorizedBaseLevel());
        assertEquals("condition_error", state.reason());
    }

    @Test
    void unknownRegistryEntryRemainsInSnapshotButCannotAuthorize() {
        ResourceLocation notRegisteredYet = ResourceLocation.parse("future_spells:comet");
        PassiveSkill grant = skill("skilltree:future_comet", new GrantSpellSkillBonus(notRegisteredYet, 1));

        TuningSpellAccess.GrantSnapshot snapshot = PstGrantKnowledgeProvider.buildSnapshot(
                definitions(grant), Set.of(grant.getId()), bonus -> PstGrantKnowledgeProvider.ConditionResult.MATCH,
                ignored -> Optional.empty());

        assertUnknown(snapshot, notRegisteredYet, "unknown_spell");
    }

    @Test
    void invalidGrantLevelFailsClosed() {
        PassiveSkill fireball = skill("skilltree:fireball", new GrantSpellSkillBonus(FIREBALL, 4));

        TuningSpellAccess.GrantKnowledge state = PstGrantKnowledgeProvider.buildSnapshot(
                definitions(fireball), Set.of(fireball.getId()),
                bonus -> PstGrantKnowledgeProvider.ConditionResult.MATCH,
                id -> Optional.of(new PstGrantKnowledgeProvider.SpellMetadata(id, 1, 3, true)))
                .spells().get(FIREBALL);

        assertUnknown(new TuningSpellAccess.GrantSnapshot(Map.of(FIREBALL, state)), FIREBALL, "invalid_level");
    }

    private static TuningSpellAccess.GrantSnapshot collect(Set<ResourceLocation> learned,
                                                            PassiveSkill... skills) {
        return collect(learned, bonus -> PstGrantKnowledgeProvider.ConditionResult.MATCH, skills);
    }

    private static TuningSpellAccess.GrantSnapshot collect(Set<ResourceLocation> learned,
                                                            PstGrantKnowledgeProvider.ConditionEvaluator condition,
                                                            PassiveSkill... skills) {
        return PstGrantKnowledgeProvider.buildSnapshot(definitions(skills), learned, condition,
                id -> Optional.of(new PstGrantKnowledgeProvider.SpellMetadata(id, 1, 3, true)));
    }

    private static Map<ResourceLocation, PassiveSkill> definitions(PassiveSkill... skills) {
        Map<ResourceLocation, PassiveSkill> definitions = new HashMap<>();
        for (PassiveSkill skill : skills) {
            definitions.put(skill.getId(), skill);
        }
        return definitions;
    }

    private static PassiveSkill skill(String id, GrantSpellSkillBonus bonus) {
        PassiveSkill skill = new PassiveSkill(ResourceLocation.parse(id), 24,
                ResourceLocation.parse("skilltree:textures/icons/background/class.png"),
                ResourceLocation.parse("minecraft:textures/item/enchanted_book.png"),
                ResourceLocation.parse("skilltree:textures/tooltip/lesser.png"), false);
        skill.addSkillBonus(bonus);
        return skill;
    }

    private static void assertUnknown(TuningSpellAccess.GrantSnapshot snapshot,
                                      ResourceLocation spellId, String reason) {
        TuningSpellAccess.GrantKnowledge state = snapshot.spells().get(spellId);
        assertTrue(state != null, "managed ID must be present in the snapshot: " + spellId);
        assertEquals(TuningSpellAccess.GrantKnowledgeStatus.UNKNOWN, state.status());
        assertEquals(0, state.learnedBaseLevel());
        assertEquals(0, state.authorizedBaseLevel());
        assertEquals(reason, state.reason());
    }
}
