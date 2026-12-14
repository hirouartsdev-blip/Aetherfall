package dev.arcanum.irons.hurricane.field;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Bounded, server-independent capture bookkeeping shared by vanilla and optional physics bodies. */
public final class HurricaneCaptureState {
    private final int maximumTracked;
    private final Map<UUID, Held> held = new HashMap<>();
    private final Set<UUID> released = new HashSet<>();
    private record Held(long seenAt, long enteredTopAt, long topSeenAt) { }

    public HurricaneCaptureState(int maximumTracked) {
        if (maximumTracked < 1) throw new IllegalArgumentException("maximumTracked must be positive");
        this.maximumTracked = maximumTracked;
    }

    /** Existing captures retain their slot. New candidates must be supplied in a stable distance order. */
    public boolean touch(UUID id, long now, int maximumCaptured) {
        if (id == null || released.contains(id)) return false;
        Held previous = held.get(id);
        if (previous != null) {
            boolean consecutive = previous.seenAt == now || previous.seenAt == now - 1;
            held.put(id, new Held(now, consecutive ? previous.enteredTopAt : -1,
                    consecutive ? previous.topSeenAt : -1));
            return true;
        }
        if (maximumCaptured < 1 || held.size() >= maximumCaptured
                || held.size() + released.size() >= maximumTracked) return false;
        held.put(id, new Held(now, -1, -1));
        return true;
    }

    /** A missed tick removes retention, without manufacturing an exit impulse. */
    public void prune(long now) { held.values().removeIf(value -> value.seenAt < now - 1); }
    public boolean isCaptured(UUID id) { return held.containsKey(id); }
    public boolean wasReleased(UUID id) { return released.contains(id); }
    public int capturedCount() { return held.size(); }
    public boolean stop(UUID id) { return held.remove(id) != null; }

    /** Only consecutive observed ticks in the top region count; success permanently excludes this body. */
    public boolean top(UUID id, boolean insideTop, long now, int dwellTicks) {
        Held previous = held.get(id);
        if (previous == null || previous.seenAt != now || released.contains(id)) return false;
        if (!insideTop) {
            held.put(id, new Held(now, -1, -1));
            return false;
        }
        long entered = previous.enteredTopAt >= 0 && previous.topSeenAt == now - 1
                ? previous.enteredTopAt : now;
        // A second observer in the same tick must not restart or advance the dwell timer.
        if (previous.topSeenAt == now) entered = previous.enteredTopAt;
        held.put(id, new Held(now, entered, now));
        if (now - entered < Math.max(0, dwellTicks)) return false;
        held.remove(id);
        released.add(id);
        return true;
    }
}
