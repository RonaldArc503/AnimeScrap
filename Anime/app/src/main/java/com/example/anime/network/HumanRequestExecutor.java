package com.example.anime.network;

import android.util.Log;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.io.IOException;
import java.net.URI;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Centraliza una estrategia de requests menos agresiva para reducir bloqueos de IP.
 *
 * Esta clase aplica:
 * - Límite de concurrencia global.
 * - Espaciado por host con jitter.
 * - Reintentos con exponential backoff para 429/403/5xx y fallos transitorios.
 * - Respeto de header Retry-After cuando esté disponible.
 */
public final class HumanRequestExecutor {

    private static final String TAG = "HumanRequestExecutor";

    private static final int MAX_CONCURRENT_REQUESTS = 3;
    private static final int MAX_ATTEMPTS = 3;

    private static final long HOST_BASE_GAP_MS = 850L;
    private static final long HOST_ERROR_PENALTY_MS = 400L;

    private static final long RETRY_BASE_MS = 1200L;
    private static final long RETRY_MAX_MS = 12000L;

    private static final long JITTER_MIN_MS = 150L;
    private static final long JITTER_MAX_MS = 550L;

    private static final Set<Integer> RETRYABLE_STATUS_CODES = Set.of(
            403, 408, 409, 423, 425, 429, 500, 502, 503, 504
    );

    private static final Semaphore GLOBAL_CONCURRENCY = new Semaphore(MAX_CONCURRENT_REQUESTS, true);
    private static final ConcurrentHashMap<String, HostState> HOST_STATES = new ConcurrentHashMap<>();
    private static final Random RANDOM = new Random();

    private HumanRequestExecutor() {
    }

    public interface JsoupRequestFactory {
        Connection create();
    }

    public static Document getDocument(String url, String userAgent, int timeoutMs) throws IOException {
        return getDocument(url, () -> buildConnection(url, userAgent, timeoutMs, null));
    }

    public static Document getDocument(String url, String userAgent, int timeoutMs, String referer) throws IOException {
        return getDocument(url, () -> buildConnection(url, userAgent, timeoutMs, referer));
    }

    public static Document getDocument(String url, JsoupRequestFactory requestFactory) throws IOException {
        CancelableNetworkTask.checkCanceled();
        if (!CancelableNetworkTask.isActive()) return executeJsoup(url, requestFactory).parse();
        Connection connection = requestFactory.create();
        if (connection == null) throw new IOException("Jsoup request factory returned null");
        return CancelableHtmlRequest.get(connection, true);
    }

    /** Existing direct GETs retain their original single-attempt policy. */
    public static Document getDocument(Connection connection) throws IOException {
        CancelableNetworkTask.checkCanceled();
        return CancelableNetworkTask.isActive() ? CancelableHtmlRequest.get(connection, false) : connection.get();
    }

    public static Connection buildConnection(String url, String userAgent, int timeoutMs, String referer) {
        Connection connection = Jsoup.connect(url)
                .userAgent(safeUserAgent(userAgent))
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
                .header("Accept-Language", "es-419,es;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Cache-Control", "no-cache")
                .header("Pragma", "no-cache")
                .header("Connection", "keep-alive")
                .header("DNT", "1")
                .timeout(Math.max(timeoutMs, 5_000))
                .followRedirects(true)
                .ignoreHttpErrors(true);

        if (referer != null && !referer.trim().isEmpty()) {
            connection.referrer(referer.trim());
        }
        return connection;
    }

    public static Connection.Response executeJsoup(String url, JsoupRequestFactory requestFactory) throws IOException {
        String host = extractHost(url);
        IOException lastIo = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            CancelableNetworkTask.checkCanceled();
            awaitTurn(host);
            acquireGlobalSlot();

            try {
                Connection request = requestFactory.create();
                if (request == null) {
                    throw new IOException("Jsoup request factory returned null");
                }

                Connection.Response response = request.ignoreHttpErrors(true).execute();
                int status = response.statusCode();

                if (shouldRetryStatus(status) && attempt < MAX_ATTEMPTS) {
                    long retryDelayMs = computeRetryDelayMs(attempt, response.header("Retry-After"));
                    registerFailure(host, retryDelayMs);
                    continue;
                }

                registerSuccess(host, status);
                return response;
            } catch (IOException io) {
                CancelableNetworkTask.checkCanceled();
                lastIo = io;
                if (attempt >= MAX_ATTEMPTS) {
                    registerFailure(host, RETRY_BASE_MS);
                    throw io;
                }

                long retryDelayMs = computeRetryDelayMs(attempt, null);
                registerFailure(host, retryDelayMs);
            } finally {
                GLOBAL_CONCURRENCY.release();
            }
        }

