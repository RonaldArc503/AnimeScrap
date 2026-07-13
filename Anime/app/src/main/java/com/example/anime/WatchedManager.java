package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.google.firebase.auth.FirebaseAuth;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Guarda qué episodios han sido reproducidos (por URL) usando SharedPreferences. */
public class WatchedManager {

    private static final String TAG   = "WatchedManager";
    private static final String PREFS = "watched_episodes";
    private static final String KEY   = "watched_urls";

    private WatchedManager() {}

    public static void markWatched(Context ctx, String url) {
        if (url == null || url.isEmpty()) return;
        // ── Limpiar URL antes de guardar ─────────────────────────
        String clean = cleanUrl(url);
        String norm  = normalize(clean);

        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> watched = new HashSet<>(prefs.getStringSet(KEY, new HashSet<>()));
        boolean changed = watched.add(norm);
        // También guardar la versión sin trailing slash por compatibilidad
        changed |= watched.add(clean);
        if (changed) {
            prefs.edit().putStringSet(KEY, watched).apply();
            syncToCloud(ctx);
            Log.d(TAG, "Marked watched: " + norm);
        }

        // BRIDGE: Guardar también en Room como WatchedEpisodeEntity
        bridgeWatchedToRoom(ctx, clean);
    }

    /**
     * Guarda/actualiza el episodio visto en Room para que SyncManager pueda subirlo a Firestore.
     */
    private static void bridgeWatchedToRoom(Context ctx, String cleanUrl) {
        try {
            int epNumber = extractEpisodeNumber(cleanUrl);
            String userId = FirebaseAuth.getInstance().getCurrentUser() != null
                    ? FirebaseAuth.getInstance().getCurrentUser().getUid() : "";
            // Obtener progreso guardado
            long progressMs = ContinueWatchingManager.getSavedProgressMs(ctx, cleanUrl);

            WatchedEpisodeEntity entity = new WatchedEpisodeEntity(
                    cleanUrl,
                    "",  // animeDetailUrl - no disponible aquí
                    epNumber,
                    userId,
                    "",  // animeTitle - no disponible aquí
                    "",  // imageUrl - no disponible aquí
                    progressMs,
                    0L,  // durationMs
                    progressMs > 0 && epNumber > 0 // completed guess
            );
            entity.setWatchedAt(System.currentTimeMillis());
            LocalPersistenceManager.getInstance(ctx).markEpisodeWatched(entity);
            android.util.Log.d("WatchedManager", "Bridge to Room: " + cleanUrl);
        } catch (Exception e) {
            android.util.Log.w("WatchedManager", "Bridge to Room failed: " + e.getMessage());
        }
    }

    public static boolean isWatched(Context ctx, String url) {
        if (url == null || url.isEmpty()) return false;
        String clean = cleanUrl(url);
        Set<String> watched = getWatchedUrls(ctx);
        return watched.contains(normalize(clean))
                || watched.contains(clean)
                || watched.contains(url);
    }

