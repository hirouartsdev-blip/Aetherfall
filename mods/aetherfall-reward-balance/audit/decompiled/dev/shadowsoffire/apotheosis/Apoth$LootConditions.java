package dev.shadowsoffire.apotheosis;

import dev.shadowsoffire.apotheosis.loot.conditions.KilledByRealPlayerCondition;
import dev.shadowsoffire.apotheosis.loot.conditions.MatchesBlockCondition;
import dev.shadowsoffire.apotheosis.loot.conditions.WorldTierCondition;
import dev.shadowsoffire.apotheosis.util.LootPatternMatcher;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;

public final class Apoth$LootConditions {
   public static final LootItemConditionType MATCHES_BLOCK = Apoth.R.lootCondition("matches_block", MatchesBlockCondition.CODEC);
   public static final LootItemConditionType KILLED_BY_REAL_PLAYER = Apoth.R.lootCondition("killed_by_real_player", KilledByRealPlayerCondition.CODEC);
   public static final LootItemConditionType HAS_WORLD_TIER = Apoth.R.lootCondition("has_world_tier", WorldTierCondition.CODEC);
   public static final LootItemConditionType LOOT_TABLE_PATTERN_MATCHER = Apoth.R.lootCondition("loot_table_pattern_matcher", LootPatternMatcher.CODEC);

   private static void bootstrap() {
   }
}
