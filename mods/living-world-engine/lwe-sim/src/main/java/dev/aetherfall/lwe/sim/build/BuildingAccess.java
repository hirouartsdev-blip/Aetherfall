package dev.aetherfall.lwe.sim.build;

import dev.aetherfall.lwe.sim.id.Key;

/** Porta de entrada da economia para mexer numa obra (entregar material e avançar). */
public final class BuildingAccess {
    private BuildingAccess() {}

    public static void deliver(Building b, Key item, int n) {
        b.deliver(item, n);
    }

    /** Avança até {@code steps} passos, limitado pelo material entregue; devolve quantos avançou. */
    public static int advance(Building b, int steps) {
        return b.advance(steps);
    }
}
