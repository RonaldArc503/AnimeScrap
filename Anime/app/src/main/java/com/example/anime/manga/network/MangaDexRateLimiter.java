package com.example.anime.manga.network;

import android.os.SystemClock;
import android.util.Log;

/**
 * Limitador de tasa (Rate Limiter) thread-safe para MangaDex API.
 * Garantiza un intervalo mínimo de 350-400 ms entre peticiones consecutivas,
 * limitando el flujo a ~2.5 peticiones/segundo (muy por debajo del límite de 5 req/s).
 */
public class MangaDexRateLimiter {

    private static final String TAG = "MangaDexRateLimiter";
    private static final long MIN_INTERVAL_MS = 380; // ~2.6 peticiones/segundo máximo
    private static final Object LOCK = new Object();
    private static long lastRequestTime = 0;

    private MangaDexRateLimiter() {
    }

    /**
     * Bloquea el hilo actual si es necesario para mantener la cadencia segura de peticiones.
     */
    public static void acquire() {
        synchronized (LOCK) {
            long now = SystemClock.elapsedRealtime();
            long elapsed = now - lastRequestTime;
            if (elapsed < MIN_INTERVAL_MS) {
                long sleepTime = MIN_INTERVAL_MS - elapsed;
                try {
                    Thread.sleep(sleepTime);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    Log.w(TAG, "Rate limiter interrumpido", e);
                }
            }
            lastRequestTime = SystemClock.elapsedRealtime();
        }
    }
}
