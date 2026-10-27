package com.example.anime.manga.models;

/** Chapter numbers identify equivalent progress when an external edition changes its IDs. */
public final class ChapterNumbers {
    private ChapterNumbers() {}
    public static boolean same(String first, String second) {
        if (first == null || second == null || first.trim().isEmpty() || second.trim().isEmpty()) return false;
        try { return new java.math.BigDecimal(first.trim()).compareTo(new java.math.BigDecimal(second.trim())) == 0; }
        catch (NumberFormatException ignored) { return first.trim().equalsIgnoreCase(second.trim()); }
    }
}
