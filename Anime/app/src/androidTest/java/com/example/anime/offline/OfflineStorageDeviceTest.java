package com.example.anime.offline;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import androidx.media3.common.MimeTypes;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.scheduler.Requirements;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import com.example.anime.models.AnimeItem;
import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Uses local samples and synthetic metadata; no account or provider is contacted. */
@RunWith(AndroidJUnit4.class)
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class OfflineStorageDeviceTest {
    private void onMain(Runnable action) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action); }

    @Test public void workerDeletesExpiredMediaWithoutNetworkAndPreservesOtherPackageAndHistory() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences settings = context.getSharedPreferences("offline_settings", 0);
        SharedPreferences history = context.getSharedPreferences("video_progress", 0);
        boolean hadRetention = settings.contains("retention_days");
        int previousRetention = settings.getInt("retention_days", 14);
        String first = "expiry-a-" + System.nanoTime(), second = "expiry-b-" + System.nanoTime();
        String historyKey = "qa-offline-expiry-" + System.nanoTime();
        AtomicReference<OfflineDownloads> repository = new AtomicReference<>();
        CountDownLatch initialized = new CountDownLatch(1);
        onMain(() -> {
            OfflineDownloads store = OfflineDownloads.get(context);
            repository.set(store);
            store.whenReady(() -> store.cleanupExpired(initialized::countDown));
        });
        assertTrue("Offline index must initialize", initialized.await(30, TimeUnit.SECONDS));
        DownloadManager manager = repository.get().manager();
        AtomicReference<Requirements> oldRequirements = new AtomicReference<>();
        boolean[] wasPaused = new boolean[1];
        CountDownLatch downloaded = new CountDownLatch(2), removed = new CountDownLatch(2);
        AtomicReference<Exception> failure = new AtomicReference<>();
        Set<String> complete = new HashSet<>(), deleted = new HashSet<>();
        DownloadManager.Listener listener = new DownloadManager.Listener() {
            @Override public void onDownloadChanged(DownloadManager ignored, Download download, Exception error) {
                if (!first.equals(download.request.id) && !second.equals(download.request.id)) return;
                if (download.state == Download.STATE_COMPLETED && complete.add(download.request.id)) downloaded.countDown();
                if (download.state == Download.STATE_FAILED) {
                    failure.set(error == null ? new Exception("Sample download failed") : error);
                    downloaded.countDown();
                }
            }
            @Override public void onDownloadRemoved(DownloadManager ignored, Download download) {
                if ((first.equals(download.request.id) || second.equals(download.request.id)) && deleted.add(download.request.id)) removed.countDown();
            }
        };
        try (OfflineMediaDeviceTest.FixtureServer server = new OfflineMediaDeviceTest.FixtureServer(context)) {
            String url = server.url("video.mp4");
            onMain(() -> {
                oldRequirements.set(manager.getRequirements());
                wasPaused[0] = manager.getDownloadsPaused();
                manager.setRequirements(new Requirements(0));
                manager.addListener(listener);
                manager.addDownload(request(first, url));
                manager.addDownload(request(second, url));
                manager.resumeDownloads();
            });
            assertTrue("Both packages must finish", downloaded.await(30, TimeUnit.SECONDS));
            assertNull(failure.get());
            long now = System.currentTimeMillis();
            settings.edit().putInt("retention_days", 7)
                    .putLong("completed_" + first, now - 8 * OfflineStoragePolicy.DAY_MS)
                    .putLong("completed_" + second, now - 2 * OfflineStoragePolicy.DAY_MS).commit();
            history.edit().putLong(historyKey, 1234L).commit();
            // Both packages use the same URI. Their files must still have independent lifetimes.
            server.close();
            OneTimeWorkRequest cleanup = new OneTimeWorkRequest.Builder(OfflineCleanupWorker.class).build();
            WorkManager workers = WorkManager.getInstance(context);
            workers.enqueue(cleanup).getResult().get(10, TimeUnit.SECONDS);
            WorkInfo info = null;
            long timeout = System.currentTimeMillis() + 30_000;
            do {
                info = workers.getWorkInfoById(cleanup.getId()).get(5, TimeUnit.SECONDS);
                if (info != null && info.getState().isFinished()) break;
                Thread.sleep(100);
            } while (System.currentTimeMillis() < timeout);
            assertNotNull(info);
            assertEquals("Local cleanup worker must succeed", WorkInfo.State.SUCCEEDED, info.getState());
            assertNull(manager.getDownloadIndex().getDownload(first));
            assertNotNull(manager.getDownloadIndex().getDownload(second));
            Field cacheField = OfflineDownloads.class.getDeclaredField("cache");
            cacheField.setAccessible(true);
            SimpleCache cache = (SimpleCache) cacheField.get(repository.get());
            assertTrue("Expired file must be physically removed", cache.getCachedSpans("offline-media-v1:" + first + ":" + url).isEmpty());
            assertFalse("Unexpired package with the same URL must stay readable", cache.getCachedSpans("offline-media-v1:" + second + ":" + url).isEmpty());
            assertEquals("Watch progress must survive cleanup", 1234L, history.getLong(historyKey, 0));
        } finally {
            onMain(() -> { manager.removeDownload(first); manager.removeDownload(second); });
            assertTrue("Test samples must be removed", removed.await(20, TimeUnit.SECONDS));
            onMain(() -> {
                manager.removeListener(listener);
                if (oldRequirements.get() != null) manager.setRequirements(oldRequirements.get());
                if (wasPaused[0]) manager.pauseDownloads();
            });
            SharedPreferences.Editor restore = settings.edit().remove("completed_" + first).remove("completed_" + second);
            if (hadRetention) restore.putInt("retention_days", previousRetention); else restore.remove("retention_days");
            restore.commit();
            history.edit().remove(historyKey).commit();
        }
    }

    private DownloadRequest request(String id, String uri) {
        OfflineEpisode metadata = new OfflineEpisode();
        metadata.item = new AnimeItem("Offline QA", "Episodio 1", "", "https://jkanime.net/qa-" + id + "/1/", 0);
        metadata.owner = "offline-storage-test";
        metadata.language = "es";
        metadata.packageId = id;
        metadata.packageLabel = "Temporada QA";
        metadata.serverUrl = uri;
        metadata.isolatedCache = true;
        return new DownloadRequest.Builder(id, Uri.parse(uri)).setMimeType(MimeTypes.VIDEO_MP4).setData(metadata.encode()).build();
    }
}
