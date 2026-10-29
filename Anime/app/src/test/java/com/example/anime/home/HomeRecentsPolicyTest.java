package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeRecentsPolicyTest {
    private final ZoneId zone = ZoneId.of("America/El_Salvador");
    private final long savedAt = Instant.parse("2026-10-29T18:00:00Z").toEpochMilli();

    @Test public void cacheExpiresAfterTwentyMinutesEvenOnTheSameDay() {
        assertTrue(HomeRecentsPolicy.isFresh(savedAt, savedAt, zone));
        assertTrue(HomeRecentsPolicy.isFresh(savedAt, savedAt + HomeRecentsPolicy.CACHE_TTL_MS - 1, zone));
        assertFalse(HomeRecentsPolicy.isFresh(savedAt, savedAt + HomeRecentsPolicy.CACHE_TTL_MS, zone));
        assertFalse(HomeRecentsPolicy.isFresh(savedAt, savedAt + 86_400_000L, zone));
    }

    @Test public void localMidnightExpiresCacheBeforeTwentyMinutes() {
        long beforeMidnight = Instant.parse("2026-10-30T05:59:00Z").toEpochMilli();
        assertTrue(HomeRecentsPolicy.isFresh(beforeMidnight, beforeMidnight + 30_000L, zone));
        assertFalse(HomeRecentsPolicy.isFresh(beforeMidnight, beforeMidnight + 60_000L, zone));
    }

    @Test public void utcMidnightDoesNotExpireSameLocalDay() {
        long beforeMidnightUtc = Instant.parse("2026-10-29T23:59:00Z").toEpochMilli();
        assertTrue(HomeRecentsPolicy.isFresh(beforeMidnightUtc, beforeMidnightUtc + 60_000L, zone));
    }

    @Test public void missingTimestampAndClockRollbackRequireRefresh() {
        assertFalse(HomeRecentsPolicy.isFresh(0, savedAt, zone));
        assertFalse(HomeRecentsPolicy.isFresh(savedAt, savedAt - 1, zone));
    }

    @Test public void newLeadingEpisodeReturnsTheRowToTheBeginning() {
        AnimeItem old = item("series/1", "1"), latest = item("series/2", "2");
        assertTrue(HomeRecentsPolicy.shouldShowNewest(Arrays.asList(old), Arrays.asList(latest, old)));
        assertTrue(HomeRecentsPolicy.shouldShowNewest(Collections.emptyList(), Arrays.asList(latest)));
    }

    @Test public void episodeNumberChangeAtTheSameUrlAlsoReturnsToTheBeginning() {
        assertTrue(HomeRecentsPolicy.shouldShowNewest(Arrays.asList(item("series", "1")),
                Arrays.asList(item("series", "2"))));
    }

    @Test public void unchangedLeadingEpisodePreservesBrowsingPosition() {
        AnimeItem old = item("series/2", "2"), updated = item("series/2", "2");
        updated.setImagenUrl("new-poster");
        assertFalse(HomeRecentsPolicy.shouldShowNewest(Arrays.asList(old, item("series/1", "1")),
                Arrays.asList(updated)));
        assertFalse(HomeRecentsPolicy.shouldShowNewest(Arrays.asList(old), Collections.emptyList()));
    }

    private AnimeItem item(String url, String episode) {
        return new AnimeItem("Series", episode, "poster", "https://example/" + url, 0);
    }
}
