package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.chronicle.Chronicles;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * O que as naves fazem vira notícia na crônica do mundo (e corre como boato até o jogador): nave nova no estaleiro,
 * saque, carga entregue, mudança de moradores, nave perdida ou derrubada.
 */
final class ShipNews {
    private ShipNews() {}

    static void tell(NewsKind kind, @Nullable UUID settlement, String text) {
        if (settlement == null) return;
        try {
            Chronicles.record(kind, settlement, text);
        } catch (RuntimeException e) {
            LivingWorld.LOG.debug("Living World: crônica recusou notícia de nave: {}", e.toString());
        }
    }

    /** Nome da vila (ou "uma vila" se não se sabe). */
    static String town(@Nullable UUID settlement) {
        if (settlement == null) return "uma vila";
        try {
            String n = Chronicles.name(settlement);
            return n == null || n.isBlank() ? "uma vila" : n;
        } catch (RuntimeException e) {
            return "uma vila";
        }
    }
}
