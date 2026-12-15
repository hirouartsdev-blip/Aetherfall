package dev.obscuria.aquamirae.common.item;

import dev.obscuria.aquamirae.common.block.StashBlock;
import dev.obscuria.fragmentum.api.registry.Deferred;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.LootParams.Builder;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

public class StashItem extends BlockItem {
   private final SoundEvent openSound;

   public StashItem(Deferred<? extends StashBlock> block, SoundEvent openSound, Properties properties) {
      super((Block)block.get(), properties);
      this.openSound = openSound;
   }

   public ResourceLocation getLootTableId(ItemStack stack) {
      return this.builtInRegistryHolder().key().location().withPrefix("stashes/");
   }

   public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.getItemInHand(hand);
      player.getCooldowns().addCooldown(this, 10);
      player.swing(hand);
      if (!level.isClientSide()) {
         level.playSound(null, player, this.openSound, SoundSource.PLAYERS, 1.0F, 1.0F);
         generateLoot(this.getLootTableId(stack), player, loot -> {
            if (!player.addItem(loot)) {
               player.drop(loot, true);
            }
         });
         if (!player.getAbilities().instabuild) {
            stack.shrink(1);
         }
      }

      return InteractionResultHolder.consume(stack);
   }

   public static void generateLoot(ResourceLocation lootTableId, Player player, Consumer<ItemStack> consumer) {
      if (player.level() instanceof ServerLevel serverLevel) {
         ResourceKey var7 = ResourceKey.create(Registries.LOOT_TABLE, lootTableId);
         LootTable lootTable = serverLevel.getServer().reloadableRegistries().getLootTable(var7);
         LootParams params = new Builder(serverLevel)
            .withParameter(LootContextParams.THIS_ENTITY, player)
            .withParameter(LootContextParams.ORIGIN, player.position())
            .create(LootContextParamSets.GIFT);
         lootTable.getRandomItems(params, consumer);
      }
   }
}
