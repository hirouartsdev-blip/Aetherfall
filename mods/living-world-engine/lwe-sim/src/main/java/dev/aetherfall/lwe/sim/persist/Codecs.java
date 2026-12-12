package dev.aetherfall.lwe.sim.persist;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import java.util.Locale;
import java.util.UUID;

/** Codecs utilitários que o DataFixerUpper não traz e que não podem depender do Minecraft. */
public final class Codecs {
    private Codecs() {}

    public static final Codec<UUID> UUID_CODEC = Codec.STRING.comapFlatMap(s -> {
        try {
            return DataResult.success(UUID.fromString(s));
        } catch (IllegalArgumentException e) {
            return DataResult.error(() -> "UUID inválido: " + s);
        }
    }, UUID::toString);

    public static final Codec<Float> UNIT_FLOAT = Codec.floatRange(0f, 1f);

    /** Enum serializado pelo nome em minúsculas. */
    public static <E extends Enum<E>> Codec<E> enumCodec(Class<E> type) {
        return Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(Enum.valueOf(type, s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Valor desconhecido para " + type.getSimpleName() + ": " + s);
            }
        }, e -> e.name().toLowerCase(Locale.ROOT));
    }
}
