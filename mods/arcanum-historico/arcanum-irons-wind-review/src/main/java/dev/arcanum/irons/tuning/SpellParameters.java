package dev.arcanum.irons.tuning;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import io.netty.handler.codec.DecoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Immutable parameters; each spell is responsible for its supported keys and numeric bounds. */
public record SpellParameters(Map<String, Double> values) {
    public static final int MAX_PARAMETERS = 16;
    public static final int MAX_KEY_LENGTH = 32;
    private static final Pattern KEY_PATTERN = Pattern.compile("[a-z][a-z0-9_]*");
    public static final SpellParameters EMPTY = new SpellParameters(Map.of());

    /** Saved malformed entries are ignored so they cannot invalidate the containing item. */
    public static final Codec<SpellParameters> CODEC = Codec.PASSTHROUGH.xmap(
            SpellParameters::readSaved, SpellParameters::writeSaved);

    public static final StreamCodec<FriendlyByteBuf, SpellParameters> STREAM_CODEC = StreamCodec.of(
            (buffer, parameters) -> {
                buffer.writeVarInt(parameters.values.size());
                parameters.values.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                    buffer.writeUtf(entry.getKey(), MAX_KEY_LENGTH);
                    buffer.writeDouble(entry.getValue());
                });
            }, buffer -> {
                int count = buffer.readVarInt();
                if (count < 0 || count > MAX_PARAMETERS) {
                    throw new DecoderException("Invalid spell parameter count: " + count);
                }
                Map<String, Double> values = new LinkedHashMap<>();
                for (int i = 0; i < count; i++) {
                    String key = buffer.readUtf(MAX_KEY_LENGTH);
                    double value = buffer.readDouble();
                    if (!isValidKey(key) || !Double.isFinite(value) || values.containsKey(key)) {
                        throw new DecoderException("Invalid or duplicate spell parameter: " + key);
                    }
                    values.put(key, value);
                }
                return new SpellParameters(values);
            });

    public SpellParameters {
        Objects.requireNonNull(values, "values");
        if (values.size() > MAX_PARAMETERS) {
            throw new IllegalArgumentException("Too many spell parameters");
        }
        for (var entry : values.entrySet()) {
            if (!isValidKey(entry.getKey()) || entry.getValue() == null || !Double.isFinite(entry.getValue())) {
                throw new IllegalArgumentException("Invalid spell parameter: " + entry.getKey());
            }
        }
        values = Map.copyOf(values);
    }

    public double getOrDefault(String key, double defaultValue) {
        return values.getOrDefault(key, defaultValue);
    }

    public static boolean isValidKey(String key) {
        return key != null && key.length() <= MAX_KEY_LENGTH && KEY_PATTERN.matcher(key).matches();
    }

    private static SpellParameters readSaved(Dynamic<?> input) {
        Map<String, Double> values = new LinkedHashMap<>();
        var entries = input.asMapOpt().result();
        if (entries.isPresent()) {
            entries.get().forEach(entry -> {
                String key = entry.getFirst().asString("");
                double value = entry.getSecond().asNumber(Double.NaN).doubleValue();
                if (values.size() < MAX_PARAMETERS && isValidKey(key) && Double.isFinite(value)) {
                    values.put(key, value);
                }
            });
        }
        return values.isEmpty() ? EMPTY : new SpellParameters(values);
    }

    private Dynamic<?> writeSaved() {
        CompoundTag tag = new CompoundTag();
        values.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(entry -> tag.putDouble(entry.getKey(), entry.getValue()));
        return new Dynamic<>(NbtOps.INSTANCE, tag);
    }
}
