package dev.aetherfall.lwe.sim.settlement;

import dev.aetherfall.lwe.sim.id.Key;

import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Povoados que surgem sozinhos: as regras que não dependem do Minecraft (limite, distância das outras vilas,
 * escolha do tipo pelo bioma) e a criação do povoado na simulação. Achar o lugar no mundo (chão firme, plano,
 * longe de construções de jogador, chunk carregado) fica no lado do mod.
 */
public final class Founding {
    private Founding() {}

    /** Longe o bastante de todas as vilas da mesma dimensão. */
    public static boolean farFromSettlements(Communities c, Location at, double minDistance) {
        for (Settlement s : c.settlements()) {
            if (!s.center().dimension().equals(at.dimension())) continue;
            if (s.center().horizontalDistance(at) < minDistance) return false;
        }
        return true;
    }

    /**
     * Quantos povoados (ruínas contam) já há na região de {@code regionSize} blocos de lado que contém {@code at}
     * (item 2.4: teto por região, para o servidor não lotar onde os jogadores ficam). As regiões são uma grade fixa.
     */
    public static int inRegion(Communities c, Location at, int regionSize) {
        long rx = Math.floorDiv((long) Math.floor(at.x()), regionSize), rz = Math.floorDiv((long) Math.floor(at.z()), regionSize);
        int n = 0;
        for (Settlement s : c.settlements()) {
            if (!s.center().dimension().equals(at.dimension())) continue;
            if (Math.floorDiv((long) Math.floor(s.center().x()), regionSize) == rx
                    && Math.floorDiv((long) Math.floor(s.center().z()), regionSize) == rz) n++;
        }
        return n;
    }

    /** Um tipo de povoado que serve para o bioma, sorteado pelo peso. Vazio: nenhum serve. */
    public static Optional<FoundingDef> pick(List<FoundingDef> defs, Predicate<String> biomeMatches, SplittableRandom random) {
        List<FoundingDef> ok = new ArrayList<>();
        int total = 0;
        for (FoundingDef d : defs) {
            if (d.weight() <= 0 || d.biomes().stream().noneMatch(biomeMatches)) continue;
            ok.add(d);
            total += d.weight();
        }
        if (total <= 0) return Optional.empty();
        int r = random.nextInt(total);
        for (FoundingDef d : ok) {
            r -= d.weight();
            if (r < 0) return Optional.of(d);
        }
        return Optional.empty();
    }

    /** Um nome ainda não usado: o primeiro livre da lista, ou um da lista com número. */
    public static String name(FoundingDef def, Communities c, SplittableRandom random) {
        List<String> names = def.names().isEmpty() ? List.of("Povoado") : def.names();
        for (int tries = 0; tries < names.size() * 2; tries++) {
            String n = names.get(random.nextInt(names.size()));
            if (c.settlements().stream().noneMatch(s -> s.name().equals(n))) return n;
        }
        String base = names.get(random.nextInt(names.size()));
        for (int k = 2; ; k++) {
            String n = base + " " + k;
            if (c.settlements().stream().noneMatch(s -> s.name().equals(n))) return n;
        }
    }

    /**
     * Cria o povoado e os moradores, com o kit de fundação. Respeita o limite de Personas: se não couber nem a
     * metade do grupo, nada é criado. Devolve o povoado criado.
     */
    public static Optional<Settlement> found(WorldSim sim, FoundingDef def, Location at, int radius, String name,
                                             long now) {
        if (sim.definitions().faction(def.faction()).isEmpty()) return Optional.empty();
        if (sim.personas().size() + def.size() / 2 > sim.config().maxPersonas()) return Optional.empty();
        Settlement s = new Settlement(UUID.randomUUID(), name, Optional.of(def.faction()), at, radius, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        if (populate(sim, def, s, at, now) == 0) {
            sim.communities().removeSettlement(s.id());
            return Optional.empty();
        }
        sim.foundingKit(s, def.provision(), def.provisionDays(), now);
        return Optional.of(s);
    }

    /**
     * Um grupo novo ocupa uma ruína (vila que ficou sem ninguém vivo): as casas, as estradas e o que sobrou no
     * estoque ficam; a vila passa a ser da facção do grupo. Assim o mundo não se enche de vilas vazias: só se
     * funda vila nova quando não há ruína para ocupar.
     */
    public static Optional<Settlement> resettle(WorldSim sim, FoundingDef def, Settlement ruin, long now) {
        if (!ruin.abandoned() || sim.definitions().faction(def.faction()).isEmpty()) return Optional.empty();
        if (sim.personas().size() + def.size() / 2 > sim.config().maxPersonas()) return Optional.empty();
        Optional<Key> oldFaction = ruin.faction();
        ruin.setFaction(Optional.of(def.faction()));
        ruin.setLeader(Optional.empty());
        if (populate(sim, def, ruin, ruin.center(), now) == 0) {
            ruin.setFaction(oldFaction);
            return Optional.empty();
        }
        ruin.setEmptySince(-1);
        sim.foundingKit(ruin, def.provision(), def.provisionDays(), now);
        return Optional.of(ruin);
    }

    /**
     * O acampamento não conseguiu construir nada onde nasceu (lugar apertado): o grupo se muda para {@code at}.
     * Nasce um povoado com o mesmo nome e a mesma facção, o estoque vai junto e os moradores passam a morar lá (perto de jogadores, andam até a vila nova); o lugar velho
     * deixa de existir (nada foi construído lá).
     */
    public static Optional<Settlement> relocate(WorldSim sim, Settlement old, Location at, long now) {
        if (old.abandoned() || old.faction().isEmpty()) return Optional.empty();
        Settlement s = new Settlement(UUID.randomUUID(), old.name(), old.faction(), at, old.radius(), List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        for (Key k : new ArrayList<>(old.stockpile().items())) {
            int n = old.stockpile().count(k);
            int moved = sim.stockIn(s, k, n, dev.aetherfall.lwe.sim.economy.StockReason.RETURNED, now);
            sim.stockOut(old, k, moved, dev.aetherfall.lwe.sim.economy.StockReason.WITHDRAWN, now);
        }
        for (UUID id : new ArrayList<>(old.residentList())) {
            sim.personas().get(id).filter(Persona::alive)
                    .ifPresent(p -> { sim.communities().moveOut(old, p.id()); sim.moveIn(s, p); });
        }
        sim.abandonSettlement(old);
        return Optional.of(s);
    }

    /** Há quanto tempo (em ticks) a vila está vazia; -1 se não está. */
    public static long ruinAge(Settlement s, long now) {
        return s.abandoned() ? now - s.emptySince() : -1;
    }

    private static int populate(WorldSim sim, FoundingDef def, Settlement s, Location at, long now) {
        int made = 0;
        for (FoundingDef.Member m : def.members()) {
            for (int i = 0; i < m.count(); i++) {
                String who = cap(m.species().path()) + " " + (sim.personas().size() + 1);
                Optional<Persona> p;
                try {
                    p = sim.createPersona(who, m.species(), Optional.of(def.faction()), at, now);
                } catch (IllegalArgumentException e) {
                    p = Optional.empty();
                }
                if (p.isEmpty()) continue;
                if (!sim.assignProfession(p.get(), m.profession())) continue;
                sim.moveIn(s, p.get());
                made++;
            }
        }
        return made;
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Id para os logs. */
    public static String describe(FoundingDef d) {
        return d.id() + " (" + d.faction() + ", " + d.size() + " moradores)";
    }
}
