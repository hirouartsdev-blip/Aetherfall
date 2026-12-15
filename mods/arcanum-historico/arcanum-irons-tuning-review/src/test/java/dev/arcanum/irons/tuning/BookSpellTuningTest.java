package dev.arcanum.irons.tuning;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BookSpellTuningTest {
    private static final ResourceLocation FIREBALL = ResourceLocation.fromNamespaceAndPath("arcanum_visual_bridge", "fireball");
    private static final ResourceLocation UNKNOWN = ResourceLocation.fromNamespaceAndPath("future_addon", "unknown_spell");

    @Test
    void savedRoundtripAndReplacementPreserveOtherSpellsAndIdentity() {
        BookSpellTuning initial = BookSpellTuning.newBook().withSpell(UNKNOWN, new SpellParameters(Map.of("future", 1.5)));
        BookSpellTuning updated = initial.withSpell(FIREBALL, new SpellParameters(Map.of("size", 1.25, "speed", 0.75, "range", 2.0)));
        var encoded = BookSpellTuning.CODEC.encodeStart(NbtOps.INSTANCE, updated).getOrThrow();
        var decoded = BookSpellTuning.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow();
        assertEquals(updated, decoded);
        assertEquals(initial.bookId(), decoded.bookId());
        assertEquals(initial.revision() + 1, decoded.revision());
        assertEquals(initial.getSpell(UNKNOWN), decoded.getSpell(UNKNOWN));
        assertNotEquals(BookSpellTuning.ZERO_UUID, initial.bookId());
        assertThrows(UnsupportedOperationException.class, () -> decoded.spells().clear());
        assertThrows(UnsupportedOperationException.class, () -> decoded.getSpell(FIREBALL).values().clear());
    }

    @Test
    void malformedSavedFieldsDefaultWithoutErasingValidOrUnknownEntries() {
        assertEquals(BookSpellTuning.EMPTY, BookSpellTuning.CODEC.parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow());
        CompoundTag saved = new CompoundTag();
        saved.putInt("schemaVersion", 99);
        saved.putString("bookId", "broken");
        saved.putString("revision", "broken");
        CompoundTag spells = new CompoundTag();
        CompoundTag fireball = new CompoundTag();
        fireball.putDouble("size", Double.NaN);
        fireball.putString("speed", "not a number");
        fireball.putDouble("range", 1.25);
        fireball.putDouble("BAD KEY", 100);
        spells.put(FIREBALL.toString(), fireball);
        spells.put(UNKNOWN.toString(), new CompoundTag());
        spells.putString("invalid spell id", "broken");
        saved.put("spells", spells);
        BookSpellTuning decoded = BookSpellTuning.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertEquals(99, decoded.schemaVersion());
        assertEquals(BookSpellTuning.ZERO_UUID, decoded.bookId());
        assertEquals(0, decoded.revision());
        assertEquals(Map.of("range", 1.25), decoded.getSpell(FIREBALL).values());
        assertTrue(decoded.spells().containsKey(UNKNOWN));
        assertEquals(2, decoded.spells().size());
        assertThrows(IllegalStateException.class, () -> decoded.withSpell(FIREBALL, SpellParameters.EMPTY));
        assertEquals(decoded, BookSpellTuning.CODEC.parse(NbtOps.INSTANCE,
                BookSpellTuning.CODEC.encodeStart(NbtOps.INSTANCE, decoded).getOrThrow()).getOrThrow());
    }

    @Test
    void streamRoundtripRejectsExcessiveCountsAndDuplicateKeysBeforeMutation() {
        BookSpellTuning initial = BookSpellTuning.newBook().withSpell(FIREBALL, new SpellParameters(Map.of("size", 1.5)));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            BookSpellTuning.STREAM_CODEC.encode(buffer, initial);
            assertEquals(initial, BookSpellTuning.STREAM_CODEC.decode(buffer));

            buffer.clear();
            buffer.writeVarInt(SpellParameters.MAX_PARAMETERS + 1);
            assertThrows(DecoderException.class, () -> SpellParameters.STREAM_CODEC.decode(buffer));

            buffer.clear();
            buffer.writeVarInt(2);
            buffer.writeUtf("size").writeDouble(1.0);
            buffer.writeUtf("size").writeDouble(2.0);
            assertThrows(DecoderException.class, () -> SpellParameters.STREAM_CODEC.decode(buffer));

            buffer.clear();
            writeBookHeader(buffer, BookSpellTuning.MAX_SPELLS + 1);
            assertThrows(DecoderException.class, () -> BookSpellTuning.STREAM_CODEC.decode(buffer));

            buffer.clear();
            writeBookHeader(buffer, 2);
            for (int i = 0; i < 2; i++) {
                buffer.writeUtf(FIREBALL.toString());
                SpellParameters.STREAM_CODEC.encode(buffer, SpellParameters.EMPTY);
            }
            assertThrows(DecoderException.class, () -> BookSpellTuning.STREAM_CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    private static void writeBookHeader(FriendlyByteBuf buffer, int count) {
        buffer.writeVarInt(BookSpellTuning.CURRENT_SCHEMA);
        buffer.writeUUID(new UUID(1L, 2L));
        buffer.writeVarInt(0);
        buffer.writeVarInt(count);
    }
}
