package dev.aetherfall.lwe.sim.life;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Inventário abstrato: quantidade por item, limitado em pilhas (como os espaços de um baú).
 * É usado por cada Persona (o que ela carrega) e pelo estoque do assentamento.
 * Itens com dados extras (encantamentos, nomes) não cabem aqui; entram quando o comércio precisar.
 */
public final class Inventory {
    public static final int STACK = 64;

    public record Stack(Key item, int count) {
        public static final Codec<Stack> CODEC = RecordCodecBuilder.create(i -> i.group(
                Key.CODEC.fieldOf("item").forGetter(Stack::item),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("count").forGetter(Stack::count)
        ).apply(i, Stack::new));
    }

    public static final Codec<Inventory> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, 100_000).fieldOf("slots").forGetter(Inventory::slots),
            Stack.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(Inventory::stacks)
    ).apply(i, Inventory::new));

    private int slots;
    private final Object2IntLinkedOpenHashMap<Key> counts = new Object2IntLinkedOpenHashMap<>();

    public Inventory(int slots) {
        this.slots = slots;
    }

    /** Ao carregar um save, aceita o que vier mesmo que passe do limite (o limite pode ter mudado). */
    private Inventory(int slots, List<Stack> stacks) {
        this(slots);
        for (Stack s : stacks) counts.addTo(s.item(), s.count());
    }

    public int slots() { return slots; }

    public void setSlots(int slots) { this.slots = Math.max(0, slots); }

    public int count(Key item) {
        return counts.getInt(item);
    }

    public int total() {
        int t = 0;
        for (int c : counts.values()) t += c;
        return t;
    }

    public boolean isEmpty() {
        return counts.isEmpty();
    }

    public Set<Key> items() {
        return Collections.unmodifiableSet(counts.keySet());
    }

    public Map<Key, Integer> asMap() {
        return Collections.unmodifiableMap(counts);
    }

    /** Pilhas ocupadas (cada item ocupa teto(quantidade / 64)). */
    public int usedSlots() {
        int used = 0;
        for (int c : counts.values()) used += (c + STACK - 1) / STACK;
        return used;
    }

    /** Quanto deste item ainda cabe. */
    public int room(Key item) {
        int have = counts.getInt(item);
        int freeInLast = have % STACK == 0 ? 0 : STACK - have % STACK;
        int freeSlots = Math.max(0, slots - usedSlots());
        return freeInLast + freeSlots * STACK;
    }

    /** Guarda até {@code amount}; devolve quanto coube. */
    public int add(Key item, int amount) {
        if (amount <= 0) return 0;
        int accepted = Math.min(amount, room(item));
        if (accepted > 0) counts.addTo(item, accepted);
        return accepted;
    }

    /** Retira até {@code amount}; devolve quanto saiu. */
    public int remove(Key item, int amount) {
        if (amount <= 0) return 0;
        int have = counts.getInt(item);
        int taken = Math.min(have, amount);
        if (taken == have) counts.removeInt(item);
        else if (taken > 0) counts.put(item, have - taken);
        return taken;
    }

    /** Primeiro item que satisfaz o filtro, na ordem em que foram guardados. */
    public Key first(Predicate<Key> filter) {
        for (Key k : counts.keySet()) if (filter.test(k)) return k;
        return null;
    }

    /** O item com maior valor (ex.: nutrição) acima de zero, ou null. */
    public Key best(java.util.function.ToIntFunction<Key> value) {
        Key best = null;
        int top = 0;
        for (Key k : counts.keySet()) {
            int v = value.applyAsInt(k);
            if (v > top) {
                top = v;
                best = k;
            }
        }
        return best;
    }

    /** Move até {@code amount} deste item para outro inventário; devolve quanto foi movido. */
    public int transferTo(Inventory other, Key item, int amount) {
        int moving = Math.min(Math.min(amount, count(item)), other.room(item));
        if (moving <= 0) return 0;
        remove(item, moving);
        other.add(item, moving);
        return moving;
    }

    public List<Stack> stacks() {
        List<Stack> out = new ArrayList<>(counts.size());
        for (var e : counts.object2IntEntrySet()) out.add(new Stack(e.getKey(), e.getIntValue()));
        return out;
    }
}
