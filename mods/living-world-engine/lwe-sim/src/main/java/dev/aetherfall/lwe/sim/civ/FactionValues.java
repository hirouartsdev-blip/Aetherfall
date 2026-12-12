package dev.aetherfall.lwe.sim.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** Valores coletivos de uma facção, de 0 a 1. */
public record FactionValues(float honor, float greed, float xenophobia, float militarism) {
    public static final FactionValues DEFAULT = new FactionValues(0.5f, 0.5f, 0.5f, 0.5f);
    public static final Codec<FactionValues> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UNIT_FLOAT.optionalFieldOf("honor", 0.5f).forGetter(FactionValues::honor),
            Codecs.UNIT_FLOAT.optionalFieldOf("greed", 0.5f).forGetter(FactionValues::greed),
            Codecs.UNIT_FLOAT.optionalFieldOf("xenophobia", 0.5f).forGetter(FactionValues::xenophobia),
            Codecs.UNIT_FLOAT.optionalFieldOf("militarism", 0.5f).forGetter(FactionValues::militarism)
    ).apply(i, FactionValues::new));
}
