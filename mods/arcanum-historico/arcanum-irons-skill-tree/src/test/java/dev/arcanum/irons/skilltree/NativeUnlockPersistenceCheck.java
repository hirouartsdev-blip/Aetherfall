package dev.arcanum.irons.skilltree;

import com.google.gson.JsonParser;
import daripher.skilltree.capability.skill.PlayerSkills;
import daripher.skilltree.data.reloader.SkillsReloader;
import daripher.skilltree.skill.PassiveSkill;
import dev.arcanum.irons.tuning.TuningSpellAccess;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.OptionalInt;
import java.util.function.Predicate;

/** No client/world launch. Uses the actual PST learning and NBT persistence classes. */
public final class NativeUnlockPersistenceCheck {
    private static final ResourceLocation FIREBALL = ResourceLocation.parse("irons_spellbooks:fireball");
    private static int checks;

    public static void main(String[] args) throws Exception {
        PassiveSkill one = readNode(Path.of(args[0]), 1);
        PassiveSkill two = readNode(Path.of(args[0]), 2);
        Map<ResourceLocation, PassiveSkill> definitions = SkillsReloader.getSkills();
        definitions.clear();
        definitions.put(one.getId(), one);
        definitions.put(two.getId(), two);
        PassiveSkill oldSavedNode = readNode(Path.of(args[0]), 1);
        oldSavedNode.getTags().removeIf(tag -> tag.startsWith(PstUnlockedSpellLevelResolver.UNLOCK_TAG));
        PlayerSkills existingProgress = new PlayerSkills();
        check(existingProgress.grantSkill(oldSavedNode), "existing learned ID retained");
        equal(OptionalInt.of(1), resolve(existingProgress, skill -> true, 5, true), "existing learning gains the current definition without migration");
        PlayerSkills player = new PlayerSkills();
        player.setSkillPoints(3);
        equal(OptionalInt.empty(), resolve(player, skill -> true, 5, true), "unlearned node is not a grant");
        check(player.learnSkill(one), "learn existing node");
        equal(2, player.getSkillPoints(), "native learning costs one point");
        check(!player.learnSkill(one), "duplicate learning rejected");
        equal(2, player.getSkillPoints(), "duplicate does not spend a point");
        equal(OptionalInt.of(1), resolve(player, skill -> true, 5, true), "learned level one");
        var saved = player.serializeNBT(null);
        var version = saved.getUUID("TreeVersion");
        PlayerSkills reconnected = new PlayerSkills();
        reconnected.deserializeNBT(null, saved);
        equal(2, reconnected.getSkillPoints(), "points survive reconnect NBT");
        check(!reconnected.isTreeReset(), "no tree reset on reconnect");
        equal(version, reconnected.serializeNBT(null).getUUID("TreeVersion"), "TreeVersion unchanged");
        equal(saved, reconnected.serializeNBT(null), "exact player NBT round trip");
        equal(OptionalInt.of(1), resolve(reconnected, skill -> true, 5, true), "grant survives reconnect NBT");
        equal(OptionalInt.empty(), resolve(new PlayerSkills(), skill -> true, 5, true), "other player learns nothing");
        check(reconnected.learnSkill(two), "learn second existing node");
        equal(OptionalInt.of(2), resolve(reconnected, skill -> true, 5, true), "levels use maximum, not sum");
        equal(OptionalInt.empty(), resolve(reconnected, skill -> false, 5, true), "mana condition false denies");
        equal(OptionalInt.empty(), resolve(reconnected, skill -> { throw new IllegalStateException(); }, 5, true), "condition error denies");
        equal(OptionalInt.of(2), resolve(reconnected, skill -> true, 5, true), "condition recovery needs no new learning");
        equal(OptionalInt.empty(), resolve(reconnected, skill -> true, 5, false), "disabled registry spell denies");
        equal(OptionalInt.of(1), resolve(reconnected, skill -> true, 1, true), "live level cap rejects invalid level two");
        equal(OptionalInt.empty(), PstUnlockedSpellLevelResolver.resolveLearned(reconnected.getPlayerSkills(), definitions::get,
                ResourceLocation.parse("arcanum:fireball"), new PstUnlockedSpellLevelResolver.SpellInfo(ResourceLocation.parse("arcanum:fireball"), 1, 5, true),
                skill -> true, bonus -> true), "native ID is not aliased to Arcanum ID");
        var beforeRead = reconnected.serializeNBT(null);
        PassiveSkill replacementOne = readNode(Path.of(args[0]), 1);
        PassiveSkill replacementTwo = readNode(Path.of(args[0]), 2);
        replacementOne.getTags().removeIf(tag -> tag.startsWith(PstUnlockedSpellLevelResolver.UNLOCK_TAG));
        replacementTwo.getTags().removeIf(tag -> tag.startsWith(PstUnlockedSpellLevelResolver.UNLOCK_TAG));
        definitions.put(one.getId(), replacementOne);
        definitions.put(two.getId(), replacementTwo);
        equal(OptionalInt.empty(), resolve(reconnected, skill -> true, 5, true), "stale learned objects cannot grant after datapack removal");
        replacementOne.getTags().add("arcanum:spell_unlock=INVALID ID@2");
        replacementTwo.getTags().add("arcanum:spell_unlock=irons_spellbooks:fireball@999999999999");
        equal(OptionalInt.empty(), resolve(reconnected, skill -> true, 5, true), "malformed grants fail closed");
        equal(beforeRead, reconnected.serializeNBT(null), "resolver never mutates player progression");
        TuningSpellAccess.registerUnlockedLevelResolver(PstUnlockedSpellLevelResolver::resolve);
        check(PstUnlockedSpellLevelResolver.resolve(null, FIREBALL).isEmpty(), "current staging hook compiles and null player denies");
        System.out.println("PASS " + checks + " checks: actual PST learn/NBT reconnect, player isolation, canonical definitions, conditions, levels, bootstrap API; no game launched.");
    }

    private static OptionalInt resolve(PlayerSkills player, Predicate<PassiveSkill> condition, int max, boolean enabled) {
        return PstUnlockedSpellLevelResolver.resolveLearned(player.getPlayerSkills(), SkillsReloader::getSkillById,
                FIREBALL, new PstUnlockedSpellLevelResolver.SpellInfo(FIREBALL, 1, max, enabled), condition, bonus -> true);
    }

    private static PassiveSkill readNode(Path directory, int level) throws Exception {
        var json = JsonParser.parseString(Files.readString(directory.resolve("school_fire_discovery_" + level + ".json"))).getAsJsonObject();
        var skill = new PassiveSkill(ResourceLocation.parse(json.get("id").getAsString()), json.get("buttonSize").getAsInt(),
                ResourceLocation.parse(json.get("backgroundTexture").getAsString()),
                ResourceLocation.parse(json.get("iconTexture").getAsString()),
                ResourceLocation.parse(json.get("borderTexture").getAsString()), false);
        json.getAsJsonArray("tags").forEach(tag -> skill.getTags().add(tag.getAsString()));
        return skill;
    }

    private static void equal(Object expected, Object actual, String label) {
        check(expected.equals(actual), label + " expected=" + expected + " actual=" + actual);
    }
    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }
}
