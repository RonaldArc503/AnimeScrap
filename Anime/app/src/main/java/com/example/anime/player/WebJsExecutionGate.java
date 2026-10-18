package com.example.anime.player;

/**
 * Controla una evaluacion JavaScript a la vez y el intervalo entre intentos aceptados.
 * No depende de Android: el llamador proporciona el tiempo y el intervalo vigente.
 * Se usa desde el hilo de interfaz, igual que las llamadas al WebView.
 */
public final class WebJsExecutionGate {
    private static final long STALE_TIMEOUT_MS = 2500L;

    private boolean inFlight;
    private long startedAtMs;
    private long lastExecutionTimeMs;

    public boolean tryAcquire(long nowMs, long minIntervalMs) {
        if (inFlight) {
            if ((nowMs - startedAtMs) <= STALE_TIMEOUT_MS) return false;
            inFlight = false;
        }
        if ((nowMs - lastExecutionTimeMs) < minIntervalMs) return false;
        lastExecutionTimeMs = nowMs;
        inFlight = true;
        startedAtMs = nowMs;
        return true;
    }

    public void release() {
        inFlight = false;
    }

    public boolean isInFlight() {
        return inFlight;
    }
}
