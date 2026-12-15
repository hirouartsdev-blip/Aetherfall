package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/**
 * Hiro ImmersiveAI:
 * One parent remains close to the clutch; parents trade this role periodically.
 */
public class DragonAIGuardNestGoal extends Goal {
    private final DragonBaseEntity dragon;
    private Vec3d target;
    private int cooldown;

    public DragonAIGuardNestGoal(DragonBaseEntity dragon) {
        this.dragon = dragon;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (!this.dragon.canMove() || this.dragon.isTamed() || this.dragon.isBaby() || !this.dragon.hasImmersiveNest()) return false;
        if (!HiroNestLifecycle.isGuardingParent(this.dragon)) return false;
        if (this.dragon.getTarget() != null || this.dragon.isSitting() || this.dragon.isSleeping()) return false;
        if (this.cooldown-- > 0 && this.dragon.isInsideImmersiveNestZone(this.dragon, 26.0D)) return false;
        this.target = this.nextGuardPoint();
        return this.target != null;
    }

    @Override
    public boolean shouldContinue() {
        return this.dragon.canMove()
                && !this.dragon.isTamed()
                && this.dragon.hasImmersiveNest()
                && HiroNestLifecycle.isGuardingParent(this.dragon)
                && this.dragon.getTarget() == null
                && this.target != null
                && this.dragon.squaredDistanceTo(this.target.x, this.target.y, this.target.z) > 9.0D;
    }

    @Override
    public void start() {
        this.moveToTarget();
    }

    @Override
    public void tick() {
        BlockPos nest = this.dragon.immersiveNestPos;
        if (nest != null) this.dragon.getLookControl().lookAt(nest.getX() + 0.5D, nest.getY() + 1.0D, nest.getZ() + 0.5D);
        if (this.target == null || this.dragon.squaredDistanceTo(this.target.x, this.target.y, this.target.z) < 16.0D) {
            this.target = this.nextGuardPoint();
        }
        this.moveToTarget();
    }

    @Override
    public void stop() {
        this.cooldown = 60 + this.dragon.getRandom().nextInt(100);
    }

    private void moveToTarget() {
        if (this.target == null) return;
        if (this.dragon.squaredDistanceTo(this.target.x, this.target.y, this.target.z) > 900.0D || this.target.y > this.dragon.getY() + 8) {
            this.dragon.setFlying(true);
            this.dragon.setHovering(false);
            this.dragon.flightManager.setFlightTarget(this.target);
        } else {
            this.dragon.setFlying(false);
            this.dragon.setHovering(false);
            this.dragon.getNavigation().startMovingTo(this.target.x, this.target.y, this.target.z, 1.0D);
        }
    }

    private Vec3d nextGuardPoint() {
        BlockPos nest = this.dragon.immersiveNestPos;
        if (nest == null) return null;
        int radius = 8 + this.dragon.getRandom().nextInt(16);
        double angle = this.dragon.getRandom().nextDouble() * Math.PI * 2.0D;
        double x = nest.getX() + Math.cos(angle) * radius;
        double z = nest.getZ() + Math.sin(angle) * radius;
        double y = nest.getY() + 1.0D;
        if (!this.dragon.getWorld().isChunkLoaded(BlockPos.ofFloored(x, y, z))) return null;
        return new Vec3d(x + 0.5D, y, z + 0.5D);
    }
}
