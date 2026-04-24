package com.example.anime.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.models.AnimeItem;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.io.IOException;
import java.util.concurrent.ExecutorService;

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

        executor.execute(() -> {
            boolean exists = checkEpisodeExists(nextUrl);
            android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());

            if (exists) {
                // ── El episodio ya existe: construir el AnimeItem y notificar ──
                int nextEpNum = currentEpNumber + 1;
                AnimeItem nextItem = buildNextItem(currentItem, nextUrl, nextEpNum, false);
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

                boolean exists = checkEpisodeExists(pending.nextUrl);
                if (exists) {
                    Log.d(TAG, "¡Nuevo episodio disponible!: " + pending.nextUrl);
                    // Eliminar el pending y notificar
                    prefs.edit().remove(entry.getKey()).apply();

                    AnimeItem newItem = buildNextItemFromPending(pending, true);
                    mainHandler.post(() -> callback.onNewEpisodeAvailable(newItem));
                }
            }
        });
    }

    /**
     * Elimina todos los pendings de un anime específico (p.ej. al limpiar historial).
     */
    public static void removePendingForAnime(Context context, String animeDetailUrl) {
        removePending(context, animeDetailUrl);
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
    static boolean checkEpisodeExists(String url) {
        try {
            Document doc = Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .timeout(VERIFY_TIMEOUT_MS)
                    .followRedirects(true)
                    .get();
            String html = doc.html();
            // Heurística: el episodio existe si contiene un player embebido o scripts relevantes
            boolean hasVideo  = html.contains("video[") || html.contains("<video");
            boolean hasIframe = html.contains("iframe");
            boolean hasScripts = doc.select("script").size() > 3;
            boolean noError   = !html.contains("404") && !html.contains("not found")
                    && !html.contains("no encontrado");
            return (hasVideo || hasIframe || hasScripts) && noError;
        } catch (IOException e) {
            Log.w(TAG, "episodeExists IOException: " + url + " → " + e.getMessage());
            return false;
        } catch (Exception e) {
            Log.w(TAG, "episodeExists error: " + url, e);
            return false;
        }
    }

    private static AnimeItem buildNextItem(AnimeItem src, String nextUrl, int nextEpNum, boolean isNew) {
        AnimeItem item = new AnimeItem(
                src.getTitulo(),
                "Episodio " + nextEpNum,
                src.getImagenUrl(),
                nextUrl,
                src.getDayOfWeek());
        item.setFuente(src.getFuente());
        item.setNewEpisode(isNew);    // badge "Nuevo"
        return item;
    }

    private static AnimeItem buildNextItemFromPending(PendingEntry pending, boolean isNew) {
        AnimeItem item = new AnimeItem(
                pending.titulo,
                "Episodio " + pending.nextEpNum,
                pending.imageUrl,
                pending.nextUrl,
                0);
        item.setFuente(pending.fuente);
        item.setNewEpisode(isNew);
        return item;
    }

    // ── Pending persistence ───────────────────────────────────────────────────

    private static void savePending(Context context, AnimeItem currentItem, int nextEpNum, String nextUrl) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE);
        String key = PENDING_KEY_PREFIX + sanitizeKey(currentItem.getDetailUrl());
        PendingEntry entry = new PendingEntry(
                nextUrl,
                currentItem.getTitulo(),
                currentItem.getImagenUrl(),
                currentItem.getFuente() != null ? currentItem.getFuente() : "",
                nextEpNum);
        prefs.edit().putString(key, entry.serialize()).apply();
        Log.d(TAG, "Pending guardado: key=" + key + " → " + nextUrl);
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
            this.nextUrl   = nextUrl;
            this.titulo    = titulo;
            this.imageUrl  = imageUrl;
            this.fuente    = fuente;
            this.nextEpNum = nextEpNum;
        }

        String serialize() {
            return nextUrl + SEP + titulo + SEP + imageUrl + SEP + fuente + SEP + nextEpNum;
        }

        static PendingEntry fromString(String value) {
            if (value == null) return null;
            String[] parts = value.split("\\|\\|\\|", -1);
            if (parts.length < 5) return null;
            try {
                return new PendingEntry(
                        parts[0], parts[1], parts[2], parts[3],
                        Integer.parseInt(parts[4]));
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }
}