    public static void unmarkWatched(Context ctx, String url) {
        if (url == null || url.isEmpty()) return;
        String clean = cleanUrl(url);
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> watched = new HashSet<>(prefs.getStringSet(KEY, new HashSet<>()));
        boolean changed = watched.remove(normalize(clean))
                | watched.remove(clean)
                | watched.remove(url);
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
    // Cálculo de URL siguiente
    // ─────────────────────────────────────────────────────────────

    /**
     * Dado el URL del episodio actual, calcula el URL del siguiente episodio.
     * Soporta JKAnime, AnimeAV1, AnimeV1 y LatinoYT.
     */
    public static String buildNextEpisodeUrl(String currentEpisodeUrl) {
        if (currentEpisodeUrl == null) return null;
        try {
            String clean = cleanUrl(currentEpisodeUrl);
            String noSlash = clean.endsWith("/") ? clean.substring(0, clean.length() - 1) : clean;

            // AnimeAV1: https://animeav1.com/media/slug/NUMBER
            java.util.regex.Matcher av1 = java.util.regex.Pattern
                    .compile("^(https?://animeav1\\.com/media/[^/]+/)(\\d+)$",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(noSlash);
            if (av1.find()) {
                return av1.group(1) + incrementEpisodeToken(av1.group(2)) + "/";
            }

            // LatinoYT y similares: -capitulo-N / -episodio-N / -ep-N
            java.util.regex.Matcher lat = java.util.regex.Pattern
                    .compile("^(https?://[^/]+/.+?-(?:capitulo|episodio|ep)-)(\\d+)$",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(noSlash);
            if (lat.find()) {
                return lat.group(1) + incrementEpisodeToken(lat.group(2)) + "/";
            }

            // AnimeV1: https://animev1.com/ver/slug-NUMBER
            java.util.regex.Matcher v1 = java.util.regex.Pattern
                    .compile("^(https?://animev1\\.com/ver/.+-)(\\d+)$",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(noSlash);
            if (v1.find()) {
                return v1.group(1) + incrementEpisodeToken(v1.group(2)) + "/";
            }

            // JKAnime genérico: termina en /NUMBER o /NUMBER/
            java.util.regex.Matcher gen = java.util.regex.Pattern
                    .compile("^(.+/)(\\d+)$")
                    .matcher(noSlash);
            if (gen.find()) {
                return gen.group(1) + incrementEpisodeToken(gen.group(2)) + "/";
            }

            // Fallback: si la URL termina en cualquier bloque numérico, incrementarlo.
            java.util.regex.Matcher fallback = java.util.regex.Pattern
                    .compile("^(.*?)(\\d+)(/?)$")
                    .matcher(clean);
            if (fallback.find()) {
                return fallback.group(1)
                        + incrementEpisodeToken(fallback.group(2))
                        + (fallback.group(3).isEmpty() ? "/" : fallback.group(3));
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
            String clean = cleanUrl(episodeUrl);
            String noSlash = clean.endsWith("/") ? clean.substring(0, clean.length() - 1) : clean;
            int lastSlash = noSlash.lastIndexOf('/');
            if (lastSlash >= 0) {
                String tail = noSlash.substring(lastSlash + 1);
                if (tail.matches("\\d+")) return Integer.parseInt(tail);
            }
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("-(\\d+)$").matcher(noSlash);
            if (m.find()) return Integer.parseInt(m.group(1));
        } catch (Exception ignored) {}
        return -1;
    }

    private static String incrementEpisodeToken(String numericToken) {
        if (numericToken == null || numericToken.isEmpty()) return "1";
        int width = numericToken.length();
        long value = Long.parseLong(numericToken);
        long next = value + 1L;
        String nextRaw = String.valueOf(next);
        if (nextRaw.length() >= width) return nextRaw;
        return String.format(Locale.US, "%0" + width + "d", next);
    }

    // ─────────────────────────────────────────────────────────────
    // Internos
    // ─────────────────────────────────────────────────────────────

    /**
     * Elimina espacios y cualquier texto que no sea parte de la URL
     * (ej: " animeav1" que se concatena por error con la fuente).
     */
    public static String cleanUrl(String url) {
        if (url == null) return "";
        // Trim espacios
        String clean = url.trim();
        // Quitar query y hash
        int q = clean.indexOf('?'); if (q >= 0) clean = clean.substring(0, q);
        int h = clean.indexOf('#'); if (h >= 0) clean = clean.substring(0, h);
        // Quitar cualquier texto después de un espacio (ej: "https://.../ animeav1")
        int space = clean.indexOf(' '); if (space >= 0) clean = clean.substring(0, space);
        // Quitar segmentos no-URL al final (palabras que no son parte del path)
        // Si termina en /WORD y WORD es "animeav1", "animev1", "latinoyt", "jkanime" → quitar
        clean = clean.replaceAll("(?i)/(animev1|animeav1|latinoyt|jkanime)/?$", "/");
        return clean;
    }

    /**
     * Normaliza: minúsculas, sin query/hash/espacios, con trailing slash.
     */
    public static String normalize(String url) {
        if (url == null) return "";
        String clean = cleanUrl(url).toLowerCase();
        if (!clean.endsWith("/")) clean += "/";
        return clean;
    }

    /**
     * Extrae la URL base del anime (sin número de episodio ni sufijos).
     * Unifica todas las implementaciones duplicadas en el código base.
     *
     * Flujo:
     * 1. cleanUrl() → elimina espacios, query, hash, sufijos de fuente
     * 2. Elimina query y hash nuevamente (por si cleanUrl no lo hizo)
     * 3. Quita trailing slash
     * 4. Regex: elimina -(capitulo|episodio|ep)-NUMERO del final
     * 5. Fallback: si el último segmento del path es numérico, lo quita
     * 6. Asegura trailing slash al final
     */
    public static String getAnimeBaseUrl(String url) {
        if (url == null) return "";
        try {
            String clean = cleanUrl(url);
            int qIndex = clean.indexOf('?'); if (qIndex >= 0) clean = clean.substring(0, qIndex);
            int hIndex = clean.indexOf('#'); if (hIndex >= 0) clean = clean.substring(0, hIndex);
            String trimmed = clean.endsWith("/") ? clean.substring(0, clean.length() - 1) : clean;
            String withoutEpisode = trimmed.replaceFirst("(?i)-(?:cap(?:i|í)?tulo|episodio|ep)-\\d+$", "");
            if (!withoutEpisode.equals(trimmed)) {
                return withoutEpisode.endsWith("/") ? withoutEpisode : withoutEpisode + "/";
            }
            int lastSlash = trimmed.lastIndexOf('/');
            if (lastSlash > 0 && trimmed.substring(lastSlash + 1).matches("\\d+")) {
                return trimmed.substring(0, lastSlash + 1);
            }
            return clean.endsWith("/") ? clean : clean + "/";
        } catch (Exception ignored) {
            return url;
        }
    }

    private static void syncToCloud(Context ctx) {
    }
}
