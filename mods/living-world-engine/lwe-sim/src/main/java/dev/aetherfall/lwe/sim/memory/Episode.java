package dev.aetherfall.lwe.sim.memory;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.Optional;

/**
 * Uma lembrança.
 *
 * @param deed           o que aconteceu
 * @param actor          quem fez
 * @param closeness      quão perto de quem lembra estava a vítima ou beneficiária
 * @param tick           quando aconteceu (ou quando foi reforçado pela última vez)
 * @param where          onde aconteceu, se conhecido
 * @param intensity      força do acontecimento (0..2; 1 = normal)
 * @param fidelity       1 = testemunhou; menor = ouviu dizer, e cai a cada vez que é recontado
 * @param reinforcements quantas vezes se repetiu (memórias repetidas ficam mais fortes)
 * @param forgiven       0..0,85: quanto do peso negativo foi perdoado (nunca apaga tudo)
 */
public record Episode(Deed deed, Subject actor, Closeness closeness, long tick, Optional<Location> where,
                      float intensity, float fidelity, int reinforcements, float forgiven) {
    public static final float MAX_FORGIVEN = 0.85f;
    public static final Codec<Episode> CODEC = RecordCodecBuilder.create(i -> i.group(
            Deed.CODEC.fieldOf("deed").forGetter(Episode::deed),
            Subject.CODEC.fieldOf("actor").forGetter(Episode::actor),
            Closeness.CODEC.optionalFieldOf("closeness", Closeness.SELF).forGetter(Episode::closeness),
            Codec.LONG.fieldOf("tick").forGetter(Episode::tick),
            Location.CODEC.optionalFieldOf("where").forGetter(Episode::where),
            Codec.floatRange(0f, 2f).fieldOf("intensity").forGetter(Episode::intensity),
            Codec.floatRange(0f, 1f).optionalFieldOf("fidelity", 1f).forGetter(Episode::fidelity),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("reinforcements", 0).forGetter(Episode::reinforcements),
            Codec.floatRange(0f, MAX_FORGIVEN).optionalFieldOf("forgiven", 0f).forGetter(Episode::forgiven)
    ).apply(i, Episode::new));

    public Episode {
        intensity = clamp(intensity, 0, 2);
        fidelity = clamp(fidelity, 0, 1);
        forgiven = clamp(forgiven, 0, MAX_FORGIVEN);
    }

    public static Episode witnessed(Deed deed, Subject actor, Closeness closeness, long tick, Location where, float intensity) {
        return new Episode(deed, actor, closeness, tick, Optional.ofNullable(where), intensity, 1f, 0, 0f);
    }

    public static Episode heard(Deed deed, Subject actor, Closeness closeness, long tick, Location where, float intensity, float fidelity) {
        return new Episode(deed, actor, closeness, tick, Optional.ofNullable(where), intensity, fidelity, 0, 0f);
    }

    public boolean firsthand() {
        return fidelity >= 0.999f;
    }

    public Episode withForgiven(float value) {
        return new Episode(deed, actor, closeness, tick, where, intensity, fidelity, reinforcements, value);
    }

    /** Junta uma repetição do mesmo acontecimento a esta lembrança. */
    public Episode reinforcedBy(Episode other) {
        float hi = Math.max(intensity, other.intensity), lo = Math.min(intensity, other.intensity);
        return new Episode(deed, actor, closeness.ordinal() <= other.closeness.ordinal() ? closeness : other.closeness,
                Math.max(tick, other.tick), other.where.or(() -> where), hi + 0.15f * lo,
                Math.max(fidelity, other.fidelity), reinforcements + 1 + other.reinforcements, forgiven * 0.5f);
    }

    private static float clamp(float v, float lo, float hi) {
        return Float.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }
}
