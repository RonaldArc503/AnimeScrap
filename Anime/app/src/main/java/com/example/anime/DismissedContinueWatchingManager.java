package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.Nullable;

import com.example.anime.utils.CanonicalAnimeUtil;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Gestiona la lista de animes descartados/quitados permanentemente del bloque "Continuar viendo".
 *
 * Cuando el usuario quita un anime de "Continuar viendo", sus identificadores canónicos y URLs
 * se registran aquí. Esto previene que:
 * 1. El adapter intente avanzar al siguiente episodio.
 * 2. Background trackers (ContinueWatchingTracker) vuelvan a añadir la serie aunque tenga
 *    episodios vistos en el historial o esté en favoritos.
 * 3. Se marquen episodios futuros como "NUEVO" o se añadan a "Continuar viendo" si la serie está en emisión.
 * 4. NextEpisodeValidator cree registros pendientes.
 *
 * Si el usuario vuelve a reproducir deliberadamente un episodio de dicho anime en el reproductor
 * (EpisodeDetailActivity), se puede des-descartar automáticamente.
 */
public final class DismissedContinueWatchingManager {

    private static final String TAG = "DismissedCWManager";
    private static final String PREFS_NAME = "dismissed_continue_watching";
    private static final String KEY_DISMISSED = "dismissed_anime_keys";

    private static final Set<String> MEMORY_CACHE = new HashSet<>();
    private static volatile boolean cacheLoaded = false;
    private static final Object LOCK = new Object();

    private DismissedContinueWatchingManager() {}

    private static void ensureLoaded(Context context) {
        if (cacheLoaded || context == null) return;
        synchronized (LOCK) {
            if (cacheLoaded) return;
            SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            Set<String> saved = prefs.getStringSet(KEY_DISMISSED, null);
            if (saved != null) {
                MEMORY_CACHE.addAll(saved);
            }
            cacheLoaded = true;
        }
    }

    /**
     * Descarta un anime permanentemente de "Continuar viendo".
     */
    public static void dismissAnime(Context context, @Nullable String title, @Nullable String url) {
        if (context == null || ((title == null || title.trim().isEmpty()) && (url == null || url.trim().isEmpty()))) return;
        ensureLoaded(context);

        Set<String> keysToAdd = generateKeys(title, url);
        if (keysToAdd.isEmpty()) return;

        synchronized (LOCK) {
            MEMORY_CACHE.addAll(keysToAdd);
            SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putStringSet(KEY_DISMISSED, new HashSet<>(MEMORY_CACHE)).apply();
        }

        Log.d(TAG, "Anime descartado permanentemente de Continuar viendo: title='" + title + "', url='" + url + "', keys=" + keysToAdd);
        com.example.anime.ui.notifications.EpisodePushRegistration.schedule(context);
    }

    /**
     * Verifica si un anime fue descartado de "Continuar viendo".
     */
    public static boolean isDismissed(Context context, @Nullable String title, @Nullable String url) {
        if (context == null) return false;
        ensureLoaded(context);

        Set<String> probeKeys = generateKeys(title, url);
        if (probeKeys.isEmpty()) return false;

        synchronized (LOCK) {
            for (String key : probeKeys) {
                if (MEMORY_CACHE.contains(key)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Remueve el descarte (por ejemplo, si el usuario decide activamente reproducir el anime de nuevo).
     */
    public static void undismissAnime(Context context, @Nullable String title, @Nullable String url) {
        if (context == null) return;
        ensureLoaded(context);

        Set<String> probeKeys = generateKeys(title, url);
        if (probeKeys.isEmpty()) return;

        synchronized (LOCK) {
            boolean changed = MEMORY_CACHE.removeAll(probeKeys);
            if (changed) {
                SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                prefs.edit().putStringSet(KEY_DISMISSED, new HashSet<>(MEMORY_CACHE)).apply();
                Log.d(TAG, "Anime restaurado en Continuar viendo: " + title);
            }
        }
    }

    /**
     * Genera un conjunto de identificadores representativos para un anime
     * (ID canónico, slug, base URL, URL limpia, título normalizado).
     */
    private static Set<String> generateKeys(@Nullable String title, @Nullable String url) {
        Set<String> keys = new HashSet<>();
        String cleanUrl = url != null ? WatchedManager.cleanUrl(url).trim() : "";
        String cleanTitle = title != null ? CanonicalAnimeUtil.normalizeAnimeTitle(title).trim() : "";

        if (!cleanTitle.isEmpty()) {
            keys.add("title:" + cleanTitle.toLowerCase(Locale.ROOT));
        }

        if (!cleanUrl.isEmpty()) {
            String baseUrl = WatchedManager.getAnimeBaseUrl(cleanUrl);
            if (!baseUrl.isEmpty()) {
                keys.add("url:" + baseUrl.toLowerCase(Locale.ROOT));
            }
            keys.add("url:" + cleanUrl.toLowerCase(Locale.ROOT));

            String slug = CanonicalAnimeUtil.extractSlugFromUrl(cleanUrl);
            if (!slug.isEmpty()) {
                keys.add("slug:" + slug.toLowerCase(Locale.ROOT));
            }
        }

        String canonId = CanonicalAnimeUtil.getCanonicalAnimeId(cleanTitle, cleanUrl);
        if (!canonId.isEmpty()) {
            keys.add("canon:" + canonId.toLowerCase(Locale.ROOT));
        }

        return keys;
    }

    public static void clearAll(Context context) {
        if (context == null) return;
        synchronized (LOCK) {
            MEMORY_CACHE.clear();
            cacheLoaded = true;
            context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().clear().apply();
        }
    }
}
