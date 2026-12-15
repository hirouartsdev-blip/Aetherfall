package dev.arcanum.irons.robes.recipe;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;

/** Shared production path for one-layer recolors; copies one item and changes exactly one component. */
final class RobeStackTint {
    static ItemStack copyWithTint(ItemStack source, DataComponentType<Integer> tintComponent, int rgb) {
        ItemStack result = source.copyWithCount(1);
        result.set(tintComponent, rgb);
        return result;
    }

    private RobeStackTint() { }
}
