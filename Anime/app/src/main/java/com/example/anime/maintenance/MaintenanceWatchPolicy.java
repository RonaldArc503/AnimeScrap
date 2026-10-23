package com.example.anime.maintenance;

/** Main-thread timing policy. Times use the monotonic clock, independent of wall-clock changes. */
final class MaintenanceWatchPolicy {
    static final long BACKGROUND_GRACE_MS = 30_000L;
    private static final long MANUAL_COOLDOWN_MS = 10_000L;
    private static final long MAX_RETRY_MS = 5 * 60_000L;
    private boolean foreground;
    private boolean listening;
    private boolean verified;
    private boolean failed;
    private int generation;
    private int failures;
    private long disconnectAt = Long.MAX_VALUE;
    private long retryAt;
    private long lastStartedAt = -MANUAL_COOLDOWN_MS;

    void foreground() { foreground = true; disconnectAt = Long.MAX_VALUE; }
    void background(long now) { foreground = false; disconnectAt = now + BACKGROUND_GRACE_MS; }
    boolean failed() { return failed; }
    boolean isCurrent(int request) { return listening && request == generation; }

    int begin(long now, boolean manual) {
        if (!foreground || (listening && !(manual && failed))) return 0;
        if (manual ? now - lastStartedAt < MANUAL_COOLDOWN_MS : now < retryAt) return 0;
        listening = true;
        verified = false;
        failed = false;
        lastStartedAt = now;
        return ++generation;
    }
    boolean disconnectIfDue(long now) {
        if (foreground || now < disconnectAt) return false;
        listening = false;
        verified = false;
        generation++;
        disconnectAt = Long.MAX_VALUE;
        return true;
    }
    void verified(int request) {
        if (!isCurrent(request)) return;
        verified = true;
        failed = false;
        failures = 0;
        retryAt = 0;
    }
    boolean timeout(int request) {
        if (!isCurrent(request) || verified || failed) return false;
        // A slow/offline Firestore listener remains attached and may recover by itself.
        failed = true;
        return true;
    }
    boolean invalidStatus(int request) {
        if (!isCurrent(request)) return false;
        boolean changed = !failed;
        verified = false;
        failed = true;
        return changed;
    }
    void terminated(int request, long now) {
        if (!isCurrent(request)) return;
        listening = false;
        verified = false;
        failed = true;
        long delay = Math.min(MAX_RETRY_MS, 30_000L << Math.min(failures, 4));
        failures++;
        retryAt = now + delay;
    }
    long retryDelay(long now) {
        return !foreground || listening ? -1 : Math.max(0, retryAt - now);
    }
}
