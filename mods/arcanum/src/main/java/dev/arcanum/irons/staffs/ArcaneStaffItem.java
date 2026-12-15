package dev.arcanum.irons.staffs;

import io.redspace.ironsspellbooks.item.weapons.StaffItem;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * An Iron's staff (same attributes, arm pose and casting rules) drawn with a GeckoLib model.
 * The crystal spin and glow are driven by the renderer from {@link StaffGlow}, not by GeckoLib controllers.
 */
public class ArcaneStaffItem extends StaffItem implements GeoItem {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final String modelId;

    public ArcaneStaffItem(String modelId, Properties properties) {
        super(properties);
        this.modelId = modelId;
    }

    public String modelId() { return modelId; }

    /** Refreshing the glow window must not replay the hand-swap animation. */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !ItemStack.isSameItem(oldStack, newStack);
    }

    @Override
    public boolean shouldCauseBlockBreakReset(ItemStack oldStack, ItemStack newStack) {
        return !ItemStack.isSameItem(oldStack, newStack);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) { }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
