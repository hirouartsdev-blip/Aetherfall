package dev.shadowsoffire.apotheosis.loot;

import com.google.common.base.Preconditions;
import dev.shadowsoffire.apotheosis.Apotheosis;
import dev.shadowsoffire.apotheosis.tiers.Constraints;
import dev.shadowsoffire.apotheosis.tiers.GenContext;
import dev.shadowsoffire.apotheosis.tiers.TieredDynamicRegistry;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public class AffixLootRegistry extends TieredDynamicRegistry<AffixLootEntry> {
   public static final AffixLootRegistry INSTANCE = new AffixLootRegistry();

   private AffixLootRegistry() {
      super(Apotheosis.LOGGER, "affix_loot_entries", false, false);
   }

   protected void registerBuiltinCodecs() {
      this.registerDefaultCodec(Apotheosis.loc("affix_loot_entry"), AffixLootEntry.CODEC);
   }

   protected void validateItem(ResourceLocation key, AffixLootEntry item) {
      super.validateItem(key, item);
      Preconditions.checkArgument(!item.getType().isNone(), "Items without a valid loot category are not permitted.");
   }

   @Nullable
   public AffixLootEntry getRandomItem(GenContext ctx) {
      return (AffixLootEntry)this.getRandomItem(ctx, new Predicate[]{Constraints.eval(ctx)});
   }
}
