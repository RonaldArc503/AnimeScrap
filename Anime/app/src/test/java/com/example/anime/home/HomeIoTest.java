package com.example.anime.home;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeIoTest {
    @Test public void continueWatchingDoesNotWaitBehindBlockedCatalogCache() throws Exception {
        CountDownLatch cacheStarted = new CountDownLatch(1);
        CountDownLatch releaseCache = new CountDownLatch(1);
        Future<?> cache = HomeIo.cache().submit(() -> {
            cacheStarted.countDown();
            try { releaseCache.await(); }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); }
        });
        try {
            assertTrue(cacheStarted.await(5, TimeUnit.SECONDS));
            Future<Integer> localHistory = HomeIo.continueWatching().submit(() -> 42);
            assertEquals(Integer.valueOf(42), localHistory.get(5, TimeUnit.SECONDS));
            assertFalse(cache.isDone());
        } finally {
            releaseCache.countDown();
            cache.get(5, TimeUnit.SECONDS);
        }
    }
}
