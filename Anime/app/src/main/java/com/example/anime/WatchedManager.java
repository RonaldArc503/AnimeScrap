package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.auth.FirebaseAuthService;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Guarda qué episodios han sido reproducidos (por URL) usando SharedPreferences. */
public class WatchedManager {

    private static final String TAG   = "WatchedManager";
    private static final String PREFS = "watched_episodes";
    private static final String KEY   = "watched_urls";

    private static final ExecutorService syncExecutor = Executors.newSingleThreadExecutor();

    private WatchedManager() {}

    public static void markWatched(Context ctx, String url) {
        if (url == null || url.isEmpty()) return;
        String norm = normalize(url);
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> watched = new HashSet<>(prefs.getStringSet(KEY, new HashSet<>()));
        if (watched.add(norm)) {
            prefs.edit().putStringSet(KEY, watched).apply();
            syncToCloud(ctx);
            Log.d(TAG, "Marked watched: " + norm);
        }
    }

    public static boolean isWatched(Context ctx, String url) {
        if (url == null || url.isEmpty()) return false;
        Set<String> watched = getWatchedUrls(ctx);
        // Chequear tanto normalizada como original (compatibilidad con datos guardados antes)
        return watched.contains(normalize(url)) || watched.contains(url);
    }

    public static void unmarkWatched(Context ctx, String url) {
        if (url == null || url.isEmpty()) return;
        String norm = normalize(url);
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> watched = new HashSet<>(prefs.getStringSet(KEY, new HashSet<>()));
        boolean changed = watched.remove(norm) | watched.remove(url);
        if (changed) {
            prefs.edit().putStringSet(KEY, watched).apply();
            syncToCloud(ctx);
        }
    }

    /** Obtiene el set local de episodios vistos. */
    public static Set<String> getWatchedUrls(Context ctx) {
        return new HashSet<>(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY, new HashSet<>()));
    }

    /** Reemplaza el set de episodios vistos con datos remotos. */
    public static void replaceWatchedUrls(Context ctx, Set<String> watchedUrls) {
        Set<String> safeSet = watchedUrls == null ? new HashSet<>() : new HashSet<>(watchedUrls);
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY, safeSet)
                .apply();
    }

    // ─────────────────────────────────────────────────────────────
    // Métodos nuevos para "Continuar viendo" + badges de visto
    // ─────────────────────────────────────────────────────────────

    /**
     * Dado el URL del episodio actual, calcula el URL del siguiente episodio.
     * Soporta JKAnime, AnimeAV1, AnimeV1 y LatinoYT.
     * Retorna null si no se puede calcular.
     */
    public static String buildNextEpisodeUrl(String currentEpisodeUrl) {
        if (currentEpisodeUrl == null) return null;
        try {
            String clean = currentEpisodeUrl.trim();
            int q = clean.indexOf('?'); if (q >= 0) clean = clean.substring(0, q);
            int h = clean.indexOf('#'); if (h >= 0) clean = clean.substring(0, h);
            String noSlash = clean.endsWith("/") ? clean.substring(0, clean.length() - 1) : clean;

            // AnimeAV1: https://animeav1.com/media/slug/NUMBER
            java.util.regex.Matcher av1 = java.util.regex.Pattern
                    .compile("^(https?://animeav1\\.com/media/[^/]+/)(\\d+)$",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(noSlash);
            if (av1.find()) {
                int next = Integer.parseInt(av1.group(2)) + 1;
                return av1.group(1) + next + "/";
            }

            // LatinoYT: -capitulo-N o -episodio-N
            java.util.regex.Matcher lat = java.util.regex.Pattern
                    .compile("^(https?://[^/]+/anime/.+?-(?:capitulo|episodio)-)(\\d+)(/?)$",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(clean);
            if (lat.find()) {
                int next = Integer.parseInt(lat.group(2)) + 1;
                return lat.group(1) + next + (lat.group(3).isEmpty() ? "/" : lat.group(3));
            }

            // AnimeV1: https://animev1.com/ver/slug-NUMBER
            java.util.regex.Matcher v1 = java.util.regex.Pattern
                    .compile("^(https?://animev1\\.com/ver/.+-)(\\d+)(/?)$",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(clean);
            if (v1.find()) {
                int next = Integer.parseInt(v1.group(2)) + 1;
                return v1.group(1) + next + (v1.group(3).isEmpty() ? "/" : v1.group(3));
            }

            // JKAnime genérico: termina en /NUMBER o /NUMBER/
            java.util.regex.Matcher gen = java.util.regex.Pattern
                    .compile("^(.+/)(\\d+)(/?)$")
                    .matcher(clean);
            if (gen.find()) {
                int next = Integer.parseInt(gen.group(2)) + 1;
                return gen.group(1) + next + "/";
            }
        } catch (Exception e) {
            Log.w(TAG, "buildNextEpisodeUrl failed for: " + currentEpisodeUrl, e);
        }
        return null;
    }

    /**
     * Extrae el número de episodio de una URL. Retorna -1 si no se puede.
     */
    public static int extractEpisodeNumber(String episodeUrl) {
        if (episodeUrl == null) return -1;
        try {
            String clean = episodeUrl.trim();
            int q = clean.indexOf('?'); if (q >= 0) clean = clean.substring(0, q);
            String noSlash = clean.endsWith("/") ? clean.substring(0, clean.length() - 1) : clean;
            int lastSlash = noSlash.lastIndexOf('/');
            if (lastSlash >= 0) {
                String tail = noSlash.substring(lastSlash + 1);
                if (tail.matches("\\d+")) return Integer.parseInt(tail);
            }
            // Fallback: -N al final
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("-(\\d+)$").matcher(noSlash);
            if (m.find()) return Integer.parseInt(m.group(1));
        } catch (Exception ignored) {}
        return -1;
    }

    // ─────────────────────────────────────────────────────────────
    // Internos
    // ─────────────────────────────────────────────────────────────

    /**
     * Normaliza una URL: minúsculas, sin query/hash, con trailing slash.
     * Se usa al guardar y al consultar para unificar el formato.
     */
    public static String normalize(String url) {
        if (url == null) return "";
        String clean = url.trim().toLowerCase();
        int q = clean.indexOf('?'); if (q >= 0) clean = clean.substring(0, q);
        int h = clean.indexOf('#'); if (h >= 0) clean = clean.substring(0, h);
        if (!clean.endsWith("/")) clean += "/";
        return clean;
    }

    private static void syncToCloud(Context ctx) {
        final Context appCtx = ctx.getApplicationContext();
        syncExecutor.execute(() -> {
            try {
                FirebaseAuthService.getInstance(appCtx).syncAppDataFromLocal();
            } catch (Exception e) {
                Log.w(TAG, "Cloud sync failed: " + e.getMessage());
            }
        });
    }
}