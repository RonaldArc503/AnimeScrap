package com.example.anime.calendar;

import org.junit.Test;
import java.util.Calendar;
import static org.junit.Assert.*;

public class ScheduleRefreshPolicyTest {
    private final long now = date(2026, Calendar.OCTOBER, 21);
    private static final long HOUR = 60L * 60 * 1000;

    @Test public void freshCacheDoesNotRefreshOnRepeatedVisits() {
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - 5 * HOUR, 0, 0, true));
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - 6 * HOUR, 0, 0, true));
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - 167 * HOUR, 0, 0, true));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, now - 168 * HOUR, 0, 0, true));
    }
    @Test public void firstLoadAndClockCorrectionCanRefresh() {
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, 0, 0, 0, false));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, now + HOUR, 0, 0, true));
    }
    @Test public void failuresAreThrottledEvenWithoutCache() {
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, 0, now - 1000, 0, false));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, 0,
                now - ScheduleRefreshPolicy.FAILURE_BACKOFF_MS, 0, false));
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - 60 * HOUR, now - 1000, 0, true));
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - 60 * HOUR, now - HOUR, 0, true));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, now - 169 * HOUR, now - HOUR, 0, true));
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
    @Test public void newWeekAndTimezoneBypassFreshCacheButRespectFailureBackoff() {
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, now - HOUR, 0, 0, true, false));
        assertFalse(ScheduleRefreshPolicy.shouldRefresh(now, now - HOUR, now - 1000, 0, true, false));
        assertTrue(ScheduleRefreshPolicy.shouldRefresh(now, now - HOUR,
                now - ScheduleRefreshPolicy.FAILURE_BACKOFF_MS, 0, true, false));
    }
    @Test public void repairedProxyOrNewNetworkCanRetryAFailedRequestImmediately() {
        assertTrue(ScheduleRefreshPolicy.connectionChangedAfterFailure(now, 0, "42|127.0.0.1:9", "42|null"));
        assertTrue(ScheduleRefreshPolicy.connectionChangedAfterFailure(now, 0, "42|null", "43|null"));
        assertTrue(ScheduleRefreshPolicy.connectionChangedAfterFailure(now, 0, "", "43|null"));
    }
    @Test public void sameRouteOfflineAndSuccessfulRefreshDoNotBypassBackoff() {
        assertFalse(ScheduleRefreshPolicy.connectionChangedAfterFailure(now, 0, "42|null", "42|null"));
        assertFalse(ScheduleRefreshPolicy.connectionChangedAfterFailure(now, 0, "42|null", ""));
        assertFalse(ScheduleRefreshPolicy.connectionChangedAfterFailure(now - 1, now, "42|null", "43|null"));
    }
    @Test public void sharedRevisionChecksAreLimitedToOnePerDay() {
        assertTrue(ScheduleRefreshPolicy.shouldCheckRemote(now, 0));
        assertFalse(ScheduleRefreshPolicy.shouldCheckRemote(now, now - 23 * HOUR));
        assertTrue(ScheduleRefreshPolicy.shouldCheckRemote(now, now - 24 * HOUR));
        assertTrue(ScheduleRefreshPolicy.shouldCheckRemote(now, now + HOUR));
    }
    private static long date(int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear(); calendar.set(year, month, day);
        return calendar.getTimeInMillis();
    }
}
