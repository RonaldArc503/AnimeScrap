package com.example.anime.data.sync;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/** Coalesces ordinary Home refreshes; freshness belongs to an account/reset generation. */
final class PlaybackRefreshGate {
    private static final long FRESH_MS = 60_000L;
    private final LongSupplier clock;
    private final Map<String, List<Runnable>> pending = new HashMap<>();
    private String currentKey;
    private long successfulAt = Long.MIN_VALUE;
    private long version;
    private final Map<String, Long> versions = new HashMap<>();

    PlaybackRefreshGate(LongSupplier clock) { this.clock = clock; }

    boolean request(String key, Runnable callback) {
        synchronized (this) {
            select(key);
            if (!isFresh(key)) {
                List<Runnable> callbacks = pending.get(key);
                boolean start = callbacks == null;
                if (start) {
                    callbacks = new ArrayList<>(); pending.put(key, callbacks); versions.put(key, version);
                }
                if (callback != null) callbacks.add(callback);
                return start;
            }
        }
        if (callback != null) callback.run();
        return false;
    }

    synchronized boolean isFresh(String key) {
        return Objects.equals(currentKey, key) && successfulAt != Long.MIN_VALUE
                && clock.getAsLong() - successfulAt < FRESH_MS;
    }

    synchronized long version() { return version; }

    synchronized void markSuccess(String key, long startedVersion) {
        if (Objects.equals(currentKey, key) && version == startedVersion) successfulAt = clock.getAsLong();
    }

    boolean complete(String key, boolean success) {
        List<Runnable> callbacks;
        boolean invalidated;
        synchronized (this) {
            Long startedVersion = versions.remove(key);
            invalidated = startedVersion != null && startedVersion != version && Objects.equals(currentKey, key);
            if (success && startedVersion != null) markSuccess(key, startedVersion);
            callbacks = pending.remove(key);
        }
        if (callbacks != null) for (Runnable callback : callbacks) {
            try { callback.run(); } catch (RuntimeException ignored) { }
        }
        return invalidated;
    }

    synchronized void invalidate() { successfulAt = Long.MIN_VALUE; version++; }

    synchronized void select(String key) {
        if (!Objects.equals(currentKey, key)) { currentKey = key; invalidate(); }
    }
}
