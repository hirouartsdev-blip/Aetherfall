package dev.arcanum.irons.tuning.catalog;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Small shared wire bounds; no player, registry, or client state is resolved here. */
final class CatalogWire {
    static final int MAX_ID_LENGTH = 256;
    static final int MAX_CURSOR_LENGTH = 256;
    static final int MAX_REASON_LENGTH = 128;
    static final int MAX_PAGE_SIZE = 64;
    static final int MAX_ENTRIES = 4096;

    static ResourceLocation readId(RegistryFriendlyByteBuf buffer) {
        String encoded = buffer.readUtf(MAX_ID_LENGTH);
        try {
            return ResourceLocation.parse(encoded);
        } catch (RuntimeException failure) {
            throw new DecoderException("Invalid catalog spell identifier", failure);
        }
    }

    static void writeId(RegistryFriendlyByteBuf buffer, ResourceLocation id) {
        buffer.writeUtf(id.toString(), MAX_ID_LENGTH);
    }

    static <E extends Enum<E>> E readEnum(RegistryFriendlyByteBuf buffer, Class<E> type) {
        try {
            return buffer.readEnum(type);
        } catch (IndexOutOfBoundsException failure) {
            throw new DecoderException("Invalid catalog " + type.getSimpleName(), failure);
        }
    }

    static int bounded(int value, int min, int max, String field) {
        if (value < min || value > max) throw new DecoderException("Invalid catalog " + field);
        return value;
    }

    static long revision(long value) {
        if (value < 0) throw new DecoderException("Invalid catalog revision");
        return value;
    }

    static void checkId(ResourceLocation value) {
        if (value == null || value.toString().length() > MAX_ID_LENGTH)
            throw new IllegalArgumentException("Invalid catalog spell identifier");
    }

    static void checkText(String value, int max, String field) {
        if (value == null || value.length() > max)
            throw new IllegalArgumentException("Invalid catalog " + field);
    }

    private CatalogWire() {}
}
