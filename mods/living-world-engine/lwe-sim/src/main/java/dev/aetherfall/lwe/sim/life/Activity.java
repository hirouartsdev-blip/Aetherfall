package dev.aetherfall.lwe.sim.life;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** O que a rotina manda uma Persona fazer numa hora do dia. */
public enum Activity {
    /** Dormir em casa. Recupera o cansaço. */
    SLEEP,
    /** Comer: consome comida do próprio inventário e, se faltar, do estoque do assentamento. */
    EAT,
    /** Trabalhar na profissão. */
    WORK,
    /** Tempo livre: conversar, passear pelo assentamento. É quando os boatos mais circulam. */
    LEISURE;

    public static final Codec<Activity> CODEC = Codecs.enumCodec(Activity.class);
}
