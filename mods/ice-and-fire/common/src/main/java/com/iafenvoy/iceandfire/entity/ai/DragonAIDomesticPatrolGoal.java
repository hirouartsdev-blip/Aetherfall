package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;
import java.util.List;

public class DragonAIDomesticPatrolGoal extends Goal {
    private final DragonBaseEntity dragon;
    private int patrolTicks;
    private LivingEntity cachedHostile;
    private AnimalEntity cachedGift;
    private long nextHostileSearchTick = Long.MIN_VALUE;
    private long nextGiftSearchTick = Long.MIN_VALUE;

    public DragonAIDomesticPatrolGoal(DragonBaseEntity dragon) {
        this.dragon = dragon;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.TARGET));
    }

    @Override
    public boolean canStart() {
        return this.dragon.isTamed()
                && !this.dragon.isSitting()
                && this.dragon.hiroTamedMode > HiroDragonEcologyManager.TAMED_NORMAL
                && this.dragon.hiroHomePatrolCenter != null
                && this.dragon.canMove();
    }

    @Override
    public boolean shouldContinue() {
        return this.canStart();
    }

    @Override
    public void tick() {
        this.patrolTicks++;
        BlockPos center = this.dragon.hiroHomePatrolCenter;
        double radius = this.dragon.getDragonStage() >= 5 ? 130.0D : this.dragon.getDragonStage() >= 4 ? 85.0D : 52.0D;

        long now = this.dragon.getWorld().getTime();
        if (now >= this.nextHostileSearchTick) {
            this.cachedHostile = this.findHostile(radius * 0.75D);
            this.nextHostileSearchTick = this.nextSearchTick(now, 10);
        }
        LivingEntity hostile = this.cachedHostile;
        if (hostile != null && (!hostile.isAlive() || hostile.isRemoved() || hostile.isSpectator()
                || hostile.getWorld() != this.dragon.getWorld()
                || !hostile.getBoundingBox().intersects(this.dragon.getBoundingBox().expand(radius * 0.75D, 40, radius * 0.75D)))) {
            this.cachedHostile = hostile = null;
        }
        if (hostile != null) {
            this.dragon.setTarget(hostile);
            return;
        }

        if (this.dragon.hiroTamedMode == HiroDragonEcologyManager.TAMED_GIFT_HUNT && this.dragon.getDragonStage() < 5 && this.dragon.getHiroCarriedPrey() == null && this.dragon.hiroDropPreyCooldown <= 0) {
            if (now >= this.nextGiftSearchTick) {
                this.cachedGift = this.findGiftAnimal(radius);
                this.nextGiftSearchTick = this.nextSearchTick(now, 20);
            }
            AnimalEntity gift = this.cachedGift;
            if (gift != null && (!gift.isAlive() || gift.isRemoved() || gift.getCustomName() != null
                    || gift.hasVehicle() || gift.isLeashed() || gift.getWorld() != this.dragon.getWorld()
                    || gift.squaredDistanceTo(Vec3d.ofCenter(center)) > radius * radius
                    || !gift.getBoundingBox().intersects(this.dragon.getBoundingBox().expand(radius, 32, radius)))) {
                this.cachedGift = gift = null;
            }
            if (gift != null && this.dragon.squaredDistanceTo(gift) < 8.0D * 8.0D) {
                this.dragon.startCarryingHiroPrey(gift);
            } else if (gift != null) {
                this.dragon.setFlying(true);
                if (this.dragon.age % 20 == 0) this.dragon.flightManager.setFlightTarget(gift.getPos().add(0, 8, 0));
                return;
            }
        }

        LivingEntity carried = this.dragon.getHiroCarriedPrey();
        if (carried != null) {
            Vec3d drop = Vec3d.ofCenter(center).add(0, 6, 0);
            if (this.dragon.squaredDistanceTo(drop) < 16 * 16) this.dragon.releaseHiroCarriedPrey(true);
            else if (this.dragon.age % 20 == 0) this.dragon.flightManager.setFlightTarget(drop);
            return;
        }

        if (this.dragon.getDragonStage() >= 5 && this.patrolTicks % 220 != 0) return; // giants are calm and quiet.
        double angle = (this.patrolTicks * 0.015D) + (this.dragon.getId() * 0.17D);
        double y = center.getY() + (this.dragon.getDragonStage() >= 5 ? 40.0D : 24.0D);
        Vec3d patrol = new Vec3d(center.getX() + 0.5 + Math.cos(angle) * radius, y, center.getZ() + 0.5 + Math.sin(angle) * radius);
        this.dragon.setFlying(true);
        this.dragon.setHovering(false);
        if (this.dragon.age % 30 == 0) this.dragon.flightManager.setFlightTarget(patrol);
    }

    private LivingEntity findHostile(double radius) {
        List<HostileEntity> hostiles = this.dragon.getWorld().getEntitiesByClass(HostileEntity.class, this.dragon.getBoundingBox().expand(radius, 40, radius), e -> e.isAlive() && !e.isSpectator());
        return hostiles.isEmpty() ? null : hostiles.get(0);
    }

    private long nextSearchTick(long now, int interval) {
        return now + interval - Math.floorMod(now + this.dragon.getId(), interval);
    }

    private AnimalEntity findGiftAnimal(double radius) {
        if (this.dragon.getDragonStage() >= 5) return null;
        List<AnimalEntity> animals = this.dragon.getWorld().getEntitiesByClass(AnimalEntity.class, this.dragon.getBoundingBox().expand(radius, 32, radius), animal -> animal.isAlive() && animal.getCustomName() == null && !animal.hasVehicle() && !animal.isLeashed());
        for (AnimalEntity animal : animals) {
            if (animal == this.dragon || animal instanceof DragonBaseEntity) continue;
            if (animal.squaredDistanceTo(Vec3d.ofCenter(this.dragon.hiroHomePatrolCenter)) > radius * radius) continue;
            if (animal.getWorld().isSkyVisible(animal.getBlockPos().up())) return animal;
        }
        return null;
    }
}
