package dev.shadowsoffire.apotheosis.data;

import dev.shadowsoffire.apotheosis.Apotheosis;
import dev.shadowsoffire.apotheosis.loot.AffixLootEntry;
import dev.shadowsoffire.apotheosis.loot.AffixLootRegistry;
import dev.shadowsoffire.apotheosis.loot.LootCategory;
import dev.shadowsoffire.apotheosis.tiers.TieredWeights;
import dev.shadowsoffire.apotheosis.tiers.WorldTier;
import dev.shadowsoffire.placebo.util.data.DynamicRegistryProvider;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.ArmorItem.Type;

public class AffixLootEntryProvider extends DynamicRegistryProvider<AffixLootEntry> {
   protected static final TieredWeights STONE = TieredWeights.onlyFor(WorldTier.HAVEN, 25, 0.0F);
   protected static final TieredWeights LEATHER = TieredWeights.onlyFor(WorldTier.HAVEN, 25, 0.0F);
   protected static final TieredWeights CHAIN = TieredWeights.builder().with(WorldTier.HAVEN, 10, 0.0F).with(WorldTier.FRONTIER, 10, 1.0F).build();
   protected static final TieredWeights GOLD = TieredWeights.builder()
      .with(WorldTier.HAVEN, 5, 0.0F)
      .with(WorldTier.FRONTIER, 10, 0.0F)
      .with(WorldTier.ASCENT, 5, 0.0F)
      .build();
   protected static final TieredWeights IRON = TieredWeights.builder()
      .with(WorldTier.FRONTIER, 25, 1.0F)
      .with(WorldTier.ASCENT, 10, 0.0F)
      .with(WorldTier.SUMMIT, 10, 0.0F)
      .build();
   protected static final TieredWeights DIAMOND = TieredWeights.builder()
      .with(WorldTier.ASCENT, 25, 0.0F)
      .with(WorldTier.SUMMIT, 25, 0.0F)
      .with(WorldTier.PINNACLE, 5, 0.0F)
      .build();
   protected static final TieredWeights NETHERITE = TieredWeights.builder().with(WorldTier.SUMMIT, 5, 1.0F).with(WorldTier.PINNACLE, 25, 2.0F).build();
   protected static final TieredWeights TRIDENT = TieredWeights.builder()
      .with(WorldTier.ASCENT, 5, 1.0F)
      .with(WorldTier.SUMMIT, 7, 1.0F)
      .with(WorldTier.PINNACLE, 7, 1.0F)
      .build();

   public AffixLootEntryProvider(PackOutput output, CompletableFuture<Provider> registries) {
      super(output, registries, AffixLootRegistry.INSTANCE);
   }

   public String getName() {
      return "Affix Loot Entries";
   }

   public void generate() {
      Map<Holder<ArmorMaterial>, TieredWeights> armorWeights = new HashMap<>();
      armorWeights.put(ArmorMaterials.LEATHER, LEATHER);
      armorWeights.put(ArmorMaterials.CHAIN, CHAIN);
      armorWeights.put(ArmorMaterials.GOLD, GOLD);
      armorWeights.put(ArmorMaterials.IRON, IRON);
      armorWeights.put(ArmorMaterials.DIAMOND, DIAMOND);
      armorWeights.put(ArmorMaterials.NETHERITE, NETHERITE);

      for (Item i : BuiltInRegistries.ITEM) {
         if ("minecraft".equals(BuiltInRegistries.ITEM.getKey(i).getNamespace())) {
            LootCategory cat = LootCategory.forItem(i.getDefaultInstance());
            if (!cat.isNone()) {
               if (i instanceof TieredItem t) {
                  Tier weights = t.getTier();
                  if (weights instanceof Tiers) {
                     Tiers tier = (Tiers)weights;
                     switch (tier) {
                        case STONE:
                           this.addEntry(new AffixLootEntry(STONE, new ItemStack(i)));
                           continue;
                        case GOLD:
                           this.addEntry(new AffixLootEntry(GOLD, new ItemStack(i)));
                           continue;
                        case IRON:
                           this.addEntry(new AffixLootEntry(IRON, new ItemStack(i)));
                           continue;
                        case DIAMOND:
                           this.addEntry(new AffixLootEntry(DIAMOND, new ItemStack(i)));
                           continue;
                        case NETHERITE:
                           this.addEntry(new AffixLootEntry(NETHERITE, new ItemStack(i)));
                        default:
                           continue;
                     }
                  }
               }

               if (i instanceof ArmorItem) {
                  ArmorItem a = (ArmorItem)i;
                  if (a.getType() != Type.BODY) {
                     TieredWeights weights = armorWeights.get(a.getMaterial());
                     if (weights != null) {
                        this.addEntry(new AffixLootEntry(weights, new ItemStack(i)));
                     }
                  }
               }
            }
         }
      }

      this.addEntry(new AffixLootEntry(TieredWeights.forAllTiers(5, 1.0F), new ItemStack(Items.SHEARS)));
      this.addEntry(new AffixLootEntry(TieredWeights.forAllTiers(15, 1.0F), new ItemStack(Items.BOW)));
      this.addEntry(new AffixLootEntry(TieredWeights.forAllTiers(10, 1.0F), new ItemStack(Items.CROSSBOW)));
      this.addEntry(new AffixLootEntry(TieredWeights.forAllTiers(10, 1.0F), new ItemStack(Items.SHIELD)));
      this.addEntry(new AffixLootEntry(TRIDENT, new ItemStack(Items.TRIDENT)));
      this.addEntry(new AffixLootEntry(TieredWeights.forAllTiers(2, 0.0F), new ItemStack(Items.TURTLE_HELMET)));
   }

   protected void addEntry(AffixLootEntry entry) {
      this.add(Apotheosis.loc(BuiltInRegistries.ITEM.getKey(entry.stack().getItem()).getPath()), entry);
   }
}
