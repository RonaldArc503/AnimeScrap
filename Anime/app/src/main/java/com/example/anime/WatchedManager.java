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

    private static final String KEY_BACKFILL_V2 = "canonical_backfill_done_v2";

    private static volatile boolean memLoaded = false;
    private static final Set<String> memWatchedUrls = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Set<String> memCanonicalKeys = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private WatchedManager() {}

    /** Clears both persisted and process-local watched markers, including canonical aliases. */
    public static synchronized void clearAllWatched(Context ctx) {
        memWatchedUrls.clear();
        memCanonicalKeys.clear();
        memLoaded = true;
        backfillDone = false;
        if (ctx != null) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    private static void ensureMemoryLoaded(Context ctx) {
        if (memLoaded || ctx == null) return;
        synchronized (WatchedManager.class) {
            if (memLoaded) return;
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            Set<String> urls = prefs.getStringSet(KEY, null);
            if (urls != null) {
                memWatchedUrls.addAll(urls);
            }
            Set<String> canon = prefs.getStringSet(KEY_CANONICAL, null);
            if (canon != null) {
                memCanonicalKeys.addAll(canon);
            }
            memLoaded = true;
        }
    }

    public static Set<String> buildCanonicalKeysForEpisode(String animeTitle, String cleanUrl, int epNumber) {
        Set<String> keys = new HashSet<>();
        int ep = epNumber > 0 ? epNumber : extractEpisodeNumber(cleanUrl);
        if (ep <= 0) return keys;

        String canonByTitleAndUrl = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(animeTitle, cleanUrl);
        if (!canonByTitleAndUrl.isEmpty()) {
            String key = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalEpisodeKey(canonByTitleAndUrl, ep);
            if (!key.isEmpty()) keys.add(key);
        }

        String canonByUrlOnly = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(null, cleanUrl);
        if (!canonByUrlOnly.isEmpty()) {
            String key = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalEpisodeKey(canonByUrlOnly, ep);
            if (!key.isEmpty()) keys.add(key);
        }

        return keys;
    }

    public static void markWatched(Context ctx, String url) {
        markWatched(ctx, url, null);
    }

    public static void markWatched(Context ctx, String url, String animeTitle) {
        if (url == null || url.isEmpty()) return;
        ensureMemoryLoaded(ctx);
        // ── Limpiar URL antes de guardar ─────────────────────────
        String clean = cleanUrl(url);
        String norm  = normalize(clean);

        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> watched = new HashSet<>(prefs.getStringSet(KEY, new HashSet<>()));
        boolean changed = watched.add(norm);
        memWatchedUrls.add(norm);

        // Guardar claves canónicas de episodio unificadas (por título y por slug de URL)
        int epNumber = extractEpisodeNumber(clean);
        Set<String> newCanonKeys = buildCanonicalKeysForEpisode(animeTitle, clean, epNumber);
        if (!newCanonKeys.isEmpty()) {
            memCanonicalKeys.addAll(newCanonKeys);
            Set<String> canonWatched = new HashSet<>(prefs.getStringSet(KEY_CANONICAL, new HashSet<>()));
            if (canonWatched.addAll(newCanonKeys)) {
                prefs.edit().putStringSet(KEY_CANONICAL, canonWatched).apply();
                changed = true;
                Log.d(TAG, "Marked canonical watched: " + newCanonKeys);
            }
        }

        if (changed) {
            prefs.edit().putStringSet(KEY, watched).apply();
            syncToCloud(ctx);
            Log.d(TAG, "Marked watched: " + norm);
        }

        try {
            com.example.anime.tracking.WatchTrackingRepository.get(ctx).playback(animeTitle, "", clean, null, 0L, true, System.currentTimeMillis());
        } catch (Exception e) {
            Log.e(TAG, "Error updating tracking playback on markWatched", e);
        }

        // BRIDGE: Guardar también en Room como WatchedEpisodeEntity
        bridgeWatchedToRoom(ctx, clean, animeTitle);
        CompletedManager.onEpisodeWatched(ctx, clean, animeTitle);
    }

    /**
     * Guarda/actualiza el episodio visto en Room para que SyncManager pueda subirlo a Firestore.
     */
    private static void bridgeWatchedToRoom(Context ctx, String cleanUrl, String animeTitle) {
        try {
            int epNumber = extractEpisodeNumber(cleanUrl);
            String userId = FirebaseAuth.getInstance().getCurrentUser() != null
                    ? FirebaseAuth.getInstance().getCurrentUser().getUid() : "";
            long progressMs = ContinueWatchingManager.getSavedProgressMs(ctx, cleanUrl);
            String animeBaseUrl = getAnimeBaseUrl(cleanUrl);

            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(ctx);
            persistence.executeAsync(() -> {
                String imageUrl = "";
                try {
                    String animeId = LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);
                    com.example.anime.data.local.entity.WatchHistoryEntity h = persistence.getDatabase().watchHistoryDao().getById(animeId);
                    if (h != null && h.getImagenUrl() != null && !h.getImagenUrl().isEmpty()) {
                        imageUrl = h.getImagenUrl();
                    }
                } catch (Exception ignored) {}

                WatchedEpisodeEntity entity = new WatchedEpisodeEntity(
                        cleanUrl,
                        animeBaseUrl,
                        epNumber,
                        userId,
                        animeTitle != null ? animeTitle : "",
                        imageUrl,
                        progressMs,
                        0L,
                        true
                );
                entity.setWatchedAt(System.currentTimeMillis());
                persistence.markEpisodeWatched(entity);
                android.util.Log.d("WatchedManager", "Bridge to Room: " + cleanUrl);
            });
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
        ensureMemoryLoaded(ctx);
        String clean = cleanUrl(url);
        if (memWatchedUrls.contains(normalize(clean))
                || memWatchedUrls.contains(clean)
                || memWatchedUrls.contains(url)) {
            return true;
        }

        try {
            if (ctx != null && LocalPersistenceManager.getInstance(ctx).isEpisodeWatched(clean)) {
                return true;
            }
        } catch (Exception ignored) {}

        // Verificar coincidencia canónica entre fuentes (AnimeAV1 y JKAnime)
        int epNumber = extractEpisodeNumber(clean);
        if (epNumber > 0) {
            ensureCanonicalBackfill(ctx);
            Set<String> candidateKeys = buildCanonicalKeysForEpisode(animeTitle, clean, epNumber);
            if (!candidateKeys.isEmpty()) {
                for (String key : candidateKeys) {
                    if (memCanonicalKeys.contains(key)) {
                        return true;
                    }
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
        ensureMemoryLoaded(ctx);
        String clean = cleanUrl(url);
        String norm = normalize(clean);
        memWatchedUrls.remove(norm);
        memWatchedUrls.remove(clean);
        memWatchedUrls.remove(url);

        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> watched = new HashSet<>(prefs.getStringSet(KEY, new HashSet<>()));
        boolean changed = watched.remove(norm)
                | watched.remove(clean)
                | watched.remove(url);

        int epNumber = extractEpisodeNumber(clean);
        Set<String> keysToRemove = buildCanonicalKeysForEpisode(animeTitle, clean, epNumber);
        if (!keysToRemove.isEmpty()) {
            memCanonicalKeys.removeAll(keysToRemove);
            Set<String> canonWatched = new HashSet<>(prefs.getStringSet(KEY_CANONICAL, new HashSet<>()));
            if (canonWatched.removeAll(keysToRemove)) {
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
        CompletedManager.removeCompleted(ctx, clean, animeTitle);
    }

    private static volatile boolean backfillDone = false;

    private static void ensureCanonicalBackfill(Context ctx) {
        if (ctx == null) return;
        ensureMemoryLoaded(ctx);
        if (memWatchedUrls.isEmpty()) {
            // No bloquear backfillDone si aún no se han descargado/restaurado las URLs desde la nube
            return;
        }
        boolean needsHeal = memCanonicalKeys.isEmpty();
        if (backfillDone && !needsHeal) return;

        synchronized (WatchedManager.class) {
            if (backfillDone && !needsHeal) return;
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            boolean alreadyMigrated = prefs.getBoolean(KEY_BACKFILL_V2, false);
            if (!alreadyMigrated || needsHeal) {
                Set<String> existingCanon = prefs.getStringSet(KEY_CANONICAL, new HashSet<>());
                Set<String> canonicalKeys = new HashSet<>(existingCanon != null ? existingCanon : new HashSet<>());
                int added = 0;
                for (String url : memWatchedUrls) {
                    if (url == null || url.trim().isEmpty()) continue;
                    int epNumber = extractEpisodeNumber(url);
                    if (epNumber > 0) {
                        for (String key : buildCanonicalKeysForEpisode(null, url, epNumber)) {
                            if (canonicalKeys.add(key)) {
                                added++;
                            }
                        }
                    }
                }
                memCanonicalKeys.addAll(canonicalKeys);
                SharedPreferences.Editor editor = prefs.edit();
                if (added > 0) {
                    editor.putStringSet(KEY_CANONICAL, canonicalKeys);
                    Log.d(TAG, "Retroactive canonical backfill: " + added + " keys migrated.");
                }
                editor.putBoolean(KEY_BACKFILL_V2, true).apply();
            }
            backfillDone = true;
        }
    }

    /** Obtiene el set local de claves canónicas vistas. */
    public static Set<String> getCanonicalWatchedKeys(Context ctx) {
        if (ctx == null) return new HashSet<>();
        ensureCanonicalBackfill(ctx);
        return new HashSet<>(memCanonicalKeys);
    }

    /** Obtiene el set local de episodios vistos. */
    public static Set<String> getWatchedUrls(Context ctx) {
        if (ctx == null) return new HashSet<>();
        ensureMemoryLoaded(ctx);
        return new HashSet<>(memWatchedUrls);
    }

    /** Reemplaza el set de episodios vistos con datos remotos y reconstruye claves canónicas. */
    public static void replaceWatchedUrls(Context ctx, Set<String> watchedUrls) {
        replaceWatchedUrls(ctx, watchedUrls, ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_CANONICAL, new HashSet<>()));
    }

    /** Publish restored Room markers to both preferences and the process-local lookup together. */
    public static synchronized void replaceWatchedUrls(Context ctx, Set<String> watchedUrls, Set<String> restoredCanonicalKeys) {
        Set<String> safeSet = watchedUrls == null ? new HashSet<>() : new HashSet<>(watchedUrls);
        Set<String> canonicalKeys = restoredCanonicalKeys == null ? new HashSet<>() : new HashSet<>(restoredCanonicalKeys);
        for (String url : safeSet) {
            if (url == null || url.trim().isEmpty()) continue;
            int epNumber = extractEpisodeNumber(url);
            if (epNumber > 0) {
                canonicalKeys.addAll(buildCanonicalKeysForEpisode(null, url, epNumber));
            }
        }
        memWatchedUrls.clear();
        memWatchedUrls.addAll(safeSet);
        memCanonicalKeys.clear();
        memCanonicalKeys.addAll(canonicalKeys);
        memLoaded = true;
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY, safeSet)
                .putStringSet(KEY_CANONICAL, canonicalKeys)
                .putBoolean(KEY_BACKFILL_V2, !safeSet.isEmpty())
                .apply();
        backfillDone = !safeSet.isEmpty();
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
        String targetCanonId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(null, cleanTargetBase);
        Set<String> watched = getWatchedUrls(ctx);
        int max = 0;
        for (String w : watched) {
            String base = getAnimeBaseUrl(w);
            if (!base.isEmpty() && (base.equalsIgnoreCase(cleanTargetBase)
                    || (!targetCanonId.isEmpty() && targetCanonId.equals(
                            com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(null, base))))) {
                int ep = extractEpisodeNumber(w);
                if (ep > max) max = ep;
            }
        }
        if (!targetCanonId.isEmpty()) {
            String prefix = targetCanonId + "#ep_";
            for (String canonKey : getCanonicalWatchedKeys(ctx)) {
                if (canonKey != null && canonKey.startsWith(prefix)) {
                    try {
                        int ep = Integer.parseInt(canonKey.substring(prefix.length()));
                        if (ep > max) max = ep;
                    } catch (Exception ignored) {}
                }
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
