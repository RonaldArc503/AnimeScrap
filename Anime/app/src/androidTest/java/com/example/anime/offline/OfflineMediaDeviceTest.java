package com.example.anime.offline;

import android.content.Context;
import android.net.Uri;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.NoOpCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.scheduler.Requirements;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class OfflineMediaDeviceTest {
    @Test public void mp4DownloadsAndPlaysAfterServerDisappears() throws Exception { downloadAndPlay(false); }
    @Test public void hlsDownloadsAndPlaysAfterServerDisappearsAndRejectsMissingSegment() throws Exception { downloadAndPlay(true); }

    private void downloadAndPlay(boolean hls) throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        StandaloneDatabaseProvider database = new StandaloneDatabaseProvider(context);
        SimpleCache cache = new SimpleCache(new File(context.getCacheDir(), "offline-test-" + System.nanoTime()),
                new NoOpCacheEvictor(), database);
        AtomicReference<DownloadManager> manager = new AtomicReference<>();
        AtomicReference<Download> completed = new AtomicReference<>();
        AtomicReference<Exception> failure = new AtomicReference<>();
        CountDownLatch finished = new CountDownLatch(1);
        AtomicReference<ExoPlayer> player = new AtomicReference<>();
        try (FixtureServer server = new FixtureServer(context)) {
            String url = server.url(hls ? "index.m3u8" : "video.mp4");
            DownloadRequest request = new DownloadRequest.Builder("test-" + System.nanoTime(), Uri.parse(url))
                    .setMimeType(hls ? MimeTypes.APPLICATION_M3U8 : MimeTypes.VIDEO_MP4).build();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                DownloadManager downloads = new DownloadManager(context, database, cache,
                        new DefaultHttpDataSource.Factory(), Runnable::run);
                downloads.setRequirements(new Requirements(0));
                downloads.addListener(new DownloadManager.Listener() {
                    @Override public void onDownloadChanged(DownloadManager ignored, Download download, Exception error) {
                        if (download.state == Download.STATE_COMPLETED) { completed.set(download); finished.countDown(); }
                        if (download.state == Download.STATE_FAILED) { failure.set(error); finished.countDown(); }
                    }
                });
                manager.set(downloads);
                downloads.addDownload(request);
                downloads.resumeDownloads();
            });
            assertTrue("Download must finish", finished.await(30, TimeUnit.SECONDS));
            assertNull("Download failed", failure.get());
            assertNotNull(completed.get());
            server.close();
            CacheDataSource.Factory localOnly = new CacheDataSource.Factory().setCache(cache)
                    .setUpstreamDataSourceFactory(null).setCacheWriteDataSinkFactory(null);
            // This is also the integrity check used before unlocking offline access at startup.
            new DefaultDownloaderFactory(localOnly).createDownloader(request).download(null);
            CountDownLatch ready = new CountDownLatch(1), ended = new CountDownLatch(1);
            AtomicReference<PlaybackException> playbackError = new AtomicReference<>();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                ExoPlayer exo = new ExoPlayer.Builder(context)
                        .setMediaSourceFactory(new DefaultMediaSourceFactory(localOnly)).build();
                player.set(exo);
                exo.addListener(new Player.Listener() {
                    @Override public void onPlaybackStateChanged(int state) {
                        if (state == Player.STATE_READY) ready.countDown();
                        if (state == Player.STATE_ENDED) ended.countDown();
                    }
                    @Override public void onPlayerError(PlaybackException error) {
                        playbackError.set(error); ready.countDown(); ended.countDown();
                    }
                });
                exo.setMediaItem(request.toMediaItem()); exo.prepare(); exo.play();
            });
            assertTrue("Local player must become ready", ready.await(15, TimeUnit.SECONDS));
            assertTrue("Local playback must finish", ended.await(15, TimeUnit.SECONDS));
            assertNull("Offline playback error", playbackError.get());
            if (hls) {
                cache.removeResource(server.url("segment-00.ts"));
                boolean rejected = false;
                try { new DefaultDownloaderFactory(localOnly).createDownloader(request).download(null); }
                catch (java.io.IOException | RuntimeException expected) { rejected = true; }
                assertTrue("A missing segment must not unlock offline access", rejected);
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                if (player.get() != null) player.get().release();
                if (manager.get() != null) manager.get().release();
            });
            cache.release(); database.close();
        }
    }

    static final class FixtureServer implements AutoCloseable {
        private final ServerSocket listener;
        private final ExecutorService worker = Executors.newSingleThreadExecutor();
        private final Context context;
        FixtureServer(Context context) throws Exception {
            this.context = context;
            listener = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
            worker.execute(() -> {
                while (!listener.isClosed()) {
                    try (Socket socket = listener.accept()) {
                        socket.setSoTimeout(5000);
                        BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                        String path = input.readLine().split(" ")[1].substring(1);
                        while (!input.readLine().isEmpty()) { }
                        if (path.startsWith("blocked")) {
                            socket.getOutputStream().write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.UTF_8));
                            socket.getOutputStream().flush();
                            continue;
                        }
                        byte[] content;
                        Context assets = InstrumentationRegistry.getInstrumentation().getContext();
                        try (InputStream source = assets.getAssets().open("offline-fixture/" + path)) {
                            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                            byte[] buffer = new byte[8192]; int count;
                            while ((count = source.read(buffer)) != -1) bytes.write(buffer, 0, count);
                            content = bytes.toByteArray();
                        }
                        String type = path.endsWith("m3u8") ? "application/x-mpegURL" : path.endsWith("ts") ? "video/mp2t" : "video/mp4";
                        socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: " + type
                                + "\r\nContent-Length: " + content.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                        socket.getOutputStream().write(content); socket.getOutputStream().flush();
                    } catch (Exception ignored) { }
                }
            });
        }
        String url(String path) { return "http://127.0.0.1:" + listener.getLocalPort() + "/" + path; }
        @Override public void close() throws Exception {
            listener.close(); worker.shutdownNow(); worker.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
