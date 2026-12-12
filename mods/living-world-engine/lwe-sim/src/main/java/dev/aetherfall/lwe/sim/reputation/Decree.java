package dev.aetherfall.lwe.sim.reputation;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** Posição oficial de uma facção sobre alguém ("o jogador X é procurado"). */
public record Decree(Key faction, Subject subject, Type type, long tick) {
    public enum Type {
        /** Atacar ao ver. */
        WANTED,
        /** Não pode entrar nos assentamentos. */
        BANNED,
        /** Não pode ser atacado por membros da facção. */
        PROTECTED,
        /** Amigo oficial da facção. */
        HONORED;

        public boolean hostile() {
            return this == WANTED || this == BANNED;
        }
    }

    public static final Codec<Decree> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("faction").forGetter(Decree::faction),
            Subject.CODEC.fieldOf("subject").forGetter(Decree::subject),
            Codecs.enumCodec(Type.class).fieldOf("type").forGetter(Decree::type),
            Codec.LONG.fieldOf("tick").forGetter(Decree::tick)
    ).apply(i, Decree::new));
}
