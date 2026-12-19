package com.mrcrayfish.goblintraders.entity.ai.goal;

import com.mrcrayfish.goblintraders.entity.AbstractGoblinEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.Goal.Flag;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class FirePanicGoal extends Goal {
   private static final int HORIZONTAL_SEARCH_RANGE = 5;
   private static final int VERTICAL_SEARCH_RANGE = 2;
   private final AbstractGoblinEntity goblin;
   private final double speedModifier;
   private double randPosX;
   private double randPosY;
   private double randPosZ;

   public FirePanicGoal(AbstractGoblinEntity goblin, double speedModifier) {
      this.goblin = goblin;
      this.speedModifier = speedModifier;
      this.setFlags(EnumSet.of(Flag.MOVE));
   }

   public boolean canUse() {
      if (this.goblin.isOnFire() && !this.goblin.isStunned()) {
         BlockPos blockpos = this.findClosestWaterPos();
         if (blockpos == null) {
            return this.findRandomPosition();
         } else {
            this.randPosX = (double)blockpos.getX();
            this.randPosY = (double)blockpos.getY();
            this.randPosZ = (double)blockpos.getZ();
            return true;
         }
      } else {
         return false;
      }
   }

   public void start() {
      this.goblin.getNavigation().moveTo(this.randPosX, this.randPosY, this.randPosZ, this.speedModifier);
   }

   public boolean canContinueToUse() {
      return !this.goblin.getNavigation().isDone();
   }

   private boolean findRandomPosition() {
      Vec3 randomPos = DefaultRandomPos.getPos(this.goblin, 5, 4);
      if (randomPos == null) {
         return false;
      } else {
         this.randPosX = randomPos.x;
         this.randPosY = randomPos.y;
         this.randPosZ = randomPos.z;
         return true;
      }
   }

   @Nullable
   private BlockPos findClosestWaterPos() {
      Level level = this.goblin.level();
      BlockPos entityPos = this.goblin.blockPosition();
      return (BlockPos)BlockPos.findClosestMatch(entityPos, 5, 2, pos -> level.getFluidState(pos).is(FluidTags.WATER)).orElse(null);
   }
}
