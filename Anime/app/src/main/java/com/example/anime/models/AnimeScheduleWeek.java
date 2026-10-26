package com.example.anime.models;

import java.util.ArrayList;
import java.util.List;

/** Last complete AniList response, including the timezone used for its week boundaries. */
public class AnimeScheduleWeek {
    public long weekStart;
    public String zoneId;
    // Source verification time, preserved when copying a shared snapshot to Room.
    public long checkedAt;
    public List<AnimeSchedule> entries = new ArrayList<>();
}
