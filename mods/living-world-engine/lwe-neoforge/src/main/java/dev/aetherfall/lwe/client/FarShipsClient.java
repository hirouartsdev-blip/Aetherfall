package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.ship.far.FarShips;

/** Liga o pacote das naves distantes ao desenho do DH, só se o Distant Horizons estiver instalado no cliente. */
public final class FarShipsClient {
    private FarShipsClient() {}

    public static void init() {
        if (net.neoforged.fml.ModList.get().isLoaded("distanthorizons")) { FarShips.clientSink = FarShipsDh::update; dev.aetherfall.lwe.ship.far.FarShapes.clientSink = FarShipsDh::shape; }
    }
}
