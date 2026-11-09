package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import static com.example.anime.home.HomeSectionsTestSupport.*;
import static org.junit.Assert.*;

public class HomeSectionsRepositoryTest {
    @Test public void legacyDiscoveryCacheWithoutSourceMetadataIsShownButRevalidated() {
        Fixture f = new Fixture();
        f.disk.entries.put(f.popular.cacheKey,
                new HomeSectionsRepository.Entry(Arrays.asList(item("old")), NOW, null));
        HomeSectionsRepository.CachedResult cached = f.repository.readCache(f.popular, false, true);
        assertFalse(cached.fresh);
        assertEquals("old", cached.items.get(0).getTitulo());
    }

    @Test public void alternativeNoticeSurvivesMemoryAndDiskCache() {
        Fixture f = new Fixture();
        f.repository.saveFresh(f.popular, new HomeSectionsRepository.Result(
                Arrays.asList(item("alternative")), "Fuente alternativa: Kitsu."));
        assertTrue(f.repository.readCache(f.popular, false, true).notice.contains("Kitsu"));
        HomeSectionsRepository recreated = new HomeSectionsRepository(f.disk,
                new HomeSectionsRepository.MemoryCache(), f.sources, f.clock::get);
        assertTrue(recreated.readCache(f.popular, false, true).notice.contains("Kitsu"));
        assertTrue(recreated.readCache(f.popular, false, true).fresh);
    }

    @Test public void retiredJikanSectionCacheRemainsVisibleButMustRefresh() {
        Fixture f = new Fixture();
        f.disk.entries.put(f.popular.cacheKey, new HomeSectionsRepository.Entry(
                Arrays.asList(item("old")), NOW, "Fuente alternativa: Jikan."));
        HomeSectionsRepository.CachedResult cached = f.repository.readCache(f.popular, false, true);
        assertFalse(cached.fresh);
        assertEquals("old", cached.items.get(0).getTitulo());
        assertFalse(f.repository.readCache(f.popular, false, true).fresh);
    }

    @Test public void emptyUpdateDoesNotOverwritePreviouslyStoredData() {
        Fixture f = new Fixture();
        f.repository.saveFresh(f.popular, Arrays.asList(item("keep")));
        f.repository.saveFresh(f.popular, new ArrayList<>());
        assertEquals("keep", f.repository.readCache(f.popular, false, true).items.get(0).getTitulo());
        assertEquals(1, f.disk.writes);
    }

    @Test public void sectionColorsRemainUnchanged() {
        List<HomeSectionsRepository.Section> sections = HomeSectionsRepository.activeSections();
        assertEquals(0xFFFF9800, sections.get(0).accentColor);
        assertEquals(0xFFAB87FF, sections.get(1).accentColor);
        assertEquals(0xFF00ACC1, sections.get(2).accentColor);
        assertEquals(0xFF26A69A, sections.get(3).accentColor);
        assertEquals(0xFFEF5350, sections.get(7).accentColor);
        for (int i = 8; i < sections.size(); i++) assertEquals(0xFF4CAF50, sections.get(i).accentColor);
    }

    @Test public void genreResultsDoNotAcquireDynamicModuleFiltering() throws Exception {
        Fixture f = new Fixture();
        AnimeItem first = item("same");
        AnimeItem second = item("same");
        f.sources.items = Arrays.asList(first, second);
        assertEquals(2, f.repository.fetchFresh(f.sections.get(8)).size());
    }

    @Test public void activeDefinitionsKeepOrderTitlesAndGenres() {
        List<HomeSectionsRepository.Section> sections = HomeSectionsRepository.activeSections();
        List<String> titles = new ArrayList<>();
        for (HomeSectionsRepository.Section section : sections) titles.add(section.title);
        assertEquals(Arrays.asList("Lo mas popular", "Doblajes", "Nuestras recomendaciones", "Animes de Temporada",
                "Películas", "Especiales", "ONAs", "Lo que muchos buscan", "Romance", "Acción", "Aventura", "Comedia", "Fantasía", "Drama"), titles);
        List<String> slugs = new ArrayList<>();
        for (int i = 8; i < sections.size(); i++) {
            assertEquals(HomeSectionsRepository.Kind.AV1_GENRE, sections.get(i).kind);
            slugs.add(sections.get(i).genreSlug);
        }
        assertEquals(Arrays.asList("romance", "accion", "aventura", "comedia", "fantasia", "drama"), slugs);
    }

