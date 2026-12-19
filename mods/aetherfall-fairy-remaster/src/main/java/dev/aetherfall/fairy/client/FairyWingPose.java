package dev.aetherfall.fairy.client;

import com.iafenvoy.iceandfire.render.model.PixieModel;
import com.iafenvoy.uranus.client.model.AdvancedModelBox;

/** Keeps native flap timing, folding the upright butterfly halves behind the back. */
public final class FairyWingPose {
    private FairyWingPose() {}

    public static void apply(PixieModel model) {
        fold(model.Right_Wing, true);
        fold(model.Left_Wing, false);
    }

    private static void fold(AdvancedModelBox wing, boolean right) {
        float phase = Math.max(-1, Math.min(1, wing.rotateAngleX / 0.75F));
        float angle = 0.1F + (0.5F + 0.5F * phase) * 0.6F;
        wing.rotateAngleX = 0;
        wing.rotateAngleY = right ? angle : -angle;
    }
}
