package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.anime.auth.LocalAccountData;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.CanonicalAnimeUtil;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Gestiona la lista de animes favoritos usando SharedPreferences con JSON.
 * Bridge: también guarda en Room para que SyncManager pueda sincronizar a Firestore.
 */
public class FavoritesManager {

    private static final String PREFS_NAME = "anime_favorites";
    private static final String KEY_FAVORITES = "favorites_list";
    private static final int CACHE_VERSION = 1;
    private static final FavoriteMutationState mutations = new FavoriteMutationState();

    private static volatile List<AnimeItem> memFavoritesList = null;
    private static final java.util.Set<String> memNormalizedUrls = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.Set<String> memCanonicalIds = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private FavoritesManager() {}

    private static synchronized void rebuildMemoryIndex(List<AnimeItem> list) {
        memNormalizedUrls.clear();
        memCanonicalIds.clear();
        List<AnimeItem> copy = new ArrayList<>();
        if (list != null) {
            for (AnimeItem item : list) {
                if (item == null) continue;
                copy.add(item);
                String norm = normalizeAnimeUrl(item.getDetailUrl());
                if (!norm.isEmpty()) {
                    memNormalizedUrls.add(norm);
                }
                String canon = CanonicalAnimeUtil.getCanonicalAnimeId(item.getTitulo(), norm);
                if (!canon.isEmpty()) {
                    memCanonicalIds.add(canon);
                }
            }
        }
        memFavoritesList = copy;
    }

    private static void ensureMemoryCacheLoaded(Context ctx) {
        if (memFavoritesList != null || ctx == null) return;
        synchronized (FavoritesManager.class) {
            if (memFavoritesList == null) {
                rebuildMemoryIndex(loadFavoritesFromDisk(ctx));
            }
        }
    }

    /**
     * Normaliza la URL a la URL base canónica del anime sin número de episodio ni parámetros.
     */
    public static String normalizeAnimeUrl(String url) {
        if (url == null || url.trim().isEmpty()) return "";
        String base = WatchedManager.getAnimeBaseUrl(url);
        return WatchedManager.normalize(base);
    }

    /** Agrega un anime a favoritos (ignora duplicados canónicos y por URL). */
    public static void addFavorite(Context ctx, AnimeItem item) {
        if (ctx == null || item == null) return;
        String rawUrl = item.getDetailUrl();
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        String normUrl = normalizeAnimeUrl(rawUrl);
        if (normUrl.isEmpty()) normUrl = rawUrl.trim();

        String title = item.getTitulo() != null ? item.getTitulo() : "";

        AnimeItem toSave = new AnimeItem();
        toSave.setTitulo(title);
        toSave.setImagenUrl(item.getImagenUrl() != null ? item.getImagenUrl() : "");
        toSave.setDetailUrl(normUrl);
        toSave.setEpisodio(item.getEpisodio() != null ? item.getEpisodio() : "");
        toSave.setSinopsis(item.getSinopsis() != null ? item.getSinopsis() : "");
        toSave.setAnime(true);
        if (item.getFuente() != null) toSave.setFuente(item.getFuente());

        List<AnimeItem> list = getFavorites(ctx);
        boolean exists = false;
        for (AnimeItem f : list) {
            if (f == null) continue;
            if (normUrl.equals(normalizeAnimeUrl(f.getDetailUrl()))
                    || CanonicalAnimeUtil.isSameAnime(f.getTitulo(), f.getDetailUrl(), title, normUrl)) {
                exists = true;
                break;
            }
        }
        if (!exists) {
            list.add(0, toSave);
            save(ctx, list);
        }

        String canonId = CanonicalAnimeUtil.getCanonicalAnimeId(title, normUrl);
        FavoriteMutationState.Mutation mutation = mutations.begin(
                favoriteMutationKey(canonId, normUrl), true);

        // BRIDGE: Guardar también en Room para que SyncManager pueda sincronizar a Firestore
        try {
            String animeId = (!canonId.isEmpty()) ? canonId : LocalPersistenceManager.normalizeUrlToId(normUrl);
            FavoriteAnimeEntity entity = new FavoriteAnimeEntity(
                    animeId,
                    toSave.getTitulo(),
                    toSave.getImagenUrl(),
                    normUrl,
                    toSave.getEpisodio(),
                    toSave.getSinopsis()
            );
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(ctx);
            persistence.executeAsync(() -> {
                try {
                    persistence.addFavorite(entity);
                } catch (Exception e) {
                    android.util.Log.w("FavoritesManager", "Bridge to Room failed: " + e.getMessage());
                } finally {
                    mutations.complete(mutation);
                }
            });
        } catch (Exception e) {
            mutations.complete(mutation);
            android.util.Log.w("FavoritesManager", "Bridge to Room failed: " + e.getMessage());
        }
    }

