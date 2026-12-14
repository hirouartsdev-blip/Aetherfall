package dev.shadowsoffire.apotheosis;

import com.google.common.base.Predicates;
import dev.shadowsoffire.apotheosis.Apoth.BuiltInRegs;
import dev.shadowsoffire.apotheosis.loot.LootCategory;
import dev.shadowsoffire.apothic_attributes.api.ALObjects.EquipmentSlotGroups;
import dev.shadowsoffire.apothic_attributes.modifiers.EntitySlotGroup;
import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.neoforged.neoforge.common.ItemAbilities;

public final class Apoth$LootCategories {
   public static final LootCategory BOW = register("bow", s -> s.getItem() instanceof BowItem || s.getItem() instanceof CrossbowItem, EquipmentSlotGroups.HAND);
   public static final LootCategory BREAKER = register(
      "breaker", s -> s.canPerformAction(ItemAbilities.PICKAXE_DIG) || s.canPerformAction(ItemAbilities.SHOVEL_DIG), EquipmentSlotGroups.MAINHAND
   );
   public static final LootCategory HELMET = register("helmet", armorSlot(EquipmentSlot.HEAD), EquipmentSlotGroups.HEAD);
   public static final LootCategory CHESTPLATE = register("chestplate", armorSlot(EquipmentSlot.CHEST), EquipmentSlotGroups.CHEST);
   public static final LootCategory LEGGINGS = register("leggings", armorSlot(EquipmentSlot.LEGS), EquipmentSlotGroups.LEGS);
   public static final LootCategory BOOTS = register("boots", armorSlot(EquipmentSlot.FEET), EquipmentSlotGroups.FEET);
   public static final LootCategory SHIELD = register("shield", s -> s.canPerformAction(ItemAbilities.SHIELD_BLOCK), EquipmentSlotGroups.HAND);
   public static final LootCategory TRIDENT = register("trident", s -> s.getItem() instanceof TridentItem, EquipmentSlotGroups.MAINHAND);
   public static final LootCategory MELEE_WEAPON = register(
      "melee_weapon",
      s -> s.canPerformAction(ItemAbilities.SWORD_DIG) || getDefaultModifiers(s).compute(1.0, EquipmentSlot.MAINHAND) > 1.0,
      EquipmentSlotGroups.MAINHAND,
      2000
   );
   public static final LootCategory SHEARS = register("shears", s -> s.canPerformAction(ItemAbilities.SHEARS_DIG), EquipmentSlotGroups.MAINHAND, 2500);
   public static final LootCategory NONE = register("none", Predicates.alwaysFalse(), EquipmentSlotGroups.ANY, Integer.MAX_VALUE);

   private static LootCategory register(String path, Predicate<ItemStack> filter, EntitySlotGroup slots, int priority) {
      return (LootCategory)Apoth.R.custom(path, BuiltInRegs.LOOT_CATEGORY.key(), new LootCategory(filter, slots, priority));
   }

   private static LootCategory register(String path, Predicate<ItemStack> filter, EntitySlotGroup slots) {
      return register(path, filter, slots, 1000);
   }

   private static Predicate<ItemStack> armorSlot(EquipmentSlot slot) {
      return stack -> {
         if (stack.is(Items.CARVED_PUMPKIN)) {
            return false;
         } else {
            if (stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof AbstractSkullBlock) {
               return false;
            }

            EquipmentSlot itemSlot = stack.getEquipmentSlot();
            if (itemSlot == null) {
               Equipable equipable = Equipable.get(stack);
               if (equipable != null) {
                  itemSlot = equipable.getEquipmentSlot();
               }
            }

            return itemSlot == slot;
         }
      };
   }

   private static ItemAttributeModifiers getDefaultModifiers(ItemStack stack) {
      return (ItemAttributeModifiers)stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, stack.getItem().getDefaultAttributeModifiers(stack));
   }

   private static void bootstrap() {
   }
}
