package dev.arcanum.irons.manacolor;

import java.util.Objects;
import java.util.UUID;

/** Stateless render adapter. The caller passes each effect's captured cast owner/color. */
public final class ManaColorRenderHook {
    /**
     * Recolors a single existing animated frame only when the packet snapshot belongs to this
     * projectile. Missing or mismatched owner metadata leaves the original appearance intact.
     */
    public static int[] recolorFrame(UUID projectileOwner, ManaCastColor castColor, int[] nativePixels) {
        Objects.requireNonNull(nativePixels, "nativePixels");
        if (projectileOwner == null || castColor == null || !castColor.casterId().equals(projectileOwner)) {
            return nativePixels.clone();
        }
        return ManaFirePalette.recolorNativePixels(nativePixels, castColor.rgb());
    }

    /** General remap for existing colored assets used by future spell-family adapters. */
    public static int[] recolorChromaticFrame(UUID effectOwner, ManaCastColor castColor, int[] nativePixels) {
        return ManaChromaticPalette.recolorFrame(effectOwner, castColor, nativePixels);
    }

    private ManaColorRenderHook() {}
}
