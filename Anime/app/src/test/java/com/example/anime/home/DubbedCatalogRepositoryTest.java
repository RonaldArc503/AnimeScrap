package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import com.example.anime.utils.GsonInstance;
import org.junit.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;

public class DubbedCatalogRepositoryTest {
    /** The production cache stores JSON, not the original in-memory State instance. */
    static final class JsonDisk implements DubbedCatalogRepository.Cache {
        final Map<String, String> entries = new HashMap<>();
        @Override public DubbedCatalogRepository.State read(String key) {
            return GsonInstance.getInstance().fromJson(entries.get(key), DubbedCatalogRepository.State.class);
        }
        @Override public void write(String key, DubbedCatalogRepository.State state) {
            entries.put(key, GsonInstance.getInstance().toJson(state));
        }
    }

    @Test public void jsonCacheRestoresTypedCardsCursorAndOfflineFallbackAfterRestart() throws Exception {
        JsonDisk disk = new JsonDisk();
        AtomicLong now = new AtomicLong(100_000_000L);
        DubbedCatalogRepository repository = new DubbedCatalogRepository(
                after -> page("Doblado", "next_doc", true), disk, now::get, () -> 0L);
        repository.loadPage("", false);
        // Once restarted neither Home nor Ver más should need a network request for a fresh page.
        repository = new DubbedCatalogRepository(after -> { throw new IOException("offline"); },
                disk, now::get, () -> 0L);
        DubbedCatalogRepository.Page cached = repository.cachedPage("");
        assertEquals("Doblado", cached.items.get(0).getTitulo());
        assertTrue(cached.items.get(0).isHasLatino());
        assertEquals("firebase:catalogo_audio", cached.items.get(0).getCatalogMetadataSource());
        assertEquals("next_doc", cached.nextCursor);
        assertTrue(cached.hasMore);
        assertFalse(repository.loadPage("", false).stale);
        now.addAndGet(DubbedCatalogRepository.TTL_MS);
        assertTrue(repository.loadPage("", false).stale);
        repository = new DubbedCatalogRepository(after -> { throw new AssertionError("Backoff lost"); },
                disk, now::get, () -> 0L);
        assertEquals("Doblado", repository.loadPage("", true).items.get(0).getTitulo());
        assertTrue(repository.loadPage("", true).stale);
    }

    static final class Disk implements DubbedCatalogRepository.Cache {
        final Map<String, DubbedCatalogRepository.State> entries = new HashMap<>();
        @Override public DubbedCatalogRepository.State read(String key) { return entries.get(key); }
        @Override public void write(String key, DubbedCatalogRepository.State state) { entries.put(key, state); }
    }
    static DubbedCatalogRepository.Page page(String title, String cursor, boolean more) {
        AnimeItem card = new AnimeItem(title, "", "https://img.test/poster.jpg", "https://animeav1.com/media/test", 0);
        card.setAnime(true); card.setHasLatino(true); card.setCatalogMetadataSource("firebase:catalogo_audio");
        return new DubbedCatalogRepository.Page(Arrays.asList(card), cursor, more);
    }
    static final class Fixture {
        final Disk disk = new Disk();
        final AtomicLong now = new AtomicLong(100_000_000L);
        final AtomicInteger requests = new AtomicInteger();
        boolean fail;
        final DubbedCatalogRepository.Source source = after -> {
            requests.incrementAndGet();
            if (fail) throw new IOException("offline");
            return page(after.isEmpty() ? "First" : "Second", after.isEmpty() ? "last_doc" : "", after.isEmpty());
        };
        DubbedCatalogRepository repository = new DubbedCatalogRepository(source, disk, now::get, () -> 0L);
    }

