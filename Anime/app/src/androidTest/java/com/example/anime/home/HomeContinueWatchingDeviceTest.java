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
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Reads the existing QA session only; never inserts, deletes or marks playback records. */
@RunWith(AndroidJUnit4.class)
public class HomeContinueWatchingDeviceTest {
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
            assertFalse(WatchedManager.isWatched(original, item.getDetailUrl()));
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
