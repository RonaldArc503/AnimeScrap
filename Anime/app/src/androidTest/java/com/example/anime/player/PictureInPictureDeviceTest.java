package com.example.anime.player;

import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.R;
import com.example.anime.activities.EpisodeDetailActivity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import org.junit.Before;
import org.junit.After;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Runs the production Activity and PiP callbacks with a local video, no catalog or account changes. */
@RunWith(AndroidJUnit4.class)
@androidx.media3.common.util.UnstableApi
public class PictureInPictureDeviceTest {
    private android.content.SharedPreferences prefs;
    private boolean hadPreference, originalPreference;

    @Before public void savePicturePreference() {
        prefs = InstrumentationRegistry.getInstrumentation().getTargetContext()
                .getSharedPreferences("anime_settings", android.content.Context.MODE_PRIVATE);
        hadPreference = prefs.contains(VideoSettingsManager.KEY_PICTURE_IN_PICTURE);
        originalPreference = prefs.getBoolean(VideoSettingsManager.KEY_PICTURE_IN_PICTURE, false);
    }

    @After public void restorePicturePreference() {
        android.content.SharedPreferences.Editor edit = prefs.edit();
        if (hadPreference) edit.putBoolean(VideoSettingsManager.KEY_PICTURE_IN_PICTURE, originalPreference);
        else edit.remove(VideoSettingsManager.KEY_PICTURE_IN_PICTURE);
        assertTrue(edit.commit());
    }

