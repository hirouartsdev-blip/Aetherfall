package dev.aetherfall.world;

import terrablender.api.Region;
import terrablender.api.RegionType;
import terrablender.api.Regions;

/** Original Overworld region generators yield to the unified biome source. */
public final class RegionGate {
    public static void register(Region region) {
        if (region.getType() != RegionType.OVERWORLD) Regions.register(region);
    }
}
