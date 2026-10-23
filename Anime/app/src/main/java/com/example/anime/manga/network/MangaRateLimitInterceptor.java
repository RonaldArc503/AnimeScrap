package com.example.anime.manga.network;

import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Interceptor inteligente para protección de IP y limitación de tasa (Rate Limiting).
 * - Garantiza un retraso mínimo entre peticiones consecutivas hacia el mismo host.
 * - Evita ráfagas masivas que activen bloqueos de Cloudflare / WAF o HTTP 429.
 * - Maneja reintentos automáticos con backoff exponencial si el servidor responde 429 o 503.
 * - Adjunta cabeceras de navegador reales estándar.
 */
public class MangaRateLimitInterceptor implements Interceptor {

    private static final String TAG = "MangaRateLimiter";
    private static final long DEFAULT_MIN_DELAY_MS = 350; // 350ms mínimo entre llamadas al mismo host
    private static final int MAX_RETRIES = 2;

    private final long minDelayMs;
    private final Map<String, Long> lastRequestTimePerHost = new ConcurrentHashMap<>();
    private final Object lock = new Object();

    public MangaRateLimitInterceptor() {
        this(DEFAULT_MIN_DELAY_MS);
    }

    public MangaRateLimitInterceptor(long minDelayMs) {
        this.minDelayMs = minDelayMs;
    }

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request original = chain.request();
        String host = original.url().host();

        // 1. Throttle / Control de frecuencia hacia el host
        throttleHost(host);

        // 2. Garantizar cabeceras de navegación seguras
        Request.Builder requestBuilder = original.newBuilder();
        if (original.header("User-Agent") == null) {
            requestBuilder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36");
        }
        if (original.header("Accept") == null) {
            requestBuilder.header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8");
        }
        if (original.header("Accept-Language") == null) {
            requestBuilder.header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8");
        }
        if (original.header("Sec-Ch-Ua") == null) {
            requestBuilder.header("Sec-Ch-Ua", "\"Chromium\";v=\"122\", \"Not(A:Brand\";v=\"24\", \"Google Chrome\";v=\"122\"");
        }

        Request enrichedRequest = requestBuilder.build();
        Response response = null;
        int attempts = 0;

        // 3. Ejecutar con manejo de backoff ante código 429 (Too Many Requests) o 503
        while (attempts <= MAX_RETRIES) {
            attempts++;
            try {
                response = chain.proceed(enrichedRequest);

                if (response.code() == 429 || response.code() == 503) {
                    if (attempts <= MAX_RETRIES) {
                        response.close();
                        long backoff = 1200L * attempts;
                        Log.w(TAG, "Rate limit detectado (" + response.code() + ") en " + host + ". Esperando " + backoff + "ms antes de reintentar...");
                        try {
                            Thread.sleep(backoff);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new IOException("Petición interrumpida durante backoff", e);
                        }
                        continue;
                    }
                }
                return response;
            } catch (IOException e) {
                if (attempts > MAX_RETRIES) {
                    throw e;
                }
                try {
                    Thread.sleep(600L * attempts);
                } catch (InterruptedException ignored) {}
            }
        }

        if (response != null) return response;
        throw new IOException("Fallo de conexión tras " + MAX_RETRIES + " reintentos en " + host);
    }

    private void throttleHost(String host) {
        synchronized (lock) {
            Long lastTime = lastRequestTimePerHost.get(host);
            long now = SystemClock.elapsedRealtime();

            if (lastTime != null) {
                long elapsed = now - lastTime;
                if (elapsed < minDelayMs) {
                    long sleepTime = minDelayMs - elapsed;
                    try {
                        Thread.sleep(sleepTime);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }

            lastRequestTimePerHost.put(host, SystemClock.elapsedRealtime());
        }
    }
}
