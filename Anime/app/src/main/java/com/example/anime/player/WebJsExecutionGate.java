package com.example.anime.player;

/**
 * Controla una evaluacion JavaScript a la vez y el intervalo entre intentos aceptados.
 * No depende de Android: el llamador proporciona el tiempo y el intervalo vigente.
 * Se usa desde el hilo de interfaz, igual que las llamadas al WebView.
 */
public final class WebJsExecutionGate {
    private static final long STALE_TIMEOUT_MS = 2500L;
    private final java.util.function.LongSupplier clock;

    private boolean inFlight;
    private long token;
    private long startedAtMs;
    private long lastExecutionTimeMs;

    public WebJsExecutionGate() { this(() -> java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime())); }

    WebJsExecutionGate(java.util.function.LongSupplier clock) { this.clock = clock; }

    public long tryAcquireToken(long minIntervalMs) { return tryAcquireToken(clock.getAsLong(), minIntervalMs); }

    public long tryAcquireToken(long nowMs, long minIntervalMs) {
        if (inFlight) {
            if ((nowMs - startedAtMs) <= STALE_TIMEOUT_MS) return 0L;
            inFlight = false;
        }
        if ((nowMs - lastExecutionTimeMs) < minIntervalMs) return 0L;
        lastExecutionTimeMs = nowMs;
        inFlight = true;
        startedAtMs = nowMs;
        return ++token;
    }

    public void release(long ownerToken) {
        if (ownerToken == token) inFlight = false;
    }

    public boolean isInFlight() {
        return inFlight;
    }
}
