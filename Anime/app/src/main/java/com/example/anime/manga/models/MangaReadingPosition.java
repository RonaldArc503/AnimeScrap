package com.example.anime.manga.models;

/** Converts a Webtoon viewport anchor to a size-independent position in its image. */
public final class MangaReadingPosition {
    private MangaReadingPosition() {}

    public static double clampOffset(double offset) {
        return Double.isFinite(offset) ? Math.max(0d, Math.min(1d, offset)) : 0d;
    }

    public static double offsetFromTop(int imageTop, int imageHeight, int viewportTop) {
        if (imageHeight <= 0) return 0d;
        return clampOffset(((double) viewportTop - imageTop) / imageHeight);
    }

    public static int scrollOffset(double fraction, int imageHeight) {
        return -(int) Math.round(clampOffset(fraction) * Math.max(0, imageHeight));
    }
}
