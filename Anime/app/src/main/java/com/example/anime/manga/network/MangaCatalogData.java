package com.example.anime.manga.network;

import com.example.anime.manga.models.MangaItem;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import okhttp3.HttpUrl;

/** Pure catalog rules, shared by cache/network parsing and tests. */
public final class MangaCatalogData {
    private MangaCatalogData() {}
    public static final int PAGE_SIZE = 20;
    public static final class Genre {
        public final String id, name;
        Genre(String id, String name) { this.id = id; this.name = name; }
    }
    public static List<Genre> firstGenres(JsonArray tags) {
        List<Genre> genres = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (tags == null) return genres;
        for (JsonElement element : tags) {
            if (!element.isJsonObject()) continue;
            JsonObject tag = element.getAsJsonObject();
            if (!tag.has("attributes") || !tag.get("attributes").isJsonObject()) continue;
            JsonObject attributes = tag.getAsJsonObject("attributes");
            if (!attributes.has("group") || !"genre".equals(attributes.get("group").getAsString())
                    || !tag.has("id") || !attributes.has("name") || !attributes.get("name").isJsonObject()) continue;
            JsonObject names = attributes.getAsJsonObject("name");
            String name = names.has("es") ? names.get("es").getAsString()
                    : names.has("en") ? names.get("en").getAsString() : "";
            String id = tag.get("id").getAsString();
            if (name.trim().isEmpty() || id.trim().isEmpty() || !seen.add(id)) continue;
            genres.add(new Genre(id, translate(name)));
            if (genres.size() == 5) break;
        }
        return genres;
    }
    private static String translate(String name) {
        switch (name) {
            case "Thriller": return "Suspenso";
            case "Sci-Fi": return "Ciencia ficción";
            case "Historical": return "Histórico";
            case "Action": return "Acción";
            case "Psychological": return "Psicológico";
            default: return name;
        }
    }
    public static HttpUrl listUrl(String section, String genreId, int offset) {
        HttpUrl.Builder url = HttpUrl.get(MangaDexClient.BASE_URL + "/manga").newBuilder()
                .addQueryParameter("limit", String.valueOf(PAGE_SIZE))
                .addQueryParameter("offset", String.valueOf(Math.max(0, offset)))
                .addQueryParameter("includes[]", "cover_art")
                .addQueryParameter("contentRating[]", "safe")
                .addQueryParameter("contentRating[]", "suggestive");
        if (genreId != null) url.addQueryParameter("includedTags[]", genreId);
        if ("ongoing".equals(section)) url.addQueryParameter("status[]", "ongoing");
        String order = "rated".equals(section) ? "rating" : "followedCount";
        return url.addQueryParameter("order[" + order + "]", "desc").build();
    }
    public static List<MangaItem> unique(List<MangaItem> items) {
        Map<String, MangaItem> result = new LinkedHashMap<>();
        if (items != null) for (MangaItem item : items) {
            if (item != null && item.getId() != null && !item.getId().trim().isEmpty()) {
                result.putIfAbsent(item.getId(), item);
            }
        }
        return new ArrayList<>(result.values());
    }
}
