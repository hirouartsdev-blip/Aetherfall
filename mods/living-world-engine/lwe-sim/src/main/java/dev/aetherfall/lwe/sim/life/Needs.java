package dev.aetherfall.lwe.sim.life;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Necessidades do corpo, de 0 (satisfeito) a 1 (crítico).
 * A fome sobe com o tempo e desce comendo; o cansaço sobe acordado e desce dormindo.
 */
public final class Needs {
    public static final Codec<Needs> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0f, 1f).optionalFieldOf("hunger", 0f).forGetter(Needs::hunger),
            Codec.floatRange(0f, 1f).optionalFieldOf("fatigue", 0f).forGetter(Needs::fatigue)
    ).apply(i, Needs::new));

    /** A partir daqui a fome passa por cima da agenda. */
    public static final float HUNGRY = 0.6f;
    /** A partir daqui o cansaço passa por cima da agenda. */
    public static final float EXHAUSTED = 0.85f;

    private float hunger;
    private float fatigue;

    public Needs(float hunger, float fatigue) {
        this.hunger = clamp(hunger);
        this.fatigue = clamp(fatigue);
    }

    public static Needs fresh() {
        return new Needs(0f, 0f);
    }

    public float hunger() { return hunger; }
    public float fatigue() { return fatigue; }

    public void setHunger(float v) { hunger = clamp(v); }
    public void setFatigue(float v) { fatigue = clamp(v); }

    public boolean starving() { return hunger >= 1f; }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
