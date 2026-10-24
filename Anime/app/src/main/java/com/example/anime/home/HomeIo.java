package com.example.anime.home;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Process-owned serial cache queue. Providers use their separate, bounded executor. */
public final class HomeIo {
    private static final ExecutorService CACHE = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "home-cache-io");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private HomeIo() { }
    public static ExecutorService cache() { return CACHE; }
}
