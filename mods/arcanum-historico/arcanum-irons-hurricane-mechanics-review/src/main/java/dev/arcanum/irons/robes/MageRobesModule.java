package dev.arcanum.irons.robes;

import dev.arcanum.irons.robes.item.MageRobesItems;
import dev.arcanum.irons.robes.recipe.MageRobesRecipes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;

/** Optional integration surface for the Arcanum host mod. This package declares no @Mod entrypoint. */
public final class MageRobesModule {
    public static final String MOD_ID = "arcanum";

    /** Register the module's own components, items, and recipes on the existing Arcanum mod bus. */
    public static void register(IEventBus modBus) {
        MageRobesComponents.register(modBus);
        MageRobesItems.register(modBus);
        MageRobesRecipes.register(modBus);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            MageRobesClient.register(modBus);
        }
    }

    private MageRobesModule() { }
}
