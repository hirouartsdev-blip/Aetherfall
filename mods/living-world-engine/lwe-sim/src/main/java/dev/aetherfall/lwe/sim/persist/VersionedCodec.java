package dev.aetherfall.lwe.sim.persist;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Envolve um codec com um número de versão de esquema e migrações explícitas.
 *
 * <p>Formato gravado: {@code {"schema": N, "data": {...}}}. Ao ler um dado de versão antiga,
 * as migrações são aplicadas em ordem (v→v+1) antes de decodificar. Um dado de versão mais
 * nova que a do código é recusado, para nunca corromper um save gravado por uma versão futura.
 */
public final class VersionedCodec<A> implements Codec<A> {
    private final Codec<A> inner;
    private final int currentVersion;
    private final List<UnaryOperator<Dynamic<?>>> migrations;

    private VersionedCodec(Codec<A> inner, int currentVersion, List<UnaryOperator<Dynamic<?>>> migrations) {
        this.inner = inner;
        this.currentVersion = currentVersion;
        this.migrations = migrations;
    }

    /**
     * @param migrations chave = versão de origem; cada função converte da versão v para v+1.
     *                   Deve haver uma migração para cada versão entre 1 e {@code currentVersion - 1}.
     */
    public static <A> VersionedCodec<A> of(Codec<A> inner, int currentVersion, Map<Integer, UnaryOperator<Dynamic<?>>> migrations) {
        if (currentVersion < 1) throw new IllegalArgumentException("A versão começa em 1");
        List<UnaryOperator<Dynamic<?>>> list = new ArrayList<>();
        for (int v = 1; v < currentVersion; v++) {
            UnaryOperator<Dynamic<?>> m = migrations.get(v);
            if (m == null) throw new IllegalArgumentException("Falta a migração da versão " + v + " para " + (v + 1));
            list.add(m);
        }
        return new VersionedCodec<>(inner, currentVersion, List.copyOf(list));
    }

    public static <A> VersionedCodec<A> of(Codec<A> inner, int currentVersion) {
        return of(inner, currentVersion, Map.of());
    }

    public int currentVersion() {
        return currentVersion;
    }

    @Override
    public <T> DataResult<T> encode(A input, DynamicOps<T> ops, T prefix) {
        return inner.encodeStart(ops, input).flatMap(data -> ops.mapBuilder()
                .add("schema", ops.createInt(currentVersion))
                .add("data", data)
                .build(prefix));
    }

    @Override
    public <T> DataResult<Pair<A, T>> decode(DynamicOps<T> ops, T input) {
        Dynamic<T> root = new Dynamic<>(ops, input);
        DataResult<Number> schema = root.get("schema").asNumber();
        if (schema.error().isPresent()) {
            return DataResult.error(() -> "Dado sem versão de esquema");
        }
        int version = schema.getOrThrow().intValue();
        if (version < 1) return DataResult.error(() -> "Versão de esquema inválida: " + version);
        if (version > currentVersion) {
            return DataResult.error(() -> "Save gravado por uma versão mais nova do mod (esquema " + version
                    + ", este código entende até " + currentVersion + ")");
        }
        DataResult<Dynamic<T>> data = root.get("data").get();
        if (data.error().isPresent()) return DataResult.error(() -> "Dado sem o campo 'data'");
        Dynamic<?> current = data.getOrThrow();
        for (int v = version; v < currentVersion; v++) {
            current = migrations.get(v - 1).apply(current);
        }
        return parseInner(current).map(a -> Pair.of(a, ops.empty()));
    }

    private <T> DataResult<A> parseInner(Dynamic<T> dynamic) {
        return inner.parse(dynamic);
    }
}