    /** Quita un anime de favoritos por URL normalizada o identidad canónica. */
    public static void removeFavorite(Context ctx, AnimeItem item) {
        if (ctx == null || item == null) return;
        String rawUrl = item.getDetailUrl();
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        String normalized = normalizeAnimeUrl(rawUrl);
        final String normUrl = !normalized.isEmpty() ? normalized : rawUrl.trim();
        final String title = item.getTitulo() != null ? item.getTitulo() : "";

        List<AnimeItem> list = getFavorites(ctx);
        boolean changed = list.removeIf(f -> {
            if (f == null) return false;
            return normUrl.equals(normalizeAnimeUrl(f.getDetailUrl()))
                    || CanonicalAnimeUtil.isSameAnime(f.getTitulo(), f.getDetailUrl(), title, normUrl);
        });
        if (changed) {
            save(ctx, list);
        }

        String canonId = CanonicalAnimeUtil.getCanonicalAnimeId(title, normUrl);
        FavoriteMutationState.Mutation mutation = mutations.begin(
                favoriteMutationKey(canonId, normUrl), false);

        // BRIDGE: Eliminar también de Room (tanto por ID Canónico como por ID de URL)
        try {
            String urlId = LocalPersistenceManager.normalizeUrlToId(normUrl);
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(ctx);
            persistence.executeAsync(() -> {
                try {
                    if (!canonId.isEmpty()) persistence.removeFavorite(canonId);
                    if (!urlId.isEmpty() && !urlId.equals(canonId)) persistence.removeFavorite(urlId);
                    persistence.removeFavoriteCanonical(title, normUrl);
                } catch (Exception e) {
                    android.util.Log.w("FavoritesManager", "Bridge remove from Room failed: " + e.getMessage());
                } finally {
                    mutations.complete(mutation);
                }
            });
        } catch (Exception e) {
            mutations.complete(mutation);
            android.util.Log.w("FavoritesManager", "Bridge remove from Room failed: " + e.getMessage());
        }
    }

    /** Devuelve true si el anime ya está en favoritos (con soporte multi-fuente y canónico). */
    public static boolean isFavorite(Context ctx, AnimeItem item) {
        if (ctx == null || item == null) return false;
        String rawUrl = item.getDetailUrl();
        String title = item.getTitulo();
        String normUrl = normalizeAnimeUrl(rawUrl);
        if (normUrl.isEmpty() && rawUrl != null) normUrl = rawUrl.trim();
        String canonId = CanonicalAnimeUtil.getCanonicalAnimeId(title, normUrl);

        // A pending local choice takes priority over Room's previous cached value.
        Boolean pending = mutations.getPendingValue(favoriteMutationKey(canonId, normUrl));
        if (pending != null) return pending;

        // 1. Consulta ultra-rápida (0ms en RAM) en la caché canónica L1 de Room
        try {
            LocalPersistenceManager lpm = LocalPersistenceManager.getInstance(ctx);
            if (lpm.isFavoriteCanonical(title, normUrl)) {
                return true;
            }
            if (!normUrl.isEmpty()) {
                String animeId = LocalPersistenceManager.normalizeUrlToId(normUrl);
                if (lpm.isFavorite(animeId)) {
                    return true;
                }
            }
            if (!canonId.isEmpty() && lpm.isFavorite(canonId)) {
                return true;
            }
        } catch (Exception ignored) {}

        // 2. Consulta O(1) en índice en memoria de SharedPreferences (sin parsear JSON en cada bind)
        ensureMemoryCacheLoaded(ctx);
        if (!normUrl.isEmpty() && memNormalizedUrls.contains(normUrl)) {
            return true;
        }
        if (!canonId.isEmpty() && memCanonicalIds.contains(canonId)) {
            return true;
        }
        return false;
    }

    private static String favoriteMutationKey(String canonId, String normUrl) {
        return !canonId.isEmpty() ? canonId : normUrl;
    }

    /** Devuelve la lista completa de favoritos guardados. */
    public static List<AnimeItem> getFavorites(Context ctx) {
        if (ctx == null) return new ArrayList<>();
        ensureMemoryCacheLoaded(ctx);
        List<AnimeItem> cached = memFavoritesList;
        return cached != null ? new ArrayList<>(cached) : new ArrayList<>();
    }

