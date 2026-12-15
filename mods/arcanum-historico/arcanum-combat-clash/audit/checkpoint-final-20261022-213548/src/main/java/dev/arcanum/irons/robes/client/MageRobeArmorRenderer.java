package dev.arcanum.irons.robes.client;

import dev.arcanum.irons.robes.MageRobesComponents;
import dev.arcanum.irons.robes.item.MageRobeArmorItem;
import io.redspace.ironsspellbooks.entity.armor.DyeableArmorRenderer;
import io.redspace.ironsspellbooks.entity.armor.GenericArmorModel;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.Map;

/** Reuses Iron's 96x96 wizard mesh and texture; its dye and armor bone groups provide two independent tint masks. */
public final class MageRobeArmorRenderer extends DyeableArmorRenderer<MageRobeArmorItem> {
    public MageRobeArmorRenderer() {
        super(new GenericArmorModel<MageRobeArmorItem>("irons_spellbooks", "wizard")
                .variants(Map.of("hat", ResourceLocation.fromNamespaceAndPath(
                        "irons_spellbooks", "geo/wizard_armor_hat.geo.json"))));
    }

    @Override
    public void renderCubesOfBone(com.mojang.blaze3d.vertex.PoseStack poseStack, GeoBone bone,
                                  com.mojang.blaze3d.vertex.VertexConsumer buffer,
                                  int packedLight, int packedOverlay, int color) {
        String name = bone.getName();
        if (!isDetailMask(name)) {
            // DyeableArmorRenderer uses item-color index 0 for the native dye* cloth mask.
            super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, color);
            return;
        }

        ItemStack stack = getCurrentStack();
        int detail = stack == null ? -1 : Minecraft.getInstance().getItemColors().getColor(stack, 1) | 0xFF000000;
        super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, detail);
    }

    private static boolean isDetailMask(String boneName) {
        return boneName.startsWith("armor") || boneName.equals("belt");
    }
}