    private Intent playerIntent() {
        com.example.anime.models.AnimeItem synthetic = new com.example.anime.models.AnimeItem("Prueba PiP", "", "", "https://example.invalid/qa-1", 0);
        synthetic.setFuente("qa");
        return new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), PictureInPictureTestActivity.class)
                .putExtra("anime_item", synthetic);
    }

    private void prepareLocalVideo(ActivityScenario<EpisodeDetailActivity> scenario) {
        scenario.onActivity(activity -> {
            try {
                Method surface = EpisodeDetailActivity.class.getDeclaredMethod("ensurePlaybackView", boolean.class);
                surface.setAccessible(true); surface.invoke(activity, false);
                ExoPlayer player = new ExoPlayer.Builder(activity).build();
                Field f = EpisodeDetailActivity.class.getDeclaredField("exoPlayer"); f.setAccessible(true); f.set(activity, player);
                PlayerView view = (PlayerView) field(activity, "exoPlayerView"); view.setPlayer(player); view.setVisibility(View.VISIBLE);
                ((EpisodePlaybackState)field(activity, "playbackState")).setUserPaused(false);
                player.setMediaItem(MediaItem.fromUri("asset:///phase5-video.mp4")); player.setRepeatMode(ExoPlayer.REPEAT_MODE_ALL);
                player.prepare(); player.play();
            } catch (Exception e) { throw new AssertionError(e); }
        });
        waitFor(scenario, false);
    }

    @Test public void disabledPreferenceHidesTheButtonAndPausesInsteadOfEnteringPictureInPicture() {
        assertTrue(prefs.edit().remove(VideoSettingsManager.KEY_PICTURE_IN_PICTURE).commit());
        try (ActivityScenario<EpisodeDetailActivity> scenario = ActivityScenario.launch(playerIntent())) {
            prepareLocalVideo(scenario);
            scenario.onActivity(a -> {
                assertEquals(View.GONE, a.findViewById(R.id.btnPictureInPicture).getVisibility());
                call(a, "onUserLeaveHint");
                assertFalse(a.isInPictureInPictureMode());
            });
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            scenario.onActivity(a -> assertFalse(((ExoPlayer)field(a, "exoPlayer")).getPlayWhenReady()));
        }
    }

    @Test public void enabledPreferenceAutomaticallyEntersPictureInPictureWhenLeaving() {
        assertTrue(prefs.edit().putBoolean(VideoSettingsManager.KEY_PICTURE_IN_PICTURE, true).commit());
        try (ActivityScenario<EpisodeDetailActivity> scenario = ActivityScenario.launch(playerIntent())) {
            prepareLocalVideo(scenario);
            scenario.onActivity(a -> {
                assertEquals(View.VISIBLE, a.findViewById(R.id.btnPictureInPicture).getVisibility());
                assertTrue(((ExoPlayer)field(a, "exoPlayer")).isPlaying());
                call(a, "onUserLeaveHint");
            });
            waitFor(scenario, true);
            scenario.onActivity(a -> {
                assertTrue(((ExoPlayer)field(a, "exoPlayer")).isPlaying());
                ((ExoPlayer)field(a, "exoPlayer")).pause();
            });
        }
    }

    @Test public void enabledPreferenceDoesNotAutomaticallyFloatAManuallyPausedVideo() {
        assertTrue(prefs.edit().putBoolean(VideoSettingsManager.KEY_PICTURE_IN_PICTURE, true).commit());
        try (ActivityScenario<EpisodeDetailActivity> scenario = ActivityScenario.launch(playerIntent())) {
            prepareLocalVideo(scenario);
            scenario.onActivity(a -> {
                ((ExoPlayer)field(a, "exoPlayer")).pause();
                call(a, "onUserLeaveHint");
                assertFalse(a.isInPictureInPictureMode());
            });
        }
    }

    private static Object field(EpisodeDetailActivity activity, String name) {
        try { Field f = EpisodeDetailActivity.class.getDeclaredField(name); f.setAccessible(true); return f.get(activity); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    private static void call(EpisodeDetailActivity activity, String name) {
        try { Method method = EpisodeDetailActivity.class.getDeclaredMethod(name); method.setAccessible(true); method.invoke(activity); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    @Test public void nativeVideoAdvancesInPictureInPictureAndReturnsToTheSamePosition() {
        assertTrue(prefs.edit().putBoolean(VideoSettingsManager.KEY_PICTURE_IN_PICTURE, true).commit());
        try (ActivityScenario<EpisodeDetailActivity> scenario = ActivityScenario.launch(playerIntent())) {
            prepareLocalVideo(scenario);
            AtomicLong before = new AtomicLong();
            scenario.onActivity(a -> { before.set(((ExoPlayer)field(a, "exoPlayer")).getCurrentPosition()); call(a, "enterPicturePlayer"); });
            waitFor(scenario, true); SystemClock.sleep(1600);
            scenario.onActivity(a -> {
                ExoPlayer player = (ExoPlayer)field(a, "exoPlayer"); assertTrue(player.isPlaying());
                assertTrue("Playback paused in PiP", player.getCurrentPosition() > before.get() + 700);
                assertEquals(View.GONE, a.findViewById(R.id.customControlsContainer).getVisibility());
                before.set(player.getCurrentPosition());
            });
            scenario.onActivity(a -> a.sendBroadcast(new Intent(a.getPackageName() + ".PIP_TOGGLE").setPackage(a.getPackageName())));
            SystemClock.sleep(200);
            scenario.onActivity(a -> assertFalse(((ExoPlayer)field(a, "exoPlayer")).getPlayWhenReady()));
            scenario.onActivity(a -> a.sendBroadcast(new Intent(a.getPackageName() + ".PIP_TOGGLE").setPackage(a.getPackageName())));
            SystemClock.sleep(200);
            scenario.onActivity(a -> assertTrue(((ExoPlayer)field(a, "exoPlayer")).getPlayWhenReady()));
            scenario.onActivity(a -> a.startActivity(new Intent(a, a.getClass()).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)));
            long end = SystemClock.uptimeMillis() + 8000;
            AtomicBoolean expanded = new AtomicBoolean();
            while (!expanded.get() && SystemClock.uptimeMillis() < end) {
                scenario.onActivity(a -> expanded.set(!a.isInPictureInPictureMode())); SystemClock.sleep(100);
            }
            SystemClock.sleep(300);
            scenario.onActivity(a -> {
                assertFalse(a.isInPictureInPictureMode()); ExoPlayer player = (ExoPlayer)field(a, "exoPlayer");
                assertTrue(player.isPlaying()); assertTrue("Returning restored a stale position", player.getCurrentPosition() >= before.get());
                player.pause();
            });
        }
    }
    private void waitFor(ActivityScenario<EpisodeDetailActivity> scenario, boolean picture) {
        AtomicBoolean ready = new AtomicBoolean(); long end = SystemClock.uptimeMillis() + 12000;
        while (SystemClock.uptimeMillis() < end) {
            scenario.onActivity(a -> {
                ExoPlayer player = (ExoPlayer)field(a, "exoPlayer");
                ready.set(player.isPlaying() && player.getVideoSize().width > 0
                        && (!picture || a.isInPictureInPictureMode()));
            });
            if (ready.get()) return;
            SystemClock.sleep(100);
        }
        fail(picture ? "Picture-in-Picture did not start" : "Local native video did not play");
    }
}
