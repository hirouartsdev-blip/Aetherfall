package com.mrcrayfish.goblintraders.entity.ai.goal;

import com.mrcrayfish.goblintraders.entity.AbstractGoblinEntity;
import java.util.EnumSet;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.UseItemGoal;
import net.minecraft.world.entity.ai.goal.Goal.Flag;

public class EatFavouriteFoodGoal extends UseItemGoal<AbstractGoblinEntity> {
   public EatFavouriteFoodGoal(AbstractGoblinEntity goblin) {
      super(
         goblin,
         goblin.getFavouriteFood().copy(),
         SoundEvents.PLAYER_BURP,
         e -> e.getItemBySlot(EquipmentSlot.MAINHAND).is(goblin.getFavouriteFood().getItem())
               ? e.getRandom().nextInt(40) == 0 && !e.isStunned()
               : e.getHealth() < e.getMaxHealth() && e.getRandom().nextInt(100) == 0 && !e.isStunned()
      );
      this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
   }
}
