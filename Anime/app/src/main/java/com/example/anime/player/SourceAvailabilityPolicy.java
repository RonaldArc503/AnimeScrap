package com.example.anime.player;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/** Failures belong to a source AND episode; a missing chapter never disables its whole catalog. */
final class SourceAvailabilityPolicy {
    enum State { UNKNOWN, AVAILABLE, TEMPORARILY_UNAVAILABLE, EPISODE_MISSING }
    private static final class Status {
        State state = State.UNKNOWN;
        int failures;
        long retryAt;
    }
    private final LongSupplier clock;
    private final Map<String, Status> statuses = new LinkedHashMap<String, Status>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Status> eldest) { return size() > 128; }
    };

    SourceAvailabilityPolicy() { this(System::currentTimeMillis); }
    SourceAvailabilityPolicy(LongSupplier clock) { this.clock = clock; }
    private String key(String url, boolean av1) { return (av1 ? "av1:" : "jk:") + url.replaceAll("/+$", ""); }

    synchronized boolean canAttempt(String url, boolean av1) {
        Status status = statuses.get(key(url, av1));
        return status == null || clock.getAsLong() >= status.retryAt;
    }

    synchronized State state(String url, boolean av1) {
        Status status = statuses.get(key(url, av1));
        return status == null ? State.UNKNOWN : status.state;
    }

    synchronized void succeeded(String url, boolean av1) {
        Status status = new Status();
        status.state = State.AVAILABLE;
        statuses.put(key(url, av1), status);
    }

    synchronized void failed(String url, boolean av1, boolean missing) {
        Status status = statuses.computeIfAbsent(key(url, av1), ignored -> new Status());
        status.state = missing ? State.EPISODE_MISSING : State.TEMPORARILY_UNAVAILABLE;
        status.failures++;
        status.retryAt = clock.getAsLong() + SourceRecoveryController.delayMs(status.failures);
    }
}
