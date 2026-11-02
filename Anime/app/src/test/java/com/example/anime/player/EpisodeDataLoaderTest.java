package com.example.anime.player;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.network.JKAnimeScraper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodeDataLoaderTest {
    private final Work work = new Work();
    private final Scheduler queue = new Scheduler();
    private final List<String> delivered = new ArrayList<>();
    private boolean av1Down;
    private boolean jkDown;
    private int av1Requests;
    private final SourceAvailabilityPolicy availability = new SourceAvailabilityPolicy(() -> 0L);
    private final EpisodeSourceSelector selector = new EpisodeSourceSelector(new EpisodeSourceSelector.Backend() {
        public String resolveAv1(String url, AnimeItem item) { return url; }
        public String resolveJk(String url, AnimeItem item) { return url; }
        public JKAnimeScraper.EpisodeData av1(String url) throws Exception {
            av1Requests++;
            if (av1Down) throw new IOException("offline");
            return data("av1:" + url);
        }
        public JKAnimeScraper.EpisodeData jk(String url, boolean fresh) throws Exception {
            if (jkDown) throw new IOException("offline");
            return data("jk:" + url);
        }
    }, availability);
    private final EpisodeDataLoader loader = new EpisodeDataLoader(null, new EpisodeDataLoader.Callback() {
        public boolean isHostFinishingOrDestroyed() { return false; }
        public void onLoadStarted() { }
        public void onEpisodeDataLoaded(JKAnimeScraper.EpisodeData data, boolean fromAv1) {
            delivered.add(data.titulo + ":" + fromAv1);
        }
        public void onEpisodeDataError(Exception error) { fail(error.toString()); }
        public String buildEpisodeUrl(int episode) { return url(episode); }
    }, work, selector, queue);

    @Test public void cachedPrimaryIsReadAndDeliveredThroughTheWorker() {
        AnimeItem item = item(709);
        loader.cacheEpisodeData(item.getDetailUrl(), data("cached"), true);
        loader.loadEpisodeData(item.getDetailUrl(), item);
        assertTrue(queue.tasks.isEmpty()); assertTrue(delivered.isEmpty());
        work.runNext(); assertEquals(0, av1Requests); queue.runNext();
        assertEquals(Arrays.asList("cached:true"), delivered);
    }
    @Test public void supersededQueuedRequestDoesNotStartNetworkWork() {
        loader.loadEpisodeData(url(710), item(710));
        loader.loadEpisodeData(url(711), item(711));
        work.runNext(); assertEquals(0, av1Requests);
        work.runNext(); queue.runNext(); assertEquals(1, av1Requests);
        assertEquals(Arrays.asList("av1:" + url(711) + ":true"), delivered);
    }

    @Test public void cachedBackupNeverPinsNextPlaybackToJk() {
        AnimeItem item = item(701);
        loader.cacheEpisodeData(item.getDetailUrl(), data("old backup"), false);
        loader.loadEpisodeData(item.getDetailUrl(), item);
        work.runNext(); queue.runNext();
        assertEquals(1, av1Requests); assertTrue(delivered.get(0).endsWith(":true"));
    }
    @Test public void freshRecoveryRechecksPrimaryDespiteCachedEpisodeAndRecentFailure() {
        AnimeItem item = item(702); av1Down = true;
        loader.loadEpisodeData(item.getDetailUrl(), item); work.runNext(); queue.runNext();
        assertTrue(delivered.get(0).endsWith(":false"));
        av1Down = false; loader.loadEpisodeData(item.getDetailUrl(), item, true);
        work.runNext(); queue.runNext();
        assertEquals(2, av1Requests); assertTrue(delivered.get(1).endsWith(":true"));
    }
    @Test public void oldEpisodeCompletionCannotReplaceNewEpisode() {
        AnimeItem first = item(703), next = item(704);
        loader.loadEpisodeData(first.getDetailUrl(), first); work.runNext();
        loader.loadEpisodeData(next.getDetailUrl(), next); work.runNext();
        queue.runNext(); queue.runNext();
        assertEquals(Arrays.asList("av1:" + next.getDetailUrl() + ":true"), delivered);
    }
    @Test public void backgroundResultIsDeliveredOnlyAfterResume() {
        AnimeItem item = item(705);
        loader.loadEpisodeData(item.getDetailUrl(), item); loader.setForeground(false);
        work.runNext(); queue.runNext(); assertTrue(delivered.isEmpty());
        loader.setForeground(true); assertEquals(1, delivered.size());
    }
    @Test public void releaseDiscardsAnAlreadyDequeuedResult() {
        AnimeItem item = item(706);
        loader.loadEpisodeData(item.getDetailUrl(), item); work.runNext(); Runnable old = queue.onlyTask();
        loader.release(); old.run(); assertTrue(delivered.isEmpty());
    }
    @Test public void manualJkDiscoveryPreservesAv1AvailabilityAndCache() throws Exception {
        AnimeItem item = item(707);
        EpisodeDataLoader.EpisodeFetchResult primary = loader.fetchEpisodeDataBySource(item.getDetailUrl(), item);
        loader.cacheEpisodeData(item.getDetailUrl(), primary.data, true);
        assertEquals("jk:" + item.getDetailUrl(), loader.fetchAdditionalJkEpisodeData(item.getDetailUrl(), item).titulo);
        assertEquals(SourceAvailabilityPolicy.State.AVAILABLE, availability.state(item.getDetailUrl(), true));
        assertSame(primary.data, loader.getCachedEpisodeData(item.getDetailUrl(), item).data);
        assertEquals(1, av1Requests); assertTrue(delivered.isEmpty());
    }
    @Test public void failedManualJkDiscoveryDoesNotDisableAv1() throws Exception {
        AnimeItem item = item(708);
        EpisodeDataLoader.EpisodeFetchResult primary = loader.fetchEpisodeDataBySource(item.getDetailUrl(), item);
        loader.cacheEpisodeData(item.getDetailUrl(), primary.data, true); jkDown = true;
        try { loader.fetchAdditionalJkEpisodeData(item.getDetailUrl(), item); fail("Expected JK failure"); }
        catch (IOException expected) { }
        assertEquals(SourceAvailabilityPolicy.State.AVAILABLE, availability.state(item.getDetailUrl(), true));
        assertSame(primary.data, loader.getCachedEpisodeData(item.getDetailUrl(), item).data);
        assertTrue(delivered.isEmpty());
    }
    private static String url(int episode) { return "https://animeav1.com/media/source-recovery-test/" + episode; }
    private static AnimeItem item(int episode) {
        AnimeItem item = new AnimeItem("Serie", "Episodio " + episode, "", url(episode), 0);
        item.setFuente("animeav1"); return item;
    }
    private static JKAnimeScraper.EpisodeData data(String title) {
        JKAnimeScraper.EpisodeData data = new JKAnimeScraper.EpisodeData(); data.titulo = title;
        data.servers = Arrays.asList(new Server("video", "https://example.test/video.mp4"));
        return data;
    }
}
