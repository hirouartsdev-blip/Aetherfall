package dev.aetherfall.lwe.sim.build;

import com.mojang.serialization.Codec;

import java.util.Locale;

/** Para que serve uma construção (o planejador escolhe a próxima obra por isso). */
public enum BuildingFunction {
    HOUSING, FARM, PEN, WORKSHOP, STORAGE, WATCHTOWER, LIBRARY, TEMPLE, PRISON, OTHER;

    public static final Codec<BuildingFunction> CODEC = Codec.STRING.comapFlatMap(s -> {
        try {
            return com.mojang.serialization.DataResult.success(valueOf(s.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return com.mojang.serialization.DataResult.error(() -> "função de construção desconhecida: " + s);
        }
    }, f -> f.name().toLowerCase(Locale.ROOT));
}
