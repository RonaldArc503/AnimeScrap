package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class HomeCarouselRepositoryTest {
    private static final long NOW = 10_000_000L;

    @Test public void renewableSharedPosterDoesNotInvalidateTheOtherCarouselItems() {
        Fixture f = new Fixture();
        AnimeItem renewable = item("Kusuriya");
        renewable.setImagenUrl("");
        renewable.setKitsuAnimeId("50021");
        f.diskItems(true, item("unaffected"), renewable);
        HomeCarouselRepository.CachedResult cached = f.repository.readCache(false);
        assertFalse(cached.shouldRefresh);
        assertEquals(2, cached.items.size());
        assertEquals("50021", cached.items.get(1).getKitsuAnimeId());
        assertEquals(0, f.disk.clears);
    }

    @Test public void oldOneHourCacheWithSmallSourceCoversIsVisibleButRequestsUpgrade() {
        Fixture f = new Fixture();
        AnimeItem small = item("small"); small.setImagenUrl("https://cdn.animeav1.com/covers/4477.jpg");
        f.disk.entry = new HomeCarouselRepository.Entry(Arrays.asList(small), NOW - 61_000, true);
        HomeCarouselRepository.CachedResult result = f.repository.readCache(false);
        assertEquals(1, result.items.size()); assertTrue(result.shouldRefresh);
        assertEquals(0, f.disk.clears);
    }

    @Test public void fallbackMemoryUsesShortRetryAndPreservesThePortrait() {
        Fixture f = new Fixture();
        AnimeItem small = item("small"); small.setImagenUrl("https://cdn.animeav1.com/covers/4477.jpg");
        small.setAnimeBannerUrl("https://cdn.test/banner/4477.jpg");
        f.repository.saveFresh(Arrays.asList(small));
        assertEquals(HomeCarouselRepository.FALLBACK_RETRY_MS, f.disk.ttl);
        assertFalse(f.repository.readCache(false).shouldRefresh);
        HomeCarouselRepository later = new HomeCarouselRepository(f.disk, f.memory, f.sources, () -> NOW + 61_000);
        HomeCarouselRepository.CachedResult stale = later.readCache(false);
        assertTrue(stale.shouldRefresh);
        assertEquals(small.getImagenUrl(), stale.items.get(0).getImagenUrl());
        assertEquals(small.getAnimeBannerUrl(), stale.items.get(0).getAnimeBannerUrl());
    }

    @Test public void legacyWideKitsuImageIsInvalidatedInsteadOfUsedAsPoster() {
        Fixture f = new Fixture();
        AnimeItem invalid = item("banner");
        invalid.setImagenUrl("https://media.kitsu.app/anime/1/cover_image/original.jpg");
        f.diskItems(true, invalid);
        assertTrue(f.repository.readCache(false).shouldRefresh);
        assertEquals(1, f.disk.clears);
    }

    @Test public void cachedCarouselCopiesKeepSeparateDetailPosterAndBanner() {
        Fixture f = new Fixture();
        AnimeItem anime = item("cached");
        anime.setAnimePosterUrl(anime.getImagenUrl());
        anime.setAnimeBannerUrl("https://images.test/banner.jpg");
        f.memory.put(Arrays.asList(anime), NOW);
        AnimeItem restored = f.repository.readCache(false).items.get(0);
        assertEquals(anime.getAnimePosterUrl(), restored.getAnimePosterUrl());
        assertEquals(anime.getAnimeBannerUrl(), restored.getAnimeBannerUrl());
    }

    private static AnimeItem item(String title) {
        AnimeItem item = new AnimeItem(title, "DESTACADO", "https://images.test/" + title + ".jpg",
                "https://anime.test/" + title, 2);
        item.setAnime(true);
        item.setFuente("animeav1");
        item.setSinopsis("Sinopsis " + title);
        return item;
    }

    private static final class Disk implements HomeCarouselRepository.DiskCache {
        HomeCarouselRepository.Entry entry;
        int reads, writes, clears;
        long ttl;

        @Override public HomeCarouselRepository.Entry read() { reads++; return entry; }
        @Override public void write(List<AnimeItem> items, long ttlMs) {
            writes++;
            ttl = ttlMs;
            entry = new HomeCarouselRepository.Entry(new ArrayList<>(items), NOW, true);
        }
        @Override public void clear() { clears++; entry = null; }
    }

    private static final class Sources implements HomeCarouselRepository.Sources {
        final List<String> calls = new ArrayList<>();
        int trending, season, fallback;
        boolean failTrending, failSeason;

        @Override public void appendTrending(List<AnimeItem> items) throws Exception {
            calls.add("trending");
            if (failTrending) throw new Exception("trending unavailable");
            add(items, trending, "t");
        }
        @Override public void appendSeason(List<AnimeItem> items) throws Exception {
            calls.add("season");
            if (failSeason) throw new Exception("season unavailable");
            add(items, season, "s");
        }
        @Override public void appendFallback(List<AnimeItem> items) {
            calls.add("fallback");
            add(items, fallback, "f");
        }
        private void add(List<AnimeItem> items, int count, String prefix) {
            for (int i = 0; i < count; i++) items.add(item(prefix + i));
        }
    }

    private static final class Fixture {
        final Disk disk = new Disk();
        final Sources sources = new Sources();
        final HomeCarouselRepository.MemoryCache memory = new HomeCarouselRepository.MemoryCache();
        final HomeCarouselRepository repository = new HomeCarouselRepository(disk, memory, sources, () -> NOW);

        void diskItems(boolean fresh, AnimeItem... items) {
            disk.entry = new HomeCarouselRepository.Entry(Arrays.asList(items), NOW - 100L, fresh);
        }
    }

    @Test public void freshMemoryAvoidsDiskAndNetwork() {
        Fixture f = new Fixture();
        f.memory.put(Arrays.asList(item("cached")), NOW - 100L);
        HomeCarouselRepository.CachedResult result = f.repository.readCache(false);
        assertFalse(result.shouldRefresh);
        assertEquals("cached", result.items.get(0).getTitulo());
        assertEquals(0, f.disk.reads);
        assertTrue(f.sources.calls.isEmpty());
    }

    @Test public void memoryTtlBoundaryRemainsInclusive() {
        Fixture f = new Fixture();
        f.memory.put(Arrays.asList(item("cached")), NOW - HomeCarouselRepository.CACHE_TTL_MS);
        assertFalse(f.repository.readCache(false).shouldRefresh);
        assertEquals(0, f.disk.reads);
    }

    @Test public void expiredMemoryDoesNotSuppressRefresh() {
        Fixture f = new Fixture();
        f.memory.put(Arrays.asList(item("old")), NOW - HomeCarouselRepository.CACHE_TTL_MS - 1L);
        HomeCarouselRepository.CachedResult result = f.repository.readCache(false);
        assertTrue(result.shouldRefresh);
        assertTrue(result.items.isEmpty());
        assertEquals(1, f.disk.reads);
    }

    @Test public void freshDiskIsPromotedToMemory() {
        Fixture f = new Fixture();
        f.diskItems(true, item("disk"));
        assertFalse(f.repository.readCache(false).shouldRefresh);
        f.disk.entry = null;
        assertEquals("disk", f.repository.readCache(false).items.get(0).getTitulo());
        assertEquals(1, f.disk.reads);
    }

    @Test public void staleDiskIsVisibleWhileRefreshIsRequested() {
        Fixture f = new Fixture();
        f.diskItems(false, item("stale"));
        HomeCarouselRepository.CachedResult result = f.repository.readCache(false);
        assertTrue(result.shouldRefresh);
        assertEquals("stale", result.items.get(0).getTitulo());
    }

    @Test public void diskWithNoTimestampUsesCurrentTimeForMemory() {
        Fixture f = new Fixture();
        f.disk.entry = new HomeCarouselRepository.Entry(Arrays.asList(item("disk")), 0L, false);
        assertTrue(f.repository.readCache(false).shouldRefresh);
        assertEquals(NOW, f.memory.read().savedAtMs);
    }

    @Test public void forceRefreshBypassesBothCacheReads() {
        Fixture f = new Fixture();
        f.memory.put(Arrays.asList(item("memory")), NOW);
        f.diskItems(true, item("disk"));
        HomeCarouselRepository.CachedResult result = f.repository.readCache(true);
        assertTrue(result.shouldRefresh);
        assertTrue(result.items.isEmpty());
        assertEquals(0, f.disk.reads);
    }

    @Test public void invalidMemoryImageFallsBackToDisk() {
        Fixture f = new Fixture();
        AnimeItem invalid = item("invalid");
        invalid.setImagenUrl("https://pandrama.online/dead.jpg");
        f.memory.put(Arrays.asList(invalid), NOW);
        f.diskItems(true, item("valid"));
        assertEquals("valid", f.repository.readCache(false).items.get(0).getTitulo());
        assertEquals(1, f.disk.reads);
    }

    @Test public void invalidDiskImageInvalidatesOnlyCarouselCache() {
        Fixture f = new Fixture();
        AnimeItem invalid = item("invalid");
        invalid.setImagenUrl("https://animev1.com/dead.jpg");
        f.diskItems(true, invalid);
        HomeCarouselRepository.CachedResult result = f.repository.readCache(false);
        assertTrue(result.shouldRefresh);
        assertTrue(result.items.isEmpty());
        assertEquals(1, f.disk.clears);
        assertTrue(f.memory.read().items.isEmpty());
    }

    @Test public void nonHttpDiskImageIsRejected() {
        Fixture f = new Fixture();
        AnimeItem invalid = item("local");
        invalid.setImagenUrl("file:///invalid.jpg");
        f.diskItems(true, invalid);
        assertTrue(f.repository.readCache(false).shouldRefresh);
        assertEquals(1, f.disk.clears);
    }

    @Test public void nullCachedItemIsRejectedWithoutCrashing() {
        Fixture f = new Fixture();
        f.memory.put(Arrays.asList((AnimeItem) null), NOW);
        f.diskItems(true, (AnimeItem) null);
        assertTrue(f.repository.readCache(false).shouldRefresh);
        assertEquals(1, f.disk.clears);
    }

    @Test public void cachedItemsAreDetachedFromReturnedObjects() {
        Fixture f = new Fixture();
        f.repository.saveFresh(Arrays.asList(item("original")));
        HomeCarouselRepository.CachedResult first = f.repository.readCache(false);
        first.items.get(0).setTitulo("changed");
        first.items.clear();
        assertEquals("original", f.repository.readCache(false).items.get(0).getTitulo());
    }

    @Test public void saveKeepsOriginalCacheCopySemanticsAndTtl() {
        Fixture f = new Fixture();
        AnimeItem original = item("full");
        original.setHasLatino(true);
        original.setDublado(true);
        original.setSeasonUrls(Arrays.asList("https://anime.test/season2"));
        f.repository.saveFresh(Arrays.asList(original));
        original.setTitulo("modified");
        AnimeItem cached = f.repository.readCache(false).items.get(0);
        assertEquals("full", cached.getTitulo());
        assertEquals("Sinopsis full", cached.getSinopsis());
        assertEquals("animeav1", cached.getFuente());
        assertEquals(2, cached.getDayOfWeek());
        assertTrue(cached.isAnime());
        assertFalse(cached.isHasLatino());
        assertFalse(cached.isDublado());
        assertEquals(original.getSeasonUrls(), cached.getSeasonUrls());
        assertEquals(60 * 60 * 1000L, f.disk.ttl);
    }

    @Test public void emptyFreshResultDoesNotEraseUsableCache() {
        Fixture f = new Fixture();
        f.repository.saveFresh(Arrays.asList(item("keep")));
        f.repository.saveFresh(new ArrayList<>());
        assertEquals(1, f.disk.writes);
        assertEquals("keep", f.repository.readCache(false).items.get(0).getTitulo());
    }

    @Test public void clearingCacheClearsMemoryAndDisk() {
        Fixture f = new Fixture();
        f.repository.saveFresh(Arrays.asList(item("old")));
        f.repository.clearCache();
        HomeCarouselRepository.CachedResult result = f.repository.readCache(false);
        assertTrue(result.items.isEmpty());
        assertTrue(result.shouldRefresh);
        assertEquals(1, f.disk.clears);
    }

    @Test public void memoryCanBeSharedAcrossViewRecreation() {
        Fixture f = new Fixture();
        f.repository.saveFresh(Arrays.asList(item("shared")));
        HomeCarouselRepository recreated = new HomeCarouselRepository(f.disk, f.memory, f.sources, () -> NOW);
        assertFalse(recreated.readCache(false).shouldRefresh);
        assertEquals("shared", recreated.readCache(false).items.get(0).getTitulo());
        assertEquals(0, f.disk.reads);
    }

    @Test public void fourTrendingItemsAvoidOtherProviders() {
        Fixture f = new Fixture();
        f.sources.trending = 4;
        assertEquals(4, f.repository.fetchFresh().size());
        assertEquals(Arrays.asList("trending"), f.sources.calls);
        assertEquals(0, f.disk.writes);
    }

    @Test public void fewerThanFourItemsTriggerSeasonComplement() {
        Fixture f = new Fixture();
        f.sources.trending = 3;
        f.sources.season = 2;
        List<AnimeItem> items = f.repository.fetchFresh();
        assertEquals(5, items.size());
        assertEquals("t0", items.get(0).getTitulo());
        assertEquals("s0", items.get(3).getTitulo());
        assertEquals(Arrays.asList("trending", "season"), f.sources.calls);
    }

    @Test public void fallbackRunsOnlyWhenStillBelowFour() {
        Fixture f = new Fixture();
        f.sources.trending = 1;
        f.sources.season = 1;
        f.sources.fallback = 3;
        assertEquals(5, f.repository.fetchFresh().size());
        assertEquals(Arrays.asList("trending", "season", "fallback"), f.sources.calls);
    }

    @Test public void providerFailuresContinueToFallback() {
        Fixture f = new Fixture();
        f.sources.failTrending = true;
        f.sources.failSeason = true;
        f.sources.fallback = 4;
        assertEquals(4, f.repository.fetchFresh().size());
        assertEquals(Arrays.asList("trending", "season", "fallback"), f.sources.calls);
    }

    @Test public void emptyProvidersReturnEmptyWithoutWritingCache() {
        Fixture f = new Fixture();
        assertTrue(f.repository.fetchFresh().isEmpty());
        assertEquals(Arrays.asList("trending", "season", "fallback"), f.sources.calls);
        assertEquals(0, f.disk.writes);
    }
}
