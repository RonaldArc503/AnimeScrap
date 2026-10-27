package com.example.anime.manga.models;

import java.math.BigDecimal;
import java.util.*;

/** Spanish keeps precedence; English contributes missing chapter numbers only. */
public final class MangaEnglishComplement {
    private MangaEnglishComplement() {}
    public static List<MangaChapter> merge(List<MangaChapter> spanish, List<MangaChapter> english) {
        Map<String, MangaChapter> unique = new LinkedHashMap<>();
        List<MangaChapter> unnumbered = new ArrayList<>();
        if (spanish != null) for (MangaChapter chapter : spanish) {
            String number = normalized(chapter.getChapterNumber());
            if (number.isEmpty()) unnumbered.add(chapter); else unique.putIfAbsent(number, chapter);
        }
        Set<String> fullChapters = new HashSet<>(unique.keySet());
        if (english != null) for (MangaChapter chapter : english) {
            String number = normalized(chapter.getChapterNumber());
            if (!number.isEmpty() && !number.contains(".")) fullChapters.add(number);
        }
        if (english != null) for (MangaChapter chapter : english) {
            if (!"en".equalsIgnoreCase(chapter.getTranslatedLanguage())) continue;
            String number = normalized(chapter.getChapterNumber());
            if (number.isEmpty() || unique.containsKey(number)) continue;
            // Some providers split one chapter into .1/.2/... releases alongside a complete edition.
            // Keep explicit extras; do not silently append unlabelled parts of an available full chapter.
            if (number.contains(".")) {
                String parent = new BigDecimal(number).toBigInteger().toString();
                String title = chapter.getTitle().toLowerCase(Locale.ROOT);
                boolean extra = title.matches(".*\\b(?:extra|bonus|special|omake|side story)\\b.*");
                if (fullChapters.contains(parent) && !extra) continue;
            }
            chapter.setFallbackEnglish(true); unique.put(number, chapter);
        }
        List<MangaChapter> result = new ArrayList<>(unique.values());
        result.sort(Comparator.comparing(chapter -> new BigDecimal(normalized(chapter.getChapterNumber()))));
        result.addAll(unnumbered); return result;
    }
    public static String normalized(String number) {
        if (number == null || number.trim().isEmpty()) return "";
        try { return new BigDecimal(number.trim()).stripTrailingZeros().toPlainString(); }
        catch (NumberFormatException ignored) { return ""; }
    }
}
