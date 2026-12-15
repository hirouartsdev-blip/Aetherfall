package dev.arcanum.irons.manacolor;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Immutable owner/color captured for one cast and suitable for entity spawn metadata. */
public record ManaCastColor(UUID casterId, int rgb) {
    private static final int WIRE_VERSION = 1;

    public ManaCastColor {
        Objects.requireNonNull(casterId, "casterId");
        ManaColorCache.checkRgb(rgb);
    }

    public static Optional<ManaCastColor> capture(UUID casterId, ManaColorSource colors) {
        Objects.requireNonNull(colors, "colors");
        if (casterId == null) return Optional.empty();
        return colors.colorFor(casterId).stream().mapToObj(rgb -> new ManaCastColor(casterId, rgb)).findFirst();
    }

    public void writeTo(DataOutput output) throws IOException {
        output.writeByte(WIRE_VERSION);
        output.writeLong(casterId.getMostSignificantBits());
        output.writeLong(casterId.getLeastSignificantBits());
        output.writeInt(rgb);
    }

    public static ManaCastColor readFrom(DataInput input) throws IOException {
        int version = input.readUnsignedByte();
        if (version != WIRE_VERSION) throw new IOException("Unsupported mana cast color version: " + version);
        UUID casterId = new UUID(input.readLong(), input.readLong());
        int rgb = input.readInt();
        try {
            return new ManaCastColor(casterId, rgb);
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new IOException("Invalid mana cast color snapshot", error);
        }
    }
}