    @Test public void cacheKeysTtlsAndNavigationRemainCompatible() {
        List<HomeSectionsRepository.Section> sections = HomeSectionsRepository.activeSections();
        assertEquals("home:popular", sections.get(0).cacheKey);
        assertEquals("home:dubbed_v1", sections.get(1).cacheKey);
        assertEquals("home:recommendations", sections.get(2).cacheKey);
        assertEquals("home:season_now", sections.get(3).cacheKey);
        assertEquals("home:season_spring_2024", sections.get(7).cacheKey);
        assertEquals(2 * 60 * 60 * 1000L, sections.get(0).ttlMs);
        assertEquals(DubbedCatalogRepository.MIN_REFRESH_MS, sections.get(1).ttlMs);
        assertEquals(45 * 60 * 1000L, sections.get(2).ttlMs);
        assertEquals("home_popular", sections.get(0).moduleType);
        assertEquals("home_dubbed", sections.get(1).moduleType);
        assertEquals("home_recommendations", sections.get(2).moduleType);
        assertFalse(sections.get(3).hasSeeMore());
        assertFalse(sections.get(7).hasSeeMore());
        for (int i = 8; i < sections.size(); i++) {
            assertEquals("animeav1:" + sections.get(i).genreSlug, sections.get(i).cacheKey);
            assertEquals(6 * 60 * 60 * 1000L, sections.get(i).ttlMs);
            assertTrue(sections.get(i).hasSeeMore());
        }
    }

    @Test public void sectionsHaveUniqueKeysAndIndependentLists() {
        List<HomeSectionsRepository.Section> first = HomeSectionsRepository.activeSections();
        HashSet<String> keys = new HashSet<>();
        for (HomeSectionsRepository.Section section : first) assertTrue(keys.add(section.cacheKey));
        first.clear();
        assertEquals(14, HomeSectionsRepository.activeSections().size());
    }

    @Test public void categoriesHaveSeparateFiltersCachesAndSeeMore() throws Exception {
        Fixture f = new Fixture();
        String[] slugs = {"pelicula", "especial", "ona"};
        for (int i = 0; i < slugs.length; i++) {
            HomeSectionsRepository.Section section = f.sections.get(4 + i);
            assertEquals(HomeSectionsRepository.Kind.AV1_CATEGORY, section.kind);
            assertEquals(slugs[i], section.categorySlug);
            assertNull(section.genreSlug);
            assertNull(section.moduleType);
            assertTrue(section.hasSeeMore());
            assertEquals("animeav1:category:" + slugs[i], section.cacheKey);
            assertEquals(6 * 60 * 60 * 1000L, section.ttlMs);
            f.sources.items.clear();
            f.sources.items.add(item(slugs[i]));
            f.repository.saveFresh(section, f.repository.fetchFresh(section));
        }
        assertEquals(Arrays.asList("category:pelicula", "category:especial", "category:ona"), f.sources.calls);
        for (int i = 0; i < slugs.length; i++) {
            HomeSectionsRepository.CachedResult cached = f.repository.readCache(f.sections.get(4 + i), false, true);
            assertTrue(cached.fresh);
            assertEquals(slugs[i], cached.items.get(0).getTitulo());
            assertEquals("animeav1", cached.items.get(0).getFuente());
        }
    }

    @Test public void inactiveV1ConfigurationIsNotScheduled() {
        List<HomeSectionsRepository.Section> inactive = HomeSectionsRepository.inactiveV1Sections();
        assertEquals(6, inactive.size());
        assertEquals("animev1:3", inactive.get(0).cacheKey);
        assertEquals("1", inactive.get(1).genreSlug);
        for (HomeSectionsRepository.Section section : HomeSectionsRepository.activeSections()) {
            assertNotEquals(HomeSectionsRepository.Kind.V1_GENRE, section.kind);
        }
    }

    @Test public void emptyCacheRequestsNetwork() {
        Fixture f = new Fixture();
        assertNull(f.repository.readCache(f.popular, false, true));
        assertEquals(1, f.disk.reads);
    }

    @Test public void freshMemoryAvoidsDiskAndSources() {
        Fixture f = new Fixture();
        f.repository.saveFresh(f.popular, Arrays.asList(item("cached")));
        HomeSectionsRepository.CachedResult cached = f.repository.readCache(f.popular, false, true);
        assertTrue(cached.fresh);
        assertEquals("cached", cached.items.get(0).getTitulo());
        assertEquals(0, f.disk.reads);
        assertTrue(f.sources.calls.isEmpty());
    }

    @Test public void ttlBoundaryIsInclusive() {
        Fixture f = new Fixture();
        f.memory.put(f.popular.cacheKey, Arrays.asList(item("boundary")), NOW - f.popular.ttlMs);
        assertTrue(f.repository.readCache(f.popular, false, true).fresh);
        f.clock.incrementAndGet();
        assertFalse(f.repository.readCache(f.popular, false, true).fresh);
    }

