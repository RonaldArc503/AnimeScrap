package com.example.anime.utils;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/** Bounded resolution cache: failures and backup matches must expire quickly. */
public final class SourceResolutionCache<T> {
    public static final long TRANSIENT_TTL_MS = 30_000L;
    public static final long MATCH_TTL_MS = 6 * 60 * 60_000L;
    private final LongSupplier clock;
    private final Map<String, Entry<T>> entries = new LinkedHashMap<String, Entry<T>>(128, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, SourceResolutionCache.Entry<T>> eldest) {
            return size() > 256;
        }
    };

    public static final class Entry<T> {
        public final T value;
        private final long expiresAt;
        Entry(T value, long expiresAt) { this.value = value; this.expiresAt = expiresAt; }
    }

    public SourceResolutionCache() { this(System::currentTimeMillis); }
    public SourceResolutionCache(LongSupplier clock) { this.clock = clock; }

    public synchronized Entry<T> get(String key) {
        Entry<T> entry = entries.get(key);
        if (entry != null && clock.getAsLong() >= entry.expiresAt) {
            entries.remove(key);
            return null;
        }
        return entry;
    }

    public synchronized void put(String key, T value, boolean primaryMatch) {
        entries.put(key, new Entry<>(value, clock.getAsLong()
                + (primaryMatch ? MATCH_TTL_MS : TRANSIENT_TTL_MS)));
    }

    public synchronized void removeTransient(String key) {
        Entry<T> entry = entries.get(key);
        if (entry != null && entry.value == null) entries.remove(key);
    }
}
