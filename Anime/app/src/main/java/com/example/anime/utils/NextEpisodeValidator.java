package com.example.anime.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.HumanRequestExecutor;

import org.jsoup.Connection;
import org.jsoup.nodes.Document;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ConcurrentHashMap;

/**
 * NextEpisodeValidator
 *
 * Centraliza la lógica de validación del siguiente episodio antes de guardarlo
 * en "Continuar viendo". Resuelve el bug donde series en emisión avanzaban a
 * episodios que aún no existían.
 *
 * Flujo:
 *  1. Al terminar un episodio, se llama a validateAndSaveNext().
 *  2. Se verifica en red si la URL del siguiente episodio responde con contenido válido.
 *  3a. Si existe → se guarda en historial con episodeAvailable = true.
 *  3b. Si NO existe → se guarda un "placeholder pending" con la URL del episodio actual
 *      marcado como terminado y el número del próximo episodio.
 *  4. En HomeFragment.onResume() (o polling) se llama a checkPendingNextEpisodes() para
 *     verificar si los placeholders ya tienen episodio disponible y actualizar el badge "Nuevo".
 */
public class NextEpisodeValidator {

    private static final String TAG = "NextEpisodeValidator";

    // SharedPreferences donde se guardan los "pending" (episodios esperados)
    private static final String PREFS_PENDING = "pending_next_episodes";

    // Formato de clave: "pending_<encodedCurrentUrl>" → valor: "<nextUrl>|<titulo>|<imageUrl>|<fuente>|<nextEpNum>"
    private static final String PENDING_KEY_PREFIX = "pending_";

    // Timeout para la verificación en red (ms)
    private static final int VERIFY_TIMEOUT_MS = 8_000;
    private static final long NEGATIVE_CACHE_HTTP_404_MS = 30L * 60L * 1000L;
    private static final long NEGATIVE_CACHE_HTTP_5XX_MS = 5L * 60L * 1000L;
    private static final long NEGATIVE_CACHE_DEFAULT_MS = 3L * 60L * 1000L;
    private static final long NEGATIVE_CACHE_IO_MS = 15L * 1000L;
    private static final Map<String, Long> NEGATIVE_EPISODE_CACHE_UNTIL = new ConcurrentHashMap<>();

    // User-Agent estándar
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    // ─────────────────────────────────────────────────────────────────────────
    //  Interfaz de callback
    // ─────────────────────────────────────────────────────────────────────────

    public interface ValidationCallback {
        /**
         * Llamado en el hilo principal tras verificar disponibilidad.
         *
         * @param nextItem  AnimeItem listo para guardar en historial (null si no hay siguiente)
         * @param isNew     true si el episodio estaba pendiente y acaba de aparecer (badge "Nuevo")
         */
        void onResult(AnimeItem nextItem, boolean isNew);
    }

    public interface PendingCheckCallback {
        /**
         * Llamado por cada item pendiente que ahora ya está disponible.
         *
         * @param nextItem AnimeItem con isNewEpisode = true para mostrar badge.
         */
        void onNewEpisodeAvailable(AnimeItem nextItem);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  API pública
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Valida en background si el siguiente episodio existe.
     * Debe llamarse desde markCurrentEpisodeWatched() en lugar de guardar directamente.
     *
     * @param context          contexto de la Activity
     * @param currentItem      AnimeItem del episodio que se acaba de ver
     * @param currentEpNumber  número del episodio actual
     * @param nextUrl          URL construida para el siguiente episodio
     * @param executor         ExecutorService del Activity (reutilizar el existente)
     * @param callback         resultado en hilo principal
     */
    public static void validateAndSaveNext(
            Context context,
            AnimeItem currentItem,
            int currentEpNumber,
            String nextUrl,
            ExecutorService executor,
            ValidationCallback callback) {

        if (nextUrl == null || nextUrl.isEmpty()) {
            // No hay siguiente episodio (serie terminada)
            callback.onResult(null, false);
            return;
        }

        if (currentItem != null && com.example.anime.DismissedContinueWatchingManager.isDismissed(context, currentItem.getTitulo(), currentItem.getDetailUrl())) {
            callback.onResult(null, false);
            return;
        }

        executor.execute(() -> {
            boolean exists = checkEpisodeExists(nextUrl);
            android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());

            if (exists) {
                // ── El episodio ya existe: construir el AnimeItem y notificar ──
                int nextEpNum = currentEpNumber + 1;
                AnimeItem nextItem = buildNextItem(currentItem, nextUrl, nextEpNum, false);
                com.example.anime.ContinueWatchingTracker.reconcileVerifiedEpisode(context, nextItem, false);
                nextItem.setNewEpisode(com.example.anime.tracking.WatchTrackingRepository.get(context).isNew(nextItem.getTitulo(), nextUrl, 0));
                // Limpiar cualquier placeholder pendiente de este anime (ya llegó)
                removePending(context, currentItem.getDetailUrl());
                mainHandler.post(() -> callback.onResult(nextItem, false));
            } else {
                // ── El episodio AÚN NO existe: guardar placeholder pending ──
                Log.d(TAG, "Episodio siguiente no disponible, guardando pending: " + nextUrl);
                savePending(context, currentItem, currentEpNumber + 1, nextUrl);
                mainHandler.post(() -> callback.onResult(null, false));
            }
        });
    }

