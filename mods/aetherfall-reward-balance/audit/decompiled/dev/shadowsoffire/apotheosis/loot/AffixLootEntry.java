package dev.shadowsoffire.apotheosis.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.shadowsoffire.apotheosis.tiers.Constraints;
import dev.shadowsoffire.apotheosis.tiers.TieredWeights;
import dev.shadowsoffire.apotheosis.tiers.Constraints.Constrained;
import dev.shadowsoffire.apotheosis.tiers.TieredWeights.Weighted;
import dev.shadowsoffire.placebo.codec.CodecProvider;
import dev.shadowsoffire.placebo.codec.PlaceboCodecs;
import java.util.Set;
import net.minecraft.world.item.ItemStack;

public record AffixLootEntry(TieredWeights weights, Constraints constraints, ItemStack stack, Set<LootRarity> rarities)
   implements CodecProvider<AffixLootEntry>,
   Weighted,
   Constrained {
   public static final Codec<AffixLootEntry> CODEC = RecordCodecBuilder.create(
      inst -> inst.group(
               TieredWeights.CODEC.fieldOf("weights").forGetter(Weighted::weights),
               Constraints.CODEC.optionalFieldOf("constraints", Constraints.EMPTY).forGetter(Constrained::constraints),
               ItemStack.CODEC.fieldOf("stack").forGetter(AffixLootEntry::stack),
               PlaceboCodecs.setOf(LootRarity.CODEC).optionalFieldOf("rarities", Set.of()).forGetter(AffixLootEntry::rarities)
            )
            .apply(inst, AffixLootEntry::new)
   );

   public AffixLootEntry(TieredWeights weights, ItemStack stack) {
      this(weights, Constraints.EMPTY, stack, Set.of());
   }

   public LootCategory getType() {
      return LootCategory.forItem(this.stack);
   }

   public Codec<? extends AffixLootEntry> getCodec() {
      return CODEC;
   }

   public ItemStack stack() {
      return this.stack.copy();
   }
}
