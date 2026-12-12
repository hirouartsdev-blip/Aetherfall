package dev.aetherfall.lwe.sim.memory;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.Locale;
import java.util.UUID;

/**
 * Alguém (ou algo) sobre quem se pode ter memória e opinião: um jogador, uma Persona, uma
 * facção ou um assentamento. Serializado como texto: {@code player:<uuid>}, {@code faction:ns:id}…
 */
public record Subject(Kind kind, String id) {
    public enum Kind { PLAYER, PERSONA, FACTION, SETTLEMENT }

    public static final Codec<Subject> CODEC = Codec.STRING.comapFlatMap(Subject::read, Subject::toString);

    public static Subject player(UUID id) {
        return new Subject(Kind.PLAYER, id.toString());
    }

    public static Subject persona(UUID id) {
        return new Subject(Kind.PERSONA, id.toString());
    }

    public static Subject faction(Key id) {
        return new Subject(Kind.FACTION, id.toString());
    }

    public static Subject settlement(UUID id) {
        return new Subject(Kind.SETTLEMENT, id.toString());
    }

    public UUID uuid() {
        if (kind == Kind.FACTION) throw new IllegalStateException("Facção não tem UUID: " + this);
        return UUID.fromString(id);
    }

    public Key key() {
        if (kind != Kind.FACTION) throw new IllegalStateException("Só facções têm Key: " + this);
        return Key.parse(id);
    }

    public static DataResult<Subject> read(String text) {
        int i = text.indexOf(':');
        if (i < 0) return DataResult.error(() -> "Sujeito sem tipo: " + text);
        Kind kind;
        try {
            kind = Kind.valueOf(text.substring(0, i).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return DataResult.error(() -> "Tipo de sujeito desconhecido: " + text);
        }
        String rest = text.substring(i + 1);
        try {
            if (kind == Kind.FACTION) Key.parse(rest);
            else UUID.fromString(rest);
        } catch (IllegalArgumentException e) {
            return DataResult.error(() -> "Sujeito inválido: " + text);
        }
        return DataResult.success(new Subject(kind, rest));
    }

    @Override
    public String toString() {
        return kind.name().toLowerCase(Locale.ROOT) + ":" + id;
    }
}
