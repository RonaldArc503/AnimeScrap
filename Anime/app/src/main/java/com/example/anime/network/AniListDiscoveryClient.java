package com.example.anime.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Alternativa AniList con ranking y temporada equivalentes; no usa generos arbitrarios. */
public final class AniListDiscoveryClient {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .callTimeout(10, TimeUnit.SECONDS)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build();

    public static final class TitlesPage {
        public final List<String> titles;
        public final boolean hasNextPage;
        public TitlesPage(List<String> titles, boolean hasNextPage) {
            this.titles = titles;
            this.hasNextPage = hasNextPage;
        }
    }

    private AniListDiscoveryClient() { }

    public static TitlesPage popular(int page, int limit) throws IOException {
        return fetch(null, null, page, limit);
    }

    public static TitlesPage season(int year, String season, int page, int limit) throws IOException {
        return fetch(year, season, page, limit);
    }

    static JsonObject payload(Integer year, String season, int page, int limit) {
        String query = "query ($page: Int!, $perPage: Int!, $season: MediaSeason, $year: Int) {"
                + " Page(page: $page, perPage: $perPage) { pageInfo { hasNextPage }"
                + " media(type: ANIME, isAdult: false, sort: POPULARITY_DESC,"
                + " season: $season, seasonYear: $year) { title { romaji english } } } }";
        JsonObject variables = new JsonObject();
        variables.addProperty("page", Math.max(1, page));
        variables.addProperty("perPage", Math.max(1, Math.min(25, limit)));
        if (year != null) variables.addProperty("year", year);
        if (season != null) variables.addProperty("season", season.toUpperCase(Locale.ROOT));
        JsonObject payload = new JsonObject();
        payload.addProperty("query", query);
        payload.add("variables", variables);
        return payload;
    }

    private static TitlesPage fetch(Integer year, String season, int page, int limit) throws IOException {
        Request request = new Request.Builder().url("https://graphql.anilist.co")
                .header("Accept", "application/json")
                .header("User-Agent", "AnimeApp/2.0 (Android)")
                .post(RequestBody.create(MediaType.parse("application/json; charset=utf-8"),
                        payload(year, season, page, limit).toString()))
                .build();
        try (Response response = CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful()) throw new IOException("AniList HTTP " + response.code());
            return parse(response.body() != null ? response.body().string() : "");
        }
    }

    static TitlesPage parse(String json) throws IOException {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("errors")) throw new IOException("AniList no pudo completar la consulta");
            JsonObject page = root.getAsJsonObject("data").getAsJsonObject("Page");
            JsonArray media = page.getAsJsonArray("media");
            List<String> titles = new ArrayList<>();
            for (int i = 0; i < media.size(); i++) {
                JsonObject title = media.get(i).getAsJsonObject().getAsJsonObject("title");
                String romaji = read(title, "romaji");
                String value = romaji.isEmpty() ? read(title, "english") : romaji;
                if (!value.isEmpty()) titles.add(value);
            }
            boolean hasNext = page.has("pageInfo") && !page.get("pageInfo").isJsonNull()
                    && page.getAsJsonObject("pageInfo").has("hasNextPage")
                    && page.getAsJsonObject("pageInfo").get("hasNextPage").getAsBoolean();
            return new TitlesPage(titles, hasNext);
        } catch (IOException error) {
            throw error;
        } catch (RuntimeException error) {
            throw new IOException("Respuesta AniList invalida", error);
        }
    }

    private static String read(JsonObject object, String name) {
        return object.has(name) && !object.get(name).isJsonNull() ? object.get(name).getAsString().trim() : "";
    }
}
