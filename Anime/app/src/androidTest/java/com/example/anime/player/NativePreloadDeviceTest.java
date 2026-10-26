package com.example.anime.player;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import androidx.media3.common.C;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId;
import androidx.media3.exoplayer.upstream.Allocation;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.utils.BufferOptimizer;
import com.example.anime.video.NativeBufferPolicy;
import com.example.anime.video.VideoQualityManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
@UnstableApi
public class NativePreloadDeviceTest {
    private Context context;
    private SharedPreferences prefs;
    private Map<String, ?> original;

    @Before public void rememberPreferences() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs = context.getSharedPreferences("anime_settings", Context.MODE_PRIVATE);
        original = prefs.getAll();
    }

    @After public void restorePreferences() {
        SharedPreferences.Editor edit = prefs.edit();
        for (String key : new String[]{"enable_preload", "preload_mb"}) {
            Object value = original.get(key);
            if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) edit.putInt(key, (Integer) value);
            else edit.remove(key);
        }
        assertTrue(edit.commit());
    }

    @Test public void actualMedia3AllocatorStopsAtEachTargetButPreservesTimeThresholds() {
        for (int mb : new int[]{5, 10, 50}) {
            DefaultLoadControl control = BufferOptimizer.createLoadControl(new NativeBufferPolicy(true, mb));
            control.onPrepared();
            List<Allocation> allocated = new ArrayList<>();
            try {
                assertTrue(control.shouldContinueLoading(0, 0, 1));
                assertTrue(control.shouldContinueLoading(0, 3_000_000, 1));
                while (control.getAllocator().getTotalBytesAllocated() < mb * 1024 * 1024)
                    allocated.add(control.getAllocator().allocate());
                assertFalse("Byte target must affect loading: " + mb, control.shouldContinueLoading(0, 3_000_000, 1));
                assertTrue("Minimum time must survive a full allocator", control.shouldContinueLoading(0, 2_000_000, 1));
                MediaPeriodId id = new MediaPeriodId(new Object());
                assertFalse(control.shouldStartPlayback(Timeline.EMPTY, id, 999_000, 1, false, C.TIME_UNSET));
                assertTrue(control.shouldStartPlayback(Timeline.EMPTY, id, 1_000_000, 1, false, C.TIME_UNSET));
                assertFalse(control.shouldStartPlayback(Timeline.EMPTY, id, 1_999_000, 1, true, C.TIME_UNSET));
                assertTrue(control.shouldStartPlayback(Timeline.EMPTY, id, 2_000_000, 1, true, C.TIME_UNSET));
            } finally {
                for (Allocation allocation : allocated) control.getAllocator().release(allocation);
                control.onReleased();
            }
        }
        DefaultLoadControl disabled = BufferOptimizer.createLoadControl(new NativeBufferPolicy(false, 50));
        disabled.onPrepared();
        assertTrue(disabled.shouldContinueLoading(0, 2_499_000, 1));
        assertFalse(disabled.shouldContinueLoading(0, 2_500_000, 1));
        disabled.onReleased();
    }

    @Test public void settingsSnapshotAffectsNewControlWithoutMutatingAnExistingOne() {
        VideoQualityManager manager = new VideoQualityManager(context);
        manager.setPreloadEnabled(false); manager.setPreloadMB(50);
        DefaultLoadControl old = BufferOptimizer.createOptimalLoadControl(context);
        old.onPrepared();
        assertTrue(old.shouldContinueLoading(0, 0, 1));
        manager.setPreloadEnabled(true); manager.setPreloadMB(5);
        DefaultLoadControl next = BufferOptimizer.createOptimalLoadControl(context);
        next.onPrepared();
        assertTrue(next.shouldContinueLoading(0, 0, 1));
        assertFalse(old.shouldContinueLoading(0, 3_000_000, 1));
        assertTrue(next.shouldContinueLoading(0, 3_000_000, 1));
        manager.setPreloadMB(Integer.MAX_VALUE);
        assertEquals(50, new VideoQualityManager(context).getPreloadMB());
        old.onReleased(); next.onReleased();
    }

    @Test public void realEngineBuffersDifferentAmountsAndKeepsPlayingAfterPreferenceChanges() throws Exception {
        controlServer("rate=8388608&stall=0");
        long disabled = bufferedAfterPause(false, 10);
        long small = bufferedAfterPause(true, 5);
        long normal = bufferedAfterPause(true, 10);
        long large = bufferedAfterPause(true, 50);
        android.os.Bundle metric = new android.os.Bundle();
        metric.putString("stream", "\npausedBufferMs disabled=" + disabled + " five=" + small + " ten=" + normal + " fifty=" + large + "\n");
        InstrumentationRegistry.getInstrumentation().sendStatus(0, metric);
        assertTrue("Disabled must keep a small playable reserve: " + disabled, disabled >= 2000 && disabled <= 4500);
        assertTrue("10 MB must buffer more than 5 MB: " + small + "/" + normal, normal > small + 1000);
        assertTrue("50 MB must affect the real session: " + normal + "/" + large, large > normal + 8000);
    }

    private long bufferedAfterPause(boolean enabled, int mb) {
        VideoQualityManager manager = new VideoQualityManager(context);
        manager.setPreloadEnabled(enabled); manager.setPreloadMB(mb);
        try (ActivityScenario<NativePreloadTestActivity> scenario = launch(false)) {
            waitPlaying(scenario);
            AtomicLong position = new AtomicLong();
            scenario.onActivity(a -> { a.player.pause(); position.set(a.player.getCurrentPosition()); });
            AtomicLong stableSince = new AtomicLong();
            waitFor(scenario, a -> {
                if (a.player.isLoading() || a.player.getTotalBufferedDuration() < 2000) {
                    stableSince.set(0); return false;
                }
                if (stableSince.get() == 0) stableSince.set(SystemClock.uptimeMillis());
                return SystemClock.uptimeMillis() - stableSince.get() >= 700;
            }, 45000, "Paused preload did not settle");
            AtomicLong buffered = new AtomicLong();
            scenario.onActivity(a -> {
                assertNull(a.player.getPlayerError());
                assertEquals(640, a.player.getVideoFormat().width);
                buffered.set(a.player.getTotalBufferedDuration());
                manager.setPreloadEnabled(!enabled); manager.setPreloadMB(mb == 50 ? 5 : 50);
                assertEquals("Preference changes must preserve the paused position", position.get(), a.player.getCurrentPosition(), 100d);
                a.player.play();
            });
            waitPlaying(scenario);
            scenario.onActivity(a -> {
                androidx.media3.exoplayer.ExoPlayer active = a.player;
                long playingPosition = active.getCurrentPosition();
                manager.setPreloadEnabled(enabled); manager.setPreloadMB(mb);
                assertSame(active, a.player);
                assertTrue(active.isPlaying());
                assertEquals(playingPosition, active.getCurrentPosition(), 100d);
            });
            return buffered.get();
        }
    }

    @Test public void controlledStallRecoversAndSeekWorksWithPreloadOnAndOff() throws Exception {
        for (boolean enabled : new boolean[]{false, true}) {
            VideoQualityManager manager = new VideoQualityManager(context);
            manager.setPreloadEnabled(enabled); manager.setPreloadMB(5);
            controlServer("rate=3145728&stall=0");
            try (ActivityScenario<NativePreloadTestActivity> scenario = launch(false)) {
                waitPlaying(scenario);
                controlServer("stall=1");
                waitFor(scenario, a -> a.player.getPlaybackState() == androidx.media3.common.Player.STATE_BUFFERING, 18000, "Controlled starvation did not exhaust buffer");
                controlServer("stall=0");
                waitPlaying(scenario);
                scenario.onActivity(a -> a.player.seekTo(32000));
                waitFor(scenario, a -> a.player.isPlaying() && a.player.getCurrentPosition() >= 32000, 12000, "Seek did not recover");
                scenario.onActivity(a -> assertNull(a.player.getPlayerError()));
            } finally { controlServer("stall=0"); }
        }
    }

    @Test public void webProviderPlaybackContinuesWhenNativePreloadPreferencesChange() throws Exception {
        controlServer("rate=8388608&stall=0");
        try (ActivityScenario<NativePreloadTestActivity> scenario = launch(true)) {
            waitFor(scenario, a -> a.webPositionMs > 400, 12000, "Web video did not play");
            AtomicLong old = new AtomicLong();
            scenario.onActivity(a -> {
                assertNull(a.player); old.set(a.webPositionMs);
                VideoQualityManager manager = new VideoQualityManager(context);
                manager.setPreloadEnabled(false); manager.setPreloadMB(50);
            });
            waitFor(scenario, a -> a.player == null && a.webPositionMs > old.get() + 400, 6000, "Changing native preferences disturbed Web playback");
        }
    }

    private ActivityScenario<NativePreloadTestActivity> launch(boolean web) {
        return ActivityScenario.launch(new Intent(context, NativePreloadTestActivity.class).putExtra("web", web));
    }
    private void waitPlaying(ActivityScenario<NativePreloadTestActivity> scenario) {
        waitFor(scenario, a -> a.player.isPlaying() && a.player.getCurrentPosition() > 200, 15000, "Native decoder did not play");
    }
    private void waitFor(ActivityScenario<NativePreloadTestActivity> scenario, java.util.function.Predicate<NativePreloadTestActivity> check,
            long timeout, String message) {
        AtomicBoolean passed = new AtomicBoolean(); long end = SystemClock.uptimeMillis() + timeout;
        while (SystemClock.uptimeMillis() < end) {
            scenario.onActivity(a -> {
                if (a.player != null) assertNull(a.player.getPlayerError());
                passed.set(check.test(a));
            });
            if (passed.get()) return;
            SystemClock.sleep(100);
        }
        fail(message);
    }
    private void controlServer(String query) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL("http://127.0.0.1:8876/control?" + query).openConnection();
        connection.setConnectTimeout(3000); connection.setReadTimeout(3000);
        try { assertEquals(200, connection.getResponseCode()); } finally { connection.disconnect(); }
    }
}
