package com.example.anime.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Kitsu JSON:API publico: temporadas reales y ventanas estables de 25 populares. */
public final class KitsuDiscoveryClient {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS).retryOnConnectionFailure(false).build();

    public static final class Anime {
        public final String title, image, banner, synopsis;
        Anime(String title, String image, String banner, String synopsis) {
            this.title = title; this.image = image; this.banner = banner; this.synopsis = synopsis;
        }
    }

    static final class Batch {
        final List<Anime> items;
        final int rawCount;
        final boolean hasNext;
        Batch(List<Anime> items, int rawCount, boolean hasNext) {
            this.items = items; this.rawCount = rawCount; this.hasNext = hasNext;
        }
    }

    interface Transport { String get(HttpUrl url, long remainingMs) throws IOException; }
    private KitsuDiscoveryClient() { }

    public static AniListDiscoveryClient.TitlesPage popular(int page, int limit) throws IOException {
        return titles(fetch(null, null, page, limit, KitsuDiscoveryClient::request));
    }

    public static AniListDiscoveryClient.TitlesPage season(int year, String season, int limit) throws IOException {
        return titles(fetch(year, season, 1, limit, KitsuDiscoveryClient::request));
    }

    public static List<Anime> featuredSeason(int year, String season, int limit) throws IOException {
        return fetch(year, season, 1, limit, KitsuDiscoveryClient::request).items;
    }

    private static AniListDiscoveryClient.TitlesPage titles(Batch batch) {
        List<String> titles = new ArrayList<>();
        for (Anime anime : batch.items) titles.add(anime.title);
        return new AniListDiscoveryClient.TitlesPage(titles, batch.hasNext);
    }

    static HttpUrl url(Integer year, String season, int offset, int limit) throws IOException {
        HttpUrl.Builder url = HttpUrl.get("https://kitsu.app/api/edge/anime").newBuilder()
                .addQueryParameter("sort", "popularityRank")
                .addQueryParameter("page[limit]", String.valueOf(Math.max(1, Math.min(20, limit))))
                .addQueryParameter("page[offset]", String.valueOf(Math.max(0, offset)))
                .addQueryParameter("fields[anime]", "titles,canonicalTitle,posterImage,coverImage,synopsis,nsfw,ageRating");
        if (year != null) {
            String value = season == null ? "" : season.trim().toLowerCase(Locale.ROOT);
            if (!value.matches("winter|spring|summer|fall") || year < 1900 || year > 2200) {
                throw new IOException("Temporada Kitsu invalida");
            }
            url.addQueryParameter("filter[seasonYear]", String.valueOf(year));
            url.addQueryParameter("filter[season]", value);
        }
        return url.build();
    }

    static Batch fetch(Integer year, String season, int page, int limit, Transport transport) throws IOException {
        int size = Math.max(1, Math.min(25, limit));
        int offset = (Math.max(1, Math.min(20, page)) - 1) * size;
        int consumed = 0;
        boolean hasNext = false;
        List<Anime> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (consumed < size) {
            HttpUrl url = url(year, season, offset + consumed, Math.min(20, size - consumed));
            Batch batch = parse(transport.get(url, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())));
            if (batch.rawCount > Math.min(20, size - consumed)) throw new IOException("Pagina Kitsu fuera del limite solicitado");
            for (Anime anime : batch.items) {
                if (seen.add(anime.title.toLowerCase(Locale.ROOT))) items.add(anime);
            }
            consumed += batch.rawCount;
            hasNext = batch.hasNext && batch.rawCount > 0;
            if (!hasNext) break;
        }
        return new Batch(items, consumed, hasNext);
    }

    private static String request(HttpUrl url, long remainingMs) throws IOException {
        Request request = new Request.Builder().url(url)
                .header("Accept", "application/vnd.api+json")
                .header("Content-Type", "application/vnd.api+json")
                .header("User-Agent", "AnimeApp/2.0 (Android)").build();
        try (Response response = CatalogHttp.execute(CLIENT, request, remainingMs)) {
            return response.body() == null ? "" : response.body().string();
        }
    }

    static Batch parse(String body) throws IOException {
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            if (root.has("errors") || !root.has("data") || !root.get("data").isJsonArray()) {
                throw new IOException("Respuesta Kitsu sin datos validos");
            }
            JsonArray data = root.getAsJsonArray("data");
            List<Anime> items = new ArrayList<>();
            for (int i = 0; i < data.size(); i++) {
                JsonObject item = data.get(i).getAsJsonObject();
                if (!"anime".equals(read(item, "type"))) continue;
                JsonObject attr = object(item, "attributes");
                if ((attr.has("nsfw") && !attr.get("nsfw").isJsonNull() && attr.get("nsfw").getAsBoolean())
                        || "R18".equals(read(attr, "ageRating"))) continue;
                JsonObject titles = object(attr, "titles");
                String title = first(read(titles, "en_jp"), read(attr, "canonicalTitle"), read(titles, "en"), read(titles, "en_us"));
                if (title.isEmpty()) continue;
                JsonObject cover = object(attr, "coverImage"), poster = object(attr, "posterImage");
                items.add(new Anime(title, first(read(poster, "original"), read(poster, "large")),
                        first(read(cover, "original"), read(cover, "large")), read(attr, "synopsis")));
            }
            boolean hasNext = !read(object(root, "links"), "next").isEmpty();
            return new Batch(items, data.size(), hasNext);
        } catch (IOException error) { throw error; }
        catch (RuntimeException error) { throw new IOException("Respuesta Kitsu invalida", error); }
    }

    private static JsonObject object(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonObject() ? obj.getAsJsonObject(key) : new JsonObject();
    }

    private static String read(JsonObject obj, String key) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString().trim() : "";
    }

    private static String first(String... values) {
        for (String value : values) if (!value.isEmpty()) return value;
        return "";
    }
}
