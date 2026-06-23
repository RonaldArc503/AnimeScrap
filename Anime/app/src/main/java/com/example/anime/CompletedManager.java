package com.example.anime;

import android.content.Context;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.models.AnimeItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Gestiona la lista de animes terminados usando SharedPreferences con JSON.
 * Bridge: también actualiza WatchHistoryEntity en Room para que SyncManager lo sincronice a Firestore.
 */
public class CompletedManager {

    private static final String PREFS_NAME = "anime_completed";
    private static final String KEY_COMPLETED = "completed_list";

    private CompletedManager() {}

    /** Agrega un anime a terminados (ignora duplicados por URL base). */
    public static void addCompleted(Context ctx, AnimeItem item) {
        if (ctx == null || item == null) return;
        String baseUrl = getAnimeBaseUrl(item.getDetailUrl());
        if (baseUrl.isEmpty()) return;

        List<AnimeItem> list = getCompleted(ctx);
        for (AnimeItem it : list) {
            if (baseUrl.equals(getAnimeBaseUrl(it.getDetailUrl()))) return;
        }

        AnimeItem completed = new AnimeItem();
        completed.setTitulo(item.getTitulo());
        completed.setImagenUrl(item.getImagenUrl());
        completed.setDetailUrl(baseUrl);
        completed.setEpisodio("Completado");
        completed.setAnime(true);
        list.add(completed);
        save(ctx, list);

        // BRIDGE: Marcar como completado en Room para que SyncManager lo suba a Firestore
        bridgeToRoom(ctx, item, baseUrl);
    }

    /**
     * Marca el anime como completado en Room (WatchHistoryEntity.completed = true).
     */
    private static void bridgeToRoom(Context ctx, AnimeItem item, String baseUrl) {
        try {
            String animeId = LocalPersistenceManager.normalizeUrlToId(baseUrl);
            WatchHistoryEntity entity = new WatchHistoryEntity(
                    animeId,
                    item.getTitulo(),
                    item.getImagenUrl(),
                    baseUrl,
                    item.getFuente()
            );
            int episodeNumber = WatchedManager.extractEpisodeNumber(item.getDetailUrl());
            if (episodeNumber > 0) {
                entity.setEpisodeNumber(episodeNumber);
                entity.setLastEpisodeNumber(episodeNumber);
            }
            entity.setLastEpisodeUrl(WatchedManager.cleanUrl(item.getDetailUrl()));
            entity.setWatchedAt(System.currentTimeMillis());
            LocalPersistenceManager.getInstance(ctx).markAnimeCompleted(entity);
            android.util.Log.d("CompletedManager", "Bridge completed to Room: " + baseUrl);
        } catch (Exception e) {
            android.util.Log.w("CompletedManager", "Bridge to Room failed: " + e.getMessage());
        }
    }

    /** Quita un anime de terminados por URL base. */
    public static void removeCompleted(Context ctx, String detailUrl) {
        if (ctx == null) return;
        String baseUrl = getAnimeBaseUrl(detailUrl);
        if (baseUrl.isEmpty()) return;

        List<AnimeItem> list = getCompleted(ctx);
        list.removeIf(item -> baseUrl.equals(getAnimeBaseUrl(item.getDetailUrl())));
        save(ctx, list);
    }

    /** Devuelve la lista completa de terminados. */
    public static List<AnimeItem> getCompleted(Context ctx) {
        String json = getCompletedJson(ctx);
        List<AnimeItem> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                AnimeItem a = new AnimeItem();
                a.setTitulo(obj.optString("titulo", ""));
                a.setImagenUrl(obj.optString("imagenUrl", ""));
                a.setDetailUrl(obj.optString("detailUrl", ""));
                a.setEpisodio(obj.optString("episodio", ""));
                a.setAnime(true);
                list.add(a);
            }
        } catch (Exception ignored) {}
        return list;
    }

    /** Obtiene el JSON crudo de terminados para sincronizacion cloud. */
    public static String getCompletedJson(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_COMPLETED, "[]");
    }

    /** Reemplaza terminados con un JSON externo (ej. Firebase). */
    public static void replaceCompletedFromJson(Context ctx, String completedJson) {
        String safeJson = "[]";
        if (completedJson != null && !completedJson.trim().isEmpty()) {
            try {
                JSONArray arr = new JSONArray(completedJson);
                safeJson = arr.toString();
            } catch (Exception ignored) {
                safeJson = "[]";
            }
        }

        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_COMPLETED, safeJson)
                .apply();
    }

    private static void save(Context ctx, List<AnimeItem> list) {
        JSONArray arr = new JSONArray();
        for (AnimeItem item : list) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("titulo", item.getTitulo() != null ? item.getTitulo() : "");
                obj.put("imagenUrl", item.getImagenUrl() != null ? item.getImagenUrl() : "");
                obj.put("detailUrl", item.getDetailUrl() != null ? item.getDetailUrl() : "");
                obj.put("episodio", item.getEpisodio() != null ? item.getEpisodio() : "");
                arr.put(obj);
            } catch (Exception ignored) {}
        }
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_COMPLETED, arr.toString()).apply();
    }

    private static String getAnimeBaseUrl(String url) {
        if (url == null) return "";
        try {
            String clean = WatchedManager.cleanUrl(url);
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
}
