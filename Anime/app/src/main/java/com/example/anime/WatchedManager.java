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
    private static final String KEY_CANONICAL = "watched_canonical_episodes";

    private WatchedManager() {}

    public static void markWatched(Context ctx, String url) {
        markWatched(ctx, url, null);
    }

    public static void markWatched(Context ctx, String url, String animeTitle) {
        if (url == null || url.isEmpty()) return;
        // ── Limpiar URL antes de guardar ─────────────────────────
        String clean = cleanUrl(url);
        String norm  = normalize(clean);

        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> watched = new HashSet<>(prefs.getStringSet(KEY, new HashSet<>()));
        boolean changed = watched.add(norm);

        // Guardar clave canónica de episodio unificada (ej. canon_shingeki_no_kyojin#ep_4)
        int epNumber = extractEpisodeNumber(clean);
        String canonId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(animeTitle, clean);
        if (!canonId.isEmpty() && epNumber > 0) {
            String canonKey = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalEpisodeKey(canonId, epNumber);
            Set<String> canonWatched = new HashSet<>(prefs.getStringSet(KEY_CANONICAL, new HashSet<>()));
            if (canonWatched.add(canonKey)) {
                prefs.edit().putStringSet(KEY_CANONICAL, canonWatched).apply();
                changed = true;
                Log.d(TAG, "Marked canonical watched: " + canonKey);
            }
        }

        if (changed) {
            prefs.edit().putStringSet(KEY, watched).apply();
            syncToCloud(ctx);
            Log.d(TAG, "Marked watched: " + norm);
        }

        // BRIDGE: Guardar también en Room como WatchedEpisodeEntity
        bridgeWatchedToRoom(ctx, clean, animeTitle);
    }

    /**
     * Guarda/actualiza el episodio visto en Room para que SyncManager pueda subirlo a Firestore.
     */
    private static void bridgeWatchedToRoom(Context ctx, String cleanUrl, String animeTitle) {
        try {
            int epNumber = extractEpisodeNumber(cleanUrl);
            String userId = FirebaseAuth.getInstance().getCurrentUser() != null
                    ? FirebaseAuth.getInstance().getCurrentUser().getUid() : "";
            // Obtener progreso guardado
            long progressMs = ContinueWatchingManager.getSavedProgressMs(ctx, cleanUrl);
            String animeBaseUrl = getAnimeBaseUrl(cleanUrl);

            WatchedEpisodeEntity entity = new WatchedEpisodeEntity(
                    cleanUrl,
                    animeBaseUrl,
                    epNumber,
                    userId,
                    animeTitle != null ? animeTitle : "",
                    "",  // imageUrl
                    progressMs,
                    0L,  // durationMs
                    progressMs > 0 && epNumber > 0 // completed guess
            );
            entity.setWatchedAt(System.currentTimeMillis());
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(ctx);
            persistence.executeAsync(() -> persistence.markEpisodeWatched(entity));
            android.util.Log.d("WatchedManager", "Bridge to Room: " + cleanUrl);
        } catch (Exception e) {
            android.util.Log.w("WatchedManager", "Bridge to Room failed: " + e.getMessage());
        }
    }

    /**
     * Elimina el episodio visto de Room para que SyncManager sincronice la eliminación a Firestore.
     */
    private static void bridgeUnmarkToRoom(Context ctx, String cleanUrl) {
        try {
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(ctx);
            persistence.unmarkEpisodeWatched(cleanUrl);
            android.util.Log.d("WatchedManager", "Bridge unmark to Room: " + cleanUrl);
        } catch (Exception e) {
            android.util.Log.w("WatchedManager", "Bridge unmark to Room failed: " + e.getMessage());
        }
    }

    public static boolean isWatched(Context ctx, String url) {
        return isWatched(ctx, url, null);
    }

    public static boolean isWatched(Context ctx, String url, String animeTitle) {
        if (url == null || url.isEmpty()) return false;
        String clean = cleanUrl(url);
        Set<String> watched = getWatchedUrls(ctx);
        if (watched.contains(normalize(clean))
                || watched.contains(clean)
                || watched.contains(url)) {
            return true;
        }

        // Verificar coincidencia canónica entre fuentes (AnimeAV1 y JKAnime)
        int epNumber = extractEpisodeNumber(clean);
        if (epNumber > 0) {
            String canonId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(animeTitle, clean);
            if (!canonId.isEmpty()) {
                String canonKey = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalEpisodeKey(canonId, epNumber);
                Set<String> canonWatched = getCanonicalWatchedKeys(ctx);
                if (canonWatched.contains(canonKey)) {
                    return true;
                }
            }
        }

        return false;
    }

    public static void unmarkWatched(Context ctx, String url) {
        unmarkWatched(ctx, url, null);
    }

    public static void unmarkWatched(Context ctx, String url, String animeTitle) {
        if (url == null || url.isEmpty()) return;
        String clean = cleanUrl(url);
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> watched = new HashSet<>(prefs.getStringSet(KEY, new HashSet<>()));
        boolean changed = watched.remove(normalize(clean))
                | watched.remove(clean)
                | watched.remove(url);

        int epNumber = extractEpisodeNumber(clean);
        String canonId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(animeTitle, clean);
        if (!canonId.isEmpty() && epNumber > 0) {
            String canonKey = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalEpisodeKey(canonId, epNumber);
            Set<String> canonWatched = new HashSet<>(prefs.getStringSet(KEY_CANONICAL, new HashSet<>()));
            if (canonWatched.remove(canonKey)) {
                prefs.edit().putStringSet(KEY_CANONICAL, canonWatched).apply();
                changed = true;
            }
        }

        if (changed) {
            prefs.edit().putStringSet(KEY, watched).apply();
            syncToCloud(ctx);
        }

        // BRIDGE: Eliminar también en Room para sincronizar con Firestore
        bridgeUnmarkToRoom(ctx, clean);
    }

    private static volatile boolean backfillDone = false;

    private static void ensureCanonicalBackfill(Context ctx) {
        if (backfillDone || ctx == null) return;
        synchronized (WatchedManager.class) {
            if (backfillDone) return;
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            boolean alreadyMigrated = prefs.getBoolean("canonical_backfill_done", false);
            if (!alreadyMigrated) {
                Set<String> legacyUrls = prefs.getStringSet(KEY, new HashSet<>());
                if (legacyUrls != null && !legacyUrls.isEmpty()) {
                    Set<String> canonicalKeys = new HashSet<>(prefs.getStringSet(KEY_CANONICAL, new HashSet<>()));
                    int added = 0;
                    for (String url : legacyUrls) {
                        if (url == null || url.trim().isEmpty()) continue;
                        int epNumber = extractEpisodeNumber(url);
                        if (epNumber > 0) {
                            String canonId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(null, url);
                            if (!canonId.isEmpty()) {
                                String key = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalEpisodeKey(canonId, epNumber);
                                if (canonicalKeys.add(key)) {
                                    added++;
                                }
                            }
                        }
                    }
                    if (added > 0) {
                        prefs.edit().putStringSet(KEY_CANONICAL, canonicalKeys).apply();
                        Log.d(TAG, "Retroactive canonical backfill: " + added + " episodes migrated.");
                    }
                }
                prefs.edit().putBoolean("canonical_backfill_done", true).apply();
            }
            backfillDone = true;
        }
    }

    /** Obtiene el set local de claves canónicas vistas. */
    public static Set<String> getCanonicalWatchedKeys(Context ctx) {
        if (ctx == null) return new HashSet<>();
        ensureCanonicalBackfill(ctx);
        return new HashSet<>(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_CANONICAL, new HashSet<>()));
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

    /**
     * Obtiene el número máximo de episodio visto para un anime específico (por su URL base).
     */
    public static int getMaxWatchedEpisodeForAnime(Context ctx, String animeBaseUrl) {
        if (ctx == null || animeBaseUrl == null || animeBaseUrl.trim().isEmpty()) return 0;
        String cleanTargetBase = getAnimeBaseUrl(animeBaseUrl);
        if (cleanTargetBase.isEmpty()) return 0;
        Set<String> watched = getWatchedUrls(ctx);
        int max = 0;
        for (String w : watched) {
            String base = getAnimeBaseUrl(w);
            if (!base.isEmpty() && base.equals(cleanTargetBase)) {
                int ep = extractEpisodeNumber(w);
                if (ep > max) max = ep;
            }
        }
        return max;
    }

    private static final String PREFS_KNOWN_EPISODES = "known_episodes_count";

    /**
     * Obtiene el último conteo de episodios disponible conocido para un anime.
     */
    public static int getLastKnownEpisodeCount(Context ctx, String animeBaseUrl) {
        if (ctx == null || animeBaseUrl == null || animeBaseUrl.trim().isEmpty()) return 0;
        String cleanTargetBase = getAnimeBaseUrl(animeBaseUrl);
        if (cleanTargetBase.isEmpty()) return 0;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_KNOWN_EPISODES, Context.MODE_PRIVATE);
        return prefs.getInt("count_" + cleanTargetBase, 0);
    }

    /**
     * Actualiza el último conteo de episodios conocido para un anime.
     */
    public static void setLastKnownEpisodeCount(Context ctx, String animeBaseUrl, int count) {
        if (ctx == null || animeBaseUrl == null || animeBaseUrl.trim().isEmpty() || count <= 0) return;
        String cleanTargetBase = getAnimeBaseUrl(animeBaseUrl);
        if (cleanTargetBase.isEmpty()) return;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_KNOWN_EPISODES, Context.MODE_PRIVATE);
        int current = prefs.getInt("count_" + cleanTargetBase, 0);
        if (count > current) {
            prefs.edit().putInt("count_" + cleanTargetBase, count).apply();
        }
    }

    private static void syncToCloud(Context ctx) {
    }
}
