package dev.arcanum.irons.tuning;

import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Executable migration checks independent of a loaded game or spell registry. */
public final class LegacyFireballMigrationAcceptance {
    private static int assertions;

    public static void main(String[] args) {
        ResourceLocation legacy = LegacyFireballMigration.LEGACY_ID;
        ResourceLocation nativeId = LegacyFireballMigration.NATIVE_ID;
        UUID bookId = UUID.randomUUID();
        var old = new SpellParameters(Map.of("size", 2.0, "speed", 1.5, "range", .5));
        var existing = new SpellParameters(Map.of("size", 1.2, "speed", .8, "range", 1.7));
        var unknown = ResourceLocation.fromNamespaceAndPath("future_addon", "unloaded_spell");
        var forwardFields = new SpellParameters(Map.of("future_knockback", 19.25, "size", 12.5));

        require(LegacyFireballMigration.canonicalId(legacy).equals(nativeId), "old ResourceLocation aliases native");
        require(LegacyFireballMigration.canonicalId(legacy.toString()).equals(nativeId.toString()), "old string aliases native");
        require(LegacyFireballMigration.canonicalId(unknown) == unknown, "unrelated namespace is untouched");
        require(LegacyFireballMigration.canonicalId("arcanum:fireball_extra").equals("arcanum:fireball_extra"), "alias is exact");
        require(LegacyFireballMigration.canonicalId((ResourceLocation) null) == null, "null ResourceLocation passes through");
        require(LegacyFireballMigration.canonicalId((String) null) == null, "null string passes through");

        var migrated = new BookSpellTuning(BookSpellTuning.CURRENT_SCHEMA, bookId, 17, Map.of(legacy, old, unknown, forwardFields));
        require(migrated.bookId().equals(bookId) && migrated.revision() == 17, "decode does not invent book identity or revision");
        require(migrated.getSpell(nativeId).equals(old) && !migrated.spells().containsKey(legacy), "unambiguous old parameters move intact");
        require(migrated.getSpell(unknown).equals(forwardFields), "unknown saved spell data survive");
        require(migrated.spells().size() == 2, "rename adds no entry");
        var roundTrip = savedRoundTrip(migrated);
        require(roundTrip.equals(migrated), "migrated NBT is stable on repeated load");
        CompoundTag encoded = (CompoundTag) BookSpellTuning.CODEC.encodeStart(NbtOps.INSTANCE, migrated).getOrThrow();
        require(encoded.getCompound("spells").contains(nativeId.toString())
                && !encoded.getCompound("spells").contains(legacy.toString()), "canonical save contains native key only");

        var conflict = new BookSpellTuning(BookSpellTuning.CURRENT_SCHEMA, bookId, 18,
                Map.of(legacy, old, nativeId, existing, unknown, forwardFields));
        require(conflict.getSpell(nativeId).equals(existing), "conflict preserves active native setup");
        require(conflict.getSpell(legacy).equals(old), "conflict preserves old setup as a read-only backup");
        require(savedRoundTrip(conflict).equals(conflict), "both conflicting setups survive NBT reload");

        var unvalidated = new BookSpellTuning(BookSpellTuning.CURRENT_SCHEMA, bookId, 0, Map.of(legacy, forwardFields));
        require(unvalidated.getSpell(nativeId).equals(forwardFields), "migration never clamps or filters valid saved numeric fields");
        var future = new BookSpellTuning(BookSpellTuning.CURRENT_SCHEMA + 1, bookId, 19, Map.of(legacy, old, unknown, forwardFields));
        require(future.spells().containsKey(legacy) && !future.spells().containsKey(nativeId), "future-schema keys stay read-only and unchanged");
        require(savedRoundTrip(future).equals(future), "future-schema NBT survives unchanged");

        Map<ResourceLocation, SpellParameters> full = new LinkedHashMap<>();
        full.put(legacy, old);
        for (int index = 1; index < BookSpellTuning.MAX_SPELLS; index++) {
            full.put(ResourceLocation.fromNamespaceAndPath("fixture", "spell_" + index), forwardFields);
        }
        var fullBook = new BookSpellTuning(BookSpellTuning.CURRENT_SCHEMA, bookId, Integer.MAX_VALUE, full);
        require(fullBook.spells().size() == BookSpellTuning.MAX_SPELLS && fullBook.getSpell(nativeId).equals(old),
                "full component migrates without exceeding entry limit");
        require(fullBook.revision() == Integer.MAX_VALUE && savedRoundTrip(fullBook).equals(fullBook),
                "decode migration does not require a mutable revision");

        // Actual old wire bytes exercise decoding, avoiding a constructor that already migrated.
        require(oldWireRoundTrip(bookId, 1, Map.of(legacy, old)).getSpell(nativeId).equals(old), "old wire key migrates");
        require(oldWireRoundTrip(bookId, 1, Map.of(legacy, old, nativeId, existing)).equals(
                new BookSpellTuning(1, bookId, 5, Map.of(legacy, old, nativeId, existing))), "wire conflict retains both setups");
        require(oldWireRoundTrip(bookId, 2, Map.of(legacy, old)).spells().containsKey(legacy), "future wire schema retains old key");

        System.out.println("ARCANUM_LEGACY_FIREBALL_MIGRATION_ACCEPTANCE PASS assertions=" + assertions);
    }

    private static BookSpellTuning savedRoundTrip(BookSpellTuning tuning) {
        return BookSpellTuning.CODEC.parse(NbtOps.INSTANCE,
                BookSpellTuning.CODEC.encodeStart(NbtOps.INSTANCE, tuning).getOrThrow()).getOrThrow();
    }

    private static BookSpellTuning oldWireRoundTrip(UUID bookId, int schema,
                                                  Map<ResourceLocation, SpellParameters> entries) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeVarInt(schema);
            buffer.writeUUID(bookId);
            buffer.writeVarInt(5);
            buffer.writeVarInt(entries.size());
            for (var entry : entries.entrySet()) {
                buffer.writeUtf(entry.getKey().toString(), BookSpellTuning.MAX_SPELL_ID_LENGTH);
                SpellParameters.STREAM_CODEC.encode(buffer, entry.getValue());
            }
            return BookSpellTuning.STREAM_CODEC.decode(buffer);
        } finally { buffer.release(); }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("Fireball migration: " + message);
        assertions++;
    }
}