    @Test public void staleMemoryCanBeShownWhileRevalidating() {
        Fixture f = new Fixture();
        f.memory.put(f.popular.cacheKey, Arrays.asList(item("stale")), NOW - f.popular.ttlMs - 1L);
        HomeSectionsRepository.CachedResult cached = f.repository.readCache(f.popular, false, true);
        assertFalse(cached.fresh);
        assertEquals("stale", cached.items.get(0).getTitulo());
        assertEquals(0, f.disk.reads);
    }

    @Test public void callersCanRejectStaleCache() {
        Fixture f = new Fixture();
        f.memory.put(f.popular.cacheKey, Arrays.asList(item("stale")), NOW - f.popular.ttlMs - 1L);
        assertNull(f.repository.readCache(f.popular, false, false));
    }

    @Test public void forceRefreshSkipsMemoryAndDisk() {
        Fixture f = new Fixture();
        f.repository.saveFresh(f.popular, Arrays.asList(item("cached")));
        assertNull(f.repository.readCache(f.popular, true, true));
        assertEquals(0, f.disk.reads);
    }

    @Test public void freshDiskIsPromotedToMemory() {
        Fixture f = new Fixture();
        f.disk.entries.put(f.popular.cacheKey,
                new HomeSectionsRepository.Entry(Arrays.asList(item("disk")), NOW - 100L));
        assertTrue(f.repository.readCache(f.popular, false, true).fresh);
        f.disk.entries.clear();
        assertEquals("disk", f.repository.readCache(f.popular, false, true).items.get(0).getTitulo());
        assertEquals(1, f.disk.reads);
    }

    @Test public void staleDiskUsesSectionTtlAndRemainsVisible() {
        Fixture f = new Fixture();
        f.disk.entries.put(f.popular.cacheKey, new HomeSectionsRepository.Entry(
                Arrays.asList(item("old")), NOW - f.popular.ttlMs - 1L));
        HomeSectionsRepository.CachedResult cached = f.repository.readCache(f.popular, false, true);
        assertFalse(cached.fresh);
        assertEquals("old", cached.items.get(0).getTitulo());
    }

    @Test public void missingDiskTimestampIsStaleOnFirstRead() {
        Fixture f = new Fixture();
        f.disk.entries.put(f.popular.cacheKey,
                new HomeSectionsRepository.Entry(Arrays.asList(item("old")), 0L));
        assertFalse(f.repository.readCache(f.popular, false, true).fresh);
        assertEquals(NOW, f.memory.read(f.popular.cacheKey).savedAt);
    }

    @Test public void memorySnapshotsDoNotShareMutableItems() {
        Fixture f = new Fixture();
        AnimeItem original = item("original");
        f.repository.saveFresh(f.popular, Arrays.asList(original));
        original.setTitulo("changed");
        HomeSectionsRepository.CachedResult cached = f.repository.readCache(f.popular, false, true);
        assertEquals("original", cached.items.get(0).getTitulo());
        cached.items.get(0).setTitulo("also changed");
        cached.items.clear();
        assertEquals("original", f.repository.readCache(f.popular, false, true).items.get(0).getTitulo());
    }

    @Test public void copiesKeepExistingCacheFieldSemantics() {
        AnimeItem original = item("full");
        original.setAnime(true);
        original.setHasLatino(true);
        original.setDublado(true);
        original.setSeasonUrls(Arrays.asList("https://anime.test/season2"));
        AnimeItem copied = HomeSectionsRepository.copyItems(Arrays.asList(null, original)).get(0);
        assertNotSame(original, copied);
        assertEquals("Sinopsis full", copied.getSinopsis());
        assertEquals(2, copied.getDayOfWeek());
        assertTrue(copied.isAnime());
        assertFalse(copied.isHasLatino());
        assertFalse(copied.isDublado());
        assertEquals(original.getSeasonUrls(), copied.getSeasonUrls());
    }

    @Test public void saveUsesIndividualSectionTtls() {
        Fixture f = new Fixture();
        f.cacheAll(Arrays.asList(item("cached")));
        for (HomeSectionsRepository.Section section : f.sections) {
            assertEquals(section.ttlMs, f.disk.ttls.get(section.cacheKey).longValue());
        }
    }

    @Test public void emptyFreshMemoryIsAValidCachedResult() {
        Fixture f = new Fixture();
        f.repository.saveFresh(f.popular, new ArrayList<>());
        HomeSectionsRepository.CachedResult cached = f.repository.readCache(f.popular, false, true);
        assertTrue(cached.fresh);
        assertTrue(cached.items.isEmpty());
    }

