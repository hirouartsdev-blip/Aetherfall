package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

public class DragonAIYoungSheepRaidGoal extends Goal {
    private final DragonBaseEntity dragon;
    private AnimalEntity prey;
    private int circleTicks;
    private int failedApproachTicks;
    private int lastCloseApproachTick;

    public DragonAIYoungSheepRaidGoal(DragonBaseEntity dragon) {
        this.dragon = dragon;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (!this.dragon.canUseHiroYoungRaidAI()) return false;
        if (!HiroDragonEcologyManager.MODE_YOUNG_RAID.equals(this.dragon.hiroEcologyMode)) return false;
        if (!(this.dragon.getWorld() instanceof ServerWorld world) || this.dragon.hiroTargetUuid == null) return false;
        Entity entity = world.getEntity(this.dragon.hiroTargetUuid);
        if (!(entity instanceof AnimalEntity animal) || !animal.isAlive() || animal.hasVehicle()) {
            HiroDragonEcologyManager.forceDragonLeaveArea(this.dragon, 65.0D, 190.0D, 20 * 40, HiroDragonEcologyManager.MODE_FLEE);
            return false;
        }
        this.prey = animal;
        return true;
    }

    @Override
    public boolean shouldContinue() {
        return this.prey != null && this.prey.isAlive() && !this.dragon.isTamed() && (this.dragon.getHiroCarriedPrey() != null || HiroDragonEcologyManager.MODE_YOUNG_RAID.equals(this.dragon.hiroEcologyMode));
    }

    @Override
    public void stop() {
        this.prey = null;
        this.circleTicks = 0;
        this.failedApproachTicks = 0;
        this.lastCloseApproachTick = 0;
    }

    @Override
    public void tick() {
        if (this.prey == null) return;
        LivingEntity carried = this.dragon.getHiroCarriedPrey();
        if (carried != null) {
            double escapeHeight = this.dragon.getDragonStage() == 2 ? 42.0D : 70.0D;
            Vec3d escape = this.dragon.getPos().add(this.dragon.getRotationVec(1.0F).multiply(220.0D)).add(0, escapeHeight, 0);
            this.dragon.setFlying(true);
            this.dragon.setHovering(false);
            if (this.dragon.age % 25 == 0) this.dragon.flightManager.setFlightTarget(escape);
            if (this.dragon.hiroModeTicks > 20 * 70) this.dragon.releaseHiroCarriedPrey(false);
            return;
        }

        PlayerEntity closePlayer = this.findClosePlayer(16.0D);
        if (closePlayer != null) {
            this.circleTicks++;
            double radius = this.dragon.getDragonStage() == 2 ? 30.0D : 46.0D;
            double height = this.dragon.getDragonStage() == 2 ? 24.0D : 38.0D;
            Vec3d circle = this.prey.getPos().add(Math.cos(this.circleTicks * 0.08D) * radius, height, Math.sin(this.circleTicks * 0.08D) * radius);
            this.dragon.setFlying(true);
            this.dragon.setHovering(false);
            if (this.dragon.age % 15 == 0) this.dragon.flightManager.setFlightTarget(circle);
            if (this.circleTicks > 20 * 35) HiroDragonEcologyManager.forceDragonLeaveArea(this.dragon, 65.0D, 180.0D, 20 * 30, HiroDragonEcologyManager.MODE_FLEE);
            return;
        }

        this.dragon.getLookControl().lookAt(this.prey, 30.0F, 30.0F);
        this.dragon.setFlying(true);
        this.dragon.setHovering(false);
        // Approach from above and leave immediately on failure. The dragon should swoop, not land-walk over the sheep.
        double approachHeight = this.dragon.getDragonStage() == 2 ? 8.0D : 12.0D;
        Vec3d dive = this.prey.getPos().add(0, approachHeight, 0);
        this.failedApproachTicks++;
        if (this.dragon.squaredDistanceTo(this.prey) < 18.0D * 18.0D) this.lastCloseApproachTick = this.failedApproachTicks;
        if (this.dragon.age % 10 == 0) this.dragon.flightManager.setFlightTarget(dive);
        if (this.dragon.squaredDistanceTo(this.prey) < 8.0D * 8.0D && this.dragon.getY() > this.prey.getY() + 2.0D) {
            this.dragon.startCarryingHiroPrey(this.prey);
            this.dragon.hiroModeTicks = 0;
            this.failedApproachTicks = 0;
            return;
        }
        if (this.failedApproachTicks > 20 * 22 || (this.failedApproachTicks - this.lastCloseApproachTick) > 20 * 12) {
            HiroDragonEcologyManager.forceDragonLeaveArea(this.dragon, 70.0D, 210.0D, 20 * 45, HiroDragonEcologyManager.MODE_FLEE);
        }
    }

    private PlayerEntity findClosePlayer(double radius) {
        for (PlayerEntity player : this.dragon.getWorld().getNonSpectatingEntities(PlayerEntity.class, this.prey.getBoundingBox().expand(radius, radius, radius))) {
            if (!player.isCreative() && !player.isSpectator()) return player;
        }
        return null;
    }
}