        throw lastIo != null ? lastIo : new IOException("Request failed without response");
    }

    public static Response executeOkHttp(OkHttpClient client, Request request) throws IOException {
        if (client == null) throw new IOException("OkHttp client is null");
        if (request == null) throw new IOException("OkHttp request is null");

        String host = request.url().host();
        IOException lastIo = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            CancelableNetworkTask.checkCanceled();
            awaitTurn(host);
            acquireGlobalSlot();

            try {
                Response response = CancelableNetworkTask.execute(client.newCall(request));
                int status = response.code();

                if (shouldRetryStatus(status) && attempt < MAX_ATTEMPTS) {
                    long retryDelayMs = computeRetryDelayMs(attempt, response.header("Retry-After"));
                    registerFailure(host, retryDelayMs);
                    response.close();
                    continue;
                }

                registerSuccess(host, status);
                return response;
            } catch (IOException io) {
                CancelableNetworkTask.checkCanceled();
                lastIo = io;
                if (attempt >= MAX_ATTEMPTS) {
                    registerFailure(host, RETRY_BASE_MS);
                    throw io;
                }

                long retryDelayMs = computeRetryDelayMs(attempt, null);
                registerFailure(host, retryDelayMs);
            } finally {
                GLOBAL_CONCURRENCY.release();
            }
        }

        throw lastIo != null ? lastIo : new IOException("OkHttp request failed without response");
    }

    private static void awaitTurn(String host) throws IOException {
        HostState state = HOST_STATES.computeIfAbsent(host, ignored -> new HostState());

        try {
            while (true) {
                long waitMs;
                synchronized (state.lock) {
                    long now = System.currentTimeMillis();
                    if (now >= state.nextAllowedAtMs) {
                        long gapMs = HOST_BASE_GAP_MS + randomJitter() + (state.errorPenalty * HOST_ERROR_PENALTY_MS);
                        state.nextAllowedAtMs = now + gapMs;
                        return;
                    }
                    waitMs = state.nextAllowedAtMs - now;
                }
                if (waitMs > 0) {
                    Thread.sleep(Math.min(waitMs, 2000L));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting request turn", e);
        }
    }

    private static void acquireGlobalSlot() throws IOException {
        try {
            GLOBAL_CONCURRENCY.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting global request slot", e);
        }
    }

    private static void registerSuccess(String host, int statusCode) {
        HostState state = HOST_STATES.computeIfAbsent(host, ignored -> new HostState());
        synchronized (state.lock) {
            if (statusCode >= 200 && statusCode < 400) {
                state.errorPenalty = Math.max(0, state.errorPenalty - 1);
            }
        }
    }

    private static void registerFailure(String host, long retryDelayMs) {
        HostState state = HOST_STATES.computeIfAbsent(host, ignored -> new HostState());
        synchronized (state.lock) {
            state.errorPenalty = Math.min(6, state.errorPenalty + 1);
            long next = System.currentTimeMillis() + retryDelayMs + randomJitter();
            if (next > state.nextAllowedAtMs) {
                state.nextAllowedAtMs = next;
            }
        }
    }

    private static boolean shouldRetryStatus(int statusCode) {
        return RETRYABLE_STATUS_CODES.contains(statusCode);
    }

    private static long computeRetryDelayMs(int attempt, String retryAfterHeader) {
        long fromHeader = parseRetryAfterMs(retryAfterHeader);
        long exponential = Math.min(RETRY_MAX_MS, RETRY_BASE_MS * (1L << Math.max(0, attempt - 1)));
        return Math.max(fromHeader, exponential + randomJitter());
    }

    private static long parseRetryAfterMs(String retryAfterHeader) {
        if (retryAfterHeader == null || retryAfterHeader.trim().isEmpty()) {
            return 0L;
        }

        String value = retryAfterHeader.trim();
        try {
            long seconds = Long.parseLong(value);
            return Math.max(0L, seconds * 1000L);
        } catch (NumberFormatException ignored) {
        }

        try {
            ZonedDateTime retryAt = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.US));
            long delta = retryAt.toInstant().toEpochMilli() - System.currentTimeMillis();
            return Math.max(0L, delta);
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static String extractHost(String url) {
        if (url == null || url.trim().isEmpty()) return "unknown-host";
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            return host == null || host.trim().isEmpty() ? "unknown-host" : host.toLowerCase(Locale.US);
        } catch (Exception e) {
            Log.w(TAG, "Could not parse host from URL: " + url);
            return "unknown-host";
        }
    }

    private static String safeUserAgent(String userAgent) {
        if (userAgent != null && !userAgent.trim().isEmpty()) {
            return userAgent.trim();
        }
        return "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";
    }

    private static long randomJitter() {
        return JITTER_MIN_MS + (long) (RANDOM.nextDouble() * (JITTER_MAX_MS - JITTER_MIN_MS));
    }

    private static final class HostState {
        final Object lock = new Object();
        long nextAllowedAtMs = 0L;
        int errorPenalty = 0;
    }
}
