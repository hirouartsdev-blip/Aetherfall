package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.entity.util.IFlyingMount;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.FlyingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/**
 * Hiro ImmersiveAI:
 * Lets wild dragons actually chase airborne targets instead of dropping to ground pathing.
 */
public class DragonAIAerialPursuitGoal extends Goal {
    private final DragonBaseEntity dragon;
    private int attackCooldown;
    private int retargetCooldown;

    public DragonAIAerialPursuitGoal(DragonBaseEntity dragon) {
        this.dragon = dragon;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        LivingEntity target = this.dragon.getTarget();
        if (target == null || !target.isAlive()) return false;
        if (!this.dragon.canMove() || this.dragon.isSitting() || this.dragon.isSleeping()) return false;
        if (target instanceof PlayerEntity player && (player.isCreative() || player.isSpectator())) return false;

        return this.dragon.isFlying()
                || this.dragon.isHovering()
                || this.isAirborneTarget(target)
                || target.getY() > this.dragon.getY() + 7.0D
                || this.dragon.squaredDistanceTo(target) > 42.0D * 42.0D;
    }

    @Override
    public boolean shouldContinue() {
        LivingEntity target = this.dragon.getTarget();
        if (target == null || !target.isAlive()) return false;
        if (!this.dragon.canMove() || this.dragon.isSitting() || this.dragon.isSleeping()) return false;
        if (target instanceof PlayerEntity player && (player.isCreative() || player.isSpectator())) return false;
        return this.dragon.squaredDistanceTo(target) < 420.0D * 420.0D;
    }

    @Override
    public void start() {
        this.attackCooldown = 0;
        this.retargetCooldown = 0;
        this.dragon.setHovering(false);
        this.dragon.setFlying(true);
    }

    @Override
    public void tick() {
        LivingEntity target = this.dragon.getTarget();
        if (target == null) return;

        this.dragon.getLookControl().lookAt(target, 30.0F, this.dragon.getMaxLookPitchChange());

        if (this.retargetCooldown-- <= 0) {
            this.retargetCooldown = 4;
            Vec3d aim = target.getPos().add(0.0D, Math.max(1.0D, target.getHeight() * 0.55D), 0.0D);
            this.dragon.setHovering(false);
            this.dragon.setFlying(true);
            this.dragon.flightManager.setFlightTarget(aim);
        }

        if (this.attackCooldown > 0) this.attackCooldown--;

        double reach = this.dragon.getWidth() * 2.4D + target.getWidth();
        double verticalGrace = Math.max(2.5D, this.dragon.getHeight() * 0.45D);
        boolean closeHorizontally = this.dragon.squaredDistanceTo(target.getX(), this.dragon.getY(), target.getZ()) <= reach * reach;
        boolean closeVertically = Math.abs((this.dragon.getY() + this.dragon.getHeight() * 0.5D) - (target.getY() + target.getHeight() * 0.5D)) <= verticalGrace;

        if (this.attackCooldown == 0 && closeHorizontally && closeVertically) {
            this.attackCooldown = 20;
            this.dragon.swingHand(Hand.MAIN_HAND);
            this.dragon.tryAttack(target);
        }
    }

    private boolean isAirborneTarget(LivingEntity target) {
        return !target.isOnGround()
                || target instanceof FlyingEntity
                || target instanceof IFlyingMount
                || this.dragon.isImmersiveAirThreat(target);
    }
}
