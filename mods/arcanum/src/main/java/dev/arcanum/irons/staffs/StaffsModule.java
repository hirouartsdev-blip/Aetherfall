package dev.arcanum.irons.staffs;

import dev.arcanum.irons.staffs.client.StaffsClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;

/** Staffs from the Blockbench collection: Iron's staffs whose crystals glow (and float/spin) when casting. */
public final class StaffsModule {
    public static final String MOD_ID = "arcanum";

    public static void register(IEventBus modBus) {
        StaffsComponents.register(modBus);
        StaffsItems.register(modBus);
        StaffGlowServer.register();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            StaffsClient.register(modBus);
        }
    }

    private StaffsModule() { }
}