    /**
     * Recorre todos los "pending" guardados y verifica en red si ya están disponibles.
     * Llamar en HomeFragment.onResume() o en un WorkManager periódico.
     *
     * @param context  contexto
     * @param executor ExecutorService compartido
     * @param callback por cada episodio que ya esté disponible
     */
    public static void checkPendingNextEpisodes(
            Context context,
            ExecutorService executor,
            PendingCheckCallback callback) {

        executor.execute(() -> {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE);
            java.util.Map<String, ?> all = prefs.getAll();
            android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());

            for (java.util.Map.Entry<String, ?> entry : all.entrySet()) {
                if (!entry.getKey().startsWith(PENDING_KEY_PREFIX)) continue;
                String value = (String) entry.getValue();
                if (value == null || value.isEmpty()) continue;

                PendingEntry pending = PendingEntry.fromString(value);
                if (pending == null) continue;

                if (com.example.anime.DismissedContinueWatchingManager.isDismissed(context, pending.titulo, pending.nextUrl)) {
                    removePending(context, entry.getKey().substring(PENDING_KEY_PREFIX.length()));
                    continue;
                }

                boolean exists = checkEpisodeExists(pending.nextUrl);
                if (exists) {
                    Log.d(TAG, "¡Nuevo episodio disponible!: " + pending.nextUrl);
                    AnimeItem newItem = buildNextItemFromPending(context, pending, true);
                    mainHandler.post(() -> callback.onNewEpisodeAvailable(newItem));
                }
            }
        });
    }

    /**
     * Creates a pending entry for when the user watched an episode and the next one
     * is not yet available. This is used when marking as watched from outside the
     * EpisodeDetailActivity (e.g., from the CW adapter context menu).
     * The pending entry will be checked periodically by checkPendingNextEpisodes().
     *
     * @param context     context
     * @param currentItem the item that was just marked as watched
     * @param nextUrl     the URL of the next episode (may not exist yet)
     * @param nextEpNum   the episode number of the next episode
     */
    public static void createPendingFromWatched(Context context, AnimeItem currentItem, String nextUrl, int nextEpNum) {
        if (currentItem == null || nextUrl == null || nextUrl.isEmpty()) return;
        if (com.example.anime.DismissedContinueWatchingManager.isDismissed(context, currentItem.getTitulo(), currentItem.getDetailUrl())) {
            return;
        }
        String cleanNextUrl = normalizeUrl(nextUrl);
        if (cleanNextUrl.isEmpty()) return;
        // Check if the next episode already exists — if yes, don't create pending
        if (checkEpisodeExists(cleanNextUrl)) return;
        savePending(context, currentItem, nextEpNum, nextUrl);
    }

    /**
     * Elimina todos los pendings de un anime específico (p.ej. al limpiar historial).
     */
    public static void removePendingForAnime(Context context, String animeDetailUrl) {
        removePending(context, animeDetailUrl);
    }

    public static void removePendingForEpisodeUrl(Context context, String episodeUrl) {
        if (context == null || episodeUrl == null) return;
        String cleanEpisodeUrl = normalizeUrl(episodeUrl);
        if (cleanEpisodeUrl.isEmpty()) return;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        boolean changed = false;
        for (java.util.Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith(PENDING_KEY_PREFIX)) continue;
            Object raw = entry.getValue();
            if (!(raw instanceof String)) continue;
            PendingEntry pending = PendingEntry.fromString((String) raw);
            if (pending == null) continue;
            if (cleanEpisodeUrl.equals(normalizeUrl(pending.nextUrl))) {
                editor.remove(entry.getKey());
                changed = true;
            }
        }
        if (changed) editor.apply();
    }

    /**
     * Devuelve true si hay un episodio pendiente registrado para este anime.
     */
    public static boolean hasPending(Context context, String currentEpisodeUrl) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE);
        String key = PENDING_KEY_PREFIX + sanitizeKey(currentEpisodeUrl);
        return prefs.contains(key);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Privados
    // ─────────────────────────────────────────────────────────────────────────

    /** Verifica en red si la URL de un episodio responde con contenido válido. */
    public static boolean checkEpisodeExists(String url) {
        String targetUrl = normalizeUrl(url);
        if (targetUrl.isEmpty()) return false;

        long now = System.currentTimeMillis();
        Long retryAt = NEGATIVE_EPISODE_CACHE_UNTIL.get(targetUrl);
        if (retryAt != null && retryAt > now) {
            return false;
        }

        try {
                Connection.Response response = HumanRequestExecutor.executeJsoup(targetUrl, () ->
                    HumanRequestExecutor.buildConnection(targetUrl, USER_AGENT, VERIFY_TIMEOUT_MS, null)
                        .ignoreHttpErrors(true));

            int statusCode = response.statusCode();
            if (statusCode >= 400) {
                cacheNegativeAvailability(targetUrl, statusCode);
                Log.d(TAG, "Episode not available (HTTP " + statusCode + "): " + targetUrl);
                return false;
            }

            String finalUrl = response.url() != null ? normalizeUrl(response.url().toString()) : targetUrl;
            if (looksLikeUnexpectedRedirect(targetUrl, finalUrl)) {
                cacheNegativeAvailability(targetUrl, NEGATIVE_CACHE_DEFAULT_MS);
                Log.d(TAG, "Episode redirected away from expected URL: " + targetUrl + " -> " + finalUrl);
                return false;
            }

            Document doc = response.parse();
            String html = doc.html();
            if (html == null || html.isEmpty()) {
                cacheNegativeAvailability(targetUrl, NEGATIVE_CACHE_DEFAULT_MS);
                return false;
            }

            String lower = html.toLowerCase();
            if (containsUnavailableMarkers(lower)) {
                cacheNegativeAvailability(targetUrl, NEGATIVE_CACHE_DEFAULT_MS);
                return false;
            }

            boolean hasVideo = lower.contains("<video")
                    || lower.contains("videojs")
                    || lower.contains("jwplayer")
                    || lower.contains("hls.js");
            boolean hasIframe = lower.contains("<iframe");
            boolean hasEpisodeUi = lower.contains("siguiente")
                    || lower.contains("anterior")
                    || lower.contains("ver todos los episodios")
                    || lower.contains("episodes-list")
                    || lower.contains("reproductor");
            boolean hasScripts = doc.select("script").size() > 0;

            if (hasVideo || hasIframe || hasEpisodeUi) {
                NEGATIVE_EPISODE_CACHE_UNTIL.remove(targetUrl);
                return true;
            }

            // Fallback conservador: página válida, sin marcadores de error y con contenido real.
            boolean looksAvailable = hasScripts && html.length() > 2000;
            if (looksAvailable) {
                NEGATIVE_EPISODE_CACHE_UNTIL.remove(targetUrl);
            } else {
                cacheNegativeAvailability(targetUrl, NEGATIVE_CACHE_DEFAULT_MS);
            }
            return looksAvailable;
        } catch (IOException e) {
            cacheNegativeAvailability(targetUrl, NEGATIVE_CACHE_IO_MS);
            Log.w(TAG, "episodeExists IOException: " + targetUrl + " -> " + e.getMessage());
            return false;
        } catch (Exception e) {
            cacheNegativeAvailability(targetUrl, NEGATIVE_CACHE_IO_MS);
            Log.w(TAG, "episodeExists error: " + targetUrl, e);
            return false;
        }
    }

    private static void cacheNegativeAvailability(String targetUrl, int statusCode) {
        long ttlMs;
        if (statusCode == 404) {
            ttlMs = NEGATIVE_CACHE_HTTP_404_MS;
        } else if (statusCode >= 500) {
            ttlMs = NEGATIVE_CACHE_HTTP_5XX_MS;
        } else {
            ttlMs = NEGATIVE_CACHE_DEFAULT_MS;
        }
        cacheNegativeAvailability(targetUrl, ttlMs);
    }

    private static void cacheNegativeAvailability(String targetUrl, long ttlMs) {
        if (targetUrl == null || targetUrl.isEmpty() || ttlMs <= 0L) return;
        NEGATIVE_EPISODE_CACHE_UNTIL.put(targetUrl, System.currentTimeMillis() + ttlMs);
    }

    private static String normalizeUrl(String rawUrl) {
        if (rawUrl == null) return "";
        String clean = WatchedManager.cleanUrl(rawUrl);
        int q = clean.indexOf('?');
        if (q >= 0) clean = clean.substring(0, q);
        int h = clean.indexOf('#');
        if (h >= 0) clean = clean.substring(0, h);
        while (clean.endsWith("/") && clean.length() > "https://a".length()) {
            clean = clean.substring(0, clean.length() - 1);
        }
        return clean;
    }

    private static boolean looksLikeUnexpectedRedirect(String requestedUrl, String finalUrl) {
        if (requestedUrl == null || requestedUrl.isEmpty()) return false;
        if (finalUrl == null || finalUrl.isEmpty()) return true;
        if (finalUrl.equals(requestedUrl)) return false;
        return !finalUrl.startsWith(requestedUrl);
    }

    private static boolean containsUnavailableMarkers(String htmlLower) {
        if (htmlLower == null || htmlLower.isEmpty()) return true;
        return htmlLower.contains("404")
                || htmlLower.contains("not found")
                || htmlLower.contains("no encontrado")
                || htmlLower.contains("página no encontrada")
                || htmlLower.contains("pagina no encontrada")
                || htmlLower.contains("error 404")
                || htmlLower.contains("not available")
                || htmlLower.contains("episodio no disponible");
    }

    private static String sanitizeImageUrl(String url) {
        if (url == null) return "";
        String trimmed = url.trim();
        if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null") || trimmed.equalsIgnoreCase("undefined")) {
            return "";
        }
        if (trimmed.startsWith("//")) return "https:" + trimmed;
        if (trimmed.startsWith("/")) {
            if (trimmed.contains("animeav1") || trimmed.contains("covers")) {
                return "https://animeav1.com" + trimmed;
            } else {
                return "https://jkanime.net" + trimmed;
            }
        }
        return trimmed;
    }

    private static AnimeItem buildNextItem(AnimeItem src, String nextUrl, int nextEpNum, boolean isNew) {
        String cleanImg = sanitizeImageUrl(src.getImagenUrl());
        AnimeItem item = new AnimeItem(
                src.getTitulo(),
                "Episodio " + nextEpNum,
                cleanImg,
                nextUrl,
                src.getDayOfWeek());
        item.setFuente(src.getFuente());
        item.setNewEpisode(isNew);    // badge "Nuevo"
        long lastWatched = src.getLastWatchedAt() > 0 ? src.getLastWatchedAt() : System.currentTimeMillis();
        item.setLastWatchedAt(lastWatched);
        return item;
    }

    private static AnimeItem buildNextItemFromPending(Context context, PendingEntry pending, boolean isNew) {
        String finalImg = sanitizeImageUrl(pending.imageUrl);
        if (finalImg.isEmpty() && context != null) {
            try {
                com.example.anime.database.entities.CachedAnimeDetail cached = com.example.anime.repository.CacheRepository.getInstance(context)
                        .peekAnimeDetail(pending.nextUrl);
                if (cached != null && cached.posterUrl != null && !cached.posterUrl.trim().isEmpty()) {
                    finalImg = sanitizeImageUrl(cached.posterUrl);
                }
            } catch (Exception ignored) {}
        }
        AnimeItem item = new AnimeItem(
                pending.titulo,
                "Episodio " + pending.nextEpNum,
                finalImg,
                pending.nextUrl,
                0);
        item.setFuente(pending.fuente);
        item.setNewEpisode(isNew);
        return item;
    }

    // ── Pending persistence ───────────────────────────────────────────────────

    private static void savePending(Context context, AnimeItem currentItem, int nextEpNum, String nextUrl) {
        if (currentItem == null || context == null) return;
        if (com.example.anime.DismissedContinueWatchingManager.isDismissed(context, currentItem.getTitulo(), currentItem.getDetailUrl())) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE);
        String key = PENDING_KEY_PREFIX + sanitizeKey(currentItem.getDetailUrl());
        String existingRaw = prefs.getString(key, null);
        if (existingRaw != null) {
            PendingEntry existing = PendingEntry.fromString(existingRaw);
            if (existing != null
                    && normalizeUrl(existing.nextUrl).equals(normalizeUrl(nextUrl))
                    && existing.nextEpNum == nextEpNum) {
                return;
            }
        }

        String imgUrl = sanitizeImageUrl(currentItem.getImagenUrl());
        if (imgUrl.isEmpty()) {
            try {
                com.example.anime.database.entities.CachedAnimeDetail cached = com.example.anime.repository.CacheRepository.getInstance(context)
                        .peekAnimeDetail(currentItem.getDetailUrl());
                if (cached != null && cached.posterUrl != null && !cached.posterUrl.trim().isEmpty()) {
                    imgUrl = sanitizeImageUrl(cached.posterUrl);
                }
            } catch (Exception ignored) {}
        }

        PendingEntry entry = new PendingEntry(
                nextUrl,
                currentItem.getTitulo(),
                imgUrl,
                currentItem.getFuente() != null ? currentItem.getFuente() : "",
                nextEpNum);
        prefs.edit().putString(key, entry.serialize()).apply();
        Log.d(TAG, "Pending guardado: key=" + key + " → " + nextUrl + " (img=" + imgUrl + ")");
    }

    private static void removePending(Context context, String currentEpisodeUrl) {
        if (currentEpisodeUrl == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE);
        String key = PENDING_KEY_PREFIX + sanitizeKey(currentEpisodeUrl);
        prefs.edit().remove(key).apply();
    }

    private static String sanitizeKey(String url) {
        if (url == null) return "unknown";
        // SharedPreferences acepta cualquier String como key, pero evitamos caracteres problemáticos
        return url.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    // ── PendingEntry ──────────────────────────────────────────────────────────

    static class PendingEntry {
        final String nextUrl;
        final String titulo;
        final String imageUrl;
        final String fuente;
        final int    nextEpNum;

        private static final String SEP = "|||";

        PendingEntry(String nextUrl, String titulo, String imageUrl, String fuente, int nextEpNum) {
            this.nextUrl   = nextUrl != null ? nextUrl.trim() : "";
            this.titulo    = titulo != null ? titulo.trim() : "";
            this.imageUrl  = sanitizeImageUrl(imageUrl);
            this.fuente    = fuente != null ? fuente.trim() : "";
            this.nextEpNum = nextEpNum;
        }

        String serialize() {
            return nextUrl + SEP + titulo + SEP + sanitizeImageUrl(imageUrl) + SEP + fuente + SEP + nextEpNum;
        }

        static PendingEntry fromString(String value) {
            if (value == null) return null;
            String[] parts = value.split("\\|\\|\\|", -1);
            if (parts.length < 5) return null;
            try {
                return new PendingEntry(
                        parts[0], parts[1], sanitizeImageUrl(parts[2]), parts[3],
                        Integer.parseInt(parts[4]));
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }
}
