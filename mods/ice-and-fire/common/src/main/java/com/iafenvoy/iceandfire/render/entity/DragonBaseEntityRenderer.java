package com.iafenvoy.iceandfire.render.entity;

import com.iafenvoy.iceandfire.data.DragonColor;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.render.entity.feature.*;
import com.iafenvoy.uranus.client.model.TabulaModel;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;

public class DragonBaseEntityRenderer<T extends DragonBaseEntity> extends MobEntityRenderer<T, TabulaModel<T>> {
    // Measured in flight test round 10: with +1 the drawn rider's up axis was opposite to the orientation's up at 90 degrees
    // of bank (dot -0.91), i.e. the model rolled the wrong way. -1 makes the drawn dragon follow HiroDragonFlight.orient.
    public static final float ROLL_SIGN = -1.0F;
    /** Inverse of the incoming entity matrix while a dragon renders (render space -> dragon render origin). */
    public static Matrix4f currentInverse;
    private final FireDragonMouthFeatureRenderer<T> fireMouth;

    public DragonBaseEntityRenderer(EntityRendererFactory.Context context, TabulaModel<T> model) {
        super(context, model, 0.0025F);
        this.fireMouth = new FireDragonMouthFeatureRenderer<>(this);
        this.addFeature(this.fireMouth);
        this.addFeature(new DragonMaleOverlayFeatureRenderer<>(this));
        this.addFeature(new DragonEyesFeatureRenderer<>(this));
        this.addFeature(new DragonRiderFeatureRenderer<>(this, false));
        this.addFeature(new DragonBannerFeatureRenderer<>(this));
        this.addFeature(new DragonArmorFeatureRenderer<>(this));
    }

    @Override
    public void render(T entity, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertices, int light) {
        // Cancels the caller's camera-relative matrix without reconstructing renderer transforms.
        Matrix4f inverse = new Matrix4f(matrices.peek().getPositionMatrix()).invert();
        this.fireMouth.begin(entity, inverse);
        currentInverse = inverse;
        try {
            super.render(entity, yaw, tickDelta, matrices, vertices, light);
        } finally {
            this.fireMouth.end();
            currentInverse = null;
        }
    }

    @Override
    protected void scale(DragonBaseEntity entity, MatrixStack matrixStackIn, float partialTickTime) {
        this.shadowRadius = entity.getRenderSize() / 3;
        float f7 = entity.getHiroRenderPitch(partialTickTime);
        matrixStackIn.multiply(RotationAxis.POSITIVE_X.rotationDegrees(f7));
        float roll = entity.getHiroRenderRoll(partialTickTime);
        if (Math.abs(roll) > 0.01F) {
            // Hiro immersive flight: yaw -> pitch -> roll, roll around the (pitched) body axis through the body centre.
            // ROLL_SIGN maps "positive roll = right wing down" onto this stack; verified in the runtime capture.
            float pivot = entity.getHiroRollPivotHeight();
            matrixStackIn.translate(0, pivot, 0);
            matrixStackIn.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(ROLL_SIGN * roll));
            matrixStackIn.translate(0, -pivot, 0);
        }
        matrixStackIn.scale(this.shadowRadius, this.shadowRadius, this.shadowRadius);
    }

    @Override
    public Identifier getTexture(DragonBaseEntity entity) {
        return DragonColor.getById(entity.getVariant()).getTextureProvider().getTextureByEntity(entity);
    }
}
