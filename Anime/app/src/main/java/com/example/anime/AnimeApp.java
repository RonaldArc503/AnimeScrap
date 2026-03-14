package com.example.anime;

import android.app.Application;
import android.util.Log;

import java.io.File;

/**
 * Application class personalizada.
 * - Instala HttpResponseCache nativo (10 MB) para que Jsoup/HttpUrlConnection
 *   respete los headers Cache-Control automáticamente sin cambiar ningún scraper.
 */
public class AnimeApp extends Application {

    private static final String TAG = "AnimeApp";
    /** Tamaño máximo del caché HTTP en disco: 10 MB */
    private static final long HTTP_CACHE_SIZE = 10L * 1024 * 1024;

    @Override
    public void onCreate() {
        super.onCreate();
        installHttpCache();
    }

    private void installHttpCache() {
        try {
            File cacheDir = new File(getCacheDir(), "http");
            android.net.http.HttpResponseCache existing =
                    android.net.http.HttpResponseCache.getInstalled();
            if (existing == null) {
                android.net.http.HttpResponseCache.install(cacheDir, HTTP_CACHE_SIZE);
                Log.i(TAG, "HttpResponseCache instalado: " + cacheDir.getAbsolutePath()
                        + " (" + (HTTP_CACHE_SIZE / 1024 / 1024) + " MB)");
            }
        } catch (Exception e) {
            Log.w(TAG, "No se pudo instalar HttpResponseCache: " + e.getMessage());
        }
    }
}
