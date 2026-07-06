package com.example.anime.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.Dispatcher;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Cliente minimo para consultar rankings de Jikan (MyAnimeList).
 */
public final class JikanApiClient {

    private static final String TOP_ANIME_URL = "https://api.jikan.moe/v4/top/anime";
    private static final String SEASON_NOW_URL = "https://api.jikan.moe/v4/seasons/now";
        private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    private static final OkHttpClient JIKAN_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .dispatcher(buildDispatcher())
            .build();

    private JikanApiClient() {
    }

    private static Dispatcher buildDispatcher() {
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(4);
        dispatcher.setMaxRequestsPerHost(2);
        return dispatcher;
    }

    public static List<String> fetchTopAnimeTitles(int limit) throws IOException {
        return fetchTopAnimeTitles(limit, 1);
    }

    public static List<String> fetchTopAnimeTitles(int limit, int page) throws IOException {
        return fetchTitlesFromEndpoint(TOP_ANIME_URL, limit, page, true);
    }

    public static List<String> fetchCurrentSeasonAnimeTitles(int limit) throws IOException {
        return fetchTitlesFromEndpoint(SEASON_NOW_URL, limit, 1, true);
    }

    public static List<String> fetchSeasonAnimeTitles(int year, String season, int limit) throws IOException {
        String safeSeason = season == null ? "" : season.trim().toLowerCase();
        if (safeSeason.isEmpty()) {
            throw new IOException("Invalid season");
        }
        String endpoint = "https://api.jikan.moe/v4/seasons/" + year + "/" + safeSeason;
        return fetchTitlesFromEndpoint(endpoint, limit, 1, true);
    }

    private static List<String> fetchTitlesFromEndpoint(
            String endpoint,
            int limit,
            int page,
            boolean sfwOnly
    ) throws IOException {
        int safeLimit = Math.max(1, Math.min(limit, 25));
        int safePage = Math.max(1, page);

        HttpUrl baseUrl = HttpUrl.parse(endpoint);
        if (baseUrl == null) {
            throw new IOException("Invalid Jikan URL");
        }

        HttpUrl.Builder builder = baseUrl.newBuilder()
                .addQueryParameter("limit", String.valueOf(safeLimit))
                .addQueryParameter("page", String.valueOf(safePage))
                .addQueryParameter("sfw", sfwOnly ? "true" : "false");
        HttpUrl url = builder.build();

        Request request = new Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .header("Accept-Language", "es-419,es;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("User-Agent", USER_AGENT)
                .build();

        try (Response response = HumanRequestExecutor.executeOkHttp(JIKAN_CLIENT, request)) {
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
