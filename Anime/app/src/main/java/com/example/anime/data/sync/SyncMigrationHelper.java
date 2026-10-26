package com.example.anime.data.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

public class SyncMigrationHelper {

    private static final String TAG = "SyncMigrationHelper";
    private static final String PREFS_MIGRATED = "sync_migration";
    private static final String KEY_MIGRATION_DONE = "migration_v1_done";

    /** Returns true when a migration ran and the compatibility preferences need rebuilding. */
    public static boolean migrateIfNeeded(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_MIGRATED, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_MIGRATION_DONE, false)) {
            Log.d(TAG, "Migration already completed");
            return false;
        }

        Log.d(TAG, "Starting legacy SharedPreferences migration...");
        LocalPersistenceManager lpm = LocalPersistenceManager.getInstance(context);

        try {
            migrateFavorites(context, lpm);
            migrateWatchedEpisodes(context, lpm);
            migrateWatchHistory(context, lpm);
            migrateContinueWatching(context, lpm);
            migrateProgress(context, lpm);

            prefs.edit().putBoolean(KEY_MIGRATION_DONE, true).apply();
            Log.d(TAG, "Legacy migration completed successfully");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Migration failed: " + e.getMessage());
            return false;
        }
    }

    private static void migrateFavorites(Context context, LocalPersistenceManager lpm) {
        SharedPreferences prefs = context.getSharedPreferences("favoritos_prefs", Context.MODE_PRIVATE);
        String json = prefs.getString("favoritos_list", "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                String animeId = obj.optString("detailUrl", "");
                if (animeId.isEmpty() || lpm.getDatabase().favoriteAnimeDao().exists(animeId)) continue;
                FavoriteAnimeEntity entity = new FavoriteAnimeEntity(
                        animeId,
                        obj.optString("titulo", ""),
                        obj.optString("imagenUrl", ""),
                        obj.optString("detailUrl", ""),
                        obj.optString("episodio", ""),
                        obj.optString("sinopsis", "")
                );
                entity.setAddedAt(System.currentTimeMillis());
                entity.setUpdatedAt(System.currentTimeMillis());
                entity.setVersion(1);
                lpm.getDatabase().favoriteAnimeDao().insert(entity);
            }
            Log.d(TAG, "Migrated " + arr.length() + " favorites");
        } catch (Exception e) {
            Log.e(TAG, "Error migrating favorites", e);
        }
    }

    private static void migrateWatchedEpisodes(Context context, LocalPersistenceManager lpm) {
        SharedPreferences prefs = context.getSharedPreferences("watched_episodes", Context.MODE_PRIVATE);
        Set<String> watchedUrls = prefs.getStringSet("watched_urls", new HashSet<>());
        for (String url : watchedUrls) {
            if (lpm.getDatabase().watchedEpisodeDao().isWatched(url)) continue;
            WatchedEpisodeEntity entity = new WatchedEpisodeEntity(
                    url, "", 0, "", "", "", 0, 0, false);
            entity.setWatchedAt(System.currentTimeMillis());
            entity.setUpdatedAt(System.currentTimeMillis());
            entity.setVersion(1);
            lpm.getDatabase().watchedEpisodeDao().insert(entity);
        }
        Log.d(TAG, "Migrated " + watchedUrls.size() + " watched episodes");
    }

    private static void migrateWatchHistory(Context context, LocalPersistenceManager lpm) {
        SharedPreferences prefs = context.getSharedPreferences("watched_history", Context.MODE_PRIVATE);
        String json = prefs.getString("history_list", "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                String animeId = obj.optString("detailUrl", "");
                if (animeId.isEmpty() || lpm.getDatabase().watchHistoryDao().getById(animeId) != null) continue;
                WatchHistoryEntity entity = new WatchHistoryEntity(
                        animeId,
                        obj.optString("titulo", ""),
                        obj.optString("imagenUrl", ""),
                        obj.optString("detailUrl", ""),
                        obj.optString("fuente", "")
                );
                entity.setEpisodeNumber(obj.optInt("episodio", 0));
                entity.setProgressMs(obj.optLong("progressMs", 0));
                entity.setWatchedAt(obj.optLong("watchedAt", System.currentTimeMillis()));
                entity.setUpdatedAt(System.currentTimeMillis());
                entity.setVersion(1);
                lpm.getDatabase().watchHistoryDao().insert(entity);
            }
            Log.d(TAG, "Migrated " + arr.length() + " watch history entries");
        } catch (Exception e) {
            Log.e(TAG, "Error migrating watch history", e);
        }
    }

    private static void migrateContinueWatching(Context context, LocalPersistenceManager lpm) {
        SharedPreferences prefs = context.getSharedPreferences("continue_watching", Context.MODE_PRIVATE);
        String historyRaw = prefs.getString("history_urls", "");
        if (historyRaw.isEmpty()) return;
        String[] entries = historyRaw.split("\\|\\|");
        for (String entry : entries) {
            if (entry.isEmpty()) continue;
            String[] parts = entry.split("@\\|\\|", 2);
            String metadata = parts[0];
            String[] metaParts = metadata.split("\\|", 4);
            String animeId = "";
            String titulo = "";
            String imagenUrl = "";
            String episodeUrl = "";
            String fuente = "";
            if (parts.length > 1 && parts[1].contains("@@")) {
                String[] urlParts = parts[1].split("@@", 2);
                episodeUrl = urlParts[0];
                fuente = urlParts.length > 1 ? urlParts[1] : "";
            }
            if (metaParts.length > 0) animeId = metaParts[0];
            if (metaParts.length > 1) titulo = metaParts[0];
            if (metaParts.length > 2) imagenUrl = metaParts[2];
            if (animeId.isEmpty()) continue;
            if (lpm.getDatabase().continueWatchingDao().getById(animeId) != null) continue;

            ContinueWatchingEntity entity = new ContinueWatchingEntity(
                    animeId, titulo, imagenUrl, "", fuente);
            entity.setEpisodeUrl(episodeUrl);
            entity.setLastWatchedAt(System.currentTimeMillis());
            entity.setUpdatedAt(System.currentTimeMillis());
            entity.setVersion(1);
            lpm.getDatabase().continueWatchingDao().insert(entity);
        }
        Log.d(TAG, "Migrated continue watching entries");
    }

    private static void migrateProgress(Context context, LocalPersistenceManager lpm) {
        SharedPreferences prefs = context.getSharedPreferences("video_progress", Context.MODE_PRIVATE);
        try {
            for (String key : prefs.getAll().keySet()) {
                if (key.startsWith("progress_ms_")) {
                    String normalizedUrl = key.substring("progress_ms_".length());
                    long progressMs = prefs.getLong(key, 0);
                    if (progressMs > 0 && !normalizedUrl.isEmpty()) {
                        WatchedEpisodeEntity entity = lpm.getDatabase().watchedEpisodeDao().getByUrl(normalizedUrl);
                        if (entity != null) {
                            entity.setProgressMs(progressMs);
                            entity.setUpdatedAt(System.currentTimeMillis());
                            lpm.getDatabase().watchedEpisodeDao().insert(entity);
                        }
                    }
                }
            }
            Log.d(TAG, "Migrated progress data");
        } catch (Exception e) {
            Log.e(TAG, "Error migrating progress", e);
        }
    }
}
