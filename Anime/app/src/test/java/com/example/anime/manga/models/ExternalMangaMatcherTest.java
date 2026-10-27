package com.example.anime.manga.models;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class ExternalMangaMatcherTest {
    private MangaItem item(String id, String title) { return new MangaItem(id, title, "", ""); }
    @Test public void unrelatedFirstResultAndSubtitlesAreNeverAutoSelected() {
        assertNull(ExternalMangaMatcher.unambiguous("One Piece", null, Arrays.asList(item("a", "One Piece Academy"), item("b", "Naruto"))));
    }
    @Test public void aliasesAndPunctuationPermitExactMatch() {
        MangaItem expected = item("x", "Frieren: Más allá del viaje");
        assertSame(expected, ExternalMangaMatcher.unambiguous("Sousou no Frieren", Arrays.asList("Frieren mas alla del viaje"), Arrays.asList(expected)));
    }
    @Test public void twoEditionsRequireSelection() {
        assertNull(ExternalMangaMatcher.unambiguous("One Piece", null, Arrays.asList(item("a", "One Piece"), item("b", "One Piece"))));
    }
    @Test public void queriesAreBoundedAndDeduplicateAliases() {
        assertEquals(Arrays.asList("One Piece", "ワンピース", "Other"), ExternalMangaMatcher.queries("One Piece", Arrays.asList("one-piece", "ワンピース", "Other", "Fourth")));
    }
    @Test public void oldChapterNumbersResumeWithoutConfusingDecimals() {
        assertTrue(ChapterNumbers.same("1.00", "1")); assertTrue(ChapterNumbers.same("14.5", "14.50"));
        assertFalse(ChapterNumbers.same("14.5", "145")); assertFalse(ChapterNumbers.same("", ""));
    }
}
