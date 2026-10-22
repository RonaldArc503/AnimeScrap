package com.example.anime.calendar;

import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeScheduleWeek;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

public final class ScheduleWeek {
    public static final String[] DAYS = {"Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"};

    private ScheduleWeek() { }

    public static long start(long nowMs, ZoneId zone) {
        return Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .atStartOfDay(zone).toEpochSecond();
    }

    public static long end(long weekStart, ZoneId zone) {
        return Instant.ofEpochSecond(weekStart).atZone(zone).toLocalDate()
                .plusWeeks(1).atStartOfDay(zone).toEpochSecond();
    }

    public static boolean isCurrent(AnimeScheduleWeek week, long nowMs, ZoneId zone) {
        return week != null && zone.getId().equals(week.zoneId) && week.weekStart == start(nowMs, zone);
    }

    public static Map<String, List<AnimeSchedule>> group(AnimeScheduleWeek week, ZoneId zone) {
        Map<String, List<AnimeSchedule>> days = new LinkedHashMap<>();
        for (String day : DAYS) days.put(day, new ArrayList<>());
        List<AnimeSchedule> sorted = new ArrayList<>(week.entries);
        sorted.sort(Comparator.comparingLong(item -> item.airingAt));
        Set<String> shown = new HashSet<>();
        for (AnimeSchedule item : sorted) {
            if (item == null || item.airingAt <= 0) continue;
            String day = DAYS[Instant.ofEpochSecond(item.airingAt).atZone(zone).getDayOfWeek().getValue() - 1];
            // A batch premiere can contain ten episodes at the same time, but is one anime card.
            String identity = item.anilistId > 0 ? "anilist:" + item.anilistId : item.detailUrl + "|" + item.title;
            if (!shown.add(day + "|" + identity)) continue;
            item.day = day;
            days.get(day).add(item);
        }
        return days;
    }
}
