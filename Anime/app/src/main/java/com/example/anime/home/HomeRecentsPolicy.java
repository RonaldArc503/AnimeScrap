package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

/** Freshness and presentation rules for the latest-episodes row. */
public final class HomeRecentsPolicy {
    static final long CACHE_TTL_MS = 20 * 60 * 1000L;
    public static final long CHECK_INTERVAL_MS = 60_000L;

    private HomeRecentsPolicy() { }

    static boolean isFresh(long savedAt, long now, ZoneId zone) {
        return savedAt > 0 && now >= savedAt && now - savedAt < CACHE_TTL_MS
                && Instant.ofEpochMilli(savedAt).atZone(zone).toLocalDate()
                .equals(Instant.ofEpochMilli(now).atZone(zone).toLocalDate());
    }

    /** A changed poster or tail must not interrupt someone browsing the row. */
    public static boolean shouldShowNewest(List<AnimeItem> current, List<AnimeItem> incoming) {
        if (incoming.isEmpty()) return false;
        if (current.isEmpty()) return true;
        AnimeItem before = current.get(0), after = incoming.get(0);
        return !text(before.getDetailUrl()).equals(text(after.getDetailUrl()))
                || !text(before.getFuente()).equals(text(after.getFuente()))
                || !text(before.getEpisodio()).equals(text(after.getEpisodio()));
    }

    private static String text(String value) { return value == null ? "" : value.trim(); }
}
