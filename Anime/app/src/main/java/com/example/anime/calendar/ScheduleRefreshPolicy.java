package com.example.anime.calendar;

import java.util.Calendar;

/** Request budget shared by calendar UI and broadcast-day lookup. */
public final class ScheduleRefreshPolicy {
    public static final long REFRESH_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000;
    public static final long REMOTE_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000;
    public static final long FAILURE_BACKOFF_MS = 15L * 60 * 1000;
    public static final long CHANGE_COOLDOWN_MS = 6L * 60 * 60 * 1000;

    private ScheduleRefreshPolicy() { }

    public static boolean shouldCheckRemote(long now, long lastCheck) {
        return lastCheck <= 0 || lastCheck > now || now - lastCheck >= REMOTE_CHECK_INTERVAL_MS;
    }

    public static boolean connectionChangedAfterFailure(long lastAttempt, long cachedAt,
                                                        String previousRoute, String currentRoute) {
        return lastAttempt > cachedAt && currentRoute != null && !currentRoute.isEmpty()
                && !currentRoute.equals(previousRoute);
    }

    public static boolean shouldRefresh(long now, long cachedAt, long lastAttempt,
                                        long changedAt, boolean hasData) {
        return shouldRefresh(now, cachedAt, lastAttempt, changedAt, hasData, true);
    }

    public static boolean shouldRefresh(long now, long cachedAt, long lastAttempt,
                                        long changedAt, boolean hasData, boolean currentWeekAndZone) {
        if (lastAttempt > cachedAt && now >= lastAttempt && now - lastAttempt < FAILURE_BACKOFF_MS) return false;
        if (!currentWeekAndZone) return true;
        if (!hasData || cachedAt <= 0 || cachedAt > now) return true;
        if (now - cachedAt >= REFRESH_INTERVAL_MS) return true;
        // A known broadcast-day change or a new anime season may bypass the normal TTL.
        return now - cachedAt >= CHANGE_COOLDOWN_MS
                && (changedAt > cachedAt || season(now) != season(cachedAt));
    }

    private static int season(long time) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(time);
        return calendar.get(Calendar.YEAR) * 4 + calendar.get(Calendar.MONTH) / 3;
    }
}
