package dev.aetherfall.lwe.sim.economy;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reserva para as naves (pedido da parte das naves): vila de nível Vila ou mais (é ela que tem estaleiro) guarda
 * carvão e pedregulho para abastecer as naves da facção (ShipSupply tira carvão ou carvão vegetal, e faz cada bala de
 * canhão com 2 pedregulhos). O carvão vegetal sai da madeira do estoque, queimada na fornalha pelo artesão; se faltar,
 * uma caravana de vila amiga traz carvão ou carvão vegetal.
 */
public final class PortReserve {
    public static final Key COAL = new Key("minecraft", "coal"), CHARCOAL = new Key("minecraft", "charcoal"),
            COBBLE = new Key("minecraft", "cobblestone");
    /** Carvão (dos dois tipos, somados) que a vila guarda para as naves. */
    public static final int FUEL = 32;
    /** Pedregulho a mais para munição (24 balas). */
    public static final int AMMO_STONE = 48;

    private PortReserve() {}

    public static Map<Key, Integer> of(Settlement s) {
        if (s.tier().ordinal() < SettlementTier.VILLAGE.ordinal()) return Map.of();
        Map<Key, Integer> out = new LinkedHashMap<>();
        out.put(CHARCOAL, FUEL);
        out.put(COBBLE, AMMO_STONE);
        return out;
    }

    /** Quanto a vila "tem" de um item para a reserva: carvão mineral conta como carvão vegetal. */
    public static int have(Settlement s, Key item) {
        int n = s.stockpile().count(item);
        return item.equals(CHARCOAL) ? n + s.stockpile().count(COAL) : n;
    }
}
