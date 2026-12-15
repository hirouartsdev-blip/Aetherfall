package dev.arcanum.irons.manacolor;

import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Client-side cache populated from synchronized mana profiles, never from the local player alone. */
public final class ManaColorCache implements ManaColorSource {
    private final ConcurrentMap<UUID, Integer> colors = new ConcurrentHashMap<>();

    public void update(UUID casterId, int rgb) {
        if (casterId == null) throw new NullPointerException("casterId");
        colors.put(casterId, checkRgb(rgb));
    }

    @Override
    public OptionalInt colorFor(UUID casterId) {
        if (casterId == null) return OptionalInt.empty();
        Integer color = colors.get(casterId);
        return color == null ? OptionalInt.empty() : OptionalInt.of(color);
    }

    public void remove(UUID casterId) {
        if (casterId != null) colors.remove(casterId);
    }

    public void clear() {
        colors.clear();
    }

    static int checkRgb(int rgb) {
        if ((rgb & 0xFF000000) != 0) throw new IllegalArgumentException("Mana color must be 24-bit RGB");
        return rgb;
    }
}
