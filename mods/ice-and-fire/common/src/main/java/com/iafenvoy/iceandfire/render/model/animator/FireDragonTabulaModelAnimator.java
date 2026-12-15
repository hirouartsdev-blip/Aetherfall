package com.iafenvoy.iceandfire.render.model.animator;

import com.iafenvoy.iceandfire.entity.FireDragonEntity;
import com.iafenvoy.iceandfire.render.model.util.DragonModelTypes;
import com.iafenvoy.iceandfire.render.model.util.DragonPoses;
import com.iafenvoy.uranus.client.model.TabulaModel;
import com.iafenvoy.uranus.client.model.AdvancedModelBox;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;

public class FireDragonTabulaModelAnimator extends DragonTabulaModelAnimator<FireDragonEntity> {
    public FireDragonTabulaModelAnimator() {
        super(DragonPoses.GROUND_POSE, DragonModelTypes.FIRE_DRAGON_MODEL);
        this.walkPoses = new TabulaModel[]{this.getModel(DragonPoses.WALK1), this.getModel(DragonPoses.WALK2), this.getModel(DragonPoses.WALK3), this.getModel(DragonPoses.WALK4)};
        this.flyPoses = new TabulaModel[]{this.getModel(DragonPoses.FLIGHT1), this.getModel(DragonPoses.FLIGHT2), this.getModel(DragonPoses.FLIGHT3), this.getModel(DragonPoses.FLIGHT4), this.getModel(DragonPoses.FLIGHT5), this.getModel(DragonPoses.FLIGHT6)};
        this.swimPoses = new TabulaModel[]{this.getModel(DragonPoses.WALK1), this.getModel(DragonPoses.WALK2), this.getModel(DragonPoses.WALK3), this.getModel(DragonPoses.WALK4)}; //TODO Proper swim animations
    }

    @Override
    public void setRotationAngles(TabulaModel<FireDragonEntity> model, FireDragonEntity dragon, float limbSwing,
                                  float limbSwingAmount, float ageInTicks, float rotationYaw, float rotationPitch, float scale) {
        super.setRotationAngles(model, dragon, limbSwing, limbSwingAmount, ageInTicks, rotationYaw, rotationPitch, scale);
        if (dragon.isModelDead()) return;
        float partial = MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(false);
        float breath = MathHelper.lerp(partial, dragon.prevFireBreathProgress, dragon.fireBreathProgress);
        if (breath <= 0) return;
        AdvancedModelBox jaw = model.getCube("Jaw");
        AdvancedModelBox openJaw = this.getModel(DragonPoses.STREAM_BREATH).getCube("Jaw");
        // Reuse the authored stream jaw pose, also for explicitly commanded NoAI dragons.
        // The rest of the skeleton retains its original flight/hover/idle animation.
        float blend = MathHelper.clamp(breath / 5, 0, 1);
        jaw.rotateAngleX = MathHelper.lerp(blend, jaw.rotateAngleX, openJaw.rotateAngleX);
        jaw.rotateAngleY = MathHelper.lerp(blend, jaw.rotateAngleY, openJaw.rotateAngleY);
        jaw.rotateAngleZ = MathHelper.lerp(blend, jaw.rotateAngleZ, openJaw.rotateAngleZ);
    }
}