    private static List<AnimeItem> loadFavoritesFromDisk(Context ctx) {
        if (ctx == null) return new ArrayList<>();
        String json = getFavoritesJson(ctx);
        List<AnimeItem> list = new ArrayList<>();
        try {
            // Try wrapper format first
            JSONObject wrapper = new JSONObject(json);
            if (wrapper.has("_cacheVersion")) {
                int version = wrapper.optInt("_cacheVersion", 0);
                if (version != CACHE_VERSION) return list;
                json = wrapper.getJSONArray("data").toString();
            }
        } catch (Exception ignored) {}
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                AnimeItem a = new AnimeItem();
                a.setTitulo(obj.optString("titulo", ""));
                a.setImagenUrl(obj.optString("imagenUrl", ""));
                a.setDetailUrl(obj.optString("detailUrl", ""));
                a.setEpisodio(obj.optString("episodio", ""));
                a.setSinopsis(obj.optString("sinopsis", ""));
                a.setAnime(true);
                list.add(a);
            }
        } catch (Exception ignored) {}
        return list;
    }

    /** Versión pública del count sin leer toda la lista. */
    public static int count(Context ctx) {
        ensureMemoryCacheLoaded(ctx);
        List<AnimeItem> cached = memFavoritesList;
        return cached != null ? cached.size() : 0;
    }

    public static synchronized void clearLocalAccountData(Context context) {
        mutations.clear();
        rebuildMemoryIndex(java.util.Collections.emptyList());
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply();
    }

    /** Obtiene el JSON crudo de favoritos para sincronizacion cloud. */
    public static String getFavoritesJson(Context ctx) {
        if (ctx == null) return "[]";
        String raw = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_FAVORITES, "[]");
        try {
            JSONObject wrapper = new JSONObject(raw);
            if (wrapper.has("_cacheVersion")) {
                return wrapper.getJSONArray("data").toString();
            }
        } catch (Exception ignored) {}
        return raw;
    }

    /** Reemplaza favoritos con un JSON externo (ej. Firebase). */
    public static synchronized void replaceFavoritesFromJson(Context ctx, String favoritesJson) {
        if (ctx == null) return;
        String safeJson = "[]";
        if (favoritesJson != null && !favoritesJson.trim().isEmpty()) {
            try {
                JSONArray arr = new JSONArray(favoritesJson);
                JSONObject wrapper = new JSONObject();
                wrapper.put("_cacheVersion", CACHE_VERSION);
                wrapper.put("data", arr);
                safeJson = wrapper.toString();
            } catch (Exception ignored) {
                safeJson = "[]";
            }
        }

        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_FAVORITES, safeJson)
                .apply();
        rebuildMemoryIndex(loadFavoritesFromDisk(ctx));
    }

    private static void save(Context ctx, List<AnimeItem> list) {
        if (ctx == null || list == null) return;
        rebuildMemoryIndex(list);
        final List<AnimeItem> snapshot = new ArrayList<>(list);
        final Context appCtx = ctx.getApplicationContext();
        long session = LocalAccountData.generation();
        AnimeApp.APP_IO.execute(() -> {
            JSONArray arr = new JSONArray();
            for (AnimeItem item : snapshot) {
                try {
                    JSONObject obj = new JSONObject();
                    obj.put("titulo",    item.getTitulo()    != null ? item.getTitulo()    : "");
                    obj.put("imagenUrl", item.getImagenUrl() != null ? item.getImagenUrl() : "");
                    obj.put("detailUrl", item.getDetailUrl() != null ? item.getDetailUrl() : "");
                    obj.put("episodio",  item.getEpisodio()  != null ? item.getEpisodio()  : "");
                    obj.put("sinopsis",  item.getSinopsis()  != null ? item.getSinopsis()  : "");
                    arr.put(obj);
                } catch (Exception ignored) {}
            }
            synchronized (FavoritesManager.class) {
                if (!LocalAccountData.isCurrent(session)) return;
                try {
                    JSONObject wrapper = new JSONObject();
                    wrapper.put("_cacheVersion", CACHE_VERSION);
                    wrapper.put("data", arr);
                    appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit().putString(KEY_FAVORITES, wrapper.toString()).apply();
                } catch (Exception ignored) {
                    appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit().putString(KEY_FAVORITES, arr.toString()).apply();
                }
            }
        });
    }
}
