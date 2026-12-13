package dev.aetherfall.lwe.sim.memory;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/**
 * Quão perto de quem lembra estava a vítima (ou a beneficiária) do acontecimento.
 * Ser atacado pesa mais do que saber que atacaram alguém de outra cidade.
 */
public enum Closeness {
    SELF(1.0f),
    KIN(0.8f),
    GROUP(0.6f),
    COMMUNITY(0.45f),
    FACTION(0.25f),
    STRANGER(0.08f);

    public static final Codec<Closeness> CODEC = Codecs.enumCodec(Closeness.class);
    public final float weight;

    Closeness(float weight) {
        this.weight = weight;
    }
}
