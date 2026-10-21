package com.example.anime.calendar;

import org.junit.Test;
import java.util.Calendar;
import static org.junit.Assert.*;

public class ScheduleRefreshPolicyTest {
    private final long now = date(2026, Calendar.OCTOBER, 21);
    private static final long HOUR = 60L * 60 * 1000;

    @Test public void freshCacheDoesNotRefreshOnRepeatedVisits() {
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - 55 * HOUR, 0, 0, true));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, now - 56 * HOUR, 0, 0, true));
    }
    @Test public void firstLoadAndClockCorrectionCanRefresh() {
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, 0, 0, 0, false));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, now + HOUR, 0, 0, true));
    }
    @Test public void failuresAreThrottledEvenWithoutCache() {
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, 0, now - 1000, 0, false));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, 0,
                now - ScheduleRefreshPolicy.FAILURE_BACKOFF_MS, 0, false));
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - 60 * HOUR, now - HOUR, 0, true));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, now - 60 * HOUR, now - 6 * HOUR, 0, true));
    }
    @Test public void confirmedChangeBypassesTtlWithCooldown() {
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - HOUR, 0, now - 1000, true));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, now - 7 * HOUR, 0, now - HOUR, true));
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - HOUR, 0, now - 2 * HOUR, true));
    }
    @Test public void newSeasonRefreshesBeforeNormalTtl() {
        long october = date(2026, Calendar.OCTOBER, 1) + 7 * HOUR;
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(october, october - 8 * HOUR, 0, 0, true));
    }
    private static long date(int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear(); calendar.set(year, month, day);
        return calendar.getTimeInMillis();
    }
}
