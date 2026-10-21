package com.example.anime.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Comparte las pausas por host entre bloques, carrusel y consultas de arte. */
final class CatalogHttp {
    private static final Policy ANILIST = new Policy("AniList", System::nanoTime);
    private static final Policy KITSU = new Policy("Kitsu", System::nanoTime);

    static final class Policy {
        final String name;
        private final LongSupplier clock;
        private long retryAt;
        private String reason = "";

        Policy(String name, LongSupplier clock) { this.name = name; this.clock = clock; }

        synchronized void check() throws IOException {
            if (clock.getAsLong() < retryAt) throw new IOException(name + " en pausa: " + reason);
        }

        synchronized void pause(String reason, long durationMs) {
            retryAt = Math.max(retryAt, clock.getAsLong() + TimeUnit.MILLISECONDS.toNanos(durationMs));
            this.reason = reason;
        }
    }

    private CatalogHttp() { }

    static Response execute(OkHttpClient client, Request request) throws IOException {
        return execute(client, request, 8000L);
    }

    static Response execute(OkHttpClient client, Request request, long remainingMs) throws IOException {
        String host = request.url().host();
        Policy policy;
        if ("graphql.anilist.co".equals(host)) policy = ANILIST;
        else if ("kitsu.app".equals(host) || "kitsu.io".equals(host)) policy = KITSU;
        else throw new IOException("Host de catalogo no permitido");
        return execute(client, request, remainingMs, policy);
    }

    static Response execute(OkHttpClient client, Request request, long remainingMs, Policy policy) throws IOException {
        policy.check();
        if (remainingMs <= 0L) throw new SocketTimeoutException(policy.name + ": presupuesto agotado");
        Call call = client.newCall(request);
        call.timeout().timeout(remainingMs, TimeUnit.MILLISECONDS);
        Response response;
        try {
            response = call.execute();
        } catch (IOException error) {
            if (!call.isCanceled() && !Thread.currentThread().isInterrupted()) {
                policy.pause("No se pudo conectar", 30000L);
            }
            throw error;
        }
        if (response.isSuccessful()) return response; // El consumidor cierra la respuesta.
        try (Response failed = response) {
            String reason = policy.name + " HTTP " + failed.code();
            try {
                String detail = errorDetail(failed.peekBody(4096L).string());
                if (!detail.isEmpty()) reason += ": " + detail;
            } catch (IOException ignored) { }
            if (failed.code() == 403 || failed.code() == 429 || failed.code() >= 500) {
                long defaultMs = failed.code() == 403 || failed.code() == 429 ? 60000L : 30000L;
                policy.pause(reason, retryDelayMs(failed.header("Retry-After"), defaultMs));
            }
            throw new IOException(reason);
        }
    }

    static String errorDetail(String body) {
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            JsonElement message = root.get("message");
            if (root.has("errors") && root.get("errors").isJsonArray() && root.getAsJsonArray("errors").size() > 0) {
                JsonObject first = root.getAsJsonArray("errors").get(0).getAsJsonObject();
                message = first.has("message") ? first.get("message") : first.get("detail");
            }
            if (message == null || message.isJsonNull()) return "";
            String value = message.getAsString().replaceAll("\\s+", " ").trim();
            return value.substring(0, Math.min(240, value.length()));
        } catch (RuntimeException invalidError) { return ""; }
    }

    static long retryDelayMs(String header, long fallbackMs) {
        if (header == null) return fallbackMs;
        long delay;
        try { delay = Math.multiplyExact(Long.parseLong(header.trim()), 1000L); }
        catch (RuntimeException invalidSeconds) {
            try { delay = ZonedDateTime.parse(header.trim(), DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli() - System.currentTimeMillis(); }
            catch (RuntimeException invalidDate) { return fallbackMs; }
        }
        return Math.max(fallbackMs, Math.min(TimeUnit.DAYS.toMillis(1), delay));
    }
}
