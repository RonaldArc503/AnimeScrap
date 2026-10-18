package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import com.example.anime.network.AniListDiscoveryClient;
import org.junit.Test;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.*;

public class HomeDiscoveryRepositoryTest {
    private static final class Source implements HomeDiscoveryRepository.Source {
        final List<String> calls = new ArrayList<>();
        List<String> titles = Arrays.asList("anime");
        boolean fail, more = true;
        AniListDiscoveryClient.TitlesPage result(String call) throws Exception {
            calls.add(call);
            if (fail) throw new SocketTimeoutException("provider unreachable");
            return new AniListDiscoveryClient.TitlesPage(titles, more);
        }
        @Override public AniListDiscoveryClient.TitlesPage popular(int page, int limit) throws Exception {
            return result("popular:" + page + ":" + limit);
        }
        @Override public AniListDiscoveryClient.TitlesPage currentSeason(int limit) throws Exception {
            return result("now:" + limit);
        }
        @Override public AniListDiscoveryClient.TitlesPage season(int year, String season, int limit) throws Exception {
            return result("season:" + year + ":" + season + ":" + limit);
        }
    }
    private static final class Store implements HomeDiscoveryRepository.Store {
        final Map<String, HomeDiscoveryRepository.CachedPage> entries = new HashMap<>();
        HomeDiscoveryRepository.CachedPage legacy;
        int writes;
        boolean failWrite;
        @Override public HomeDiscoveryRepository.CachedPage read(String key) { return entries.get(key); }
        @Override public void write(String key, HomeDiscoveryRepository.Page page) {
            if (failWrite) throw new IllegalStateException("disk unavailable");
            writes++;
            entries.put(key, new HomeDiscoveryRepository.CachedPage(page, true));
        }
        @Override public HomeDiscoveryRepository.CachedPage legacyPopular() { return legacy; }
        @Override public void clear() { entries.clear(); }
    }
    private static final class Setup {
        final Source jikan = new Source(), anilist = new Source();
        final Store store = new Store();
        final List<String> failures = new ArrayList<>();
        final HomeDiscoveryRepository repository = new HomeDiscoveryRepository(store, jikan, anilist,
                (titles, limit) -> {
                    List<AnimeItem> items = new ArrayList<>();
                    for (String title : titles) items.add(item(title));
                    return items;
                }, (name, error) -> failures.add(name));
    }
    private static AnimeItem item(String title) {
        return new AnimeItem(title, "", "https://img.test/" + title, "https://anime.test/" + title, 0);
    }

    @Test public void primaryPopularUsesJikanOnlyAndReturnsMetadata() throws Exception {
        Setup s = new Setup();
        HomeDiscoveryRepository.Page page = s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        assertEquals(HomeDiscoveryRepository.Provider.JIKAN, page.provider);
        assertTrue(page.hasMore);
        assertEquals("", page.notice);
        assertEquals(Arrays.asList("popular:1:25"), s.jikan.calls);
        assertTrue(s.anilist.calls.isEmpty());
        assertEquals(1, s.store.writes);
    }

    @Test public void cacheWriteFailureDoesNotReplaceAValidProviderResult() throws Exception {
        Setup s = new Setup();
        s.store.failWrite = true;
        HomeDiscoveryRepository.Page page = s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        assertEquals(HomeDiscoveryRepository.Provider.JIKAN, page.provider);
        assertFalse(page.items.isEmpty());
        assertTrue(s.anilist.calls.isEmpty());
        assertEquals(Arrays.asList("cache"), s.failures);
    }

    @Test public void popularTimeoutActivatesEquivalentAlternativeWithNotice() throws Exception {
        Setup s = new Setup();
        s.jikan.fail = true;
        HomeDiscoveryRepository.Page page = s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        assertEquals(HomeDiscoveryRepository.Provider.ANILIST, page.provider);
        assertTrue(page.notice.contains("AniList"));
        assertEquals(Arrays.asList("popular:1:25"), s.anilist.calls);
        assertEquals(Arrays.asList("JIKAN"), s.failures);
    }

