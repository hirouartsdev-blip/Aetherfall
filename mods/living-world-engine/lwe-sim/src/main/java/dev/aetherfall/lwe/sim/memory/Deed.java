package dev.aetherfall.lwe.sim.memory;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/**
 * Tipos de acontecimento que uma Persona guarda na memória, com o efeito base de cada um
 * em cada dimensão da opinião. O efeito real é multiplicado pela intensidade, pela
 * fidelidade (testemunhou ou ouviu dizer), pela proximidade com a vítima e pelo tempo.
 *
 * <p>Gravados ({@code engraved}) são acontecimentos que marcam para sempre: decaem muito devagar
 * e resistem ao esquecimento quando a memória enche.
 */
public enum Deed {
    //               confiança medo  gratidão ressent. respeito gravado
    MET(               0.00f, 0.00f, 0.00f, 0.00f, 0.00f, false),
    TRADED_HONESTLY(   0.20f, 0.00f, 0.05f, 0.00f, 0.10f, false),
    GAVE_GIFT(         0.10f, 0.00f, 0.25f, 0.00f, 0.00f, false),
    HELPED_COMMUNITY(  0.25f, 0.00f, 0.40f, 0.00f, 0.15f, false),
    HELPED_KIN(        0.30f, 0.00f, 0.50f, 0.00f, 0.15f, false),
    PROTECTED_CARAVAN( 0.30f, 0.00f, 0.40f, 0.00f, 0.30f, false),
    PROTECTED_ME(      0.30f, 0.00f, 0.50f, 0.00f, 0.30f, false),
    HEALED_ME(         0.30f, 0.00f, 0.50f, 0.00f, 0.10f, false),
    SPARED_ME(         0.10f, 0.20f, 0.30f, 0.00f, 0.30f, false),
    SAVED_MY_LIFE(     0.50f, 0.00f, 0.90f, 0.00f, 0.40f, true),
    CHEATED_TRADE(    -0.40f, 0.00f, 0.00f, 0.30f, -0.10f, false),
    THREATENED_ME(    -0.20f, 0.40f, 0.00f, 0.20f, 0.00f, false),
    DESTROYED_PROPERTY(-0.30f, 0.10f, 0.00f, 0.40f, 0.00f, false),
    STOLE_FROM_COMMUNITY(-0.40f, 0.00f, 0.00f, 0.40f, -0.10f, false),
    STOLE_FROM_ME(    -0.50f, 0.00f, 0.00f, 0.50f, -0.10f, false),
    ATTACKED_COMMUNITY(-0.40f, 0.30f, 0.00f, 0.50f, 0.00f, false),
    ATTACKED_ME(      -0.40f, 0.40f, 0.00f, 0.60f, 0.05f, false),
    BROKE_AGREEMENT(  -0.80f, 0.00f, 0.00f, 0.60f, -0.30f, true),
    KILLED_KIN(       -0.70f, 0.50f, 0.00f, 1.00f, 0.00f, true);

    public static final Codec<Deed> CODEC = Codecs.enumCodec(Deed.class);

    public final float trust, fear, gratitude, resentment, respect;
    public final boolean engraved;

    Deed(float trust, float fear, float gratitude, float resentment, float respect, boolean engraved) {
        this.trust = trust;
        this.fear = fear;
        this.gratitude = gratitude;
        this.resentment = resentment;
        this.respect = respect;
        this.engraved = engraved;
    }

    public boolean isNegative() {
        return trust < 0 || resentment > 0;
    }

    public boolean isPositive() {
        return !isNegative() && (trust > 0 || gratitude > 0);
    }
}
