package dev.aetherfall.packfixes.mixin.csa;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.packfixes.csa.CsaIntCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/** Leaves the native RNG, seed, chunk coordinates, and arithmetic untouched. */
@Pseudo
@Mixin(targets = "createstructuresarise.config.DynamicRandomSpreadStructurePlacement", remap = false)
public abstract class CsaPlacementMixin {
    @Unique private final CsaIntCache aetherfall$spacing = new CsaIntCache();
    @Unique private final CsaIntCache aetherfall$separation = new CsaIntCache();

    @WrapMethod(method = "spacing()I")
    private int aetherfall$cachedSpacing(Operation<Integer> original) {
        return aetherfall$spacing.get(() -> original.call());
    }

    @WrapMethod(method = "separation()I")
    private int aetherfall$cachedSeparation(Operation<Integer> original) {
        return aetherfall$separation.get(() -> original.call());
    }
}
