package dev.aetherfall.fairy.mixin;

import com.iafenvoy.iceandfire.render.model.PixieModel;
import com.iafenvoy.uranus.client.model.AdvancedModelBox;
import dev.aetherfall.fairy.client.FairyGeometry;
import dev.aetherfall.fairy.client.FairyWingPose;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the native PixieModel type and every existing animation entrypoint. */
@Mixin(value = PixieModel.class, remap = false)
public abstract class PixieModelMixin {
    @Inject(method = {
            "setAngles(Lcom/iafenvoy/iceandfire/entity/PixieEntity;FFFFF)V",
            "animateInHouse(Lcom/iafenvoy/iceandfire/item/block/entity/PixieHouseBlockEntity;)V",
            "animateInJar(ZLcom/iafenvoy/iceandfire/item/block/entity/JarBlockEntity;F)V"
    }, at = @At("TAIL"), remap = false)
    private void aetherfall$foldWingsBehindBack(CallbackInfo ci) {
        FairyWingPose.apply((PixieModel) (Object) this);
    }
    @Shadow @Final @Mutable public AdvancedModelBox Body;
    @Shadow @Final @Mutable public AdvancedModelBox Head;
    @Shadow @Final @Mutable public AdvancedModelBox Neck;
    @Shadow @Final @Mutable public AdvancedModelBox Left_Arm;
    @Shadow @Final @Mutable public AdvancedModelBox Right_Arm;
    @Shadow @Final @Mutable public AdvancedModelBox Left_Leg;
    @Shadow @Final @Mutable public AdvancedModelBox Right_Leg;
    @Shadow @Final @Mutable public AdvancedModelBox Left_Wing;
    @Shadow @Final @Mutable public AdvancedModelBox Left_Wing2;
    @Shadow @Final @Mutable public AdvancedModelBox Right_Wing;
    @Shadow @Final @Mutable public AdvancedModelBox Right_Wing2;
    @Shadow @Final @Mutable public AdvancedModelBox Dress;

    @Inject(method = "<init>", at = @At("TAIL"), remap = false)
    private void aetherfall$replaceVisualGeometry(CallbackInfo ci) {
        PixieModel model = (PixieModel) (Object) this;
        FairyGeometry.Parts parts = FairyGeometry.create(model);
        Body = parts.body();
        Head = parts.head();
        Neck = parts.neck();
        Left_Arm = parts.leftArm();
        Right_Arm = parts.rightArm();
        Left_Leg = parts.leftLeg();
        Right_Leg = parts.rightLeg();
        Left_Wing = parts.leftWing();
        Left_Wing2 = parts.leftWing2();
        Right_Wing = parts.rightWing();
        Right_Wing2 = parts.rightWing2();
        Dress = parts.dress();
        model.updateDefaultPose();
    }
}
