package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.ArrayList;
import java.util.List;

/** Os animais de uma espécie num cercado do assentamento. */
public final class Herd {
    public static final Codec<Herd> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("animal").forGetter(Herd::animal),
            Codec.intRange(0, 100_000).fieldOf("adults").forGetter(Herd::adults),
            Codec.LONG.listOf().optionalFieldOf("young_born_at", List.of()).forGetter(h -> List.copyOf(h.young)),
            Codec.intRange(0, 100_000).fieldOf("capacity").forGetter(Herd::capacity),
            Codec.LONG.optionalFieldOf("last_breed", Long.MIN_VALUE / 2).forGetter(h -> h.lastBreed),
            Codec.LONG.optionalFieldOf("last_product", Long.MIN_VALUE / 2).forGetter(h -> h.lastProduct)
    ).apply(i, Herd::new));

    private final Key animal;
    private int adults;
    private final List<Long> young;
    private int capacity;
    long lastBreed;
    long lastProduct;

    public Herd(Key animal, int adults, List<Long> young, int capacity, long lastBreed, long lastProduct) {
        this.animal = animal;
        this.adults = adults;
        this.young = new ArrayList<>(young);
        this.capacity = capacity;
        this.lastBreed = lastBreed;
        this.lastProduct = lastProduct;
    }

    public static Herd empty(Key animal, int capacity) {
        return new Herd(animal, 0, List.of(), capacity, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2);
    }

    public Key animal() { return animal; }
    public int adults() { return adults; }
    public int youngCount() { return young.size(); }
    public int total() { return adults + young.size(); }
    /** Quantos animais o cercado comporta. */
    public int capacity() { return capacity; }
    public boolean full() { return total() >= capacity; }

    public void enlarge(int more) { capacity += more; }
    public void addAdult() { adults++; }
    public void removeAdult() { adults--; }
    void born(long now) { young.add(now); }

    /** Filhotes que já cresceram viram adultos. */
    int growUp(long now, int growUpTicks) {
        int grown = 0;
        var it = young.iterator();
        while (it.hasNext()) {
            if (now - it.next() >= growUpTicks) {
                it.remove();
                adults++;
                grown++;
            }
        }
        return grown;
    }
}
