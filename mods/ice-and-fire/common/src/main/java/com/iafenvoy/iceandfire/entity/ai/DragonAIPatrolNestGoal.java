package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/**
 * Hiro ImmersiveAI:
 * The off-duty parent patrols/hunts within the loaded neighborhood of the nest.
 */
public class DragonAIPatrolNestGoal extends Goal {
    private final DragonBaseEntity dragon;
    private Vec3d target;
    private int cooldown;
    private int circleStep;

    public DragonAIPatrolNestGoal(DragonBaseEntity dragon) {
        this.dragon = dragon;
        this.setControls(EnumSet.of(Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (!this.dragon.canMove() || this.dragon.isTamed() || this.dragon.isBaby() || !this.dragon.hasImmersiveNest()) return false;
        if (HiroNestLifecycle.isGuardingParent(this.dragon)) return false;
        if (this.dragon.getTarget() != null || this.dragon.isSitting() || this.dragon.isSleeping()) return false;
        if (this.cooldown-- > 0) return false;
        this.target = this.nextPatrolPoint();
        return this.target != null;
    }

    @Override
    public boolean shouldContinue() {
        return this.dragon.canMove()
                && !this.dragon.isTamed()
                && this.dragon.hasImmersiveNest()
                && !HiroNestLifecycle.isGuardingParent(this.dragon)
                && this.dragon.getTarget() == null
                && this.target != null;
    }

    @Override
    public void start() {
        this.dragon.setFlying(true);
        this.dragon.setHovering(false);
        this.dragon.flightManager.setFlightTarget(this.target);
    }

    @Override
    public void tick() {
        if (this.target == null || this.dragon.squaredDistanceTo(this.target.x, this.target.y, this.target.z) < 196.0D) {
            this.target = this.nextPatrolPoint();
        }
        if (this.target != null) {
            this.dragon.setFlying(true);
            this.dragon.setHovering(false);
            this.dragon.flightManager.setFlightTarget(this.target);
        }
    }

    @Override
    public void stop() {
        this.cooldown = 20 + this.dragon.getRandom().nextInt(60);
    }

    private Vec3d nextPatrolPoint() {
        BlockPos nest = this.dragon.immersiveNestPos;
        if (nest == null) return null;
        int radius = 32 + this.dragon.getRandom().nextInt(25);
        this.circleStep += 40 + this.dragon.getRandom().nextInt(45);
        double angle = Math.toRadians(this.circleStep % 360);
        double x = nest.getX() + Math.cos(angle) * radius;
        double z = nest.getZ() + Math.sin(angle) * radius;
        double y = nest.getY() + 18 + this.dragon.getRandom().nextInt(13);
        if (!this.dragon.getWorld().isChunkLoaded(BlockPos.ofFloored(x, y, z))) return null;
        return new Vec3d(x + 0.5D, y, z + 0.5D);
    }
}
