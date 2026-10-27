package com.example.anime.manga.models;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class MangaEnglishComplementTest {
    private MangaChapter chapter(String number, String language, String title) {
        MangaChapter c = new MangaChapter(); c.setId(language + number); c.setChapterNumber(number);
        c.setTitle(title); c.setTranslatedLanguage(language); return c;
    }
    @Test public void spanishOneToThirtyIsCompletedToSeventySevenInEnglish() {
        List<MangaChapter> es = new ArrayList<>(), en = new ArrayList<>();
        for (int i = 1; i <= 30; i++) es.add(chapter("" + i, "es", "Capítulo " + i));
        for (int i = 1; i <= 77; i++) en.add(chapter("" + i, "en", "Chapter " + i));
        List<MangaChapter> merged = MangaEnglishComplement.merge(es, en);
        assertEquals(77, merged.size());
        for (int i = 0; i < merged.size(); i++) {
            assertEquals("" + (i+1), merged.get(i).getChapterNumber());
            assertEquals(i < 30 ? "es" : "en", merged.get(i).getTranslatedLanguage());
            assertEquals(i >= 30, merged.get(i).isFallbackEnglish());
        }
    }
    @Test public void gapsInSpanishAreFilledWithoutReplacingLaterSpanishChapters() {
        MangaChapter third = chapter("3", "es", "Tercero");
        List<MangaChapter> merged = MangaEnglishComplement.merge(Arrays.asList(chapter("1", "es", ""), third),
                Arrays.asList(chapter("2", "en", ""), chapter("3.00", "en", "")));
        assertEquals(3, merged.size()); assertSame(third, merged.get(2));
    }
    @Test public void fullChapterSupersedesUnlabelledPartsButKeepsExplicitExtras() {
        List<MangaChapter> merged = MangaEnglishComplement.merge(Collections.singletonList(chapter("70", "es", "")),
                Arrays.asList(chapter("70.1", "en", "Chapter 70.1"), chapter("70.5", "en", "Bonus story"), chapter("71.1", "en", "Part one")));
        assertEquals(3, merged.size()); assertEquals("70.5", merged.get(1).getChapterNumber());
        assertEquals("71.1", merged.get(2).getChapterNumber());
    }
    @Test public void laterSpanishTranslationReplacesEnglishWithoutChangingChapterNumber() {
        MangaChapter translated = chapter("31", "es", "Traducido");
        assertSame(translated, MangaEnglishComplement.merge(Collections.singletonList(translated), Collections.singletonList(chapter("31", "en", ""))).get(0));
    }
    @Test public void unrelatedLanguagesAndUnnumberedEnglishDoNotEnterTheList() {
        assertTrue(MangaEnglishComplement.merge(Collections.emptyList(), Arrays.asList(chapter("1", "ja", ""), chapter("", "en", ""))).isEmpty());
    }
}
