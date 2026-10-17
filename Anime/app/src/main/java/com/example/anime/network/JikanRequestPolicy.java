package com.example.anime.network;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Presupuesto total y pausa de fallos exclusivos de las consultas de titulos Jikan. */
final class JikanRequestPolicy {
    interface Request<T> { T run(long remainingMs) throws IOException; }
    private final Semaphore slot = new Semaphore(1, true);
    private final long budgetMs, gapMs, cooldownMs;
    private final LongSupplier nanoTime;
    private long nextRequestAt, unavailableUntil;

    JikanRequestPolicy() { this(8000L, 1000L, 30000L, System::nanoTime); }

    JikanRequestPolicy(long budgetMs, long gapMs, long cooldownMs, LongSupplier nanoTime) {
        this.budgetMs = budgetMs;
        this.gapMs = gapMs;
        this.cooldownMs = cooldownMs;
        this.nanoTime = nanoTime;
    }

    <T> T execute(Request<T> request) throws IOException {
        long deadline = nanoTime.getAsLong() + TimeUnit.MILLISECONDS.toNanos(budgetMs);
        checkAvailable();
        boolean acquired = false;
        try {
            acquired = slot.tryAcquire(budgetMs, TimeUnit.MILLISECONDS);
            if (!acquired) throw new SocketTimeoutException("Jikan: tiempo de espera agotado");
            checkAvailable();
            long gap;
            synchronized (this) { gap = nextRequestAt - nanoTime.getAsLong(); }
            if (gap > 0L) {
                if (gap >= deadline - nanoTime.getAsLong()) {
                    throw new SocketTimeoutException("Jikan: presupuesto de consulta agotado");
                }
                TimeUnit.NANOSECONDS.sleep(gap);
            }
            long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - nanoTime.getAsLong());
            if (remaining <= 0L) throw new SocketTimeoutException("Jikan: presupuesto de consulta agotado");
            synchronized (this) {
                nextRequestAt = nanoTime.getAsLong() + TimeUnit.MILLISECONDS.toNanos(gapMs);
            }
            try {
                return request.run(remaining);
            } catch (IOException error) {
                synchronized (this) {
                    unavailableUntil = Math.max(unavailableUntil,
                            nanoTime.getAsLong() + TimeUnit.MILLISECONDS.toNanos(cooldownMs));
                }
                throw error;
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Consulta Jikan interrumpida");
        } finally {
            if (acquired) slot.release();
        }
    }

    private synchronized void checkAvailable() throws IOException {
        if (nanoTime.getAsLong() < unavailableUntil) {
            throw new IOException("Jikan temporalmente no disponible; se evita repetir la espera");
        }
    }

    synchronized void respectRetryAfter(String value) {
        if (value == null || value.trim().isEmpty()) return;
        long waitMs;
        try {
            waitMs = Math.multiplyExact(Long.parseLong(value.trim()), 1000L);
        } catch (NumberFormatException error) {
            try {
                waitMs = java.time.ZonedDateTime.parse(value.trim(),
                        java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toInstant().toEpochMilli() - System.currentTimeMillis();
            } catch (RuntimeException invalidDate) {
                return;
            }
        } catch (ArithmeticException overflow) {
            return;
        }
        // Sin dormir: las solicitudes siguientes fallan rapido durante la pausa.
        if (waitMs > 0L) unavailableUntil = Math.max(unavailableUntil,
                nanoTime.getAsLong() + TimeUnit.MILLISECONDS.toNanos(Math.min(waitMs, TimeUnit.DAYS.toMillis(1))));
    }
}
