package com.example.anime.player;

/** Foreground-only retries, shared by the detail screen and episode player. */
public final class SourceRecoveryController {
    public interface Host {
        boolean canRetry();
        void retry();
        void showWaiting(boolean prolonged);
    }

    private final Host host;
    private final EpisodePlayerScheduler scheduler;
    private boolean foreground;
    private boolean waiting;
    private boolean released;
    private int failures;
    private Runnable retry;
    private long generation;

    public SourceRecoveryController(Host host) { this(host, EpisodePlayerScheduler.mainThread()); }
    SourceRecoveryController(Host host, EpisodePlayerScheduler scheduler) {
        this.host = host;
        this.scheduler = scheduler;
    }

    public static long delayMs(int failures) {
        return Math.min(300_000L, 30_000L << Math.min(Math.max(0, failures - 1), 4));
    }

    public void failed() {
        if (released || waiting) return;
        waiting = true;
        failures++;
        host.showWaiting(failures >= 2);
        schedule();
    }

    public void reset() {
        waiting = false;
        failures = 0;
        cancel();
    }

    public boolean isWaiting() { return waiting; }

    public void retryNow() {
        if (released || !foreground || !waiting || !host.canRetry()) return;
        cancel();
        waiting = false;
        host.retry();
    }

    public void setForeground(boolean active) {
        foreground = active;
        cancel();
        if (active && waiting) schedule();
    }

    private void schedule() {
        cancel();
        if (foreground && waiting && !released) {
            final long request = generation;
            retry = () -> {
                if (request != generation || released || !foreground || !waiting) return;
                if (!host.canRetry()) { schedule(); return; }
                waiting = false;
                host.retry();
            };
            scheduler.postDelayed(retry, delayMs(failures));
        }
    }

    private void cancel() {
        generation++;
        if (retry != null) scheduler.remove(retry);
        retry = null;
    }

    public void release() { released = true; cancel(); scheduler.clear(); }
}
