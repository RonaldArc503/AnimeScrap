package com.example.anime.player;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Controlador desacoplado de temporizadores y timeout de carga de servidores.
 *
 * Responsabilidades:
 * - Cálculo adaptativo de timeout según el servidor (Moon, Filemoon, Streamwish, Desu, Magi, HLS, etc.)
 *   y según la fuente (Latino vs SUB).
 * - Incremento dinámico de ventana de espera según el contador de reintentos.
 * - Despacho seguro del listener de timeout cuando la ventana de espera expira.
 * - Cancelación y limpieza de tareas diferidas del handler de timeout.
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 11).
 */
public class EpisodeServerTimeoutController {

    private static final String TAG = "EpisodeServerTimeout";

    public interface TimeoutListener {
        void onTimeout(@NonNull String serverName);
    }

    private final TimeoutListener listener;
    private final EpisodePlayerScheduler mainHandler;
    private final java.util.function.Consumer<String> trace;
    private long generation;
    private boolean released;
    @Nullable
    private Runnable timeoutRunnable;

    public EpisodeServerTimeoutController(@NonNull TimeoutListener listener) {
        this(listener, EpisodePlayerScheduler.mainThread(), message -> Log.d(TAG, message));
    }

    EpisodeServerTimeoutController(TimeoutListener listener, EpisodePlayerScheduler scheduler,
            java.util.function.Consumer<String> trace) {
        this.listener = listener;
        this.mainHandler = scheduler;
        this.trace = trace;
    }

    /**
     * Calcula el timeout adaptativo en milisegundos para un servidor dado.
     */
    public static long calculateTimeout(@Nullable String serverName, boolean isLatinoSource, int retryCount) {
        long baseTimeout = isLatinoSource ? 5000L : 18000L;
        String name = serverName != null ? serverName.toLowerCase() : "";

        if (name.contains("filemoon") || name.contains("streamwish") || name.contains("voe") || name.contains("moon")) {
            baseTimeout = isLatinoSource ? 5000L : 25000L;
        }
        if (!isLatinoSource && (name.contains("moon") || name.contains("descargar"))) {
            baseTimeout = Math.max(baseTimeout, 45000L);
        }
        if (name.contains("desu") || name.contains("magi") || name.contains("jklatino")
                || name.contains("jkanime player") || name.contains("jkplayer")) {
            baseTimeout = Math.max(baseTimeout, 30000L);
        }
        if (name.contains("hls")) {
            baseTimeout = Math.max(baseTimeout, 35000L);
        }
        if (name.contains("mp4upload")) {
            baseTimeout = Math.max(baseTimeout, 32000L);
        }

        long timeoutCap = isLatinoSource ? 5500L : 65000L;
        long timeoutIncrement = isLatinoSource ? 500L : 4000L;
        return Math.min(timeoutCap, baseTimeout + (retryCount * timeoutIncrement));
    }

    /**
     * Inicia el temporizador de carga adaptativo para el servidor actual.
     */
    public void startTimeout(@Nullable String serverName, boolean isLatinoSource, int retryCount) {
        if (released) return;
        cancelTimeout();
        final long expectedGeneration = generation;
        long adaptiveTimeout = calculateTimeout(serverName, isLatinoSource, retryCount);
        final String currentName = serverName != null ? serverName : "";
        trace.accept("Timeout: " + adaptiveTimeout + "ms retry#" + retryCount + " server:" + currentName);

        timeoutRunnable = () -> {
            if (!released && expectedGeneration == generation && listener != null) {
                listener.onTimeout(currentName);
            }
        };
        mainHandler.postDelayed(timeoutRunnable, adaptiveTimeout);
    }

    /**
     * Cancela el temporizador de timeout activo.
     */
    public void cancelTimeout() {
        generation++;
        if (timeoutRunnable != null) {
            mainHandler.remove(timeoutRunnable);
            timeoutRunnable = null;
        }
    }

    /**
     * Libera recursos y remueve callbacks pendientes.
     */
    public void release() {
        cancelTimeout();
        released = true;
        mainHandler.clear();
    }
}
