package com.example.anime.calendar;
/** Budget for the estimated retained ARGB posters of a preload batch, not total process memory. */
public final class CalendarPosterPreloadPolicy {
    public static final long BITMAP_BUDGET_BYTES = 4L * 1024 * 1024;
    private CalendarPosterPreloadPolicy() { }
    public static int count(int width, int height) {
        if (width <= 0 || height <= 0) return 0;
        long bytes = (long) width * height * 4;
        return (int) Math.min(12L, BITMAP_BUDGET_BYTES / bytes);
    }
}
