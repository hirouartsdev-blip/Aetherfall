package dev.aetherfall.lwe.compat;

import net.neoforged.fml.ModList;

/**
 * Create Aeronautics (com Simulated e Sable): módulo opcional das naves.
 * Esta classe não toca em nenhuma classe desses mods; só diz se estão instalados.
 * O código que usa a API deles fica em {@code dev.aetherfall.lwe.ship.aero} e só é carregado se {@link #present()}.
 */
public final class AeronauticsCompat {
    private AeronauticsCompat() {}

    public static boolean present() {
        ModList m = ModList.get();
        return m != null && m.isLoaded("aeronautics") && m.isLoaded("simulated") && m.isLoaded("sable") && m.isLoaded("create");
    }
}
