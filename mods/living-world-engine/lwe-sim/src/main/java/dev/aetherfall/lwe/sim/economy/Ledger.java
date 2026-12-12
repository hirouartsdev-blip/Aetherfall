package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Inventory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Livro-caixa do estoque de um assentamento: para cada item, o saldo de abertura e o total
 * movimentado por motivo. Reconciliar é conferir que abertura + movimentos = estoque atual.
 *
 * <p>Grava só os totais (tamanho fixo por item, não cresce com o tempo). Os últimos lançamentos
 * ficam só em memória, para diagnóstico.
 */
public final class Ledger {
    public static final int RECENT = 32;

    /** Um lançamento: {@code delta} positivo entrou, negativo saiu. */
    public record Entry(long tick, Key item, int delta, StockReason reason) {}

    record Line(Key item, long opening, Map<StockReason, Long> flows) {
        static final Codec<Line> CODEC = RecordCodecBuilder.create(i -> i.group(
                Key.CODEC.fieldOf("item").forGetter(Line::item),
                Codec.LONG.optionalFieldOf("opening", 0L).forGetter(Line::opening),
                Codec.unboundedMap(StockReason.CODEC, Codec.LONG).optionalFieldOf("flows", Map.of()).forGetter(Line::flows)
        ).apply(i, Line::new));
    }

    public static final Codec<Ledger> CODEC = Line.CODEC.listOf().xmap(Ledger::fromLines, Ledger::lines);

    private final Map<Key, Long> opening = new LinkedHashMap<>();
    private final Map<Key, EnumMap<StockReason, Long>> flows = new LinkedHashMap<>();
    private final Deque<Entry> recent = new ArrayDeque<>();

    public Ledger() {}

    /** Livro novo para um estoque que já existia (saves antigos): o que há vira saldo de abertura. */
    public static Ledger openingFrom(Inventory stock) {
        Ledger l = new Ledger();
        stock.asMap().forEach((k, v) -> l.opening.put(k, (long) v));
        return l;
    }

    private static Ledger fromLines(List<Line> lines) {
        Ledger l = new Ledger();
        for (Line line : lines) {
            if (line.opening() != 0) l.opening.put(line.item(), line.opening());
            if (!line.flows().isEmpty()) l.flows.put(line.item(), new EnumMap<>(line.flows()));
        }
        return l;
    }

    private List<Line> lines() {
        List<Line> out = new ArrayList<>();
        for (Key item : items()) {
            out.add(new Line(item, opening.getOrDefault(item, 0L), Map.copyOf(flows.getOrDefault(item, new EnumMap<>(StockReason.class)))));
        }
        return out;
    }

    public void record(long tick, Key item, int delta, StockReason reason) {
        if (delta == 0) return;
        flows.computeIfAbsent(item, k -> new EnumMap<>(StockReason.class)).merge(reason, (long) delta, Long::sum);
        recent.addLast(new Entry(tick, item, delta, reason));
        if (recent.size() > RECENT) recent.removeFirst();
    }

    public Set<Key> items() {
        Set<Key> out = new TreeSet<>(java.util.Comparator.comparing(Key::toString));
        out.addAll(opening.keySet());
        out.addAll(flows.keySet());
        return out;
    }

    public long opening(Key item) {
        return opening.getOrDefault(item, 0L);
    }

    /** Total movimentado deste item por este motivo (com sinal). */
    public long flow(Key item, StockReason reason) {
        EnumMap<StockReason, Long> f = flows.get(item);
        return f == null ? 0 : f.getOrDefault(reason, 0L);
    }

    /** Soma de todos os movimentos deste item. */
    public long net(Key item) {
        EnumMap<StockReason, Long> f = flows.get(item);
        if (f == null) return 0;
        long n = 0;
        for (long v : f.values()) n += v;
        return n;
    }

    /** Total de um motivo somando todos os itens. */
    public long total(StockReason reason) {
        long n = 0;
        for (EnumMap<StockReason, Long> f : flows.values()) n += f.getOrDefault(reason, 0L);
        return n;
    }

    /** Itens em que abertura + movimentos não bate com o estoque. Vazio = livro em dia. */
    public List<String> reconcile(Inventory stock) {
        List<String> problems = new ArrayList<>();
        Set<Key> all = items();
        all.addAll(stock.items());
        for (Key item : all) {
            long expected = opening(item) + net(item);
            if (expected != stock.count(item)) {
                problems.add(item + ": livro diz " + expected + ", estoque tem " + stock.count(item));
            }
        }
        return problems;
    }

    public List<Entry> recent() {
        return Collections.unmodifiableList(new ArrayList<>(recent));
    }
}
