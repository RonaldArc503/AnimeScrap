package com.example.anime.player;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.network.JKAnimeScraper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.jsoup.HttpStatusException;
import static org.junit.Assert.*;

public class EpisodeSourceSelectorTest {
    private long now;
    private final SourceAvailabilityPolicy policy = new SourceAvailabilityPolicy(() -> now);
    private final List<String> calls = new ArrayList<>();
    private boolean av1Down, jkDown, noAv1Match, av1Empty;
    private Exception av1Error;
    private final EpisodeSourceSelector selector = new EpisodeSourceSelector(new EpisodeSourceSelector.Backend() {
        public String resolveAv1(String url, AnimeItem item) { return noAv1Match ? null : url; }
        public String resolveJk(String url, AnimeItem item) { return url; }
        public JKAnimeScraper.EpisodeData av1(String url) throws Exception {
            calls.add("av1:" + url);
            if (av1Error != null) throw av1Error;
            if (av1Down) throw new IOException("offline");
            return av1Empty ? new JKAnimeScraper.EpisodeData() : data("av1");
        }
        public JKAnimeScraper.EpisodeData jk(String url, boolean fresh) throws Exception {
            calls.add("jk:" + url);
            if (jkDown) throw new IOException("offline");
            return data("jk");
        }
    }, policy);

