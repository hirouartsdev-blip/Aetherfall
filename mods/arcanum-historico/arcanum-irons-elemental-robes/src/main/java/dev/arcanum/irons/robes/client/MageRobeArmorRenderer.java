package dev.arcanum.irons.robes.client;

import dev.arcanum.irons.robes.MageRobesComponents;
import dev.arcanum.irons.robes.item.MageRobeArmorItem;
import io.redspace.ironsspellbooks.entity.armor.GenericCustomArmorRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Iron's native cloth and trim retain their mask contract, with separately dyed material accessories. */
public final class MageRobeArmorRenderer extends GenericCustomArmorRenderer<MageRobeArmorItem> {
    public MageRobeArmorRenderer() {
        super(new ElementalRobeModel());
        addRenderLayer(new GeoRenderLayer<MageRobeArmorItem>(this) {
            @Override
            public void renderForBone(com.mojang.blaze3d.vertex.PoseStack poses, MageRobeArmorItem robe,
                    GeoBone bone, RenderType nativeType, MultiBufferSource buffers,
                    com.mojang.blaze3d.vertex.VertexConsumer nativeBuffer, float tick,
                    int light, int overlay) {
                if (robe.school() == null || bone.getCubes().isEmpty()) return;
                var concept = ConceptRobeMaterials.forBone(bone.getName(), robe.school(), getCurrentStack());
                if (concept != null) {
                    try {
                        var conceptBuffer = buffers.getBuffer(RenderType.entityCutoutNoCull(concept.texture()));
                        drawDecoration(poses, bone, conceptBuffer, light, overlay, concept.tint() | 0xFF000000);
                    } finally {
                        buffers.getBuffer(nativeType);
                    }
                    return;
                }
                boolean seal = bone.getName().startsWith("elementalSigil");
                var material = ElementalAccessoryMaterials.forBone(bone.getName());
                if (!seal && material == null) return;
                var texture = seal ? ResourceLocation.fromNamespaceAndPath("arcanum",
                        "textures/models/armor/sigils/" + robe.school().path() + ".png") : material.texture();
                int tint = 0xFFFFFF;
                if (material != null) {
                    tint = material.tint();
                    ItemStack stack = getCurrentStack();
                    int custom = stack == null ? -1 : stack.getOrDefault(MageRobesComponents.ACCESSORY_TINT.get(), -1);
                    if (material.dyeable() && custom != -1) tint = custom;
                }
                try {
                    var sealBuffer = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
                    drawDecoration(poses, bone, sealBuffer, light, overlay, tint | 0xFF000000);
                } finally {
                    // Restore the garment batch for outline and rerender passes as well.
                    buffers.getBuffer(nativeType);
                }
            }
        });
    }

    private void drawDecoration(com.mojang.blaze3d.vertex.PoseStack poses, GeoBone bone,
                          com.mojang.blaze3d.vertex.VertexConsumer buffer, int light, int overlay, int tint) {
        super.renderCubesOfBone(poses, bone, buffer, light, overlay, tint);
    }

    @Override
    public void renderCubesOfBone(com.mojang.blaze3d.vertex.PoseStack poseStack, GeoBone bone,
                                  com.mojang.blaze3d.vertex.VertexConsumer buffer,
                                  int packedLight, int packedOverlay, int color) {
        ItemStack stack = getCurrentStack();
        String name = bone.getName();
        if (name.startsWith("elementalSigil") || name.startsWith("elementAccessory.") || name.startsWith("concept.")) {
            // The seal layer owns its texture and uses the current pass's supplied buffers.
            return;
        }
        int tint = 0xFFFFFF;
        if (stack != null && name.startsWith("dye")) {
            tint = stack.getOrDefault(MageRobesComponents.MAIN_TINT.get(), 0xFFFFFF);
        } else if (stack != null && isDetailMask(name)) {
            tint = stack.getOrDefault(MageRobesComponents.DETAIL_TINT.get(), 0xFFFFFF);
        }
        // The native Dyeable renderer resets detail colors; the generic renderer preserves both masks.
        super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, tint | 0xFF000000);
    }

    private static boolean isDetailMask(String boneName) {
        return boneName.startsWith("armor") || boneName.equals("belt");
    }
}
