package dev.arcanum.irons.tuning;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Tuning belongs to a physical book and is keyed by spell ID, independent of Iron's spell slots. */
public record BookSpellTuning(int schemaVersion, UUID bookId, int revision,
                             Map<ResourceLocation, SpellParameters> spells) {
    public static final int CURRENT_SCHEMA = 1;
    public static final int MAX_SPELLS = 128;
    public static final int MAX_SPELL_ID_LENGTH = 256;
    public static final UUID ZERO_UUID = new UUID(0L, 0L);
    public static final BookSpellTuning EMPTY = new BookSpellTuning(CURRENT_SCHEMA, ZERO_UUID, 0, Map.of());

    /** Unknown spell IDs and future schema numbers survive decoding; services must treat future schemas as read-only. */
    public static final Codec<BookSpellTuning> CODEC = Codec.PASSTHROUGH.xmap(
            BookSpellTuning::readSaved, BookSpellTuning::writeSaved);

    public static final StreamCodec<FriendlyByteBuf, BookSpellTuning> STREAM_CODEC = StreamCodec.of(
            (buffer, tuning) -> {
                buffer.writeVarInt(tuning.schemaVersion);
                buffer.writeUUID(tuning.bookId);
                buffer.writeVarInt(tuning.revision);
                buffer.writeVarInt(tuning.spells.size());
                tuning.spells.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                    buffer.writeUtf(entry.getKey().toString(), MAX_SPELL_ID_LENGTH);
                    SpellParameters.STREAM_CODEC.encode(buffer, entry.getValue());
                });
            }, buffer -> {
                int schema = buffer.readVarInt();
                UUID bookId = buffer.readUUID();
                int revision = buffer.readVarInt();
                int count = buffer.readVarInt();
                if (schema < 1 || revision < 0 || count < 0 || count > MAX_SPELLS) {
                    throw new DecoderException("Invalid book tuning header");
                }
                Map<ResourceLocation, SpellParameters> spells = new LinkedHashMap<>();
                for (int i = 0; i < count; i++) {
                    ResourceLocation id = ResourceLocation.tryParse(buffer.readUtf(MAX_SPELL_ID_LENGTH));
                    if (id == null || spells.containsKey(id)) {
                        throw new DecoderException("Invalid or duplicate tuning spell ID");
                    }
                    spells.put(id, SpellParameters.STREAM_CODEC.decode(buffer));
                }
                return new BookSpellTuning(schema, bookId, revision, spells);
            });

    public BookSpellTuning {
        Objects.requireNonNull(bookId, "bookId");
        Objects.requireNonNull(spells, "spells");
        if (schemaVersion < 1 || revision < 0 || spells.size() > MAX_SPELLS) {
            throw new IllegalArgumentException("Invalid book tuning header");
        }
        for (var entry : spells.entrySet()) {
            if (entry.getKey() == null || entry.getKey().toString().length() > MAX_SPELL_ID_LENGTH
                    || entry.getValue() == null) {
                throw new IllegalArgumentException("Invalid book tuning spell entry");
            }
        }
        // Keep the migration in the shared constructor so saved and wire codecs cannot disagree.
        // A conflicting old key is retained as a read-only backup; future schemas are untouched.
        spells = Map.copyOf(LegacyFireballMigration.migrateSavedParameters(schemaVersion, spells));
    }

    /** Invoke only on the server when giving an uninitialized book its identity. */
    public static BookSpellTuning newBook() {
        return new BookSpellTuning(CURRENT_SCHEMA, UUID.randomUUID(), 0, Map.of());
    }

    public SpellParameters getSpell(ResourceLocation spellId) {
        return spells.getOrDefault(Objects.requireNonNull(spellId, "spellId"), SpellParameters.EMPTY);
    }

    public BookSpellTuning withSpell(ResourceLocation spellId, SpellParameters parameters) {
        if (schemaVersion != CURRENT_SCHEMA) {
            throw new IllegalStateException("Unsupported tuning schema is read-only: " + schemaVersion);
        }
        if (revision == Integer.MAX_VALUE) {
            throw new IllegalStateException("Book tuning revision exhausted");
        }
        Map<ResourceLocation, SpellParameters> updated = new LinkedHashMap<>(spells);
        updated.put(Objects.requireNonNull(spellId, "spellId"), Objects.requireNonNull(parameters, "parameters"));
        return new BookSpellTuning(schemaVersion, bookId, revision + 1, updated);
    }

    private static BookSpellTuning readSaved(Dynamic<?> input) {
        int schema = readInteger(input, "schemaVersion", CURRENT_SCHEMA, 1);
        int revision = readInteger(input, "revision", 0, 0);
        UUID bookId = input.get("bookId").read(UUIDUtil.CODEC).result().orElse(ZERO_UUID);
        Map<ResourceLocation, SpellParameters> spells = new LinkedHashMap<>();
        var entries = input.get("spells").asMapOpt().result();
        if (entries.isPresent()) {
            entries.get().forEach(entry -> {
                String encodedId = entry.getFirst().asString("");
                ResourceLocation id = encodedId.length() <= MAX_SPELL_ID_LENGTH
                        ? ResourceLocation.tryParse(encodedId) : null;
                if (id != null && spells.size() < MAX_SPELLS) {
                    spells.put(id, SpellParameters.CODEC.parse(entry.getSecond()).result().orElse(SpellParameters.EMPTY));
                }
            });
        }
        return new BookSpellTuning(schema, bookId, revision, spells);
    }

    private static int readInteger(Dynamic<?> input, String key, int fallback, int minimum) {
        double value = input.get(key).asNumber(fallback).doubleValue();
        return Double.isFinite(value) && value >= minimum && value <= Integer.MAX_VALUE && value == Math.rint(value)
                ? (int) value : fallback;
    }

    private Dynamic<?> writeSaved() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("schemaVersion", schemaVersion);
        tag.putUUID("bookId", bookId);
        tag.putInt("revision", revision);
        CompoundTag savedSpells = new CompoundTag();
        spells.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            savedSpells.put(entry.getKey().toString(),
                    SpellParameters.CODEC.encodeStart(NbtOps.INSTANCE, entry.getValue()).getOrThrow());
        });
        tag.put("spells", savedSpells);
        return new Dynamic<>(NbtOps.INSTANCE, tag);
    }
}
