package dev.aetherfall.lwe.sim.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.random.RandomGenerator;

/**
 * Tendência de uma espécie num traço: média e dispersão. É uma tendência, não uma regra:
 * um Goblin pode nascer corajoso mesmo que a média da espécie seja baixa.
 */
public record Inclination(float mean, float spread) {
    public static final Inclination NEUTRAL = new Inclination(0.5f, 0.2f);
    public static final Codec<Inclination> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UNIT_FLOAT.fieldOf("mean").forGetter(Inclination::mean),
            Codecs.UNIT_FLOAT.optionalFieldOf("spread", 0.2f).forGetter(Inclination::spread)
    ).apply(i, Inclination::new));

    public float roll(RandomGenerator random) {
        double v = mean + random.nextGaussian() * spread;
        return (float) Math.max(0, Math.min(1, v));
    }
}
