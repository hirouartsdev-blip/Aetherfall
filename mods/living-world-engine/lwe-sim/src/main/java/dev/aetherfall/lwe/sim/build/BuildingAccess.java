package dev.aetherfall.lwe.sim.build;

import dev.aetherfall.lwe.sim.id.Key;

/** Porta de entrada para a economia mexer no andamento de uma obra (entregas e passos). */
public final class BuildingAccess {
    private BuildingAccess() {}

    public static void deliver(Building b, Key item, int amount) { b.deliver(item, amount); }
    public static int advance(Building b, int steps) { return b.advance(steps); }
}
