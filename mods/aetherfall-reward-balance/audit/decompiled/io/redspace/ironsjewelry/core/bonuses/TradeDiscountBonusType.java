package io.redspace.ironsjewelry.core.bonuses;

import io.redspace.ironsjewelry.core.data.BonusInstance;
import io.redspace.ironsjewelry.core.parameters.IBonusParameterType;
import io.redspace.ironsjewelry.registry.ParameterTypeRegistry;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public class TradeDiscountBonusType extends BonusType {
   public IBonusParameterType<?> getParameterType() {
      return (IBonusParameterType<?>)ParameterTypeRegistry.EMPTY.get();
   }

   public List<Component> getTooltipDescription(BonusInstance bonus) {
      int itemDiscount = this.getItemDiscount(bonus.quality());
      String desc = this.getDescriptionId() + (itemDiscount == 1 ? ".description.singular" : ".description");
      return List.of(Component.literal(" ").append(Component.translatable(desc, new Object[]{itemDiscount}).withStyle(ChatFormatting.YELLOW)));
   }

   public int getItemDiscount(double quality) {
      return 1 + Math.max(0, Mth.floor(quality - 1.0));
   }
}
