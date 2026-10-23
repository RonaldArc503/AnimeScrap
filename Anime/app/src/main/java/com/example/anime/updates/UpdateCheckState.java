package com.example.anime.updates;

/** Main-thread state. A fetched release stays pending until a screen can present it. */
final class UpdateCheckState {
    static final long CHECK_INTERVAL_MS = 15 * 60 * 1000L;
    static final long RETRY_INTERVAL_MS = 60 * 1000L;
    private final long installedCode;
    private UpdateRelease latest;
    private long dismissedCode;
    private long lastAttempt;
    private boolean attempted;
    private boolean failed;
    private boolean checking;

    UpdateCheckState(long installedCode) { this.installedCode = installedCode; }

    void startVisit() {
        dismissedCode = 0;
        // An in-flight request already refreshes this visit; do not fetch twice on completion.
        if (!checking) attempted = false;
    }

    void setLatest(UpdateRelease release) { latest = release; }

    UpdateRelease pendingRelease() {
        return latest != null && latest.isNewerThan(installedCode)
                && latest.versionCode != dismissedCode ? latest : null;
    }

    void dismiss(UpdateRelease release) { dismissedCode = release.versionCode; }

    boolean isChecking() { return checking; }

    long nextCheckDelay(long now) {
        if (!attempted || now < lastAttempt) return 0;
        long interval = failed ? RETRY_INTERVAL_MS : CHECK_INTERVAL_MS;
        return Math.max(0, interval - (now - lastAttempt));
    }

    boolean beginCheck(boolean manual, long now) {
        if (checking || (!manual && nextCheckDelay(now) > 0)) return false;
        checking = true;
        attempted = true;
        lastAttempt = now;
        return true;
    }

    void succeed(UpdateRelease release) {
        checking = false;
        failed = false;
        setLatest(release);
    }

    void fail() {
        checking = false;
        failed = true;
    }
}
