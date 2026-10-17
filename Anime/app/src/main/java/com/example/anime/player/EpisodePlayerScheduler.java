package com.example.anime.player;

import android.os.Handler;
import android.os.Looper;

/** Cola propia por componente; permite verificar tiempos y limpieza sin vistas Android. */
interface EpisodePlayerScheduler {
    void postDelayed(Runnable task, long delayMs);
    default void post(Runnable task) { postDelayed(task, 0L); }
    void remove(Runnable task);
    void clear();

    static EpisodePlayerScheduler mainThread() {
        Handler handler = new Handler(Looper.getMainLooper());
        return new EpisodePlayerScheduler() {
            @Override public void postDelayed(Runnable task, long delayMs) { handler.postDelayed(task, delayMs); }
            @Override public void remove(Runnable task) { handler.removeCallbacks(task); }
            @Override public void clear() { handler.removeCallbacksAndMessages(null); }
        };
    }
}
