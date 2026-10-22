package com.example.anime.network;

import com.example.anime.calendar.ScheduleWeek;
import com.example.anime.models.AnimeScheduleWeek;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class AniListScheduleClientTest {
    private final ZoneId zone = ZoneId.of("America/El_Salvador");
    private final long now = Instant.parse("2026-10-22T15:00:00Z").toEpochMilli();

    @Test public void fetchesAllPagesAndKeepsEpisodeIdentityAndAliases() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AnimeScheduleWeek week = AniListScheduleClient.fetchWeek(now, zone, (page, from, to) -> {
            calls.incrementAndGet(); return page(page == 1, row(page, from + page * 3600, false));
        });
        assertEquals(2, calls.get()); assertEquals(2, week.entries.size());
        assertEquals(2, week.entries.get(1).anilistId);
        assertEquals(42, week.entries.get(0).malId);
        assertTrue(week.entries.get(0).titles.contains("English 1"));
        assertEquals("https://anilist.co/anime/1", week.entries.get(0).detailUrl);
    }

    @Test public void secondPageFailureNeverReturnsAPartialWeek() {
        assertThrows(IOException.class, () -> AniListScheduleClient.fetchWeek(now, zone, (page, from, to) -> {
            if (page > 1) throw new IOException("offline");
            return page(true, row(1, from + 3600, false));
        }));
    }

    @Test public void filtersAdultContentOutsideDatesAndRepeatedEvents() throws Exception {
        AnimeScheduleWeek week = AniListScheduleClient.fetchWeek(now, zone, (page, from, to) -> page(false,
                row(1, from, false), row(1, from, false), row(2, to, false), row(3, from - 1, false), row(4, from + 1, true)));
        assertEquals(1, week.entries.size());
        assertEquals(ScheduleWeek.start(now, zone), week.entries.get(0).airingAt);
    }

    @Test public void validEmptyWeekIsDifferentFromAnApiError() throws Exception {
        assertTrue(AniListScheduleClient.fetchWeek(now, zone, (p, f, t) -> page(false)).entries.isEmpty());
        assertThrows(IOException.class, () -> AniListScheduleClient.fetchWeek(now, zone,
                (p, f, t) -> "{\"errors\":[{\"message\":\"unavailable\"}],\"data\":null}"));
        assertThrows(IOException.class, () -> AniListScheduleClient.fetchWeek(now, zone, (p, f, t) -> "<html>blocked</html>"));
        assertThrows(IOException.class, () -> AniListScheduleClient.fetchWeek(now, zone, (p, f, t) -> page(true)));
    }

    @Test public void boundsIncludeMondayMidnightAndExcludeNextMonday() {
        long start = ScheduleWeek.start(now, zone), end = ScheduleWeek.end(start, zone);
        JsonObject variables = AniListScheduleClient.payload(2, start, end).getAsJsonObject("variables");
        assertEquals(start - 1, variables.get("from").getAsLong());
        assertEquals(end, variables.get("to").getAsLong());
        assertEquals(2, variables.get("page").getAsInt());
    }

    private String page(boolean more, JsonObject... entries) {
        JsonObject info = new JsonObject(); info.addProperty("hasNextPage", more);
        JsonObject page = new JsonObject(); page.add("pageInfo", info);
        JsonArray rows = new JsonArray(); for (JsonObject row : entries) rows.add(row);
        page.add("airingSchedules", rows);
        JsonObject data = new JsonObject(); data.add("Page", page);
        JsonObject root = new JsonObject(); root.add("data", data); return root.toString();
    }

    private JsonObject row(int id, long at, boolean adult) {
        JsonObject title = new JsonObject(); title.addProperty("romaji", "Title " + id); title.addProperty("english", "English " + id);
        JsonObject media = new JsonObject(); media.addProperty("id", id); media.addProperty("idMal", 42);
        media.addProperty("isAdult", adult); media.add("title", title);
        JsonObject event = new JsonObject(); event.addProperty("airingAt", at); event.addProperty("episode", 3);
        event.add("media", media); return event;
    }
}
