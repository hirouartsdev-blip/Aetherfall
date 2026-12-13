package dev.aetherfall.lwe.sim.time;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Agendador central com orçamento de tempo por tick.
 *
 * <p>Todo o trabalho periódico da simulação passa por aqui: nenhum sistema roda sozinho no tick
 * do servidor. Cada tick recebe um orçamento (por exemplo 2 ms). Os trabalhos vencidos rodam em
 * rodízio até o orçamento acabar; o que sobra continua no tick seguinte. Assim, 500 NPCs ou 5
 * não mudam o custo por tick, só o tempo para completar um ciclo.
 */
public final class BudgetScheduler {
    private final LongSupplier nanoClock;
    private final List<Entry> entries = new ArrayList<>();
    private int cursor;

    public BudgetScheduler(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
    }

    public BudgetScheduler() {
        this(System::nanoTime);
    }

    /** Registra um trabalho que roda a cada {@code intervalTicks}, começando após {@code offsetTicks}. */
    public synchronized void register(String name, long intervalTicks, long offsetTicks, Job job) {
        if (intervalTicks < 1) throw new IllegalArgumentException("Intervalo deve ser ≥ 1");
        for (Entry e : entries) {
            if (e.name.equals(name)) throw new IllegalArgumentException("Trabalho repetido: " + name);
        }
        entries.add(new Entry(name, intervalTicks, offsetTicks, job));
    }

    public synchronized boolean unregister(String name) {
        return entries.removeIf(e -> e.name.equals(name));
    }

    /** Roda os trabalhos vencidos dentro do orçamento. Retorna quantos foram chamados. */
    public synchronized int tick(long tick, long budgetNanos) {
        if (entries.isEmpty()) return 0;
        long start = nanoClock.getAsLong();
        Budget budget = new Budget(nanoClock, start + budgetNanos);
        int n = entries.size();
        int called = 0;
        for (int i = 0; i < n; i++) {
            Entry e = entries.get((cursor + i) % n);
            if (!e.isDue(tick)) continue;
            if (called > 0 && !budget.hasTime()) {
                // Sem tempo: os vencidos restantes ficam para o próximo tick.
                for (int j = i; j < n; j++) {
                    Entry rest = entries.get((cursor + j) % n);
                    if (rest.isDue(tick)) rest.deferrals++;
                }
                cursor = (cursor + i) % n;
                return called;
            }
            long t0 = nanoClock.getAsLong();
            boolean done;
            try {
                done = e.job.run(tick, budget);
            } catch (RuntimeException ex) {
                e.failures++;
                e.lastError = ex.toString();
                done = true; // não trava o agendador; o erro aparece no diagnóstico
            }
            long spent = nanoClock.getAsLong() - t0;
            e.record(spent, budgetNanos);
            called++;
            if (done) {
                e.cycles++;
                e.inCycle = false;
                e.nextDue = tick + e.interval;
            } else {
                e.inCycle = true;
            }
        }
        cursor = (cursor + 1) % n;
        return called;
    }

    public synchronized List<JobStats> stats() {
        List<JobStats> out = new ArrayList<>();
        for (Entry e : entries) out.add(e.snapshot());
        return Collections.unmodifiableList(out);
    }

    public synchronized void resetStats() {
        for (Entry e : entries) e.resetStats();
    }

    /** Fotografia das métricas de um trabalho, para o comando de diagnóstico. */
    public record JobStats(String name, long interval, long calls, long cycles, long totalNanos,
                           long maxNanos, long overBudget, long deferrals, long failures, String lastError) {
        public double avgMicros() {
            return calls == 0 ? 0 : totalNanos / 1000.0 / calls;
        }
    }

    private static final class Entry {
        final String name;
        final long interval;
        final Job job;
        long nextDue;
        boolean inCycle;
        long calls, cycles, totalNanos, maxNanos, overBudget, deferrals, failures;
        String lastError;

        Entry(String name, long interval, long offset, Job job) {
            this.name = name;
            this.interval = interval;
            this.job = job;
            this.nextDue = offset;
        }

        boolean isDue(long tick) {
            return inCycle || tick >= nextDue;
        }

        void record(long spent, long budget) {
            calls++;
            totalNanos += spent;
            if (spent > maxNanos) maxNanos = spent;
            if (spent > budget) overBudget++;
        }

        void resetStats() {
            calls = cycles = totalNanos = maxNanos = overBudget = deferrals = failures = 0;
            lastError = null;
        }

        JobStats snapshot() {
            return new JobStats(name, interval, calls, cycles, totalNanos, maxNanos, overBudget, deferrals, failures, lastError);
        }
    }
}
