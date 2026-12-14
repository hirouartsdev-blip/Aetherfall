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
        AdvancedModelBox backPanel = part(model, 0, 0, 0, 0, 0);
        backPanel.addBox(-4, -12, 2.02F, 8, 12, 0, 0);
        body.addChild(backPanel);
        AdvancedModelBox backBelt = part(model, 0, 0, 0, 0, 0);
        backBelt.addBox(-4, -4.7F, 2.04F, 8, 1.4F, 0, 0);
        body.addChild(backBelt);
        AdvancedModelBox backSeam = part(model, 0, 0, 0, 0, 0);
        backSeam.addBox(-0.125F, -10.7F, 2.04F, 0.25F, 6.0F, 0, 0);
        body.addChild(backSeam);
        AdvancedModelBox backCollar = part(model, 0, 0, 0, 0, 0);
        backCollar.addBox(-2.5F, -12, 2.04F, 5, 0.8F, 0, 0);
        body.addChild(backCollar);
        AdvancedModelBox beltLeft = part(model, 0, 0, 0, 0, 0);
        beltLeft.addBox(4.02F, -4.7F, -2, 0, 1.4F, 4, 0);
        body.addChild(beltLeft);
        AdvancedModelBox beltRight = part(model, 0, 0, 0, 0, 0);
        beltRight.addBox(-4.02F, -4.7F, -2, 0, 1.4F, 4, 0);
        body.addChild(beltRight);
        AdvancedModelBox head = part(model, 0, 0, 0, -12, 0);
        head.addBox(-4, -8, -4, 8, 8, 8, 0);
        AdvancedModelBox hairCap = part(model, 0, 0, 0, 0, 0);
        hairCap.addBox(-4.3F, -8.4F, -4.3F, 8.6F, 1.9F, 8.6F, 0);
        head.addChild(hairCap);
        AdvancedModelBox hairBack = part(model, 0, 0, 0, 0, 0);
        hairBack.addBox(-4.2F, -6.6F, 3.65F, 8.4F, 6.8F, 1.15F, 0);
        head.addChild(hairBack);
        AdvancedModelBox hairBackTip = part(model, 0, 0, 0, 0, 0);
        hairBackTip.addBox(-3.65F, 0.1F, 3.55F, 7.3F, 1.25F, 1.2F, 0);
        head.addChild(hairBackTip);
        AdvancedModelBox hairLeft = part(model, 0, 0, 0, 0, 0);
        hairLeft.addBox(3.7F, -6.6F, -3.8F, 1.25F, 6.5F, 7.45F, 0);
        head.addChild(hairLeft);
        AdvancedModelBox hairRight = part(model, 0, 0, 0, 0, 0);
        hairRight.addBox(-4.95F, -6.6F, -3.8F, 1.25F, 6.5F, 7.45F, 0);
        head.addChild(hairRight);
        AdvancedModelBox hairLeftTip = part(model, 0, 0, 0, 0, 0);
        hairLeftTip.addBox(3.85F, -0.2F, -2.9F, 0.95F, 1.4F, 6.4F, 0);
        head.addChild(hairLeftTip);
        AdvancedModelBox hairRightTip = part(model, 0, 0, 0, 0, 0);
        hairRightTip.addBox(-4.8F, -0.2F, -2.9F, 0.95F, 1.4F, 6.4F, 0);
        head.addChild(hairRightTip);
        AdvancedModelBox fringeLeft = part(model, 0, 0, 0, 0, 0);
        fringeLeft.addBox(-3.8F, -6.6F, -4.6F, 2.5F, 1.2F, 0.7F, 0);
        head.addChild(fringeLeft);
        AdvancedModelBox fringeRight = part(model, 0, 0, 0, 0, 0);
        fringeRight.addBox(0.6F, -6.7F, -4.65F, 3.15F, 1.5F, 0.75F, 0);
        head.addChild(fringeRight);
        AdvancedModelBox neck = part(model, 0, 0, 0, -12, 0);
        AdvancedModelBox rightArm = part(model, 32, 24, -5.5F, -10, 0);
        rightArm.addBox(-1.5F, -2, -2, 3, 12, 4, 0);
        rightArm.rotateAngleZ = 0.08F;
        AdvancedModelBox leftArm = part(model, 32, 24, 5.5F, -10, 0);
        leftArm.mirror = true;
        leftArm.addBox(-1.5F, -2, -2, 3, 12, 4, 0);
        leftArm.rotateAngleZ = -0.08F;
        AdvancedModelBox rightLeg = part(model, 56, 24, -2.15F, 0, 0);
        rightLeg.addBox(-1.8F, 0, -2, 3.6F, 12, 4, 0);
        AdvancedModelBox leftLeg = part(model, 56, 24, 2.15F, 0, 0);
        leftLeg.mirror = true;
        leftLeg.addBox(-1.8F, 0, -2, 3.6F, 12, 4, 0);
        AdvancedModelBox dress = part(model, 0, 48, 0, 0, 0);
        // Each half of the riding robe follows its own leg. The native Dress
        // joint remains available to all original sitting/social animations.
        AdvancedModelBox robeRight = part(model, 0, 0, 0, 0, 0);
        robeRight.addBox(-2.0F, 0, -2.45F, 4.0F, 8, 4.9F, 0);
        rightLeg.addChild(robeRight);
        AdvancedModelBox robeLeft = part(model, 0, 0, 0, 0, 0);
        robeLeft.addBox(-2.0F, 0, -2.45F, 4.0F, 8, 4.9F, 0);
        leftLeg.addChild(robeLeft);
        // Each full butterfly half has two lobes, with the hinge at its inner notch.
        AdvancedModelBox rightWing = wing(model, 48, 0, -1.5F, -7, 1.0F, 18, 22, false, 0);
        AdvancedModelBox leftWing = wing(model, 48, 0, 1.5F, -7, 1.0F, 18, 22, true, 0);
        // Preserve the secondary native animation joints without duplicating lobes.
        AdvancedModelBox rightWing2 = part(model, 80, 0, -1.5F, -7, 2.4F);
        AdvancedModelBox leftWing2 = part(model, 80, 0, 1.5F, -7, 2.4F);
        for (AdvancedModelBox child : new AdvancedModelBox[]{head, neck, leftArm, rightArm,
                leftLeg, rightLeg, dress, leftWing, leftWing2, rightWing, rightWing2}) {
            body.addChild(child);
        }
        FairyFaceUv.apply(Map.ofEntries(
                Map.entry("body", body), Map.entry("head", head),
                Map.entry("backPanel", backPanel), Map.entry("backBelt", backBelt),
                Map.entry("backSeam", backSeam), Map.entry("backCollar", backCollar),
                Map.entry("beltLeft", beltLeft), Map.entry("beltRight", beltRight),
                Map.entry("hairCap", hairCap), Map.entry("hairBack", hairBack), Map.entry("hairBackTip", hairBackTip),
                Map.entry("hairLeft", hairLeft), Map.entry("hairRight", hairRight),
                Map.entry("hairLeftTip", hairLeftTip), Map.entry("hairRightTip", hairRightTip),
                Map.entry("fringeLeft", fringeLeft), Map.entry("fringeRight", fringeRight),
                Map.entry("robeLeft", robeLeft), Map.entry("robeRight", robeRight),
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
        wing.addBox(mirror ? -4.5F : -13.5F, -12.32F, 0, width, height, 0, 0);
        wing.rotateAngleX = 0;
        wing.rotateAngleY = mirror ? -0.4F : 0.4F;
        wing.rotateAngleZ = angle;
        return wing;
    }
}
