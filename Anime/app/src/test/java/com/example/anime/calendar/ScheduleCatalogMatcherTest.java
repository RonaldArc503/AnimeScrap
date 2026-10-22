package com.example.anime.calendar;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScheduleCatalogMatcherTest {
    private AnimeSchedule show() {
        AnimeSchedule show = new AnimeSchedule("", "Series 2nd Season", "", "https://anilist.co/anime/123");
        show.titles.add("English Series Season 2");
        return show;
    }

    @Test public void matchesAlternateTitlePunctuationAndSeasonNotation() {
        assertTrue(ScheduleCatalogMatcher.matchesTitle(show(), "English Series: Season 2"));
        assertTrue(ScheduleCatalogMatcher.matchesTitle(show(), "Series Season 2 (Audio Latino)"));
    }

    @Test public void neverMatchesAnotherSeasonOrShortPrefix() {
        assertFalse(ScheduleCatalogMatcher.matchesTitle(show(), "Series"));
        assertFalse(ScheduleCatalogMatcher.matchesTitle(show(), "Series 3rd Season"));
        assertFalse(ScheduleCatalogMatcher.matchesTitle(show(), "English Series Season 2 Part 2"));
    }

    @Test public void refusesAmbiguousProviderResults() {
        assertNull(ScheduleCatalogMatcher.find(show(), Arrays.asList(
                item("Series Season 2", "https://animeav1.com/media/a"),
                item("Series Season 2", "https://animeav1.com/media/b"))));
    }

    @Test public void excludesMetadataUrlsAndMisleadingProviderHosts() {
        assertFalse(ScheduleCatalogMatcher.isProviderUrl("https://anilist.co/anime/123"));
        assertFalse(ScheduleCatalogMatcher.isProviderUrl("https://animeav1.com.evil.test/media/a"));
        assertFalse(ScheduleCatalogMatcher.isProviderUrl("https://evil.test/animeav1.com/a"));
        AnimeItem good = item("Series Season 2", "https://animeav1.com/media/a");
        assertSame(good, ScheduleCatalogMatcher.find(show(), Arrays.asList(
                item("Series", "https://animeav1.com/media/wrong-season"), good)));
    }

    @Test public void multipleCachedEpisodesOfTheSameSeriesAreNotAmbiguous() {
        assertNotNull(ScheduleCatalogMatcher.find(show(), Arrays.asList(
                item("Series Season 2", "https://animeav1.com/media/a/2"),
                item("Series Season 2", "https://animeav1.com/media/a/3"))));
    }

    @Test public void favoriteIndexMatchesAliasesWithoutMarkingOtherSeasons() {
        AnimeSchedule second = show(); second.anilistId = 12;
        AnimeSchedule third = new AnimeSchedule("", "Series Season 3", "", ""); third.anilistId = 13;
        java.util.Set<Integer> ids = ScheduleCatalogMatcher.favoriteIds(
                Arrays.asList(Arrays.asList(second, third), Arrays.asList(second)),
                Arrays.asList(item("English Series Season 2", "https://jkanime.net/series-2/")));
        assertEquals(java.util.Collections.singleton(12), ids);
    }

    @Test public void favoriteIndexRefreshReflectsRemovalAndIgnoresMetadataUrls() {
        AnimeSchedule second = show(); second.anilistId = 12;
        assertTrue(ScheduleCatalogMatcher.favoriteIds(Arrays.asList(Arrays.asList(second)),
                Arrays.asList(item(second.title, "https://anilist.co/anime/12"))).isEmpty());
        assertTrue(ScheduleCatalogMatcher.favoriteIds(Arrays.asList(Arrays.asList(second)),
                java.util.Collections.emptyList()).isEmpty());
    }

    @Test public void favoriteIndexUsesTheVerifiedProviderTitleWithoutPrefixMatching() {
        AnimeSchedule show = new AnimeSchedule("", "Kyouran Reijou Nia Liston", "", ""); show.anilistId = 206949;
        AnimeItem linked = item("Kyouran Reijou Nia Liston: Byoujaku Reijou ni Tensei shita Kamigoroshi no Bujin no Karei Naru Musouroku",
                "https://animeav1.com/media/kyouran-reijou-nia-liston-full-title");
        assertTrue(ScheduleCatalogMatcher.favoriteIds(Arrays.asList(Arrays.asList(show)), Arrays.asList(linked)).isEmpty());
        assertEquals(java.util.Collections.singleton(206949), ScheduleCatalogMatcher.favoriteIds(
                Arrays.asList(Arrays.asList(show)), Arrays.asList(linked), java.util.Collections.singletonMap(206949, linked)));
    }

    private AnimeItem item(String title, String url) {
        AnimeItem item = new AnimeItem(); item.setTitulo(title); item.setDetailUrl(url); return item;
    }
}
