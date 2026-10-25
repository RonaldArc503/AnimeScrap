package com.example.anime.ui;

import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class DetailEpisodeRowsTest {
    private Season season(String source, int count) {
        Season season = new Season("Episodios"); List<Episode> episodes = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            Episode episode = new Episode(); episode.setEpisodeNumber(String.valueOf(i)); episode.setDetailUrl(source + "/" + i); episodes.add(episode);
        }
        season.setEpisodes(episodes); return season;
    }
    @Test public void noSeasonsIsEmptyAndEmptySeasonKeepsItsHeaderAndFooterOnly() {
        assertEquals(0, new DetailEpisodeRows(null).rowCount());
        assertEquals(0, new DetailEpisodeRows(Collections.emptyList()).rowCount());
        DetailEpisodeRows rows = new DetailEpisodeRows(Arrays.asList(season("a", 0)));
        assertEquals(2, rows.rowCount()); assertTrue(rows.episodes(0).isEmpty()); assertEquals(-1, rows.jumpTo(0, 1));
    }
    @Test public void catalogsZeroOneTwentyFourTwentyFiveAndTwoHundredTwentyAreBounded() {
        for (int count : new int[]{0, 1, 24, 25, 220}) {
            DetailEpisodeRows rows = new DetailEpisodeRows(Arrays.asList(season("a", count)));
            assertEquals(Math.min(count, 24), rows.episodes(0).size()); assertEquals(Math.min(count, 24) + 2, rows.rowCount());
            rows.selectPage(0, Integer.MAX_VALUE); assertTrue(rows.episodes(0).size() <= 24);
        }
    }
    @Test public void jumpToOneHundredShowsItsRealRowAndCanReturnToFirstEpisode() {
        DetailEpisodeRows rows = new DetailEpisodeRows(Arrays.asList(season("a", 220)));
        assertEquals(4, rows.jumpTo(0, 100)); assertEquals(4, rows.page(0));
        assertEquals("97", rows.episodes(0).get(0).getEpisodeNumber());
        assertTrue(rows.keyAt(4).endsWith("\na/100"));
        assertEquals(1, rows.jumpTo(0, 1)); assertEquals(0, rows.page(0));
    }
    @Test public void invalidJumpDoesNotChangeTheSelectedPage() {
        DetailEpisodeRows rows = new DetailEpisodeRows(Arrays.asList(season("a", 25)));
        rows.selectPage(0, 1); assertEquals(-1, rows.jumpTo(0, 100)); assertEquals(-1, rows.jumpTo(0, 0)); assertEquals(1, rows.page(0));
    }
    @Test public void lastPageOffsetsKeepTheNextSeasonAligned() {
        DetailEpisodeRows rows = new DetailEpisodeRows(Arrays.asList(season("a", 25), season("b", 24)));
        assertEquals(26, rows.headerPosition(1)); rows.selectPage(0, 1);
        assertEquals(3, rows.headerPosition(1)); assertEquals(29, rows.rowCount());
    }
    @Test public void sameNamedSeasonsRestoreByCatalogIdentityAfterReordering() {
        Season a = season("a", 220), b = season("b", 220);
        DetailEpisodeRows rows = new DetailEpisodeRows(Arrays.asList(a, b)); rows.selectPage(0, 4); rows.selectPage(1, 2);
        Map<String,Integer> state = rows.savePages();
        DetailEpisodeRows recreated = new DetailEpisodeRows(Arrays.asList(b, a)); recreated.restorePages(state);
        assertEquals(2, recreated.page(0)); assertEquals(4, recreated.page(1));
    }
    @Test public void episodeAnchorFindsSameUrlAfterAnEarlierSeasonChangesWindowSize() {
        DetailEpisodeRows rows = new DetailEpisodeRows(Arrays.asList(season("a", 25), season("b", 25)));
        String anchor = rows.keyAt(29); assertTrue(anchor.endsWith("\nb/3"));
        rows.selectPage(0, 1); assertEquals(6, rows.positionOf(anchor));
        assertEquals(-1, rows.positionOf("missing"));
    }
    @Test public void inputListChangesCannotMutateThePresentedCatalog() {
        Season a = season("a", 25); DetailEpisodeRows rows = new DetailEpisodeRows(Arrays.asList(a));
        a.getEpisodes().clear(); assertEquals(24, rows.episodes(0).size()); assertEquals(25, rows.catalog(0).size());
    }
    @Test public void restoredPageClampsIfCatalogShrinks() {
        DetailEpisodeRows previous = new DetailEpisodeRows(Arrays.asList(season("a", 220))); previous.selectPage(0, 8);
        DetailEpisodeRows current = new DetailEpisodeRows(Arrays.asList(season("a", 25))); current.restorePages(previous.savePages());
        assertEquals(1, current.page(0)); assertEquals("25", current.episodes(0).get(0).getEpisodeNumber());
    }
    @Test public void contentComparisonDetectsMutationsOfPreviouslySharedEpisodeModels() {
        Season a = season("a", 25); DetailEpisodeRows rows = new DetailEpisodeRows(Arrays.asList(a));
        assertTrue(rows.hasSameCatalog(Arrays.asList(season("a", 25))));
        a.getEpisodes().get(0).setTitle("Nuevo título");
        assertFalse(rows.hasSameCatalog(Arrays.asList(a)));
    }
}