    @Test public void currentSeasonTimeoutIsCaughtBeforeAlternativeQuery() throws Exception {
        Setup s = new Setup();
        s.jikan.fail = true;
        HomeDiscoveryRepository.Page page = s.repository.loadCurrentSeason(false);
        assertEquals(HomeDiscoveryRepository.Provider.ANILIST, page.provider);
        assertEquals(Arrays.asList("now:16"), s.jikan.calls);
        assertEquals(Arrays.asList("now:16"), s.anilist.calls);
        assertFalse(page.hasMore);
    }

    @Test public void searchedSeasonTimeoutKeepsSpring2024InAlternative() throws Exception {
        Setup s = new Setup();
        s.jikan.fail = true;
        HomeDiscoveryRepository.Page page = s.repository.loadSearchedSeason(false);
        assertEquals(HomeDiscoveryRepository.Provider.ANILIST, page.provider);
        assertEquals(Arrays.asList("season:2024:spring:16"), s.anilist.calls);
    }

    @Test public void bothProvidersFailWithoutOverwritingCache() throws Exception {
        Setup s = new Setup();
        HomeDiscoveryRepository.Page cached = s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        s.jikan.fail = true;
        s.anilist.fail = true;
        assertThrows(IOException.class, () -> s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, true));
        assertSame(cached, s.repository.cachedPopularPage(1, HomeDiscoveryRepository.Provider.AUTO).page);
        assertEquals(1, s.store.writes);
    }

    @Test public void emptyPrimaryResultActivatesAlternativeOnFirstPage() throws Exception {
        Setup s = new Setup();
        s.jikan.titles = new ArrayList<>();
        assertEquals(HomeDiscoveryRepository.Provider.ANILIST,
                s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false).provider);
    }

    @Test public void unresolvedPrimaryTitlesActivateAlternative() throws Exception {
        Setup s = new Setup();
        HomeDiscoveryRepository repository = new HomeDiscoveryRepository(s.store, s.jikan, s.anilist,
                (titles, limit) -> titles.get(0).equals("missing") ? new ArrayList<>() : Arrays.asList(item("valid")),
                (name, error) -> { });
        s.jikan.titles = Arrays.asList("missing");
        assertEquals(HomeDiscoveryRepository.Provider.ANILIST,
                repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false).provider);
    }

    @Test public void freshPopularCacheIsSharedWithSeeMore() throws Exception {
        Setup s = new Setup();
        HomeDiscoveryRepository.Page home = s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        HomeDiscoveryRepository otherScreen = new HomeDiscoveryRepository(s.store, s.jikan, s.anilist,
                (titles, limit) -> { fail("must use cache"); return null; }, (name, error) -> { });
        HomeDiscoveryRepository.Page more = otherScreen.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        assertSame(home, more);
        assertEquals(1, s.jikan.calls.size());
        assertEquals(25, HomeDiscoveryRepository.POPULAR_PAGE_SIZE);
    }

    @Test public void alternativeCacheKeepsItsSourceNotice() throws Exception {
        Setup s = new Setup();
        s.jikan.fail = true;
        HomeDiscoveryRepository.Page page = s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        HomeDiscoveryRepository.CachedPage cached = s.repository.cachedPopularPage(1, HomeDiscoveryRepository.Provider.AUTO);
        assertEquals(page.provider, cached.page.provider);
        assertTrue(cached.page.notice.contains("AniList"));
    }

    @Test public void forcedRefreshDoesNotJustReturnFreshCache() throws Exception {
        Setup s = new Setup();
        s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, true);
        assertEquals(2, s.jikan.calls.size());
    }

    @Test public void staleCacheTriggersNetworkUpdate() throws Exception {
        Setup s = new Setup();
        HomeDiscoveryRepository.Page old = s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        s.store.entries.put(HomeDiscoveryRepository.popularKey(1), new HomeDiscoveryRepository.CachedPage(old, false));
        s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        assertEquals(2, s.jikan.calls.size());
    }

    @Test public void paginationDoesNotSwitchProvidersOnFailure() throws Exception {
        Setup s = new Setup();
        s.anilist.fail = true;
        assertThrows(IOException.class, () -> s.repository.loadPopularPage(2, HomeDiscoveryRepository.Provider.ANILIST, false));
        assertTrue(s.jikan.calls.isEmpty());
        assertEquals(Arrays.asList("popular:2:25"), s.anilist.calls);
    }

    @Test public void incompatibleCachedPageCannotMixRankings() throws Exception {
        Setup s = new Setup();
        s.repository.loadPopularPage(2, HomeDiscoveryRepository.Provider.JIKAN, false);
        s.repository.loadPopularPage(2, HomeDiscoveryRepository.Provider.ANILIST, false);
        assertEquals(Arrays.asList("popular:2:25"), s.anilist.calls);
        assertNull(s.repository.cachedPopularPage(2, HomeDiscoveryRepository.Provider.JIKAN));
    }

    @Test public void subsequentEmptyPageEndsPaginationWithoutSwitchingSource() throws Exception {
        Setup s = new Setup();
        s.anilist.titles = new ArrayList<>();
        HomeDiscoveryRepository.Page page = s.repository.loadPopularPage(2, HomeDiscoveryRepository.Provider.ANILIST, false);
        assertTrue(page.items.isEmpty());
        assertFalse(page.hasMore);
        assertEquals(HomeDiscoveryRepository.Provider.ANILIST, page.provider);
        assertTrue(s.jikan.calls.isEmpty());
    }

    @Test public void firstPageWithNoResultsIsNotSavedAsSuccessfulEmptyCache() {
        Setup s = new Setup();
        s.jikan.titles = new ArrayList<>();
        s.anilist.titles = new ArrayList<>();
        assertThrows(IOException.class, () -> s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false));
        assertEquals(0, s.store.writes);
    }

    @Test public void unknownSourceIsRejectedForLaterPages() {
        Setup s = new Setup();
        assertThrows(IllegalArgumentException.class, () -> s.repository.loadPopularPage(2, HomeDiscoveryRepository.Provider.AUTO, false));
        assertTrue(s.jikan.calls.isEmpty());
    }

    @Test public void legacyHomeItemsArePreviewOnlyAndCannotSuppressRankingFetch() throws Exception {
        Setup s = new Setup();
        s.store.legacy = new HomeDiscoveryRepository.CachedPage(new HomeDiscoveryRepository.Page(
                Arrays.asList(item("old")), HomeDiscoveryRepository.Provider.AUTO, false, "guardado"), false);
        assertEquals("old", s.repository.cachedPopularPage(1, HomeDiscoveryRepository.Provider.AUTO).page.items.get(0).getTitulo());
        s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        assertEquals(1, s.jikan.calls.size());
    }

    @Test public void lastAllowedPageCannotAdvertiseMorePages() throws Exception {
        Setup s = new Setup();
        assertFalse(s.repository.loadPopularPage(20, HomeDiscoveryRepository.Provider.JIKAN, false).hasMore);
        assertThrows(IllegalArgumentException.class, () -> s.repository.loadPopularPage(21, HomeDiscoveryRepository.Provider.JIKAN, false));
    }

    @Test public void currentSeasonUsesCalendarQuarter() {
        assertEquals("winter", HomeDiscoveryRepository.seasonForMonth(1));
        assertEquals("winter", HomeDiscoveryRepository.seasonForMonth(3));
        assertEquals("spring", HomeDiscoveryRepository.seasonForMonth(4));
        assertEquals("summer", HomeDiscoveryRepository.seasonForMonth(7));
        assertEquals("fall", HomeDiscoveryRepository.seasonForMonth(12));
    }

    @Test public void normalizationDeduplicatesAndKeepsPageSizeTwentyFive() {
        List<AnimeItem> source = new ArrayList<>();
        source.add(null);
        for (int i = 0; i < 30; i++) {
            source.add(item("anime" + i));
            source.add(item("anime" + i));
        }
        List<AnimeItem> result = HomeDiscoveryRepository.normalize(source, 25);
        assertEquals(25, result.size());
        assertEquals("anime24", result.get(24).getTitulo());
        assertTrue(result.get(0).isAnime());
    }

    @Test public void cacheClearPreventsReuseOfDiscoveryPages() throws Exception {
        Setup s = new Setup();
        s.repository.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, false);
        s.repository.clearCache();
        assertNull(s.repository.cachedPopularPage(1, HomeDiscoveryRepository.Provider.AUTO));
    }
}
