package com.example.anime.data.sync;

import com.example.anime.data.local.entity.EpisodeHistoryEntity;
import com.example.anime.utils.EpisodeImageUrls;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Independent clocks prevent a progress update from replacing a valid episode image. */
public final class EpisodeHistoryMerge {
    private EpisodeHistoryMerge() {}

    public static EpisodeHistoryEntity merge(EpisodeHistoryEntity local, EpisodeHistoryEntity remote) {
        if (local == null) return remote;
        if (remote == null) return local;
        EpisodeHistoryEntity result = new EpisodeHistoryEntity();
        result.episodeUrl = local.episodeUrl;
        EpisodeHistoryEntity recent = remote.updatedAt > local.updatedAt ? remote : local;
        EpisodeHistoryEntity older = recent == local ? remote : local;
        result.animeId = first(recent.animeId, older.animeId);
        result.animeTitle = first(recent.animeTitle, older.animeTitle);
        result.episodeLabel = first(recent.episodeLabel, older.episodeLabel);
        result.source = first(recent.source, older.source);
        result.thumbnailUrl = bestImage(local.thumbnailUrl, local.thumbnailUpdatedAt,
                remote.thumbnailUrl, remote.thumbnailUpdatedAt, result.episodeUrl);
        result.posterUrl = bestImage(local.posterUrl, local.posterUpdatedAt,
                remote.posterUrl, remote.posterUpdatedAt, result.episodeUrl);
        result.imageUpdatedAt = Math.max(local.imageUpdatedAt, remote.imageUpdatedAt);
        result.thumbnailUpdatedAt = Math.max(local.thumbnailUpdatedAt, remote.thumbnailUpdatedAt);
        result.posterUpdatedAt = Math.max(local.posterUpdatedAt, remote.posterUpdatedAt);
        EpisodeHistoryEntity position = remote.positionUpdatedAt > local.positionUpdatedAt ? remote : local;
        result.progressMs = position.progressMs;
        result.positionUpdatedAt = Math.max(local.positionUpdatedAt, remote.positionUpdatedAt);
        EpisodeHistoryEntity watched = remote.watchedUpdatedAt > local.watchedUpdatedAt ? remote : local;
        result.watched = watched.watched;
        result.watchedUpdatedAt = Math.max(local.watchedUpdatedAt, remote.watchedUpdatedAt);
        result.visible = local.visibilityUpdatedAt == remote.visibilityUpdatedAt
                ? local.visible && remote.visible
                : (local.visibilityUpdatedAt > remote.visibilityUpdatedAt ? local.visible : remote.visible);
        result.visibilityUpdatedAt = Math.max(local.visibilityUpdatedAt, remote.visibilityUpdatedAt);
        result.lastViewedAt = Math.max(local.lastViewedAt, remote.lastViewedAt);
        result.updatedAt = Math.max(local.updatedAt, remote.updatedAt);
        return result;
    }

    private static String first(String one, String two) {
        return one != null && !one.isEmpty() ? one : (two == null ? "" : two);
    }

    private static String bestImage(String a, long aAt, String b, long bAt, String pageUrl) {
        String left = EpisodeImageUrls.normalize(a, pageUrl);
        String right = EpisodeImageUrls.normalize(b, pageUrl);
        if (left.isEmpty()) return right;
        if (right.isEmpty()) return left;
        if (aAt == bAt) return left.compareTo(right) <= 0 ? left : right;
        return aAt > bAt ? left : right;
    }

    public static String encode(List<EpisodeHistoryEntity> entries) {
        JSONArray array = new JSONArray();
        if (entries != null) for (EpisodeHistoryEntity e : entries) {
            if (e == null || e.episodeUrl == null || e.episodeUrl.isEmpty()) continue;
            JSONObject obj = new JSONObject();
            try {
                obj.put("episodeUrl", e.episodeUrl);
                obj.put("animeId", e.animeId);
                obj.put("animeTitle", e.animeTitle);
                obj.put("episodeLabel", e.episodeLabel);
                obj.put("thumbnailUrl", e.thumbnailUrl);
                obj.put("posterUrl", e.posterUrl);
                obj.put("source", e.source);
                obj.put("progressMs", e.progressMs);
                obj.put("watched", e.watched);
                obj.put("visible", e.visible);
                obj.put("lastViewedAt", e.lastViewedAt);
                obj.put("updatedAt", e.updatedAt);
                obj.put("imageUpdatedAt", e.imageUpdatedAt);
                obj.put("thumbnailUpdatedAt", e.thumbnailUpdatedAt);
                obj.put("posterUpdatedAt", e.posterUpdatedAt);
                obj.put("positionUpdatedAt", e.positionUpdatedAt);
                obj.put("watchedUpdatedAt", e.watchedUpdatedAt);
                obj.put("visibilityUpdatedAt", e.visibilityUpdatedAt);
                array.put(obj);
            } catch (Exception ignored) {}
        }
        return array.toString();
    }

    public static List<EpisodeHistoryEntity> decode(String json) {
        List<EpisodeHistoryEntity> result = new ArrayList<>();
        if (json == null || json.isEmpty()) return result;
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) continue;
                String url = obj.optString("episodeUrl", "").trim();
                if (url.isEmpty()) continue;
                EpisodeHistoryEntity e = new EpisodeHistoryEntity();
                e.episodeUrl = url;
                e.animeId = obj.optString("animeId", "");
                e.animeTitle = obj.optString("animeTitle", "");
                e.episodeLabel = obj.optString("episodeLabel", "");
                e.thumbnailUrl = EpisodeImageUrls.normalize(obj.optString("thumbnailUrl", ""), url);
                e.posterUrl = EpisodeImageUrls.normalize(obj.optString("posterUrl", ""), url);
                e.source = obj.optString("source", "");
                e.progressMs = obj.optLong("progressMs", 0L);
                e.watched = obj.optBoolean("watched", false);
                e.visible = obj.optBoolean("visible", true);
                e.lastViewedAt = obj.optLong("lastViewedAt", 0L);
                e.updatedAt = obj.optLong("updatedAt", 0L);
                e.imageUpdatedAt = obj.optLong("imageUpdatedAt", 0L);
                e.thumbnailUpdatedAt = obj.optLong("thumbnailUpdatedAt", e.imageUpdatedAt);
                e.posterUpdatedAt = obj.optLong("posterUpdatedAt", e.imageUpdatedAt);
                e.positionUpdatedAt = obj.optLong("positionUpdatedAt", 0L);
                e.watchedUpdatedAt = obj.optLong("watchedUpdatedAt", 0L);
                e.visibilityUpdatedAt = obj.optLong("visibilityUpdatedAt", 0L);
                result.add(e);
            }
        } catch (Exception ignored) {}
        return result;
    }

    public static String mergeJson(String localJson, String remoteJson) {
        Map<String, EpisodeHistoryEntity> merged = new LinkedHashMap<>();
        for (EpisodeHistoryEntity e : decode(remoteJson)) merged.put(e.episodeUrl, e);
        for (EpisodeHistoryEntity e : decode(localJson)) {
            merged.put(e.episodeUrl, merge(e, merged.get(e.episodeUrl)));
        }
        List<EpisodeHistoryEntity> sorted = new ArrayList<>(merged.values());
        sorted.sort((a, b) -> a.episodeUrl.compareTo(b.episodeUrl));
        return encode(sorted);
    }
}
