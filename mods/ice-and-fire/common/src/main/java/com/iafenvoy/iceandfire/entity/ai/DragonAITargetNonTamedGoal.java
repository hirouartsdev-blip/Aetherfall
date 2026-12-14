package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;

import java.util.EnumSet;
import java.util.function.Predicate;

public class DragonAITargetNonTamedGoal<T extends LivingEntity> extends ActiveTargetGoal<T> {
    private final DragonBaseEntity dragon;

    public DragonAITargetNonTamedGoal(DragonBaseEntity entityIn, Class<T> classTarget, boolean checkSight, Predicate<LivingEntity> targetSelector) {
        super(entityIn, classTarget, 5, checkSight, false, targetSelector);
        this.setControls(EnumSet.of(Control.TARGET));
        this.dragon = entityIn;
    }

    @Override
    public boolean canStart() {
        if (this.dragon.isTamed()) return false;
        if (this.dragon.lookingForRoostAIFlag) return false;

        boolean canUse = super.canStart();
        if (canUse) {
            // Hiro ImmersiveAI: sleeping wild dragons can be sneaked around.
            // Egg theft/damage wakes them through DragonBaseEntity.markImmersiveEggStolen instead.
            return !this.dragon.isSleeping();
        }
        return false;
    }

    @Override
    protected Box getSearchBox(double targetDistance) {
        return this.dragon.getBoundingBox().expand(targetDistance, targetDistance, targetDistance);
    }

    @Override
    protected double getFollowRange() {
        EntityAttributeInstance iattributeinstance = this.mob.getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE);
        return iattributeinstance == null ? 128.0D : iattributeinstance.getValue();
    }
}