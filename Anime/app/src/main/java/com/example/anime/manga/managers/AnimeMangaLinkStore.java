package com.example.anime.manga.managers;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.anime.manga.models.AnimeMangaMatcher;
import com.example.anime.manga.models.MangaItem;

import org.json.JSONException;
import org.json.JSONObject;

/** Local navigation choices; independent of favorites and reading progress. */
public final class AnimeMangaLinkStore {
    private final SharedPreferences preferences;

    public AnimeMangaLinkStore(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences("anime_manga_links", Context.MODE_PRIVATE);
    }

    public MangaItem get(String animeTitle) {
        String key = AnimeMangaMatcher.normalize(animeTitle);
        if (key.isEmpty()) return null;
        String json = preferences.getString(key, null);
        if (json == null) return null;
        try {
            JSONObject link = new JSONObject(json);
            String id = link.optString("id", "");
            String title = link.optString("title", "");
            if (id.trim().isEmpty() || title.trim().isEmpty()) return null;
            return new MangaItem(id, title, link.optString("cover", ""), "");
        } catch (JSONException ignored) {
            preferences.edit().remove(key).apply();
            return null;
        }
    }

    public void save(String animeTitle, MangaItem manga) {
        String key = AnimeMangaMatcher.normalize(animeTitle);
        if (key.isEmpty() || manga == null || manga.getId() == null
                || manga.getId().trim().isEmpty() || manga.getTitle().trim().isEmpty()) return;
        try {
            JSONObject link = new JSONObject();
            link.put("id", manga.getId());
            link.put("title", manga.getTitle());
            link.put("cover", manga.getCoverUrl());
            preferences.edit().putString(key, link.toString()).apply();
        } catch (JSONException ignored) {
            // Navigation remains available if the local choice cannot be saved.
        }
    }
}
