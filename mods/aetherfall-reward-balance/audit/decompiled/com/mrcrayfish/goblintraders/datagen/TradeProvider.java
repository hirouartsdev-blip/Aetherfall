package com.mrcrayfish.goblintraders.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.mrcrayfish.goblintraders.trades.TradeRarity;
import com.mrcrayfish.goblintraders.trades.type.BaseTrade;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.data.PackOutput.PathProvider;
import net.minecraft.data.PackOutput.Target;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

public abstract class TradeProvider implements DataProvider {
   private final PathProvider pathProvider;
   private final CompletableFuture<Provider> lookupProvider;
   private final Map<EntityType<?>, EnumMap<TradeRarity, List<BaseTrade>>> trades = new HashMap<>();

   protected TradeProvider(PackOutput output, CompletableFuture<Provider> lookupProvider) {
      this.pathProvider = output.createPathProvider(Target.DATA_PACK, "goblin_trades");
      this.lookupProvider = lookupProvider;
   }

   protected abstract void registerTrades(Provider var1);

   protected final void addTrade(EntityType<?> type, TradeRarity rarity, BaseTrade trade) {
      this.trades.putIfAbsent(type, new EnumMap<>(TradeRarity.class));
      this.trades.get(type).putIfAbsent(rarity, new ArrayList<>());
      this.trades.get(type).get(rarity).add(trade);
   }

   public CompletableFuture<?> run(CachedOutput output) {
      return this.lookupProvider.thenCompose(provider -> {
         this.trades.clear();
         this.registerTrades(provider);
         return CompletableFuture.allOf(this.trades.entrySet().stream().map(e1 -> {
            EntityType<?> type = e1.getKey();
            return CompletableFuture.allOf(e1.getValue().entrySet().stream().map(e2 -> {
               JsonObject object = new JsonObject();
               object.addProperty("replace", false);
               JsonArray tradeArray = new JsonArray();
               e2.getValue().forEach(trade -> BaseTrade.CODEC.encodeStart(JsonOps.INSTANCE, trade).result().ifPresent(tradeArray::add));
               object.add("trades", tradeArray);
               ResourceLocation id = EntityType.getKey(type);
               Path path = this.pathProvider.json(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "/" + e2.getKey().getKey()));
               return DataProvider.saveStable(output, object, path);
            }).toArray(CompletableFuture[]::new));
         }).toArray(CompletableFuture[]::new));
      });
   }

   public String getName() {
      return "Trades: goblintraders";
   }
}