    @Test public void recoveredAv1IsPreferredOnNextEpisodeAfterBackupWorked() throws Exception {
        av1Down = true;
        assertFalse(selector.fetch("episode/1", null, false).usedAnimeAv1);
        av1Down = false;
        assertTrue(selector.fetch("episode/2", null, false).usedAnimeAv1);
        assertEquals(Arrays.asList("av1:episode/1", "jk:episode/1", "av1:episode/2"), calls);
    }
    @Test public void sameEpisodeCanRecoverAfterShortCooldownWithoutAppRestart() throws Exception {
        av1Down = true; selector.fetch("episode/1", null, false); av1Down = false;
        selector.fetch("episode/1", null, false); assertEquals(3, calls.size());
        now = 30_000;
        assertTrue(selector.fetch("episode/1", null, false).usedAnimeAv1);
    }
    @Test public void explicitRecoveryBypassesCooldown() throws Exception {
        av1Down = true; selector.fetch("episode/1", null, false); av1Down = false;
        assertTrue(selector.fetch("episode/1", null, true).usedAnimeAv1);
    }
    @Test public void bothFailuresRemainFailuresAndRetainDiagnosticCauses() {
        av1Down = true; jkDown = true;
        try { selector.fetch("episode/1", null, false); fail(); }
        catch (Exception expected) { assertEquals(1, expected.getSuppressed().length); assertNotNull(expected.getCause()); }
    }
    @Test public void failedMatchIsRecheckedDuringRecovery() throws Exception {
        noAv1Match = true; assertFalse(selector.fetch("episode/1", null, false).usedAnimeAv1);
        noAv1Match = false; assertTrue(selector.fetch("episode/1", null, true).usedAnimeAv1);
    }
    @Test public void emptyPrimaryServersUseBackup() throws Exception {
        av1Empty = true; assertFalse(selector.fetch("episode/1", null, false).usedAnimeAv1);
    }
    @Test public void missingEpisodeDoesNotDisableAnotherEpisodeOrTheOtherSource() throws Exception {
        av1Error = new HttpStatusException("missing", 404, "https://example.test/1");
        selector.fetch("episode/1", null, false);
        assertEquals(SourceAvailabilityPolicy.State.EPISODE_MISSING, policy.state("episode/1", true));
        assertTrue(policy.canAttempt("episode/2", true)); assertTrue(policy.canAttempt("episode/1", false));
        av1Error = null; assertTrue(selector.fetch("episode/2", null, false).usedAnimeAv1);
    }
    @Test public void interruptedPrimaryDoesNotStartBackupOrPoisonAvailability() {
        av1Error = new InterruptedException("cancelled");
        try {
            selector.fetch("cancelled/1", null, false); fail("Expected cancellation");
        } catch (Exception expected) {
            assertTrue(Thread.currentThread().isInterrupted());
            assertEquals(Arrays.asList("av1:cancelled/1"), calls);
            assertTrue(policy.canAttempt("cancelled/1", true));
        } finally { Thread.interrupted(); }
    }
    @Test public void freshRequestDoesNotJoinAnOlderNonFreshRequest() throws Exception {
        java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger count = new java.util.concurrent.atomic.AtomicInteger();
        EpisodeSourceSelector concurrent = new EpisodeSourceSelector(new EpisodeSourceSelector.Backend() {
            public String resolveAv1(String url, AnimeItem item) { return url; }
            public String resolveJk(String url, AnimeItem item) { return url; }
            public JKAnimeScraper.EpisodeData av1(String url) throws Exception {
                if (count.incrementAndGet() == 1) { entered.countDown(); release.await(); }
                return data("primary");
            }
            public JKAnimeScraper.EpisodeData jk(String url, boolean fresh) { return data("backup"); }
        }, policy);
        java.util.concurrent.ExecutorService workers = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Future<?> old = workers.submit(() -> concurrent.fetch("fresh/1", null, false));
            assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS));
            java.util.concurrent.Future<EpisodeDataLoader.EpisodeFetchResult> fresh =
                    workers.submit(() -> concurrent.fetch("fresh/1", null, true));
            assertTrue(fresh.get(2, java.util.concurrent.TimeUnit.SECONDS).usedAnimeAv1);
            assertEquals(2, count.get()); release.countDown(); old.get(2, java.util.concurrent.TimeUnit.SECONDS);
        } finally { release.countDown(); workers.shutdownNow(); }
    }
    @Test public void waiterRetriesWhenTheOwnerIsCanceledDuringBackupWithoutPoisoningThatSource() throws Exception {
        java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger backupCalls = new java.util.concurrent.atomic.AtomicInteger();
        EpisodeSourceSelector concurrent = new EpisodeSourceSelector(new EpisodeSourceSelector.Backend() {
            public String resolveAv1(String url, AnimeItem item) { return url; }
            public String resolveJk(String url, AnimeItem item) { return url; }
            public JKAnimeScraper.EpisodeData av1(String url) throws Exception { throw new IOException("offline"); }
            public JKAnimeScraper.EpisodeData jk(String url, boolean fresh) throws Exception {
                if (backupCalls.incrementAndGet() == 1) {
                    entered.countDown(); release.await(); throw new java.io.InterruptedIOException("canceled socket");
                }
                return data("backup");
            }
        }, policy);
        java.util.concurrent.ExecutorService workers = java.util.concurrent.Executors.newFixedThreadPool(2);
        com.example.anime.network.CancelableNetworkTask owner = new com.example.anime.network.CancelableNetworkTask(() -> {
            try { concurrent.fetch("canceled-backup/1", null, false); }
            catch (Exception expected) { }
        });
        java.util.concurrent.atomic.AtomicReference<Thread> waitingThread = new java.util.concurrent.atomic.AtomicReference<>();
        try {
            workers.execute(owner); assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS));
            java.util.concurrent.Future<EpisodeDataLoader.EpisodeFetchResult> waiter = workers.submit(() -> {
                waitingThread.set(Thread.currentThread()); return concurrent.fetch("canceled-backup/1", null, false);
            });
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
            while ((waitingThread.get() == null || waitingThread.get().getState() != Thread.State.WAITING)
                    && System.nanoTime() < deadline) Thread.sleep(5);
            assertNotNull(waitingThread.get()); assertEquals(Thread.State.WAITING, waitingThread.get().getState());
            owner.cancel(false); release.countDown();
            assertFalse(waiter.get(2, java.util.concurrent.TimeUnit.SECONDS).usedAnimeAv1);
            assertEquals(2, backupCalls.get());
            assertEquals(SourceAvailabilityPolicy.State.AVAILABLE, policy.state("canceled-backup/1", false));
        } finally { owner.cancel(true); release.countDown(); workers.shutdownNow(); }
    }
    private static JKAnimeScraper.EpisodeData data(String name) {
        JKAnimeScraper.EpisodeData data = new JKAnimeScraper.EpisodeData();
        data.servers = Arrays.asList(new Server(name, "https://example.test/video.mp4"));
        return data;
    }
}
