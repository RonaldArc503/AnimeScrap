package com.example.anime.offline;

import android.content.Context;
import android.net.Uri;
import androidx.media3.common.MimeTypes;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.NoOpCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.offline.Downloader;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class AutomaticEpisodeDownloaderDeviceTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    private OfflineEpisode episode() {
        OfflineEpisode episode = new OfflineEpisode();
        episode.item = new AnimeItem("QA", "Episodio 1", "", "https://jkanime.net/qa/1/", 0);
        episode.owner = "qa-owner"; episode.language = "es"; episode.maxHeight = 720;
        episode.serverUrl = episode.item.getDetailUrl(); episode.serverName = ""; episode.automatic = true;
        return episode;
    }
    private DownloadRequest job(OfflineEpisode episode) {
        return new DownloadRequest.Builder("qa-" + System.nanoTime(), Uri.parse(episode.item.getDetailUrl()))
                .setMimeType(MimeTypes.APPLICATION_M3U8).setData(episode.encode()).build();
    }
    private File directory() { return new File(context.getCacheDir(), "auto-offline-" + System.nanoTime()); }

    @Test public void preparationAndHttpFailuresAdvanceToTheNextSpanishServerAndPersistRealMedia() throws Exception {
        StandaloneDatabaseProvider database = new StandaloneDatabaseProvider(context);
        SimpleCache cache = new SimpleCache(directory(), new NoOpCacheEvictor(), database);
        File requestDirectory = directory();
        OfflineRequestStore store = new OfflineRequestStore(requestDirectory);
        DownloadRequest job = job(episode());
        try (OfflineMediaDeviceTest.FixtureServer server = new OfflineMediaDeviceTest.FixtureServer(context)) {
            List<Server> servers = Arrays.asList(
                    new Server("Latino no compatible", server.url("unsupported.mpd")),
                    new Server("Japonés Sub", server.url("video.mp4?japanese")),
                    new Server("Latino 403", server.url("blocked.mp4")),
                    new Server("Latino válido", server.url("video.mp4")));
            List<String> attempted = new ArrayList<>();
            OfflineRequestPreparer actual = new OfflineRequestPreparer(context, ignored -> new DefaultHttpDataSource.Factory());
            AutomaticEpisodeDownloader.Preparation preparation = new AutomaticEpisodeDownloader.Preparation() {
                @Override public DownloadRequest prepare(String id, OfflineEpisode episode) throws IOException, InterruptedException {
                    attempted.add(episode.serverUrl); return actual.prepare(id, episode);
                }
                @Override public void cancel() { actual.cancel(); }
            };
            AutomaticEpisodeDownloader downloader = new AutomaticEpisodeDownloader(job, store,
                    new DefaultDownloaderFactory(new CacheDataSource.Factory().setCache(cache)
                            .setUpstreamDataSourceFactory(new DefaultHttpDataSource.Factory())),
                    (item, language) -> servers, preparation, () -> true);
            downloader.download(null);
            assertEquals(Arrays.asList(server.url("unsupported.mpd"), server.url("blocked.mp4"), server.url("video.mp4")), attempted);
            assertTrue(cache.getCachedSpans(server.url("blocked.mp4")).isEmpty());
            DownloadRequest saved = new OfflineRequestStore(requestDirectory).get(job.id);
            assertNotNull(saved);
            assertEquals(server.url("video.mp4"), saved.uri.toString());
            assertEquals("es", OfflineEpisode.decode(saved.data).language);
            server.close();
            CacheDataSource.Factory local = new CacheDataSource.Factory().setCache(cache)
                    .setUpstreamDataSourceFactory(null).setCacheWriteDataSinkFactory(null);
            // A recreated job resumes using its persisted media request, without discovery or network.
            AutomaticEpisodeDownloader restored = new AutomaticEpisodeDownloader(job, new OfflineRequestStore(requestDirectory),
                    new DefaultDownloaderFactory(local), (item, language) -> { throw new AssertionError("Do not rediscover saved media"); },
                    new AutomaticEpisodeDownloader.Preparation() {
                        @Override public DownloadRequest prepare(String id, OfflineEpisode episode) { throw new AssertionError("Do not resolve saved media"); }
                        @Override public void cancel() { }
                    }, () -> false);
            restored.download(null);
            restored.remove();
            assertNull(new OfflineRequestStore(requestDirectory).get(job.id));
            assertTrue(cache.getCachedSpans(saved.uri.toString()).isEmpty());
        } finally { cache.release(); database.close(); }
    }

    @Test public void exhaustingServersNeverLeavesAnOfflineReadyRequestOrLoopsOnManagerRetries() throws Exception {
        OfflineRequestStore store = new OfflineRequestStore(directory());
        DownloadRequest job = job(episode());
        AtomicInteger attempts = new AtomicInteger();
        AutomaticEpisodeDownloader downloader = new AutomaticEpisodeDownloader(job, store,
                request -> { throw new AssertionError("No media should be queued"); },
                (item, language) -> Arrays.asList(new Server("Latino 1", "https://qa.invalid/1.mp4"),
                        new Server("Sub", "https://qa.invalid/sub.mp4"), new Server("Latino 2", "https://qa.invalid/2.mp4")),
                new AutomaticEpisodeDownloader.Preparation() {
                    @Override public DownloadRequest prepare(String id, OfflineEpisode episode) throws IOException {
                        attempts.incrementAndGet(); throw new IOException("Unavailable");
                    }
                    @Override public void cancel() { }
                }, () -> true);
        for (int retry = 0; retry < 2; retry++) {
            try { downloader.download(null); fail("All candidates failed"); } catch (IOException expected) { }
        }
        assertEquals(2, attempts.get());
        assertNull(store.get(job.id));
    }

    @Test public void cancellationStopsPreparationWithoutTryingAnotherServer() throws Exception {
        OfflineRequestStore store = new OfflineRequestStore(directory());
        DownloadRequest job = job(episode());
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger attempts = new AtomicInteger();
        AutomaticEpisodeDownloader downloader = new AutomaticEpisodeDownloader(job, store,
                request -> { throw new AssertionError("Canceled job must not download"); },
                (item, language) -> Arrays.asList(new Server("Latino 1", "https://qa.invalid/1.mp4"), new Server("Latino 2", "https://qa.invalid/2.mp4")),
                new AutomaticEpisodeDownloader.Preparation() {
                    @Override public DownloadRequest prepare(String id, OfflineEpisode episode) throws InterruptedException {
                        attempts.incrementAndGet(); entered.countDown(); release.await(); throw new InterruptedException("Canceled");
                    }
                    @Override public void cancel() { release.countDown(); }
                }, () -> true);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<?> result = worker.submit(() -> {
                try { downloader.download(null); throw new AssertionError("Canceled job must stop"); }
                catch (InterruptedException expected) { }
                catch (IOException error) { throw new AssertionError(error); }
            });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            downloader.cancel(); result.get(5, TimeUnit.SECONDS);
            assertEquals(1, attempts.get()); assertNull(store.get(job.id));
        } finally { worker.shutdownNow(); }
    }
}
