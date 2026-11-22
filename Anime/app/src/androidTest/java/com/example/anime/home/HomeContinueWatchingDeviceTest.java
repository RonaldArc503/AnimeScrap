package com.example.anime.home;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.WatchedManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.models.AnimeItem;
import com.example.anime.tracking.WatchTrackingRepository;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Reads the existing QA session only; never inserts, deletes or marks playback records. */
@RunWith(AndroidJUnit4.class)
public class HomeContinueWatchingDeviceTest {
    @Test public void newReleasesAndLaterPlaybackMoveToTheFrontAndRepeatedReadsKeepTheirDates() {
        Context original = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Context isolated = new ContextWrapper(original) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                SharedPreferences delegate = super.getSharedPreferences(name, mode);
                if (!"watch_history".equals(name)) return delegate;
                return (SharedPreferences) Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),
                        new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                            if ("edit".equals(method.getName())) throw new AssertionError("Presentation wrote history");
                            if ("getString".equals(method.getName())) return "";
                            return method.invoke(delegate, args);
                        });
            }
        };
        long now = System.currentTimeMillis();
        ContinueWatchingEntity a = activityRow("a", now - 6000, now - 4000);
        ContinueWatchingEntity b = activityRow("b", now - 5000, 0);
        ContinueWatchingEntity c = activityRow("c", now - 7000, 0);
        List<ContinueWatchingEntity> rows = new ArrayList<>(Arrays.asList(c, b, a));
        HomeContinueWatchingRepository repository = new HomeContinueWatchingRepository(isolated, () -> rows);
        assertEquals(a.getEpisodeUrl(), repository.prepare().items.get(0).getDetailUrl());
        b.setLastWatchedAt(now - 3000);
        assertEquals(b.getEpisodeUrl(), repository.prepare().items.get(0).getDetailUrl());
        ContinueWatchingEntity d = activityRow("d", now - 8000, now - 2000);
        rows.add(d);
        assertEquals(d.getEpisodeUrl(), repository.prepare().items.get(0).getDetailUrl());
        c.setLastWatchedAt(now - 1000);
        assertEquals(c.getEpisodeUrl(), repository.prepare().items.get(0).getDetailUrl());
        HomeContinueWatchingRepository.Snapshot reopened = repository.prepare();
        assertEquals(c.getEpisodeUrl(), reopened.items.get(0).getDetailUrl());
        assertEquals(now - 4000, a.getNewEpisodeDetectedAt());
        assertEquals(now - 2000, d.getNewEpisodeDetectedAt());
    }

    private static ContinueWatchingEntity activityRow(String name, long playedAt, long detectedAt) {
        String url = "https://jkanime.net/qa-activity-" + name + "/1";
        ContinueWatchingEntity row = new ContinueWatchingEntity("qa-activity-" + name, "QA Activity " + name,
                "fixture-poster", url, "jkanime");
        row.setEpisodeUrl(url); row.setEpisodeNumber(1);
        row.setLastWatchedAt(playedAt); row.setNewEpisodeDetectedAt(detectedAt);
        row.setHasNewEpisode(detectedAt > 0);
        return row;
    }

    @Test public void snapshotUsesWorkerAndNeverWritesPlaybackPreferences() {
        Context original = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Context guarded = new ContextWrapper(original) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                SharedPreferences delegate = super.getSharedPreferences(name, mode);
                if (!"video_progress".equals(name) && !"watch_history".equals(name)) return delegate;
                return (SharedPreferences) Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),
                        new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                            if ("edit".equals(method.getName())) throw new AssertionError("Presentation wrote " + name);
                            return method.invoke(delegate, args);
                        });
            }
        };
        HomeContinueWatchingRepository.Snapshot snapshot = new HomeContinueWatchingRepository(guarded).prepare();
        Set<String> identities = new HashSet<>();
        for (AnimeItem item : snapshot.items) {
            assertFalse(item.getTitulo().trim().isEmpty());
            assertTrue(WatchedManager.extractEpisodeNumber(item.getDetailUrl()) > 0);
            assertTrue(item.getReplayStartedAt() > 0L
                    || !WatchedManager.isWatched(original, item.getDetailUrl()));
            assertTrue("Duplicate series in Home", identities.add(
                    WatchTrackingRepository.get(original).identity(item.getTitulo(), item.getDetailUrl())));
        }
    }

    @Test public void uiThreadCannotRunPreparation() {
        AtomicReference<Exception> failure = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {
                new HomeContinueWatchingRepository(InstrumentationRegistry.getInstrumentation().getTargetContext()).prepare();
            } catch (Exception error) { failure.set(error); }
        });
        assertTrue(failure.get() instanceof IllegalStateException);
    }

    @Test public void watchedEpisodeAppearsOnlyWhileItsReplayHasProgress() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        long now = System.currentTimeMillis();
        ContinueWatchingEntity row = activityRow("replay-fixture", now, 0);
        row.setProgressMs(8_000L);
        Set<String> originalUrls = WatchedManager.getWatchedUrls(context);
        Set<String> originalKeys = WatchedManager.getCanonicalWatchedKeys(context);
        Set<String> watched = new HashSet<>(originalUrls);
        watched.add(WatchedManager.normalize(row.getEpisodeUrl()));
        try {
            WatchedManager.replaceWatchedUrls(context, watched, originalKeys);
            HomeContinueWatchingRepository repository =
                    new HomeContinueWatchingRepository(context, () -> java.util.Collections.singletonList(row));
            assertFalse(repository.prepare().items.stream().anyMatch(item -> row.getEpisodeUrl().equals(item.getDetailUrl())));

            row.setReplayStartedAt(now - 8_000L);
            AnimeItem replay = repository.prepare().items.stream()
                    .filter(item -> row.getEpisodeUrl().equals(item.getDetailUrl()))
                    .findFirst().orElseThrow(AssertionError::new);
            assertEquals(8_000L, replay.getProgressMs());
            assertEquals(row.getReplayStartedAt(), replay.getReplayStartedAt());
            assertTrue(WatchedManager.isWatched(context, replay.getDetailUrl()));
        } finally {
            WatchedManager.replaceWatchedUrls(context, originalUrls, originalKeys);
        }
    }

    @Test public void roomProgressBeatsStaleLegacyCopyWithoutWritingEitherSource() {
        Context original = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String url = "https://jkanime.net/qa-performance-fixture/12345/";
        ContinueWatchingEntity row = new ContinueWatchingEntity("qa-fixture", "QA Performance Fixture",
                "fixture-poster", url, "jkanime");
        row.setEpisodeUrl(url); row.setEpisodeNumber(12345);
        row.setProgressMs(10000); row.setDurationMs(100000);
        Context guarded = new ContextWrapper(original) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                SharedPreferences delegate = super.getSharedPreferences(name, mode);
                if (!"video_progress".equals(name) && !"watch_history".equals(name)) return delegate;
                return (SharedPreferences) Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),
                        new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                            if ("edit".equals(method.getName())) throw new AssertionError("Presentation wrote " + name);
                            if ("watch_history".equals(name) && "getString".equals(method.getName())) {
                                return "QA Performance Fixture|Episodio 12345|fixture-poster|" + url + "@@jkanime";
                            }
                            if ("video_progress".equals(name) && "getLong".equals(method.getName())) return 999999L;
                            return method.invoke(delegate, args);
                        });
            }
        };
        // The fixture is supplied in memory; no QA records enter Room or preferences.
        HomeContinueWatchingRepository.Snapshot snapshot = new HomeContinueWatchingRepository(guarded,
                () -> java.util.Collections.singletonList(row)).prepare();
        assertEquals(1, snapshot.items.size());
        assertEquals(10000, snapshot.items.get(0).getProgressMs());
        assertEquals(100000, snapshot.items.get(0).getDurationMs());
    }
}
