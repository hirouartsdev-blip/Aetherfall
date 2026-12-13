package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.event.EventBus;
import dev.aetherfall.lwe.sim.event.DomainEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class SchedulerTest {
    /** Relógio falso: cada trabalho "gasta" o tempo que quisermos. */
    private final AtomicLong now = new AtomicLong();

    @Test
    void stopsWhenBudgetIsSpentAndResumesNextTick() {
        BudgetScheduler s = new BudgetScheduler(now::get);
        List<String> ran = new ArrayList<>();
        for (String name : List.of("a", "b", "c")) {
            s.register(name, 1, 0, (tick, budget) -> {
                ran.add(name);
                now.addAndGet(1_000_000); // 1 ms cada
                return true;
            });
        }
        s.tick(0, 1_500_000); // orçamento de 1,5 ms: cabem 2 trabalhos
        assertEquals(List.of("a", "b"), ran);
        ran.clear();
        s.tick(1, 1_500_000);
        assertEquals("c", ran.get(0), "o trabalho adiado roda primeiro no tick seguinte");
        assertTrue(s.stats().stream().anyMatch(x -> x.deferrals() > 0));
    }

    @Test
    void slicedJobContinuesUntilDone() {
        BudgetScheduler s = new BudgetScheduler(now::get);
        AtomicInteger cursor = new AtomicInteger();
        AtomicInteger cycles = new AtomicInteger();
        s.register("fatiado", 100, 0, (tick, budget) -> {
            while (cursor.get() < 10) {
                if (!budget.hasTime()) return false;
                cursor.incrementAndGet();
                now.addAndGet(400_000);
            }
            cursor.set(0);
            cycles.incrementAndGet();
            return true;
        });
        int ticks = 0;
        while (cycles.get() == 0 && ticks < 50) s.tick(ticks++, 1_000_000);
        assertEquals(1, cycles.get());
        assertTrue(ticks > 1, "10 unidades de 0,4 ms não cabem em 1 ms: precisa de vários ticks");
        s.tick(ticks, 1_000_000);
        assertEquals(1, cycles.get(), "depois do ciclo, espera o intervalo");
    }

    @Test
    void failingJobDoesNotStopOthers() {
        BudgetScheduler s = new BudgetScheduler(now::get);
        AtomicInteger ok = new AtomicInteger();
        s.register("quebrado", 1, 0, (t, b) -> { throw new IllegalStateException("bug"); });
        s.register("bom", 1, 0, (t, b) -> { ok.incrementAndGet(); return true; });
        s.tick(0, 5_000_000);
        assertEquals(1, ok.get());
        assertEquals(1, s.stats().get(0).failures());
    }

    record Ping(long tick, int n) implements DomainEvent {}

    @Test
    void eventBusDeliversNestedEventsInOrderWithoutRecursion() {
        EventBus bus = new EventBus();
        List<Integer> seen = new ArrayList<>();
        bus.subscribe(Ping.class, p -> {
            seen.add(p.n());
            if (p.n() < 3) bus.publish(new Ping(0, p.n() + 1));
        });
        bus.subscribe(Ping.class, p -> seen.add(100 + p.n()));
        bus.publish(new Ping(0, 1));
        assertEquals(List.of(1, 101, 2, 102, 3, 103), seen);
    }
}
