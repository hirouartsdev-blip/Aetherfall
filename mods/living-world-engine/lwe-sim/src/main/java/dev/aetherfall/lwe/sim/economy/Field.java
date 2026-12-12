package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

/** Uma lavoura: vários canteiros da mesma cultura, plantados juntos. */
public final class Field {
    public static final long FALLOW = -1;

    public static final Codec<Field> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("crop").forGetter(Field::crop),
            Codec.intRange(0, 100_000).fieldOf("plots").forGetter(Field::plots),
            Codec.LONG.optionalFieldOf("planted_at", FALLOW).forGetter(Field::plantedAt),
            Codec.intRange(0, 100_000).optionalFieldOf("sown", 0).forGetter(Field::sown)
    ).apply(i, Field::new));

    private Key crop;
    private int plots;
    private long plantedAt;
    private int sown;

    public Field(Key crop, int plots, long plantedAt, int sown) {
        this.crop = crop;
        this.plots = plots;
        this.plantedAt = plantedAt;
        this.sown = sown;
    }

    public static Field fallow(Key crop, int plots) {
        return new Field(crop, plots, FALLOW, 0);
    }

    public Key crop() { return crop; }
    public int plots() { return plots; }
    public long plantedAt() { return plantedAt; }
    /** Canteiros semeados agora (pode ser menos que {@link #plots()} se faltou semente). */
    public int sown() { return sown; }
    public boolean planted() { return plantedAt != FALLOW && sown > 0; }

    public void setCrop(Key crop) { this.crop = crop; }
    public void grow(int morePlots) { this.plots += morePlots; }

    void sow(long now, int count) {
        this.plantedAt = now;
        this.sown = count;
    }

    void clear() {
        this.plantedAt = FALLOW;
        this.sown = 0;
    }
}
