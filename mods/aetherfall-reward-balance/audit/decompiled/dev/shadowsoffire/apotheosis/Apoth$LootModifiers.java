package dev.shadowsoffire.apotheosis;

import com.mojang.serialization.MapCodec;
import dev.shadowsoffire.apotheosis.loot.modifiers.AffixConvertLootModifier;
import dev.shadowsoffire.apotheosis.loot.modifiers.AffixHookLootModifier;
import dev.shadowsoffire.apotheosis.loot.modifiers.AffixLootModifier;
import dev.shadowsoffire.apotheosis.loot.modifiers.GemLootModifier;

public final class Apoth$LootModifiers {
   public static final MapCodec<GemLootModifier> GEMS = Apoth.R.lootModifier("gems", GemLootModifier.CODEC);
   public static final MapCodec<AffixLootModifier> AFFIX_LOOT = Apoth.R.lootModifier("affix_loot", AffixLootModifier.CODEC);
   public static final MapCodec<AffixConvertLootModifier> AFFIX_CONVERSION = Apoth.R.lootModifier("affix_conversion", AffixConvertLootModifier.CODEC);
   public static final MapCodec<AffixHookLootModifier> CODE_HOOK = Apoth.R.lootModifier("code_hook", AffixHookLootModifier.CODEC);

   private static void bootstrap() {
   }
}
