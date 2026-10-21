package com.example.anime.calendar;

import java.util.Calendar;

/** Request budget shared by calendar UI and broadcast-day lookup. */
public final class ScheduleRefreshPolicy {
    public static final long REFRESH_INTERVAL_MS = 56L * 60 * 60 * 1000;
    public static final long FAILURE_BACKOFF_MS = 15L * 60 * 1000;
    public static final long CHANGE_COOLDOWN_MS = 6L * 60 * 60 * 1000;

    private ScheduleRefreshPolicy() { }

    public static boolean shouldRefresh(long now, long cachedAt, long lastAttempt,
                                        long changedAt, boolean hasData) {
        long backoff = hasData ? CHANGE_COOLDOWN_MS : FAILURE_BACKOFF_MS;
        if (lastAttempt > 0 && now >= lastAttempt && now - lastAttempt < backoff) return false;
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
