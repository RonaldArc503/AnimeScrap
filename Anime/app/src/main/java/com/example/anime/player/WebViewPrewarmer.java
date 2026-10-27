package com.example.anime.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewOutcomeReceiver;
import androidx.webkit.WebViewStartUpConfig;
import androidx.webkit.WebViewStartUpResult;
import androidx.webkit.WebViewStartupException;
import com.example.anime.AnimeApp;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Utilidad de precalentamiento para el motor Chromium WebView.
 *
 * Starts Chromium through AndroidX's asynchronous startup API. Background-capable work
 * uses APP_IO; the provider schedules its remaining UI work. No temporary WebView is created.
 */
public final class WebViewPrewarmer {

    private static final String TAG = "WebViewPrewarmer";
    private static final AtomicBoolean scheduled = new AtomicBoolean();

    private WebViewPrewarmer() {}

    /**
     * Programa el precalentamiento del motor WebView en un momento en que la interfaz esté en reposo.
     *
     * @param context Contexto de la aplicación o actividad.
     */
    public static void prewarmOnIdle(@NonNull Context context) {
        if (!scheduled.compareAndSet(false, true)) return;

        final Context appContext = context.getApplicationContext();
        final Runnable scheduleTask = () -> {
            Looper.myQueue().addIdleHandler(() -> {
                long startedAt = SystemClock.uptimeMillis();
                try {
                    WebViewCompat.startUpWebView(appContext, new WebViewStartUpConfig.Builder(AnimeApp.APP_IO).build(),
                            new WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException>() {
                                @Override public void onResult(WebViewStartUpResult result) {
                                    Log.d(TAG, "Chromium async startup completed in "
                                            + (SystemClock.uptimeMillis() - startedAt) + " ms (elapsed, includes background work)");
                                }
                                @Override public void onError(@NonNull WebViewStartupException error) {
                                    Log.w(TAG, "Chromium async startup failed", error);
                                }
                            });
                } catch (RuntimeException | LinkageError error) {
                    Log.w(TAG, "Chromium async startup unavailable", error);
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
