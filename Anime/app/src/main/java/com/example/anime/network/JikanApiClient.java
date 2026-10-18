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

    private static final JikanRequestPolicy TITLES_POLICY = new JikanRequestPolicy();
    private static final OkHttpClient TITLES_CLIENT = JIKAN_CLIENT.newBuilder()
            .callTimeout(8, TimeUnit.SECONDS)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build();

    private JikanApiClient() {
    }

    private static Dispatcher buildDispatcher() {
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(4);
        dispatcher.setMaxRequestsPerHost(2);
        return dispatcher;
    }

    public static class JikanSeasonAnime {
        public int malId = 0;
        public String title = "";
        public String titleEnglish = "";
        public String titleJapanese = "";
        public List<String> allTitles = new ArrayList<>();
        public String posterUrl = "";
        public String bannerUrl = "";
        public String synopsis = "";
        public List<String> genres = new ArrayList<>();
        public double score = 0.0;
        public int members = 0;

        public String getBestImageUrl() {
            if (bannerUrl != null && !bannerUrl.isEmpty()) return bannerUrl;
            return posterUrl != null ? posterUrl : "";
        }
    }

    public static List<JikanSeasonAnime> fetchCurrentSeasonPopular(int limit) throws IOException {
        int safeLimit = Math.max(1, Math.min(limit, 25));

        // Jikan CDN tiene pre-cacheados los endpoints de temporada actual en su URL base exacta.
        // Agregar query parameters fuerza un bypass de cache hacia MyAnimeList que devuelve HTTP 504.
        Request request = new Request.Builder()
                .url(SEASON_NOW_URL)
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

            List<JikanSeasonAnime> list = new ArrayList<>();

            for (int i = 0; i < data.size(); i++) {
                if (!data.get(i).isJsonObject()) continue;
                JsonObject item = data.get(i).getAsJsonObject();

                JikanSeasonAnime anime = new JikanSeasonAnime();
                anime.malId = item.has("mal_id") && !item.get("mal_id").isJsonNull() ? item.get("mal_id").getAsInt() : 0;
                anime.title = readString(item, "title");
                anime.titleEnglish = readString(item, "title_english");
                anime.titleJapanese = readString(item, "title_japanese");

                if (item.has("titles") && item.get("titles").isJsonArray()) {
                    JsonArray titlesArr = item.getAsJsonArray("titles");
                    for (int t = 0; t < titlesArr.size(); t++) {
                        if (titlesArr.get(t).isJsonObject()) {
                            String tStr = readString(titlesArr.get(t).getAsJsonObject(), "title");
                            if (!tStr.isEmpty() && !anime.allTitles.contains(tStr)) {
                                anime.allTitles.add(tStr);
                            }
                        }
                    }
                }
                if (!anime.title.isEmpty() && !anime.allTitles.contains(anime.title)) {
                    anime.allTitles.add(anime.title);
                }
                if (!anime.titleEnglish.isEmpty() && !anime.allTitles.contains(anime.titleEnglish)) {
                    anime.allTitles.add(anime.titleEnglish);
                }

                // Poster
                if (item.has("images") && item.get("images").isJsonObject()) {
                    JsonObject images = item.getAsJsonObject("images");
                    if (images.has("jpg") && images.get("jpg").isJsonObject()) {
                        JsonObject jpg = images.getAsJsonObject("jpg");
                        anime.posterUrl = firstNonEmpty(
                                readString(jpg, "large_image_url"),
                                readString(jpg, "image_url")
                        );
                    }
                    if (anime.posterUrl.isEmpty() && images.has("webp") && images.get("webp").isJsonObject()) {
                        JsonObject webp = images.getAsJsonObject("webp");
                        anime.posterUrl = firstNonEmpty(
                                readString(webp, "large_image_url"),
                                readString(webp, "image_url")
                        );
                    }
                }

                // Banner from trailer if available
                if (item.has("trailer") && item.get("trailer").isJsonObject()) {
                    JsonObject trailer = item.getAsJsonObject("trailer");
                    if (trailer.has("images") && trailer.get("images").isJsonObject()) {
                        JsonObject tImages = trailer.getAsJsonObject("images");
                        anime.bannerUrl = firstNonEmpty(
                                readString(tImages, "maximum_image_url"),
                                readString(tImages, "large_image_url")
                        );
                    }
                }

                // Synopsis
                String syn = readString(item, "synopsis");
                if (syn.contains("[Written by MAL Rewrite]")) {
                    syn = syn.replace("[Written by MAL Rewrite]", "").trim();
                }
                anime.synopsis = syn;

                // Genres
                if (item.has("genres") && item.get("genres").isJsonArray()) {
                    JsonArray gArr = item.getAsJsonArray("genres");
                    for (int g = 0; g < gArr.size(); g++) {
                        if (gArr.get(g).isJsonObject()) {
                            String gName = readString(gArr.get(g).getAsJsonObject(), "name");
                            if (!gName.isEmpty()) anime.genres.add(gName);
                        }
                    }
                }

                // Score & members
                if (item.has("score") && !item.get("score").isJsonNull()) {
                    try {
                        anime.score = item.get("score").getAsDouble();
                    } catch (Exception ignored) {}
                }
                if (item.has("members") && !item.get("members").isJsonNull()) {
                    try {
                        anime.members = item.get("members").getAsInt();
                    } catch (Exception ignored) {}
                }

                if (!anime.title.isEmpty() && !anime.posterUrl.isEmpty()) {
                    list.add(anime);
                }
            }

            // Ordenar por popularidad (miembros) descendente
            list.sort((a, b) -> Integer.compare(b.members, a.members));

            if (list.size() > safeLimit) {
                return new ArrayList<>(list.subList(0, safeLimit));
            }
            return list;
        }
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

        HttpUrl url;
        if (SEASON_NOW_URL.equals(endpoint)) {
            url = baseUrl;
        } else {
            url = baseUrl.newBuilder()
                    .addQueryParameter("limit", String.valueOf(safeLimit))
                    .addQueryParameter("page", String.valueOf(safePage))
                    .addQueryParameter("sfw", sfwOnly ? "true" : "false")
                    .build();
        }

        Request request = new Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .header("Accept-Language", "es-419,es;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("User-Agent", USER_AGENT)
                .build();

        String body = TITLES_POLICY.execute(remainingMs -> {
            okhttp3.Call call = TITLES_CLIENT.newCall(request);
            call.timeout().timeout(remainingMs, TimeUnit.MILLISECONDS);
            try (Response response = call.execute()) {
                if (!response.isSuccessful()) {
                    TITLES_POLICY.respectRetryAfter(response.header("Retry-After"));
                    throw new IOException("Jikan HTTP " + response.code());
                }
                return response.body() != null ? response.body().string() : "";
            }
        });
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
