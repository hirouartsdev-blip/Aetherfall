package dev.aetherfall.lwe.sim.civ;

import com.mojang.serialization.Codec;

import java.util.EnumMap;
import java.util.Map;
import java.util.random.RandomGenerator;

/** Personalidade fixa de um indivíduo: um valor de 0 a 1 por {@link Trait}. */
public final class Personality {
    private static final Trait[] TRAITS = Trait.values();
    public static final Codec<Personality> CODEC = Codec.unboundedMap(Trait.CODEC, Codec.floatRange(0f, 1f))
            .xmap(Personality::of, Personality::asMap);

    private final float[] values;

    private Personality(float[] values) {
        this.values = values;
    }

    public static Personality neutral() {
        float[] v = new float[TRAITS.length];
        java.util.Arrays.fill(v, 0.5f);
        return new Personality(v);
    }

    /** Traços ausentes ficam em 0,5. */
    public static Personality of(Map<Trait, Float> map) {
        float[] v = new float[TRAITS.length];
        for (Trait t : TRAITS) v[t.ordinal()] = clamp(map.getOrDefault(t, 0.5f));
        return new Personality(v);
    }

    /** Sorteia a partir das tendências da espécie. Mesma semente → mesma personalidade. */
    public static Personality roll(SpeciesDef species, RandomGenerator random) {
        float[] v = new float[TRAITS.length];
        for (Trait t : TRAITS) v[t.ordinal()] = species.inclination(t).roll(random);
        return new Personality(v);
    }

    public float get(Trait trait) {
        return values[trait.ordinal()];
    }

    public Personality with(Trait trait, float value) {
        float[] v = values.clone();
        v[trait.ordinal()] = clamp(value);
        return new Personality(v);
    }

    public Map<Trait, Float> asMap() {
        Map<Trait, Float> m = new EnumMap<>(Trait.class);
        for (Trait t : TRAITS) m.put(t, values[t.ordinal()]);
        return m;
    }

    private static float clamp(float v) {
        return Float.isNaN(v) ? 0.5f : Math.max(0, Math.min(1, v));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Personality p && java.util.Arrays.equals(values, p.values);
    }

    @Override
    public int hashCode() {
        return java.util.Arrays.hashCode(values);
    }

    @Override
    public String toString() {
        return asMap().toString();
    }
}
