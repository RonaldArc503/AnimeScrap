package com.example.anime.network;

import com.example.anime.calendar.ScheduleWeek;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeScheduleWeek;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Downloads every page before exposing a new week; failed pages never replace the saved snapshot. */
public final class AniListScheduleClient {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false).build();

    interface PageFetcher { String fetch(int page, long from, long to) throws IOException; }

    private AniListScheduleClient() { }

    public static AnimeScheduleWeek fetchWeek(long nowMs, ZoneId zone) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        return fetchWeek(nowMs, zone, (page, from, to) -> {
            // Stay below AniList's documented degraded limit of 30 requests/minute.
            if (page > 1) {
                try { Thread.sleep(2100); }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException("Calendario interrumpido");
                }
            }
            long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            Request request = new Request.Builder().url("https://graphql.anilist.co")
                    .header("Accept", "application/json").header("User-Agent", "AnimeApp/2.0 (Android)")
                    .post(RequestBody.create(MediaType.parse("application/json; charset=utf-8"),
                            payload(page, from, to).toString())).build();
            try (Response response = CatalogHttp.execute(CLIENT, request, Math.min(12000L, remaining))) {
                if (response.body() == null) throw new IOException("Calendario sin respuesta");
                return response.body().string();
            }
        });
    }

    static JsonObject payload(int page, long from, long to) {
        String query = "query ($page:Int!, $from:Int!, $to:Int!) { Page(page:$page, perPage:50) {"
                + " pageInfo { hasNextPage } airingSchedules(airingAt_greater:$from, airingAt_lesser:$to, sort:TIME) {"
                + " airingAt episode media { id idMal isAdult title { romaji english native } coverImage { large } } } } }";
        JsonObject variables = new JsonObject();
        variables.addProperty("page", page);
        variables.addProperty("from", from - 1); // GraphQL's greater-than is exclusive; include Monday midnight.
        variables.addProperty("to", to);
        JsonObject result = new JsonObject();
        result.addProperty("query", query);
        result.add("variables", variables);
        return result;
    }

    static AnimeScheduleWeek fetchWeek(long nowMs, ZoneId zone, PageFetcher fetcher) throws IOException {
        AnimeScheduleWeek week = new AnimeScheduleWeek();
        week.weekStart = ScheduleWeek.start(nowMs, zone);
        week.zoneId = zone.getId();
        long end = ScheduleWeek.end(week.weekStart, zone);
        Set<String> seen = new HashSet<>();
        for (int page = 1; page <= 20; page++) {
            try {
                JsonObject root = JsonParser.parseString(fetcher.fetch(page, week.weekStart, end)).getAsJsonObject();
                if (root.has("errors") && !root.get("errors").isJsonNull()
                        && root.getAsJsonArray("errors").size() > 0) throw new IOException("AniList rechazó el calendario");
                JsonObject result = root.getAsJsonObject("data").getAsJsonObject("Page");
                JsonArray rows = result.getAsJsonArray("airingSchedules");
                boolean more = result.getAsJsonObject("pageInfo").get("hasNextPage").getAsBoolean();
                for (JsonElement row : rows) {
                    JsonObject event = row.getAsJsonObject();
                    JsonObject media = event.getAsJsonObject("media");
                    if (media == null || (media.has("isAdult") && media.get("isAdult").getAsBoolean())) continue;
                    long time = event.get("airingAt").getAsLong();
                    if (time < week.weekStart || time >= end) continue;
                    JsonObject title = media.getAsJsonObject("title");
                    String name = read(title, "romaji");
                    if (name.isEmpty()) name = read(title, "english");
                    if (name.isEmpty()) name = read(title, "native");
                    int id = media.get("id").getAsInt();
                    if (id <= 0 || name.isEmpty()) throw new IOException("Emisión sin identidad válida");
                    AnimeSchedule item = new AnimeSchedule("", name, read(media.getAsJsonObject("coverImage"), "large"),
                            "https://anilist.co/anime/" + id);
                    item.anilistId = id;
                    item.malId = media.has("idMal") && !media.get("idMal").isJsonNull() ? media.get("idMal").getAsInt() : 0;
                    item.airingAt = time;
                    item.episode = event.get("episode").getAsInt();
                    for (String key : new String[]{"romaji", "english", "native"}) addTitle(item, read(title, key));
                    if (seen.add(id + ":" + item.episode + ":" + time)) week.entries.add(item);
                }
                if (!more) return week;
                if (rows.isEmpty()) throw new IOException("Paginación del calendario incompleta");
            } catch (IOException error) { throw error; }
            catch (RuntimeException invalid) { throw new IOException("Calendario AniList inválido", invalid); }
        }
        throw new IOException("El calendario excede el límite de páginas");
    }

    private static void addTitle(AnimeSchedule item, String title) {
        if (!title.isEmpty() && !item.titles.contains(title)) item.titles.add(title);
    }

    private static String read(JsonObject object, String key) {
        return object != null && object.has(key) && !object.get(key).isJsonNull()
                ? object.get(key).getAsString().trim() : "";
    }
}
