package com.example.anime.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.webkit.WebView;

import androidx.annotation.NonNull;

/**
 * Utilidad de precalentamiento para el motor Chromium WebView.
 *
 * Carga de forma anticipada las bibliotecas nativas de Chromium (libwebviewchromium.so)
 * en el hilo principal durante el tiempo de inactividad del sistema (IdleHandler),
 * evitando el congelamiento de interfaz (~700-900 ms) cuando el usuario entra por primera
 * vez a EpisodeDetailActivity.
 *
 * No carga URLs, no reproduce audio, destruye inmediatamente la instancia temporal y
 * usa ApplicationContext para garantizar que no existan fugas de memoria.
 */
public final class WebViewPrewarmer {

    private static final String TAG = "WebViewPrewarmer";
    private static volatile boolean sPrewarmed = false;

    private WebViewPrewarmer() {}

    /**
     * Programa el precalentamiento del motor WebView en un momento en que la interfaz esté en reposo.
     *
     * @param context Contexto de la aplicación o actividad.
     */
    public static void prewarmOnIdle(@NonNull Context context) {
        if (sPrewarmed) return;

        final Context appContext = context.getApplicationContext();
        final Runnable scheduleTask = () -> {
            if (sPrewarmed) return;
            Looper.myQueue().addIdleHandler(() -> {
                if (!sPrewarmed) {
                    sPrewarmed = true;
                    try {
                        long startTime = SystemClock.uptimeMillis();
                        WebView dummy = new WebView(appContext);
                        dummy.destroy();
                        long duration = SystemClock.uptimeMillis() - startTime;
                        Log.d(TAG, "Chromium engine prewarmed successfully in " + duration + " ms (idle)");
                    } catch (Throwable t) {
                        Log.w(TAG, "WebView prewarm skipped or failed: " + t.getMessage());
                    }
                }
                return false; // Se remueve tras ejecutarse una sola vez
            });
        };

        if (Looper.myLooper() == Looper.getMainLooper()) {
            scheduleTask.run();
        } else {
            new Handler(Looper.getMainLooper()).post(scheduleTask);
        }
    }
}
