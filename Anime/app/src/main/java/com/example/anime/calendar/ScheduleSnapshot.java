package com.example.anime.calendar;

import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeScheduleWeek;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stable content identity: grouping into local days and verification time are not changes. */
public final class ScheduleSnapshot {
    private ScheduleSnapshot() { }

    public static String documentId(ZoneId zone) {
        return "calendar_anilist_v1_" + hash(zone.getId());
    }

    public static void validate(AnimeScheduleWeek week) {
        if (week == null || week.weekStart <= 0 || week.zoneId == null || week.entries == null
                || week.entries.size() > 1000) throw new IllegalArgumentException("Invalid calendar snapshot");
        ZoneId zone = ZoneId.of(week.zoneId);
        if (ScheduleWeek.start(week.weekStart * 1000, zone) != week.weekStart)
            throw new IllegalArgumentException("Invalid calendar boundary");
        long end = ScheduleWeek.end(week.weekStart, zone);
        for (AnimeSchedule item : week.entries) {
            if (item == null || item.anilistId <= 0 || item.title == null || item.title.trim().isEmpty()
                    || item.airingAt < week.weekStart || item.airingAt >= end)
                throw new IllegalArgumentException("Invalid calendar entry");
        }
    }

    public static String fingerprint(AnimeScheduleWeek week) {
        validate(week);
        List<AnimeSchedule> sorted = new ArrayList<>(week.entries);
        sorted.sort(Comparator.comparingInt((AnimeSchedule row) -> row.anilistId)
                .thenComparingLong(row -> row.airingAt).thenComparingInt(row -> row.episode));
        JsonObject root = new JsonObject();
        root.addProperty("weekStart", week.weekStart);
        root.addProperty("zoneId", week.zoneId);
        JsonArray rows = new JsonArray();
        for (AnimeSchedule item : sorted) {
            JsonObject row = new JsonObject();
            row.addProperty("id", item.anilistId);
            row.addProperty("mal", item.malId);
            row.addProperty("at", item.airingAt);
            row.addProperty("episode", item.episode);
            row.addProperty("title", item.title);
            row.addProperty("image", item.imageUrl);
            row.addProperty("detail", item.detailUrl);
            JsonArray titles = new JsonArray();
            if (item.titles != null) item.titles.stream().filter(java.util.Objects::nonNull)
                    .distinct().sorted().forEach(titles::add);
            row.add("titles", titles);
            rows.add(row);
        }
        root.add("entries", rows);
        return hash(root.toString());
    }

    public static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            char[] alphabet = "0123456789abcdef".toCharArray();
            char[] hex = new char[digest.length * 2];
            for (int index = 0; index < digest.length; index++) {
                int part = digest[index] & 255;
                hex[index * 2] = alphabet[part >>> 4];
                hex[index * 2 + 1] = alphabet[part & 15];
            }
            return new String(hex);
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
