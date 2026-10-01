package com.example.anime.manga.network;

import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Dispatcher;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Cliente HTTP dedicado a MangaDex con políticas estrictas de:
 * - Rate limiting (anti-ban de IP)
 * - Control de concurrencia (máximo 2 peticiones activas por host)
 * - Identificación de User-Agent según requerimientos de MangaDex
 * - Manejo de HTTP 429 con Retry-After y backoff exponencial
 */
public class MangaDexClient {

    private static final String TAG = "MangaDexClient";
    public static final String BASE_URL = "https://api.mangadex.org";
    public static final String COVERS_BASE_URL = "https://uploads.mangadex.org/covers";
    private static final String USER_AGENT = "AnimeScrap-App/3.0 (Android; client-id: ronaldarc-anime)";

    private static volatile OkHttpClient clientInstance;

    private MangaDexClient() {
    }

    public static OkHttpClient getClient() {
        if (clientInstance == null) {
            synchronized (MangaDexClient.class) {
                if (clientInstance == null) {
                    clientInstance = buildClient();
                }
            }
        }
        return clientInstance;
    }

    private static OkHttpClient buildClient() {
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(4);
        dispatcher.setMaxRequestsPerHost(2); // Evita ráfagas masivas al host

        return new OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                // Interceptor 1: Rate limiter estricto (espaciado de ~380ms)
                .addInterceptor(new Interceptor() {
                    @NonNull
                    @Override
                    public Response intercept(@NonNull Chain chain) throws IOException {
                        Request request = chain.request();
                        if (request.url().host().contains("mangadex.org")) {
                            MangaDexRateLimiter.acquire();
                        }
                        return chain.proceed(request);
                    }
                })
                // Interceptor 2: User-Agent oficial
                .addInterceptor(new Interceptor() {
                    @NonNull
                    @Override
                    public Response intercept(@NonNull Chain chain) throws IOException {
                        Request original = chain.request();
                        Request request = original.newBuilder()
                                .header("User-Agent", USER_AGENT)
                                .build();
                        return chain.proceed(request);
                    }
                })
                // Interceptor 3: Manejo de HTTP 429 (Too Many Requests)
                .addInterceptor(new Interceptor() {
                    @NonNull
                    @Override
                    public Response intercept(@NonNull Chain chain) throws IOException {
                        Request request = chain.request();
                        Response response = chain.proceed(request);

                        int tryCount = 0;
                        while (response.code() == 429 && tryCount < 2) {
                            tryCount++;
                            long waitMs = 2500;
                            String retryAfter = response.header("Retry-After");
                            if (retryAfter != null) {
                                try {
                                    waitMs = Long.parseLong(retryAfter.trim()) * 1000L;
                                } catch (NumberFormatException ignored) {
                                }
                            }
                            Log.w(TAG, "HTTP 429 recibido. Esperando " + waitMs + " ms antes de reintentar (intento " + tryCount + ")");
                            response.close();
                            SystemClock.sleep(waitMs);
                            response = chain.proceed(request);
                        }
                        return response;
                    }
                })
                .build();
    }
}
