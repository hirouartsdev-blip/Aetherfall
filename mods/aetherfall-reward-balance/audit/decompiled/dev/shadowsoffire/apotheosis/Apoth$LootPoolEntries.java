package dev.shadowsoffire.apotheosis;

import dev.shadowsoffire.apotheosis.loot.entry.AffixLootPoolEntry;
import dev.shadowsoffire.apotheosis.loot.entry.GemLootPoolEntry;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryType;

public final class Apoth$LootPoolEntries {
   public static final LootPoolEntryType RANDOM_AFFIX_ITEM = Apoth.R.lootPoolEntry("random_affix_item", AffixLootPoolEntry.TYPE);
   public static final LootPoolEntryType RANDOM_GEM = Apoth.R.lootPoolEntry("random_gem", GemLootPoolEntry.TYPE);

   private static void bootstrap() {
   }
}
