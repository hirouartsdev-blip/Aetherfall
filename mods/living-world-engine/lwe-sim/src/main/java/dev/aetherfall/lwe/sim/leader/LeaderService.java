package dev.aetherfall.lwe.sim.leader;

import dev.aetherfall.lwe.sim.chronicle.Chronicle;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Líderes dos povoados. Todo povoado com gente tem um líder (uma Persona de verdade, com
 * personalidade e memória). A personalidade dele vira a {@link Agenda} do povoado: um chefe
 * agressivo deixa a vila mais disposta a atacar; um pacífico, menos. Quando o líder morre (ou vai
 * embora), outro assume, e o rumo pode mudar: isso vai para a crônica.
 *
 * <p>A opinião do líder sobre o jogador já pesa três vezes na reputação do povoado.
 */
public final class LeaderService {
    private final WorldSim sim;
    private int cursor;

    public LeaderService(WorldSim sim) {
        this.sim = sim;
    }

    public boolean slice(long now, Budget budget) {
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        while (cursor < all.size()) {
            if (!budget.hasTime()) return false;
            check(all.get(cursor++), now);
        }
        cursor = 0;
        return true;
    }

    /** O líder atual, se estiver vivo e morando no povoado. */
    public Optional<Persona> leaderOf(Settlement s) {
        return s.leader().filter(s.residents()::contains).flatMap(sim.personas()::get).filter(Persona::alive);
    }

    /** O rumo do povoado: o do líder; sem líder, crescer em paz. */
    public Agenda agendaOf(Settlement s) {
        return leaderOf(s).map(p -> Agenda.of(p.personality())).orElse(Agenda.BUILDER);
    }

    /** Vontade de guerra do povoado, a partir da vontade da facção e do líder. */
    public float militarism(Settlement s, float factionMilitarism) {
        return agendaOf(s).militarism(factionMilitarism);
    }

    /** Escolhe um líder se não houver um. Devolve o novo líder, se mudou. */
    public Optional<Persona> check(Settlement s, long now) {
        if (s.abandoned() || leaderOf(s).isPresent()) return Optional.empty();
        // Quando o líder morre, o povoado já o tirou da lista; a crônica ainda lembra quem era.
        Chronicle.Seen seen = sim.chronicle().book().seen().get(s.id());
        Optional<Persona> old = s.leader().or(() -> seen == null ? Optional.empty() : seen.leader).flatMap(sim.personas()::get);
        Persona best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (UUID id : s.residentList()) {
            Persona p = sim.personas().get(id).filter(Persona::alive).orElse(null);
            if (p == null) continue;
            double score = score(p, now);
            if (score > bestScore) {
                best = p;
                bestScore = score;
            }
        }
        if (best == null) return Optional.empty();
        s.setLeader(Optional.of(best.id()));
        announce(s, old, best, now);
        return Optional.of(best);
    }

    /** Quem a vila escolhe: os mais velhos, experientes, leais e corajosos; nobres primeiro. */
    static double score(Persona p, long now) {
        double age = Math.min(1.0, SimTime.days(Math.max(0, now - p.bornTick())) / 30.0);
        double vet = Math.min(1.0, p.veterancy() / 20.0);
        var t = p.personality();
        double s = age * 0.6 + vet * 0.6 + t.get(Trait.LOYALTY) * 0.4 + t.get(Trait.COURAGE) * 0.3 + t.get(Trait.SOCIABILITY) * 0.3;
        if (p.profession().filter(k -> k.path().equals("noble")).isPresent()) s += 2;
        // Desempate estável (não depende da ordem dos moradores).
        s += (p.id().getLeastSignificantBits() & 0xFFFF) / 1e7;
        return s;
    }

    private void announce(Settlement s, Optional<Persona> old, Persona now0, long now) {
        Agenda next = Agenda.of(now0.personality());
        if (old.isPresent() && !old.get().alive()) {
            sim.chronicle().record(NewsKind.LEADER_DIED, s.id(), old.get().name() + ", líder de " + s.name() + ", morreu.", now);
        }
        String text;
        if (old.isPresent()) {
            Agenda before = Agenda.of(old.get().personality());
            text = now0.name() + " agora lidera " + s.name() + (before == next
                    ? " e deve seguir o mesmo caminho: " + next.goal() + "."
                    : ". O rumo mudou: antes era " + before.goal() + ", agora é " + next.goal() + ".");
        } else {
            text = now0.name() + " agora lidera " + s.name() + " e quer " + next.goal() + ".";
        }
        sim.chronicle().record(NewsKind.NEW_LEADER, s.id(), text, now);
        // A crônica não precisa anotar a troca de novo na passada do observador.
        Chronicle.Seen seen = sim.chronicle().book().seen().get(s.id());
        if (seen != null) seen.leader = s.leader();
    }
}
