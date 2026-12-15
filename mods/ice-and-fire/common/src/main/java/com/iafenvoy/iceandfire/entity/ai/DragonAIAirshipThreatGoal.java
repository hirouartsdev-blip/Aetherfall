package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;
import java.util.List;

public class DragonAIAirshipThreatGoal extends Goal {
    private final DragonBaseEntity dragon;
    private Entity threat;
    private long nextThreatSearchTick = Long.MIN_VALUE;

    public DragonAIAirshipThreatGoal(DragonBaseEntity dragon) {
        this.dragon = dragon;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (!this.dragon.canUseHiroTerritoryAI()) return false;
        if (!this.dragon.hasImmersiveNest() && this.dragon.immersiveNestRageTicks <= 0) return false;
        long now = this.dragon.getWorld().getTime();
        if (now < this.nextThreatSearchTick) return false;
        // Stagger broad entity scans; intercept and attack timing remain unchanged.
        this.nextThreatSearchTick = now + 20 - Math.floorMod(now + this.dragon.getId(), 20);
        Box box = this.dragon.getBoundingBox().expand(130, 90, 130);
        List<Entity> entities = this.dragon.getWorld().getOtherEntities(this.dragon, box, entity -> entity.isAlive() && HiroDragonEcologyManager.isAirshipLike(entity));
        if (entities.isEmpty()) return false;
        this.threat = entities.get(0);
        return true;
    }

    @Override
    public boolean shouldContinue() {
        return this.threat != null && this.threat.isAlive() && !this.threat.isRemoved()
                && this.threat.getWorld() == this.dragon.getWorld() && !this.dragon.isTamed()
                && this.dragon.squaredDistanceTo(this.threat) < 220 * 220;
    }

    @Override
    public void stop() {
        this.threat = null;
    }

    @Override
    public void tick() {
        if (this.threat == null) return;
        this.dragon.setSleeping(false);
        this.dragon.setFlying(true);
        this.dragon.setHovering(false);
        this.dragon.getLookControl().lookAt(this.threat, 30.0F, 30.0F);
        Vec3d intercept = this.threat.getPos().add(0, 8, 0);
        if (this.dragon.age % 12 == 0) this.dragon.flightManager.setFlightTarget(intercept);
        if (this.dragon.squaredDistanceTo(this.threat) < 34 * 34 && this.dragon.age % 35 == 0) {
            this.threat.damage(this.dragon.getWorld().getDamageSources().mobAttack(this.dragon), Math.max(4.0F, this.dragon.getDragonStage() * 3.0F));
        }
    }
}
