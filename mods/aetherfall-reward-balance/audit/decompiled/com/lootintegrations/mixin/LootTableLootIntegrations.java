package com.lootintegrations.mixin;

import com.lootintegrations.loot.LootModifierManager;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
   value = {LootTable.class},
   priority = 200
)
public class LootTableLootIntegrations {
   @Inject(
      method = {"getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"},
      at = {@At("RETURN")}
   )
   public void on(LootContext context, CallbackInfoReturnable<List<ItemStack>> cir) {
      LootModifierManager.applyTo(context, (List<ItemStack>)cir.getReturnValue(), (LootTable)this);
   }
}
