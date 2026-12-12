package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.rumor.Courier;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.SimConfig;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Carga sem Minecraft: 50 assentamentos × 40 Personas (2.000), 100 dias de boatos, mensageiros
 * e perdão passando pelo agendador com orçamento de 2 ms por tick. Mede o pior tick.
 */
class ScaleTest {
    record Result(long starved, long knowers, long maxTickNanos, long digest, long over3ms, long p999, String worstJob) {}

    static Result run(long seed) {
        WorldSim w = world(seed, new SimConfig(5000, 32, 16, 0.8f, 0.15f, 4, 8, 4));
        w.setCatalog(LifeTest.FOOD);
        SplittableRandom r = new SplittableRandom(seed);
        List<Settlement> settlements = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            Settlement s = settlement(w, "s" + i, i % 2 == 0 ? MOSSFANG_CLAN : IRONBELLY_CLAN, r.nextInt(-20000, 20000), r.nextInt(-20000, 20000));
            settlements.add(s);
            for (int j = 0; j < 40; j++) resident(w, s, "p" + i + "-" + j, j % 5 == 0 ? OGRE : GOBLIN);
            // Comida para os 100 dias (senão todos morrem de fome, que é o comportamento correto).
            s.stockpile().setSlots(300);
            w.stockIn(s, LifeTest.BREAD, 300 * 64, StockReason.ADMIN, 0);
        }
        List<UUID> players = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        long maxTick = 0;
        long[] samples = new long[(int) (100 * SimTime.TICKS_PER_DAY / 20)];
        int n = 0;
        long over = 0;
        long days = 100;
        for (long tick = 0; tick < days * SimTime.TICKS_PER_DAY; tick += 20) {
            // A cada meio dia acontece algo em algum assentamento e alguém viaja.
            if (tick % 12_000 == 0) {
                Settlement s = settlements.get(r.nextInt(settlements.size()));
                List<UUID> res = s.residentList();
                Persona victim = w.personas().get(res.get(r.nextInt(res.size()))).orElseThrow();
                Deed d = Deed.values()[r.nextInt(Deed.values().length)];
                Rumor fact = new Rumor(new UUID(seed, tick), d, Subject.player(players.get(r.nextInt(3))), victim.asSubject(),
                        victim.faction(), victim.home(), tick, Optional.of(s.center()), 1f);
                List<Persona> witnesses = new ArrayList<>();
                for (int k = 0; k < 3; k++) w.personas().get(res.get(r.nextInt(res.size()))).ifPresent(witnesses::add);
                w.witness(fact, witnesses, tick);
                Settlement to = settlements.get(r.nextInt(settlements.size()));
                if (to != s) w.dispatchCourier(Courier.Kind.TRADER, s, to, tick, 0.25, Optional.empty());
            }
            long t0 = System.nanoTime();
            w.scheduler().tick(tick, 2_000_000);
            long spent = System.nanoTime() - t0;
            maxTick = Math.max(maxTick, spent);
            samples[n++] = spent;
            if (spent > 3_000_000 && tick > 20 * SimTime.TICKS_PER_DAY) over++;
        }
        for (Settlement s : settlements) {
            assertTrue(s.ledger().reconcile(s.stockpile()).isEmpty(), "livro de " + s.name() + " fora de conciliação");
        }
        long knowers = w.personas().all().stream().filter(p -> !w.rumors().knownBy(p.id()).isEmpty()).count();
        long digest = 0;
        for (Persona p : w.personas().all()) digest = digest * 31 + p.mind().memory().size() + 7L * w.rumors().knownBy(p.id()).size();
        long[] sorted = java.util.Arrays.copyOf(samples, n);
        java.util.Arrays.sort(sorted);
        String worst = w.scheduler().stats().stream().max(java.util.Comparator.comparingLong(x -> x.maxNanos()))
                .map(x -> x.name() + " " + x.maxNanos() / 1000 + "µs").orElse("");
        long starved = w.personas().all().stream().filter(p -> !p.alive()).count();
        return new Result(starved, knowers, maxTick, digest, over, sorted[(int) (n * 0.999)], worst);
    }

    @Test
    void twoThousandPersonasForAHundredDays() {
        long t0 = System.nanoTime();
        Result res = run(2024);
        double seconds = (System.nanoTime() - t0) / 1e9;
        System.out.printf("ScaleTest: %.1f s para 100 dias; pior tick %.2f ms; p99.9 %.3f ms; ticks > 3 ms após aquecer: %d; pior trabalho: %s; %d Personas sabem de algo%n",
                seconds, res.maxTickNanos() / 1e6, res.p999() / 1e6, res.over3ms(), res.worstJob(), res.knowers());
        assertTrue(res.knowers() > 100, "os boatos circularam");
        assertEquals(0, res.starved(), "com comida no estoque ninguém morre de fome");
        assertTrue(seconds < 120, "100 dias simulados em menos de 2 minutos");
        // O orçamento é verificado entre unidades de trabalho: um tick pode passar um pouco.
        assertTrue(res.maxTickNanos() < 25_000_000, "nenhum tick acima de 25 ms: " + res.maxTickNanos() / 1e6 + " ms");
    }

    @Test
    void sameSeedSameHistory() {
        // Sem limite de tempo real influenciando o resultado: o orçamento é generoso e o mundo pequeno.
        assertEquals(smallRun(77), smallRun(77));
    }

    static long smallRun(long seed) {
        WorldSim w = world(seed);
        Settlement a = settlement(w, "a", MOSSFANG_CLAN, 0, 0);
        List<Persona> folk = new ArrayList<>();
        for (int i = 0; i < 20; i++) folk.add(resident(w, a, "x" + i, GOBLIN));
        w.witness(new Rumor(new UUID(1, 1), Deed.STOLE_FROM_COMMUNITY, Subject.player(new UUID(9, 9)), Subject.settlement(a.id()),
                Optional.of(MOSSFANG_CLAN), Optional.of(a.id()), 0, Optional.empty(), 1f), folk.subList(0, 2), 0);
        for (int d = 1; d < 20; d++) w.gossipIn(a, d * SimTime.TICKS_PER_DAY);
        long digest = 0;
        for (Persona p : folk) digest = digest * 31 + w.rumors().knownBy(p.id()).stream().mapToInt(k -> k.hops() + 1).sum();
        return digest;
    }
}
