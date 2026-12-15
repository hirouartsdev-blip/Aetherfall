package dev.aetherfall.golems.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.inventory.InventoryMenu;

/** O núcleo é desenhado como o totem da imortalidade girando e brilhando. */
public class GolemCoreRenderer extends EntityRenderer<GolemCoreEntity> {
    private static final ItemStack TOTEM = new ItemStack(Items.TOTEM_OF_UNDYING);

    public GolemCoreRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0;
    }

    @Override
    public void render(GolemCoreEntity core, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (core.isInvisible()) return;
        float t = core.tickCount + partialTick;
        float manaFrac = core.getMana() / Math.max(1f, core.getMaxMana());
        pose.pushPose();
        pose.translate(0, core.getBbHeight() / 2 + Mth.sin(t * 0.1f) * 0.05f, 0);
        pose.mulPose(Axis.YP.rotationDegrees(t * (4f + 8f * manaFrac)));
        float scale = 1.2f + 0.1f * Mth.sin(t * 0.3f);
        pose.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(TOTEM, ItemDisplayContext.GROUND,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buffers, core.level(), core.getId());
        pose.popPose();
        super.render(core, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(GolemCoreEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
