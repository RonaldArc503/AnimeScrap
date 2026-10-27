package com.example.anime.manga.network;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** Small source-local cache: chapter changes must become visible during the same process. */
final class MangaSourceCache<T> {
    private final ConcurrentHashMap<String, Entry<T>> entries = new ConcurrentHashMap<>();
    private final long ttl;
    private final LongSupplier clock;
    private static final class Entry<T> {
        final T value; final long time;
        Entry(T value, long time) { this.value = value; this.time = time; }
    }
    MangaSourceCache(long ttl) { this(ttl, System::currentTimeMillis); }
    MangaSourceCache(long ttl, LongSupplier clock) { this.ttl = ttl; this.clock = clock; }
    T get(String key) {
        Entry<T> entry = entries.get(key);
        if (entry == null) return null;
        long age = clock.getAsLong() - entry.time;
        if (age < 0 || age >= ttl) { entries.remove(key, entry); return null; }
        return entry.value;
    }
    boolean containsKey(String key) { return get(key) != null; }
    void put(String key, T value) {
        if (entries.size() >= 100) entries.clear();
        entries.put(key, new Entry<>(value, clock.getAsLong()));
    }
}
