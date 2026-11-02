package com.example.anime.home;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Process-owned local IO queues. Providers use their separate, bounded executor. */
public final class HomeIo {
    // Playback history must not wait behind catalog cache decoding and writes.
    private static final ExecutorService CONTINUE_WATCHING = Executors.newSingleThreadExecutor(r ->
            new Thread(r, "home-continue-io"));
    private static final ExecutorService CACHE = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "home-cache-io");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private HomeIo() { }
    public static ExecutorService continueWatching() { return CONTINUE_WATCHING; }
    public static ExecutorService cache() { return CACHE; }
}
