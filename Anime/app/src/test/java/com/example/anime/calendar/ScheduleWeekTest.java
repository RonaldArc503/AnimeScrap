package com.example.anime.calendar;

import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeScheduleWeek;
import com.google.gson.Gson;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScheduleWeekTest {
    private final ZoneId zone = ZoneId.of("America/El_Salvador");

    @Test public void localMondayBoundaryIncludesPreviousUtcDayCorrectly() {
        long now = Instant.parse("2026-10-22T15:00:00Z").toEpochMilli();
        long start = ScheduleWeek.start(now, zone);
        assertEquals(Instant.parse("2026-10-19T06:00:00Z").getEpochSecond(), start);
        assertEquals(Instant.parse("2026-10-26T06:00:00Z").getEpochSecond(), ScheduleWeek.end(start, zone));
    }

    @Test public void convertsSundayAndMondayToThePhonesDayAndSortsEpisodes() {
        AnimeScheduleWeek week = new AnimeScheduleWeek();
        week.entries.add(event("Monday", "2026-10-19T07:00:00Z"));
        week.entries.add(event("Sunday", "2026-10-26T05:30:00Z"));
        week.entries.add(event("Earlier Monday", "2026-10-19T06:01:00Z"));
        Map<String, List<AnimeSchedule>> grouped = ScheduleWeek.group(week, zone);
        assertEquals(7, grouped.size());
        assertEquals("Earlier Monday", grouped.get("Lunes").get(0).title);
        assertEquals("Sunday", grouped.get("Domingo").get(0).title);
        assertTrue(grouped.get("Martes").isEmpty());
    }

    @Test public void daylightSavingWeekIsNotAssumedToBeExactly168Hours() {
        ZoneId ny = ZoneId.of("America/New_York");
        long start = ScheduleWeek.start(Instant.parse("2026-11-01T15:00:00Z").toEpochMilli(), ny);
        assertEquals(169 * 3600L, ScheduleWeek.end(start, ny) - start);
    }

    @Test public void batchReleaseShowsOneAnimePerDayRatherThanOneCardPerEpisode() {
        AnimeScheduleWeek week = new AnimeScheduleWeek();
        for (int episode = 1; episode <= 10; episode++) {
            AnimeSchedule item = event("Cyberpunk: Edgerunners 2", "2026-10-20T14:00:00Z");
            item.anilistId = 195539; item.episode = episode; week.entries.add(item);
        }
        Map<String, List<AnimeSchedule>> grouped = ScheduleWeek.group(week, zone);
        assertEquals(1, grouped.get("Martes").size());
        assertEquals("Cyberpunk: Edgerunners 2", grouped.get("Martes").get(0).title);
        assertEquals(10, week.entries.size()); // Retain the source snapshot without duplicating the UI.
    }

    @Test public void sameAnimeOnAnotherDayAndDifferentSeasonsRemainSeparate() {
        AnimeScheduleWeek week = new AnimeScheduleWeek();
        AnimeSchedule first = event("Series Season 2", "2026-10-20T14:00:00Z"); first.anilistId = 1;
        AnimeSchedule anotherDay = event("Series Season 2", "2026-10-21T14:00:00Z"); anotherDay.anilistId = 1;
        AnimeSchedule anotherSeason = event("Series Season 3", "2026-10-20T14:00:00Z"); anotherSeason.anilistId = 2;
        week.entries.add(first); week.entries.add(anotherDay); week.entries.add(anotherSeason);
        Map<String, List<AnimeSchedule>> grouped = ScheduleWeek.group(week, zone);
        assertEquals(2, grouped.get("Martes").size());
        assertEquals(1, grouped.get("Miércoles").size());
    }

    @Test public void savedWeekRetainsIdentityAndDetectsTimezoneOrWeekChanges() {
        long now = Instant.parse("2026-10-22T15:00:00Z").toEpochMilli();
        AnimeScheduleWeek week = new AnimeScheduleWeek();
        week.weekStart = ScheduleWeek.start(now, zone); week.zoneId = zone.getId();
        AnimeSchedule entry = event("Title season 2", "2026-10-22T15:00:00Z");
        entry.anilistId = 123; entry.malId = 456; entry.episode = 7; entry.titles.add("English season 2");
        week.entries.add(entry);
        AnimeScheduleWeek restored = new Gson().fromJson(new Gson().toJson(week), AnimeScheduleWeek.class);
        assertEquals(123, restored.entries.get(0).anilistId);
        assertEquals(7, restored.entries.get(0).episode);
        assertEquals("English season 2", restored.entries.get(0).titles.get(0));
        assertTrue(ScheduleWeek.isCurrent(restored, now, zone));
        assertFalse(ScheduleWeek.isCurrent(restored, now, ZoneId.of("Asia/Tokyo")));
        assertFalse(ScheduleWeek.isCurrent(restored, now + 7 * 86400000L, zone));
    }

    private AnimeSchedule event(String name, String iso) {
        AnimeSchedule item = new AnimeSchedule("", name, "", "");
        item.airingAt = Instant.parse(iso).getEpochSecond();
        return item;
    }
}
