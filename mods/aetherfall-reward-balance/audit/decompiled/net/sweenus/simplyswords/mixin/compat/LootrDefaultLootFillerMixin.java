package net.sweenus.simplyswords.mixin.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.sweenus.simplyswords.loot.PityLootManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(
   targets = {"noobanidus/mods/lootr/common/api/data/DefaultLootFiller"},
   remap = false
)
public abstract class LootrDefaultLootFillerMixin {
   @Inject(
      method = {"performFill"},
      at = {@At("RETURN")},
      remap = false,
      require = 0
   )
   private static void simplyswords$applyPityLoot(
      @Coerce Object provider,
      Player player,
      ResourceKey<LootTable> lootTableKey,
      LootTable lootTable,
      Container inventory,
      LootParams parameters,
      long seed,
      CallbackInfo ci
   ) {
      Vec3 origin = (Vec3)parameters.getParamOrNull(LootContextParams.ORIGIN);
      if (origin != null) {
         PityLootManager.applyGeneratedContainerLoot(inventory, lootTableKey, player, BlockPos.containing(origin), parameters.getLevel());
      }
   }
}
