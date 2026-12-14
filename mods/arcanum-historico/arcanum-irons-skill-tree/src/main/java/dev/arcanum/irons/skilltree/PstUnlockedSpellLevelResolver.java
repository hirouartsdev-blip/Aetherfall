package dev.arcanum.irons.skilltree;

import daripher.skilltree.capability.skill.PlayerSkillsProvider;
import daripher.skilltree.compat.ironsspellbooks.skill.bonus.GrantSpellSkillBonus;
import daripher.skilltree.data.reloader.SkillsReloader;
import daripher.skilltree.skill.PassiveSkill;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.OptionalInt;
import java.util.function.Function;
import java.util.function.Predicate;

/** Projects the current player's learned PST nodes into the existing server unlock hook. */
public final class PstUnlockedSpellLevelResolver {
    /** Server datapack metadata, carried by PST's tag serializer; no extra player store. */
    static final String UNLOCK_TAG = "arcanum:spell_unlock=";

    public static OptionalInt resolve(ServerPlayer player, ResourceLocation spellId) {
        if (player == null || spellId == null || player.isRemoved() || player.isDeadOrDying()) {
            return OptionalInt.empty();
        }
        try {
            var spell = SpellRegistry.REGISTRY.getOptional(spellId).orElse(null);
            if (spell == null || !PlayerSkillsProvider.hasSkills(player)) return OptionalInt.empty();
            var learned = PlayerSkillsProvider.get(player).getPlayerSkills();
            return resolveLearned(learned, SkillsReloader::getSkillById, spellId,
                    new SpellInfo(spell.getSpellResource(), spell.getMinLevel(), spell.getMaxLevel(), spell.isEnabled()),
                    skill -> skill.getRequirements().stream().allMatch(requirement -> requirement.test(player)),
                    bonus -> bonus.getPlayerCondition() != null && bonus.getPlayerCondition().test(player));
        } catch (RuntimeException unavailablePlayerOrRegistry) {
            return OptionalInt.empty();
        }
    }

    /** Tests use real PST learning/NBT with a controlled live registry and conditions. */
    static OptionalInt resolveLearned(Collection<PassiveSkill> learned,
                                     Function<ResourceLocation, PassiveSkill> currentDefinition,
                                     ResourceLocation requestedId, SpellInfo spell,
                                     Predicate<PassiveSkill> nodeCondition,
                                     Predicate<GrantSpellSkillBonus> bonusCondition) {
        if (learned == null || requestedId == null || spell == null || !spell.enabled()
                || !requestedId.equals(spell.id()) || spell.minimum() < 1 || spell.maximum() < spell.minimum()) {
            return OptionalInt.empty();
        }
        int highest = 0;
        for (PassiveSkill saved : learned) {
            if (saved == null || saved.getId() == null) continue;
            PassiveSkill current = currentDefinition.apply(saved.getId());
            if (current == null || current.isInvalid() || !saved.getId().equals(current.getId())) continue;
            int taggedLevel = 0;
            for (String tag : current.getTags()) {
                taggedLevel = Math.max(taggedLevel, tagLevel(tag, requestedId, spell.minimum(), spell.maximum()));
            }
            if (taggedLevel > 0 && safelyTest(nodeCondition, current)) highest = Math.max(highest, taggedLevel);

            // Compatibility with explicit PST bonuses; never consult equipment/effect bonuses,
            // spell-selection state, pst_fake_slot, or a client's proposed spell level.
            for (var rawBonus : current.getBonuses()) {
                if (!(rawBonus instanceof GrantSpellSkillBonus grant) || !safelyTest(bonusCondition, grant)) continue;
                try {
                    SpellData data = grant.getSpellData();
                    if (data != null && data.getSpell() != null
                            && requestedId.equals(data.getSpell().getSpellResource())
                            && data.getLevel() >= spell.minimum() && data.getLevel() <= spell.maximum()) {
                        highest = Math.max(highest, data.getLevel());
                    }
                } catch (RuntimeException invalidGrant) {
                    // An invalid grant cannot authorize a cast.
                }
            }
        }
        return highest == 0 ? OptionalInt.empty() : OptionalInt.of(highest);
    }

    private static int tagLevel(String tag, ResourceLocation requestedId, int minimum, int maximum) {
        if (tag == null || !tag.startsWith(UNLOCK_TAG)) return 0;
        String grant = tag.substring(UNLOCK_TAG.length());
        int separator = grant.lastIndexOf('@');
        if (separator < 1) return 0;
        try {
            ResourceLocation id = ResourceLocation.parse(grant.substring(0, separator));
            int level = Integer.parseInt(grant.substring(separator + 1));
            return requestedId.equals(id) && level >= minimum && level <= maximum ? level : 0;
        } catch (RuntimeException invalidTag) {
            return 0;
        }
    }

    private static <T> boolean safelyTest(Predicate<T> predicate, T value) {
        try { return predicate.test(value); }
        catch (RuntimeException invalidCondition) { return false; }
    }

    record SpellInfo(ResourceLocation id, int minimum, int maximum, boolean enabled) {}

    private PstUnlockedSpellLevelResolver() {}
}