    @Test public void twoHundredFiftySixConcurrentCallsAndRefreshesShareOneRequest() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1), entered = new CountDownLatch(1), release = new CountDownLatch(1);
        DubbedCatalogRepository repository = new DubbedCatalogRepository(after -> {
            calls.incrementAndGet(); entered.countDown(); assertTrue(release.await(10, TimeUnit.SECONDS));
            return page("Dubbed", "cursor", true);
        }, new Disk(), () -> 100_000_000L, () -> 0L);
        ExecutorService workers = Executors.newFixedThreadPool(256);
        List<Future<DubbedCatalogRepository.Page>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 256; i++) results.add(workers.submit(() -> { start.await(); return repository.loadPage("", true); }));
            start.countDown(); assertTrue(entered.await(10, TimeUnit.SECONDS)); release.countDown();
            for (Future<DubbedCatalogRepository.Page> result : results) {
                DubbedCatalogRepository.Page loaded = result.get(15, TimeUnit.SECONDS);
                assertTrue(loaded.items.get(0).isHasLatino()); assertFalse(loaded.stale);
            }
            assertEquals(1, calls.get());
        } finally { release.countDown(); workers.shutdownNow(); }
    }

    @Test public void cachedPagesSurviveRepositoryRecreationAndShareHomeFirstPage() throws Exception {
        Fixture f = new Fixture();
        f.repository.loadPage("", false);
        f.repository = new DubbedCatalogRepository(f.source, f.disk, f.now::get, () -> 0L);
        for (int i = 0; i < 200; i++) f.repository.loadPage("", false);
        assertEquals(1, f.requests.get());
        assertTrue(f.repository.cachedPage("").items.get(0).isHasLatino());
        f.repository.loadPage("last_doc", false); f.repository.loadPage("last_doc", false);
        assertEquals(2, f.requests.get());
        assertFalse(f.repository.cachedPage("last_doc").hasMore);
    }

    @Test public void forceCannotBypassMinimumRefreshInterval() throws Exception {
        Fixture f = new Fixture(); f.repository.loadPage("", false);
        for (int i = 0; i < 200; i++) f.repository.loadPage("", true);
        assertEquals(1, f.requests.get());
        f.now.addAndGet(DubbedCatalogRepository.MIN_REFRESH_MS);
        f.repository.loadPage("", true); assertEquals(2, f.requests.get());
    }

    @Test public void ttlUsesJitterAndDoesNotRefreshOnEveryHomeOpen() throws Exception {
        Fixture f = new Fixture();
        f.repository = new DubbedCatalogRepository(f.source, f.disk, f.now::get, () -> 30_000L);
        f.repository.loadPage("", false);
        f.now.addAndGet(DubbedCatalogRepository.TTL_MS + 29_999L);
        f.repository.loadPage("", false); assertEquals(1, f.requests.get());
        f.now.incrementAndGet(); f.repository.loadPage("", false); assertEquals(2, f.requests.get());
    }

    @Test public void offlineKeepsLastPageAndBackoffSurvivesRestartAndForce() throws Exception {
        Fixture f = new Fixture(); f.repository.loadPage("", false);
        f.fail = true; f.now.addAndGet(DubbedCatalogRepository.TTL_MS);
        DubbedCatalogRepository.Page stale = f.repository.loadPage("", false);
        assertTrue(stale.stale); assertEquals("First", stale.items.get(0).getTitulo());
        f.repository = new DubbedCatalogRepository(f.source, f.disk, f.now::get, () -> 0L);
        for (int i = 0; i < 200; i++) assertTrue(f.repository.loadPage("", true).stale);
        assertEquals(2, f.requests.get());
        f.now.addAndGet(60_000L); f.repository.loadPage("", true);
        assertEquals(3, f.requests.get());
        f.now.addAndGet(60_000L); f.repository.loadPage("", true);
        assertEquals(3, f.requests.get()); // second backoff is 2 minutes
        f.now.addAndGet(60_000L); f.fail = false;
        assertFalse(f.repository.loadPage("", false).stale);
        assertEquals(4, f.requests.get());
    }

    @Test public void coldFailuresAreNegativelyCachedAcrossRestart() throws Exception {
        Fixture f = new Fixture(); f.fail = true;
        for (int i = 0; i < 200; i++) {
            f.repository = new DubbedCatalogRepository(f.source, f.disk, f.now::get, () -> 0L);
            try { f.repository.loadPage("", true); fail("Expected unavailable"); }
            catch (IOException expected) { }
        }
        assertEquals(1, f.requests.get()); assertNull(f.repository.cachedPage(""));
    }

    @Test public void successfulEmptyPageIsCachedAndDoesNotScanFollowingPages() throws Exception {
        Fixture f = new Fixture();
        DubbedCatalogRepository empty = new DubbedCatalogRepository(after -> {
            f.requests.incrementAndGet(); return new DubbedCatalogRepository.Page(new ArrayList<>(), "legacy_cursor", true);
        }, f.disk, f.now::get, () -> 0L);
        for (int i = 0; i < 200; i++) {
            DubbedCatalogRepository.Page page = empty.loadPage("", false);
            assertTrue(page.items.isEmpty()); assertTrue(page.hasMore); assertEquals("legacy_cursor", page.nextCursor);
        }
        assertEquals(1, f.requests.get());
    }

    @Test public void returnedPageCannotMutateTheCachedCard() throws Exception {
        Fixture f = new Fixture();
        DubbedCatalogRepository.Page page = f.repository.loadPage("", false);
        page.items.get(0).setTitulo("Changed"); page.items.clear(); page.nextCursor = "bad";
        assertEquals("First", f.repository.loadPage("", false).items.get(0).getTitulo());
        assertEquals("last_doc", f.repository.loadPage("", false).nextCursor);
    }

    @Test public void twoHundredIndependentInstallationsCacheFailuresAndRecoveryIndependently() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(32);
        AtomicInteger calls = new AtomicInteger();
        List<Future<?>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 200; i++) results.add(workers.submit(() -> {
                Disk disk = new Disk(); AtomicLong now = new AtomicLong(100_000_000L);
                DubbedCatalogRepository repo = new DubbedCatalogRepository(after -> {
                    calls.incrementAndGet(); throw new IOException("server unavailable");
                }, disk, now::get, () -> 0L);
                for (int j = 0; j < 20; j++) {
                    try { repo.loadPage("", true); fail("Expected unavailable"); } catch (IOException expected) { }
                    catch (Exception unexpected) { throw new AssertionError(unexpected); }
                }
            }));
            for (Future<?> result : results) result.get(15, TimeUnit.SECONDS);
            assertEquals(200, calls.get()); // Not one global request: each device owns a separate cache.
        } finally { workers.shutdownNow(); }
    }
}
