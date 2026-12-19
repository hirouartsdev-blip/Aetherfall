package dev.arcanum.irons.client.color;

import java.util.HashMap;
import java.util.Map;

/** Pure compact layout/slot accounting, independent of the global atlas and OpenGL. */
public final class ManaParticleAtlasLayout {
    public static final int MAX_COLORS = 64;
    public static final long MAX_BYTES = 16L * 1024 * 1024;
    private static final int MAX_EDGE = 4096;
    private final int[] widths, heights, starts;
    private final int width, height, rowHeight, capacity;
    private final long estimatedBytes;
    private final Map<Integer, Integer> slots = new HashMap<>();

    public ManaParticleAtlasLayout(int[] widths, int[] heights) {
        if (widths.length == 0 || widths.length != heights.length || widths.length > 256)
            throw new IllegalArgumentException("Invalid particle frame list");
        this.widths = widths.clone();
        this.heights = heights.clone();
        starts = new int[widths.length];
        long rowWidth = 0, sourceBytes = 0;
        int tallest = 0;
        for (int i = 0; i < widths.length; i++) {
            if (widths[i] <= 0 || heights[i] <= 0 || widths[i] > MAX_EDGE || heights[i] > MAX_EDGE)
                throw new IllegalArgumentException("Particle frame exceeds size budget");
            starts[i] = (int) rowWidth + 1;
            rowWidth += widths[i] + 2L;
            tallest = Math.max(tallest, heights[i] + 2);
            sourceBytes += (long) widths[i] * heights[i] * 4;
        }
        if (rowWidth > MAX_EDGE) throw new IllegalArgumentException("Particle atlas exceeds width budget");
        width = (int) rowWidth;
        rowHeight = tallest;
        long rowBytes = rowWidth * tallest * 8; // NativeImage + estimated RGBA8 GPU copy
        capacity = (int) Math.min(MAX_COLORS, Math.min(MAX_EDGE / tallest,
                Math.max(0, MAX_BYTES - sourceBytes) / rowBytes));
        if (capacity < 1) throw new IllegalArgumentException("Particle atlas exceeds byte budget");
        height = rowHeight * capacity;
        estimatedBytes = sourceBytes + rowBytes * capacity;
    }

    /** Never reassign UV rows while existing particles may still reference them. */
    public int slot(int rgb) {
        if (rgb < 0 || rgb > 0xFFFFFF) return -1;
        Integer existing = slots.get(rgb);
        if (existing != null) return existing;
        if (slots.size() >= capacity) return -1;
        int slot = slots.size();
        slots.put(rgb, slot);
        return slot;
    }
    public int width() { return width; }
    public int height() { return height; }
    public int capacity() { return capacity; }
    public int size() { return slots.size(); }
    public long estimatedBytes() { return estimatedBytes; }
    public int x(int frame) { return starts[frame]; }
    public int y(int slot) { return slot * rowHeight + 1; }
    public int frameWidth(int frame) { return widths[frame]; }
    public int frameHeight(int frame) { return heights[frame]; }
    public float u(int frame, float fraction) { return (x(frame) + fraction * widths[frame]) / width; }
    public float v(int frame, int slot, float fraction) { return (y(slot) + fraction * heights[frame]) / height; }
    public float remapU(int frame, float nativeU, float nativeU0, float nativeU1) {
        return u(frame, (nativeU - nativeU0) / (nativeU1 - nativeU0));
    }
    public float remapV(int frame, int slot, float nativeV, float nativeV0, float nativeV1) {
        return v(frame, slot, (nativeV - nativeV0) / (nativeV1 - nativeV0));
    }
}