    @Test public void emptyDiskDoesNotPreventNetworkRetry() {
        Fixture f = new Fixture();
        f.disk.entries.put(f.popular.cacheKey, new HomeSectionsRepository.Entry(new ArrayList<>(), NOW));
        assertNull(f.repository.readCache(f.popular, false, true));
    }

    @Test public void memoryIsReusableAcrossViewRecreation() {
        Fixture f = new Fixture();
        f.repository.saveFresh(f.popular, Arrays.asList(item("shared")));
        HomeSectionsRepository recreated = new HomeSectionsRepository(f.disk, f.memory, f.sources, f.clock::get);
        assertTrue(recreated.readCache(f.popular, false, true).fresh);
        assertEquals(0, f.disk.reads);
    }

    @Test public void clearOnlyInvalidatesTrackedSectionKeys() {
        Fixture f = new Fixture();
        f.repository.saveFresh(f.popular, Arrays.asList(item("known")));
        f.repository.readCache(f.sections.get(1), false, true);
        f.disk.entries.put("unrelated", new HomeSectionsRepository.Entry(Arrays.asList(item("keep")), NOW));
        f.repository.clearCache();
        assertTrue(f.disk.cleared.contains(f.popular.cacheKey));
        assertTrue(f.disk.cleared.contains(f.sections.get(1).cacheKey));
        assertFalse(f.disk.cleared.contains("unrelated"));
        assertTrue(f.disk.entries.containsKey("unrelated"));
        assertNull(f.memory.read(f.popular.cacheKey));
    }

    @Test public void dynamicModulesRouteToTheSameSources() throws Exception {
        Fixture f = new Fixture();
        for (int i : new int[]{0, 1, 2, 3, 7}) f.repository.fetchFresh(f.sections.get(i));
        assertEquals(Arrays.asList("popular", "dubbed", "recommendations", "current", "searched"), f.sources.calls);
    }

    @Test public void av1GenresKeepTheirSourceAndRemoveDubFlag() throws Exception {
        Fixture f = new Fixture();
        f.sources.items.get(0).setDublado(true);
        AnimeItem loaded = f.repository.fetchFresh(f.sections.get(8)).get(0);
        assertEquals(Arrays.asList("av1:romance"), f.sources.calls);
        assertEquals("animeav1", loaded.getFuente());
        assertFalse(loaded.isDublado());
    }

    @Test public void inactiveV1KeepsOriginalFlagBehavior() throws Exception {
        Fixture f = new Fixture();
        f.sources.items.get(0).setDublado(true);
        AnimeItem loaded = f.repository.fetchFresh(HomeSectionsRepository.inactiveV1Sections().get(0)).get(0);
        assertEquals(Arrays.asList("v1:3"), f.sources.calls);
        assertEquals("animev1", loaded.getFuente());
        assertTrue(loaded.isDublado());
    }

    @Test public void normalizationDropsInvalidAndDuplicateUrlsPreservingOrder() {
        AnimeItem first = item("first");
        AnimeItem duplicate = item("duplicate");
        duplicate.setDetailUrl("  HTTPS://ANIME.TEST/FIRST  ");
        AnimeItem invalidTitle = item("invalid");
        invalidTitle.setTitulo(null);
        AnimeItem invalidUrl = item("invalidUrl");
        invalidUrl.setDetailUrl(" ");
        List<AnimeItem> result = HomeSectionsRepository.normalizeItems(
                Arrays.asList(null, invalidTitle, invalidUrl, first, duplicate, item("last")));
        assertEquals(2, result.size());
        assertEquals("first", result.get(0).getTitulo());
        assertEquals("last", result.get(1).getTitulo());
    }

    @Test public void normalizationCapsAtSixteenWithoutMutatingSource() {
        List<AnimeItem> source = new ArrayList<>();
        for (int i = 0; i < 25; i++) source.add(item("item" + i));
        source.get(0).setFuente("");
        source.get(0).setDublado(true);
        List<AnimeItem> result = HomeSectionsRepository.normalizeItems(source);
        assertEquals(16, result.size());
        assertEquals("item15", result.get(15).getTitulo());
        assertEquals("animeav1", result.get(0).getFuente());
        assertTrue(result.get(0).isAnime());
        assertFalse(result.get(0).isDublado());
        assertTrue(source.get(0).isDublado());
        assertEquals("", source.get(0).getFuente());
    }

    @Test public void nullDynamicResponseNormalizesToEmpty() {
        assertTrue(HomeSectionsRepository.normalizeItems(null).isEmpty());
    }

    @Test public void failuresPropagateToCoordinatorWithoutWritingCache() {
        Fixture f = new Fixture();
        f.sources.fail = true;
        assertThrows(Exception.class, () -> f.repository.fetchFresh(f.popular));
        assertEquals(0, f.disk.writes);
    }
}
