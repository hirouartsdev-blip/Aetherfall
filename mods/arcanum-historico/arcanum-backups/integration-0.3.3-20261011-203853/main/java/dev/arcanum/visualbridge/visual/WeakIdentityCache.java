package dev.arcanum.visualbridge.visual;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Weak keys with identity semantics; never executes a key's mutable equals/hashCode methods. */
final class WeakIdentityCache<K, V> {
    private final ReferenceQueue<K> queue = new ReferenceQueue<>();
    private final Map<IdentityReference<K>, V> values = new HashMap<>();

    synchronized V computeIfAbsent(K key, Function<? super K, ? extends V> factory) {
        Objects.requireNonNull(key, "key");
        Reference<? extends K> stale;
        while ((stale = queue.poll()) != null) {
            values.remove(stale);
        }
        try {
            V value = values.get(new IdentityReference<>(key, null));
            if (value == null) {
                value = Objects.requireNonNull(factory.apply(key), "cache value");
                // Values must not retain their keys; descriptors only contain immutable nodes/strings.
                values.put(new IdentityReference<>(key, queue), value);
            }
            return value;
        } finally {
            Reference.reachabilityFence(key);
        }
    }

    private static final class IdentityReference<K> extends WeakReference<K> {
        private final int hash;

        IdentityReference(K key, ReferenceQueue<K> queue) {
            super(key, queue);
            hash = System.identityHashCode(key);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof IdentityReference<?> reference)) return false;
            Object key = get();
            return key != null && key == reference.get();
        }
    }
}
