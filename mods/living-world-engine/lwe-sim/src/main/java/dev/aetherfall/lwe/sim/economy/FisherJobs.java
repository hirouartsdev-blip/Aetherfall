package dev.aetherfall.lwe.sim.economy;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A vila escolhe pescadores sozinha (item 3.6). Com água boa por perto (o coletável de peixe acha bastante água no
 * levantamento) e gente suficiente, um coletor ou carregador vira pescador, se a espécie dele sabe pescar. Vila grande
 * ou com fome pode ter mais um; com a despensa cheia, não aumenta.
 */
public final class FisherJobs {
    /** A vila só tem pescador com este tanto de gente (antes disso, todos ajudam a crescer). */
    public static final int MIN_RESIDENTS = 6;
    /** Água mínima (fração do "bastante" do coletável de peixe) para valer pescar. */
    public static final float MIN_WATER = 0.4f;

    private FisherJobs() {}

    /** Uma vez por dia. Devolve quantos mudaram de ofício. */
    public static int rebalance(WorldSim sim, Settlement s) {
        GatherDef fish = null;
        for (GatherDef g : sim.gatherables()) if (g.item().equals(SettlementEconomy.COD)) fish = g;
        if (fish == null || fish.availability(s.survey()) < MIN_WATER) return 0;
        List<Persona> people = new ArrayList<>();
        for (UUID id : s.residentList()) sim.personas().get(id).filter(Persona::alive).ifPresent(people::add);
        if (people.size() < MIN_RESIDENTS) return 0;
        long fishers = people.stream().filter(p -> sim.professionOf(p).map(d -> d.work() == WorkKind.FISH).orElse(false)).count();
        float reserve = sim.reserveDays(s);
        int want = 1 + (people.size() >= 20 ? 1 : 0) + (reserve < sim.economyConfig().reserveDays() ? 1 : 0);
        if (reserve >= 2f * sim.economyConfig().reserveDays()) want = 1;
        if (fishers >= want) return 0;
        long gatherers = people.stream().filter(p -> sim.professionOf(p).map(d -> d.work() == WorkKind.GATHER).orElse(false)).count();
        int moved = 0;
        for (WorkKind from : List.of(WorkKind.HAUL, WorkKind.TRADE, WorkKind.GATHER)) {
            for (Persona p : people) {
                if (fishers >= want) return moved;
                ProfessionDef cur = sim.professionOf(p).orElse(null);
                if (cur == null || cur.work() != from || cur.armed() || sim.isAway(p.id())) continue;
                if (from == WorkKind.GATHER && gatherers <= 2) continue; // a vila não fica sem coletor
                Optional<Key> target = sim.definitions().species(p.species()).flatMap(sp -> sp.professions().stream()
                        .filter(k -> sim.definitions().profession(k).map(d -> d.work() == WorkKind.FISH).orElse(false)).findFirst());
                if (target.isPresent() && sim.assignProfession(p, target.get())) {
                    fishers++;
                    moved++;
                    if (from == WorkKind.GATHER) gatherers--;
                }
            }
        }
        return moved;
    }
}
