package dev.minezinho.ward.jeismoke;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;

/** Developer-only callback; this source set is excluded from the released jar. */
@JeiPlugin
public final class WardJeiSmokePlugin implements IModPlugin {
    @Override public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("arcane_ward_jei_smoke", "runtime_checks");
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime) { WardJeiSmokeMod.runtime = runtime; }
    @Override public void onRuntimeUnavailable() { WardJeiSmokeMod.runtime = null; }
}
