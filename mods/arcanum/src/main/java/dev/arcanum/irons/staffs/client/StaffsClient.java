package dev.arcanum.irons.staffs.client;

import dev.arcanum.irons.staffs.ArcaneStaffItem;
import dev.arcanum.irons.staffs.StaffsItems;
import io.redspace.ironsspellbooks.render.ClientStaffItemExtensions;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** GeckoLib renderer plus Iron's two-handed staff arm pose for every Arcanum staff. */
public final class StaffsClient {
    public static void register(IEventBus modBus) {
        modBus.addListener(StaffsClient::registerExtensions);
        StaffGlowClient.register();
    }

    private static void registerExtensions(RegisterClientExtensionsEvent event) {
        for (var holder : StaffsItems.all()) {
            ArcaneStaffItem item = holder.get();
            event.registerItem(new IClientItemExtensions() {
                private final ClientStaffItemExtensions ironsPose = new ClientStaffItemExtensions();
                private StaffRenderer renderer;

                @Override
                public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                    if (renderer == null) renderer = new StaffRenderer(item);
                    return renderer;
                }

                @Override
                public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                    return ironsPose.getArmPose(entity, hand, stack);
                }
            }, item);
        }
    }

    private StaffsClient() { }
}
