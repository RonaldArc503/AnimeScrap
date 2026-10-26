package com.example.anime.calendar;

import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeScheduleWeek;
import com.google.gson.Gson;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScheduleSnapshotTest {
    private AnimeScheduleWeek week() {
        AnimeScheduleWeek week = new AnimeScheduleWeek();
        week.zoneId = "America/El_Salvador";
        week.weekStart = Instant.parse("2026-10-19T06:00:00Z").getEpochSecond();
        for (int id = 1; id <= 2; id++) {
            AnimeSchedule item = new AnimeSchedule("", "Anime " + id, "https://images/" + id, "https://anilist.co/anime/" + id);
            item.anilistId = id;
            item.airingAt = week.weekStart + id * 3600;
            item.episode = 2;
            item.titles.add("Title"); item.titles.add("Alternate");
            week.entries.add(item);
        }
        return week;
    }

    @Test public void groupingOrderAndVerificationTimeDoNotInvalidateContent() {
        AnimeScheduleWeek week = week();
        String hash = ScheduleSnapshot.fingerprint(week);
        ScheduleWeek.group(week, ZoneId.of(week.zoneId));
        week.checkedAt = System.currentTimeMillis();
        Collections.reverse(week.entries);
        Collections.reverse(week.entries.get(0).titles);
        assertEquals(hash, ScheduleSnapshot.fingerprint(week));
        assertEquals(hash, ScheduleSnapshot.fingerprint(new Gson().fromJson(new Gson().toJson(week), AnimeScheduleWeek.class)));
    }

    @Test public void scheduleAndPosterChangesInvalidateContent() {
        AnimeScheduleWeek week = week();
        String original = ScheduleSnapshot.fingerprint(week);
        week.entries.get(0).airingAt++;
        assertNotEquals(original, ScheduleSnapshot.fingerprint(week));
        week = week(); week.entries.get(0).imageUrl += "-v2";
        assertNotEquals(original, ScheduleSnapshot.fingerprint(week));
    }

    @Test public void validEmptyWeekIsPreserved() {
        AnimeScheduleWeek week = week(); week.entries.clear();
        ScheduleSnapshot.validate(week);
        assertEquals(64, ScheduleSnapshot.fingerprint(week).length());
    }

    @Test(expected = IllegalArgumentException.class) public void rejectsOutOfWeekEntry() {
        AnimeScheduleWeek week = week(); week.entries.get(0).airingAt = week.weekStart - 1;
        ScheduleSnapshot.validate(week);
    }

    @Test(expected = IllegalArgumentException.class) public void rejectsPartialEntry() {
        AnimeScheduleWeek week = week(); week.entries.get(0).title = "";
        ScheduleSnapshot.validate(week);
    }

    @Test public void timezoneDocumentsDoNotCollide() {
        assertEquals(ScheduleSnapshot.documentId(ZoneId.of("America/El_Salvador")),
                ScheduleSnapshot.documentId(ZoneId.of("America/El_Salvador")));
        assertNotEquals(ScheduleSnapshot.documentId(ZoneId.of("America/El_Salvador")),
                ScheduleSnapshot.documentId(ZoneId.of("Asia/Tokyo")));
    }
}
