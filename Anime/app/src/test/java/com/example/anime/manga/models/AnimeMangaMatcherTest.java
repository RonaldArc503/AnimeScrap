package com.example.anime.manga.models;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

public class AnimeMangaMatcherTest {
    private MangaItem manga(String id, String title) {
        return new MangaItem(id, title, "", "");
    }

    @Test public void blackCloverExactMatchOpensOriginalAmongSpinoffs() {
        MangaItem original = manga("onf_1", "Black Clover");
        assertSame(original, AnimeMangaMatcher.findUnambiguousMatch("Black Clover",
                Arrays.asList(manga("onf_2", "Black Clover: Quartet Knights"), original)));
    }

    @Test public void partialResultNeverOpensAutomaticallyEvenWhenAlone() {
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("Black Clover",
                Collections.singletonList(manga("onf_2", "Black Clover: Quartet Knights"))));
    }

    @Test public void differentIdsWithSameTitleRequireChoice() {
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("Black Clover",
                Arrays.asList(manga("onf_1", "Black Clover"), manga("onf_2", "Black Clover"))));
    }

    @Test public void duplicateRowsOfSameMangaAreNotAmbiguous() {
        assertNotNull(AnimeMangaMatcher.findUnambiguousMatch("Black Clover",
                Arrays.asList(manga("onf_1", "Black Clover"), manga("onf_1", "Black Clover"))));
    }

    @Test public void normalizesAccentsCaseAndPunctuation() {
        assertEquals("bleach sennen kessen hen", AnimeMangaMatcher.normalize(" BLEACH: Sennen—Késsen-hen! "));
    }

    @Test public void stripsOnlyTrailingAudioLabels() {
        assertEquals("Black Clover", AnimeMangaMatcher.searchTitle("Black Clover (Latino)"));
        assertEquals("Black Clover", AnimeMangaMatcher.searchTitle("Black Clover[Latino]"));
        assertEquals("Black Clover", AnimeMangaMatcher.searchTitle("Black Clover - Español Latino"));
        assertEquals("Black Clover", AnimeMangaMatcher.searchTitle("Black Clover Sub Español"));
        assertEquals("Black Clover", AnimeMangaMatcher.searchTitle("Black Clover Doblado al Español"));
    }

    @Test public void seasonAndAudioCanResolveToBaseManga() {
        MangaItem original = manga("lat_1", "Black Clover");
        assertSame(original, AnimeMangaMatcher.findUnambiguousMatch("Black Clover Season 2 (Latino)",
                Collections.singletonList(original)));
    }

    @Test public void explicitSeasonFormatsHaveSameSearchTitle() {
        for (String title : Arrays.asList("Black Clover Season 2", "Black Clover 2nd Season",
                "Black Clover - Temporada 2", "Black Clover (Season 2)", "Black Clover S2")) {
            assertEquals(title, "Black Clover", AnimeMangaMatcher.searchTitle(title));
        }
    }

    @Test public void bareNumbersAndRomanNumeralsArePreserved() {
        assertEquals("Lupin III", AnimeMangaMatcher.searchTitle("Lupin III"));
        assertEquals("86", AnimeMangaMatcher.searchTitle("86"));
        assertEquals("Mob Psycho 100", AnimeMangaMatcher.searchTitle("Mob Psycho 100"));
        assertEquals("Tokyo Ghoul 2", AnimeMangaMatcher.searchTitle("Tokyo Ghoul 2"));
    }

    @Test public void labelsNeedBoundaryInsteadOfTruncatingWords() {
        assertEquals("Chaos2", AnimeMangaMatcher.searchTitle("Chaos2"));
        assertEquals("Superlatino", AnimeMangaMatcher.searchTitle("Superlatino"));
        assertEquals("Latino", AnimeMangaMatcher.searchTitle("Latino"));
    }

    @Test public void subtitlesArePreservedAndDoNotMatchUnrelatedBaseTitle() {
        assertEquals("Naruto Shippuden", AnimeMangaMatcher.searchTitle("Naruto Shippuden"));
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("Naruto Shippuden",
                Collections.singletonList(manga("onf_1", "Naruto"))));
    }

    @Test public void sequelAndBaseBothExactRequireChoice() {
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("Example Season 2",
                Arrays.asList(manga("onf_1", "Example"), manga("onf_2", "Example Season 2"))));
    }

    @Test public void translatedTitleRequiresChoice() {
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("Shingeki no Kyojin",
                Collections.singletonList(manga("onf_1", "Attack on Titan"))));
    }

    @Test public void invalidResultsAreIgnored() {
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("Black Clover",
                Arrays.asList(null, manga(null, "Black Clover"), manga(" ", "Black Clover"))));
    }

    @Test public void nullAndEmptyInputsDoNotMatch() {
        assertEquals("", AnimeMangaMatcher.searchTitle(null));
        assertNull(AnimeMangaMatcher.findUnambiguousMatch(null, Collections.singletonList(manga("1", ""))));
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("---", Collections.singletonList(manga("1", "---"))));
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("Black Clover", null));
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("Black Clover", Collections.emptyList()));
    }

    @Test public void nonLatinTitlesRemainDistinct() {
        assertNotEquals(AnimeMangaMatcher.normalize("進撃の巨人"), AnimeMangaMatcher.normalize("ブラッククローバー"));
        assertNull(AnimeMangaMatcher.findUnambiguousMatch("進撃の巨人",
                Collections.singletonList(manga("1", "ブラッククローバー"))));
    }

    @Test public void associationKeysShareAudioVariantsButKeepSeasonsSeparate() {
        assertEquals(AnimeMangaMatcher.normalize("Black Clover"), AnimeMangaMatcher.normalize("Black Clover (Latino)"));
        assertNotEquals(AnimeMangaMatcher.normalize("Example"), AnimeMangaMatcher.normalize("Example Season 2"));
    }
}
