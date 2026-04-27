package com.example.anime.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Cliente minimo para consultar rankings de Jikan (MyAnimeList).
 */
public final class JikanApiClient {

    private static final String TOP_ANIME_URL = "https://api.jikan.moe/v4/top/anime";

    private JikanApiClient() {
    }

    public static List<String> fetchTopAnimeTitles(int limit) throws IOException {
        return fetchTopAnimeTitles(limit, 1);
    }

    public static List<String> fetchTopAnimeTitles(int limit, int page) throws IOException {
        int safeLimit = Math.max(1, Math.min(limit, 25));
        int safePage = Math.max(1, page);

        HttpUrl baseUrl = HttpUrl.parse(TOP_ANIME_URL);
        if (baseUrl == null) {
            throw new IOException("Invalid Jikan URL");
        }

        HttpUrl url = baseUrl.newBuilder()
                .addQueryParameter("limit", String.valueOf(safeLimit))
                .addQueryParameter("page", String.valueOf(safePage))
                .addQueryParameter("sfw", "true")
                .build();

        Request request = new Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .header("User-Agent", "AnimeApp/1.0")
                .build();

        OkHttpClient client = TrustAllOkHttpClient.build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Jikan HTTP " + response.code());
            }

            String body = response.body() != null ? response.body().string() : "";
            if (body.trim().isEmpty()) {
                return new ArrayList<>();
            }

            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            JsonArray data = root.has("data") && root.get("data").isJsonArray()
                    ? root.getAsJsonArray("data")
                    : new JsonArray();

            List<String> titles = new ArrayList<>();
            Set<String> seen = new HashSet<>();

            for (int i = 0; i < data.size() && titles.size() < safeLimit; i++) {
                if (!data.get(i).isJsonObject()) continue;
                JsonObject item = data.get(i).getAsJsonObject();

                String title = firstNonEmpty(
                        readString(item, "title_english"),
                        readString(item, "title"),
                        readString(item, "title_japanese")
                );

                if (title.isEmpty()) continue;

                String key = normalize(title);
                if (key.isEmpty() || seen.contains(key)) continue;

                seen.add(key);
                titles.add(title);
            }

            return titles;
        }
    }

    private static String readString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return "";
        try {
            return obj.get(key).getAsString().trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String firstNonEmpty(String... values) {
        if (values == null) return "";
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return value.toLowerCase().replaceAll("[^a-z0-9]", "");
    }
}
