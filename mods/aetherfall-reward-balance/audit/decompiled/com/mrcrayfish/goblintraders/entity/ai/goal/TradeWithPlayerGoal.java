package com.mrcrayfish.goblintraders.entity.ai.goal;

import com.mrcrayfish.goblintraders.entity.AbstractGoblinEntity;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.Goal.Flag;
import net.minecraft.world.entity.player.Player;

public class TradeWithPlayerGoal extends Goal {
   private AbstractGoblinEntity entity;

   public TradeWithPlayerGoal(AbstractGoblinEntity entity) {
      this.entity = entity;
      this.setFlags(EnumSet.of(Flag.JUMP, Flag.MOVE));
   }

   public boolean canUse() {
      if (!this.entity.isAlive()) {
         return false;
      } else if (this.entity.isInWater()) {
         return false;
      } else if (!this.entity.onGround()) {
         return false;
      } else if (this.entity.hurtMarked) {
         return false;
      } else {
         Player player = this.entity.getTradingPlayer();
         if (player == null) {
            return false;
         } else {
            return this.entity.distanceToSqr(player) > 16.0 ? false : player.containerMenu != null;
         }
      }
   }

   public void start() {
      this.entity.getNavigation().stop();
   }

   public void stop() {
      this.entity.setTradingPlayer(null);
   }
}
