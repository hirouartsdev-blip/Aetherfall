package dev.arcanum.irons.nativeaddons;

import dev.arcanum.irons.nativetuning.NativeTuningContext;
import net.minecraft.world.entity.LivingEntity;

/** Primitive-only adapter: optional addon classes never enter Arcanum's linkage graph. */
public final class NativeAddonTuning {
    private NativeAddonTuning() {}

    public static double multiplier(String spellId, String key, LivingEntity caster) {
        return NativeTuningContext.multiplier(spellId, key, caster);
    }

    public static float scale(float nativeValue, String spellId, String key, LivingEntity caster) {
        double factor = multiplier(spellId, key, caster);
        return factor == 1.0 ? nativeValue : (float) (nativeValue * factor);
    }

    public static double scale(double nativeValue, String spellId, String key) {
        double factor = multiplier(spellId, key, null);
        return factor == 1.0 ? nativeValue : nativeValue * factor;
    }

    public static int ticks(int nativeValue, String spellId, String key, LivingEntity caster) {
        return NativeAddonValues.ticks(nativeValue, multiplier(spellId, key, caster));
    }

}
