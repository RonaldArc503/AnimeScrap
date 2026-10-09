package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.models.AnimeItem;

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

    private FavoritesManager() {}

    /**
     * Normaliza la URL a la URL base canónica del anime sin número de episodio ni parámetros.
     */
    public static String normalizeAnimeUrl(String url) {
        if (url == null || url.trim().isEmpty()) return "";
        String base = WatchedManager.getAnimeBaseUrl(url);
        return WatchedManager.normalize(base);
    }

    /** Agrega un anime a favoritos (ignora duplicados por URL normalizada). */
    public static void addFavorite(Context ctx, AnimeItem item) {
        if (ctx == null || item == null) return;
        String rawUrl = item.getDetailUrl();
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        String normUrl = normalizeAnimeUrl(rawUrl);
        if (normUrl.isEmpty()) return;

        AnimeItem toSave = new AnimeItem();
        toSave.setTitulo(item.getTitulo() != null ? item.getTitulo() : "");
        toSave.setImagenUrl(item.getImagenUrl() != null ? item.getImagenUrl() : "");
        toSave.setDetailUrl(normUrl);
        toSave.setEpisodio(item.getEpisodio() != null ? item.getEpisodio() : "");
        toSave.setSinopsis(item.getSinopsis() != null ? item.getSinopsis() : "");
        toSave.setAnime(true);
        if (item.getFuente() != null) toSave.setFuente(item.getFuente());

        List<AnimeItem> list = getFavorites(ctx);
        boolean exists = false;
        for (AnimeItem f : list) {
            if (normUrl.equals(normalizeAnimeUrl(f.getDetailUrl()))) {
                exists = true;
                break;
            }
        }
        if (!exists) {
            list.add(0, toSave);
            save(ctx, list);
        }

        // BRIDGE: Guardar también en Room para que SyncManager pueda sincronizar
        try {
            String animeId = LocalPersistenceManager.normalizeUrlToId(normUrl);
            FavoriteAnimeEntity entity = new FavoriteAnimeEntity(
                    animeId,
                    toSave.getTitulo(),
                    toSave.getImagenUrl(),
                    normUrl,
                    toSave.getEpisodio(),
                    toSave.getSinopsis()
            );
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(ctx);
            persistence.executeAsync(() -> persistence.addFavorite(entity));
        } catch (Exception e) {
            android.util.Log.w("FavoritesManager", "Bridge to Room failed: " + e.getMessage());
        }
    }

    /** Quita un anime de favoritos por URL normalizada. */
    public static void removeFavorite(Context ctx, AnimeItem item) {
        if (ctx == null || item == null) return;
        String rawUrl = item.getDetailUrl();
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        String normUrl = normalizeAnimeUrl(rawUrl);
        if (normUrl.isEmpty()) return;

        List<AnimeItem> list = getFavorites(ctx);
        boolean changed = list.removeIf(f -> normUrl.equals(normalizeAnimeUrl(f.getDetailUrl())));
        if (changed) {
            save(ctx, list);
        }

        // BRIDGE: Eliminar también de Room
        try {
            String animeId = LocalPersistenceManager.normalizeUrlToId(normUrl);
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(ctx);
            persistence.executeAsync(() -> persistence.removeFavorite(animeId));
        } catch (Exception e) {
            android.util.Log.w("FavoritesManager", "Bridge remove from Room failed: " + e.getMessage());
        }
    }

    /** Devuelve true si el anime ya está en favoritos. */
    public static boolean isFavorite(Context ctx, AnimeItem item) {
        if (ctx == null || item == null) return false;
        String rawUrl = item.getDetailUrl();
        if (rawUrl == null || rawUrl.trim().isEmpty()) return false;
        String normUrl = normalizeAnimeUrl(rawUrl);
        if (normUrl.isEmpty()) return false;

        // Consulta ultra-rápida en la caché en memoria de Room (L1)
        try {
            String animeId = LocalPersistenceManager.normalizeUrlToId(normUrl);
            if (LocalPersistenceManager.getInstance(ctx).isFavorite(animeId)) {
                return true;
            }
        } catch (Exception ignored) {}

        // Consulta en lista de SharedPreferences
        for (AnimeItem f : getFavorites(ctx)) {
            if (normUrl.equals(normalizeAnimeUrl(f.getDetailUrl()))) return true;
        }
        return false;
    }

    /** Devuelve la lista completa de favoritos guardados. */
    public static List<AnimeItem> getFavorites(Context ctx) {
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
        return getFavorites(ctx).size();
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
    public static void replaceFavoritesFromJson(Context ctx, String favoritesJson) {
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
    }

    private static void save(Context ctx, List<AnimeItem> list) {
        if (ctx == null || list == null) return;
        JSONArray arr = new JSONArray();
        for (AnimeItem item : list) {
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
        try {
            JSONObject wrapper = new JSONObject();
            wrapper.put("_cacheVersion", CACHE_VERSION);
            wrapper.put("data", arr);
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_FAVORITES, wrapper.toString()).apply();
        } catch (Exception ignored) {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_FAVORITES, arr.toString()).apply();
        }
    }
}
