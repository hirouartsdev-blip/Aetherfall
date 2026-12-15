package net.sweenus.simplyswords.mixin;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.loot.LootTable;
import net.sweenus.simplyswords.loot.PityLootContext;
import net.sweenus.simplyswords.loot.PityLootManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({RandomizableContainer.class})
public interface LootableInventoryMixin {
   @Inject(
      method = {"unpackLootTable(Lnet/minecraft/world/entity/player/Player;)V"},
      at = {@At("HEAD")}
   )
   private void simplyswords$captureLootTable(Player player, CallbackInfo ci) {
      RandomizableContainer inventory = (RandomizableContainer)this;
      PityLootContext.capture(inventory.getLootTable());
   }

   @Inject(
      method = {"unpackLootTable(Lnet/minecraft/world/entity/player/Player;)V"},
      at = {@At("RETURN")}
   )
   private void simplyswords$applyPityLoot(Player player, CallbackInfo ci) {
      RandomizableContainer inventory = (RandomizableContainer)this;
      ResourceKey<LootTable> table = PityLootContext.take();
      if (table != null) {
         PityLootManager.applyGeneratedContainerLoot(inventory, table, player, inventory.getBlockPos(), inventory.getLevel());
      }
   }
}
