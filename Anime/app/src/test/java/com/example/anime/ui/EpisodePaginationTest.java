package com.example.anime.ui;

import com.example.anime.models.Episode;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class EpisodePaginationTest {
    @Test public void shortCatalogsRemainOnOnePageAndTwentyFiveCreatesASecond() {
        for (int count : new int[] {1, 12, 24}) {
            EpisodePagination pagination = new EpisodePagination(catalog(count));
            assertEquals(1, pagination.pageCount());
            assertEquals(count, pagination.page(0).size());
        }
        EpisodePagination pagination = new EpisodePagination(catalog(25));
        assertEquals(2, pagination.pageCount());
        assertEquals(24, pagination.page(0).size());
        assertEquals("25", pagination.page(1).get(0).getEpisodeNumber());
        assertEquals(1, pagination.page(1).size());
    }

    @Test public void thousandEpisodeCatalogNeverSubmitsMoreThanTwentyFourAndLosesNothing() {
        List<Episode> catalog = catalog(1000);
        EpisodePagination pagination = new EpisodePagination(catalog);
        assertEquals(42, pagination.pageCount());
        List<Episode> visited = new ArrayList<>();
        for (int page = 0; page < pagination.pageCount(); page++) {
            List<Episode> window = pagination.page(page);
            assertTrue(window.size() <= 24);
            visited.addAll(window);
        }
        assertEquals(catalog, visited);
        assertEquals(16, pagination.page(41).size());
        assertEquals("985", pagination.labelAt(pagination.startIndex(41)));
        assertEquals("1000", pagination.labelAt(pagination.endIndex(41) - 1));
    }

    @Test public void jumpToThousandFindsTheLastPageAndOriginalPlaybackUrl() {
        EpisodePagination pagination = new EpisodePagination(catalog(1000));
        int index = pagination.findEpisodeIndex(1000);
        assertEquals(999, index);
        assertEquals(41, index / EpisodePagination.PAGE_SIZE);
        assertEquals("https://example.com/episode/1000", pagination.page(41).get(15).getDetailUrl());
    }

    @Test public void jumpUsesActualNumbersAcrossGapsAndDifferentOrdering() {
        List<Episode> catalog = catalog(50);
        catalog.remove(9); // Episode 10 is unavailable.
        Collections.reverse(catalog);
        EpisodePagination pagination = new EpisodePagination(catalog);
        assertEquals(-1, pagination.findEpisodeIndex(10));
        assertEquals(0, pagination.findEpisodeIndex(50));
        assertEquals(48, pagination.findEpisodeIndex(1));
        assertEquals("50", pagination.labelAt(0));
    }

    @Test public void specialNumbersArePreservedAndNotConfusedWithWholeEpisodes() {
        Episode special = new Episode("Special", "12.5", "special", null);
        special.setEpisodeNumberInt(12);
        EpisodePagination pagination = new EpisodePagination(Arrays.asList(special));
        assertEquals("12.5", pagination.labelAt(0));
        assertEquals(-1, pagination.findEpisodeIndex(12));
    }

    @Test public void numericFieldWorksWhenTheProviderDoesNotSetTextNumber() {
        Episode episode = new Episode("Episode", null, "real-url", null);
        episode.setEpisodeNumberInt(1000);
        EpisodePagination pagination = new EpisodePagination(Arrays.asList(episode));
        assertEquals(0, pagination.findEpisodeIndex(1000));
        assertEquals("1000", pagination.labelAt(0));
    }

    @Test public void missingNumberIsOnlyAVisualFallbackNotAnInventedJumpTarget() {
        EpisodePagination pagination = new EpisodePagination(Arrays.asList(new Episode()));
        assertEquals("1", pagination.labelAt(0));
        assertEquals(-1, pagination.findEpisodeIndex(1));
        assertEquals(-1, pagination.findEpisodeIndex(0));
        assertEquals(-1, pagination.findEpisodeIndex(-1));
    }

    @Test public void emptyAndNullCatalogsAreSafe() {
        for (List<Episode> catalog : Arrays.asList(Collections.<Episode>emptyList(), null)) {
            EpisodePagination pagination = new EpisodePagination(catalog);
            assertEquals(0, pagination.pageCount());
            assertEquals(0, pagination.clampPage(50));
            assertTrue(pagination.page(50).isEmpty());
            assertEquals(-1, pagination.findEpisodeIndex(1));
        }
    }

    @Test public void savedPageIsClampedAfterCatalogShrinks() {
        EpisodePagination pagination = new EpisodePagination(catalog(25));
        assertEquals(1, pagination.clampPage(41));
        assertEquals(0, pagination.clampPage(-1));
        assertEquals("25", pagination.page(41).get(0).getEpisodeNumber());
    }

    @Test public void pageCopiesCannotModifyTheFullCatalog() {
        List<Episode> catalog = catalog(1000);
        new EpisodePagination(catalog).page(0).clear();
        assertEquals(1000, catalog.size());
    }

    private List<Episode> catalog(int count) {
        List<Episode> episodes = new ArrayList<>();
        for (int number = 1; number <= count; number++) {
            episodes.add(new Episode("Episode " + number, String.valueOf(number),
                    "https://example.com/episode/" + number, null));
        }
        return episodes;
    }
}
