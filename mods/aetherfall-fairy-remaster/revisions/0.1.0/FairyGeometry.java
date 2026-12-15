package dev.aetherfall.fairy.client;

import com.iafenvoy.iceandfire.render.model.PixieModel;
import com.iafenvoy.uranus.client.model.AdvancedModelBox;
import java.util.Map;

/** Geometry is constructed once for every native pixie model, including jars and houses. */
public final class FairyGeometry {
    private FairyGeometry() {}

    public record Parts(AdvancedModelBox body, AdvancedModelBox head, AdvancedModelBox neck,
                        AdvancedModelBox leftArm, AdvancedModelBox rightArm,
                        AdvancedModelBox leftLeg, AdvancedModelBox rightLeg,
                        AdvancedModelBox leftWing, AdvancedModelBox leftWing2,
                        AdvancedModelBox rightWing, AdvancedModelBox rightWing2,
                        AdvancedModelBox dress) {}

    /** Logical atlas is 128 by 64 texels; PNGs may use an integer enlargement. */
    public static Parts create(PixieModel model) {
        model.texWidth = 128;
        model.texHeight = 64;
        AdvancedModelBox body = part(model, 0, 24, 0, 16, 0);
        body.addBox(-4, -12, -2, 8, 12, 4, 0);
        body.setScale(0.5F, 0.5F, 0.5F);
        body.setShouldScaleChildren(true);
        AdvancedModelBox head = part(model, 0, 0, 0, -12, 0);
        head.addBox(-4, -8, -4, 8, 8, 8, 0);
        AdvancedModelBox hair = part(model, 80, 32, 0, 0, 0);
        hair.addBox(-4, -8, -4, 8, 8, 8, 0.25F);
        head.addChild(hair);
        AdvancedModelBox neck = part(model, 0, 0, 0, -12, 0);
        AdvancedModelBox rightArm = part(model, 32, 24, -5.5F, -10, 0);
        rightArm.addBox(-1.5F, -2, -2, 3, 12, 4, 0);
        rightArm.rotateAngleZ = 0.08F;
        AdvancedModelBox leftArm = part(model, 32, 24, 5.5F, -10, 0);
        leftArm.mirror = true;
        leftArm.addBox(-1.5F, -2, -2, 3, 12, 4, 0);
        leftArm.rotateAngleZ = -0.08F;
        AdvancedModelBox rightLeg = part(model, 56, 24, -2, 0, 0);
        rightLeg.addBox(-2, 0, -2, 4, 12, 4, 0);
        AdvancedModelBox leftLeg = part(model, 56, 24, 2, 0, 0);
        leftLeg.mirror = true;
        leftLeg.addBox(-2, 0, -2, 4, 12, 4, 0);
        AdvancedModelBox dress = part(model, 0, 48, 0, 0, 0);
        dress.addBox(-4.5F, 0, -2.5F, 9, 8, 5, 0);
        AdvancedModelBox rightWing = wing(model, 48, 0, -2, -9, 2, 8, 16, false, 1.7453293F);
        AdvancedModelBox leftWing = wing(model, 48, 0, 2, -9, 2, 8, 16, true, -1.7453293F);
        AdvancedModelBox rightWing2 = wing(model, 80, 0, -2, -6, 2, 6, 12, false, 1.0471976F);
        AdvancedModelBox leftWing2 = wing(model, 80, 0, 2, -6, 2, 6, 12, true, -1.0471976F);
        for (AdvancedModelBox child : new AdvancedModelBox[]{head, neck, leftArm, rightArm,
                leftLeg, rightLeg, dress, leftWing, leftWing2, rightWing, rightWing2}) {
            body.addChild(child);
        }
        FairyFaceUv.apply(Map.ofEntries(
                Map.entry("body", body), Map.entry("head", head), Map.entry("hair", hair),
                Map.entry("neck", neck), Map.entry("leftArm", leftArm), Map.entry("rightArm", rightArm),
                Map.entry("leftLeg", leftLeg), Map.entry("rightLeg", rightLeg),
                Map.entry("leftWing", leftWing), Map.entry("leftWing2", leftWing2),
                Map.entry("rightWing", rightWing), Map.entry("rightWing2", rightWing2), Map.entry("dress", dress)));
        return new Parts(body, head, neck, leftArm, rightArm, leftLeg, rightLeg,
                leftWing, leftWing2, rightWing, rightWing2, dress);
    }

    private static AdvancedModelBox part(PixieModel model, int u, int v, float x, float y, float z) {
        AdvancedModelBox part = new AdvancedModelBox(model, u, v);
        part.setPos(x, y, z);
        return part;
    }

    private static AdvancedModelBox wing(PixieModel model, int u, int v,
                                          float x, float y, float z, int width, int height,
                                          boolean mirror, float angle) {
        AdvancedModelBox wing = part(model, u, v, x, y, z);
        wing.mirror = mirror;
        wing.addBox(-width / 2F, -1, 0, width, height, 0, 0);
        wing.rotateAngleX = 0.5235988F;
        wing.rotateAngleY = mirror ? 0.2617994F : -0.2617994F;
        wing.rotateAngleZ = angle;
        return wing;
    }
}
