package dev.aetherfall.lwe.sim.rumor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.UUID;

/**
 * A versão de um boato que alguém conhece.
 *
 * @param fidelity 1 = testemunhou; cai a cada vez que é recontado
 * @param hops     quantas bocas o boato atravessou até chegar aqui
 * @param learned  tick em que ficou sabendo
 */
public record RumorKnowledge(UUID rumor, float fidelity, int hops, long learned) {
    public static final Codec<RumorKnowledge> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("rumor").forGetter(RumorKnowledge::rumor),
            Codec.floatRange(0f, 1f).fieldOf("fidelity").forGetter(RumorKnowledge::fidelity),
            Codec.intRange(0, 1000).fieldOf("hops").forGetter(RumorKnowledge::hops),
            Codec.LONG.fieldOf("learned").forGetter(RumorKnowledge::learned)
    ).apply(i, RumorKnowledge::new));

    /** Versão recontada: um salto a mais e fidelidade multiplicada por {@code retention}. */
    public RumorKnowledge retold(float retention, long now) {
        return new RumorKnowledge(rumor, fidelity * retention, hops + 1, now);
    }
}
