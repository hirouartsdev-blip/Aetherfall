package dev.arcanum.irons.manacolor;

/** Thread-scoped tint passed only while one native MagicFireball trail particle is created. */
public final class ManaFireballTrailColorContext {
    private static final ThreadLocal<Integer> CURRENT = new ThreadLocal<>();

    public static int currentRgbOrAbsent() {
        Integer rgb = CURRENT.get();
        return rgb == null ? -1 : rgb;
    }

    public static Scope push(int rgb) {
        ManaColorCache.checkRgb(rgb);
        Integer previous = CURRENT.get();
        CURRENT.set(rgb);
        return () -> {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        };
    }

    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override void close();
    }

    private ManaFireballTrailColorContext() {}
}
