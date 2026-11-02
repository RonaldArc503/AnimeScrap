package com.example.anime.player;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import com.google.common.collect.ImmutableList;
import java.lang.reflect.Proxy;
import org.junit.Test;
import static org.junit.Assert.*;

public class ExoPlayerStallMonitorTest {
    private final EpisodeControlsTestSupport.Scheduler queue = new EpisodeControlsTestSupport.Scheduler();
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private long now = 100_000L;
    private boolean intent = true, adaptive, jk;
    private int playerState = Player.STATE_BUFFERING, suppression, failed, web, reductions;
    private Player.Listener listener;
    private final ExoPlayer player = (ExoPlayer) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{ExoPlayer.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getPlayWhenReady": return intent;
                    case "getPlaybackState": return playerState;
                    case "getPlaybackSuppressionReason": return suppression;
                    case "getCurrentPosition": return 120_000L;
                    case "getCurrentTracks": return tracks(adaptive);
                    case "addListener": listener = (Player.Listener) args[0]; return null;
                }
                if (method.getReturnType() == boolean.class) return false;
                if (method.getReturnType() == long.class) return 0L;
                return null;
            });
    private Player current = player;
    private final ExoPlayerStallMonitor monitor = new ExoPlayerStallMonitor(null,
            new ExoPlayerStallMonitor.Callback() {
                public Player getPlayer() { return current; }
                public DefaultTrackSelector getTrackSelector() { return null; }
                public boolean isPageLoadedSuccessfully() { return true; }
                public boolean isCurrentServerJkLike() { return jk; }
                public void onFallbackToWebView() { web++; }
                public void onServerLoadFailed() { failed++; }
            }, state, queue, () -> now) {
        @Override public void applyStabilityFallback() { reductions++; }
    };

    private static Tracks tracks(boolean adaptive) {
        Format one = new Format.Builder().setSampleMimeType("video/avc").setHeight(720).build();
        TrackGroup group = adaptive ? new TrackGroup(one, one.buildUpon().setHeight(480).build()) : new TrackGroup(one);
        return new Tracks(ImmutableList.of(new Tracks.Group(group, adaptive,
                adaptive ? new int[]{C.FORMAT_HANDLED, C.FORMAT_HANDLED} : new int[]{C.FORMAT_HANDLED},
                adaptive ? new boolean[]{true, false} : new boolean[]{true})));
    }

    private void tick() { now += queue.onlyDelay(); queue.runNext(); }

    @Test public void singleQualityRecoversAtEightSecondsWithoutContradictoryCooldown() {
        monitor.onBuffering(); assertEquals(8000L, queue.onlyDelay()); tick();
        assertEquals(1, failed); assertEquals(0, reductions); assertTrue(queue.tasks.isEmpty());
    }
    @Test public void adaptiveBufferingEscalatesAtEightSixteenAndTwentyFourSeconds() {
        adaptive = true; monitor.onBuffering(); tick(); assertEquals(1, reductions);
        tick(); assertEquals(2, reductions); assertEquals(0, failed);
        tick(); assertEquals(1, failed); assertTrue(queue.tasks.isEmpty());
    }
    @Test public void readyCancelsEvenAnAlreadyDequeuedWatchdog() {
        monitor.onBuffering(); Runnable old = queue.onlyTask(); monitor.onReady(); old.run();
        assertEquals(0, failed); assertTrue(queue.tasks.isEmpty());
    }
    @Test public void stoppedPositionMonitorCannotRequeueAnAlreadyDequeuedTick() {
        monitor.start(); Runnable old = queue.onlyTask(); monitor.stop(); old.run();
        assertTrue(queue.tasks.isEmpty());
    }
    @Test public void pauseBackgroundSuppressionAndChangedPlayerNeverRecover() {
        monitor.onBuffering(); state.setUserPaused(true); tick(); assertEquals(0, failed);
        state.setUserPaused(false); monitor.onBuffering(); state.setActivityPaused(true); tick();
        state.setActivityPaused(false); monitor.onBuffering(); suppression = 1; tick();
        suppression = 0; monitor.onBuffering(); current = null; tick();
        assertEquals(0, failed); assertTrue(queue.tasks.isEmpty());
    }
    @Test public void jkSingleQualityFallsBackToWebAndReleaseInvalidatesOldWork() {
        jk = true; monitor.onBuffering(); tick(); assertEquals(1, web);
        monitor.onBuffering(); Runnable old = queue.onlyTask(); monitor.release(); old.run();
        assertEquals(1, web); assertTrue(queue.tasks.isEmpty());
    }
    private EpisodeExoPlaybackController connectController() {
        EpisodeExoPlaybackController.Callback callback = (EpisodeExoPlaybackController.Callback)
                Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[]{EpisodeExoPlaybackController.Callback.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "onStallBuffering": monitor.onBuffering(); break;
                        case "onWatchBufferingIntent": monitor.scheduleLongBufferingCheck(); break;
                        case "onStopStallMonitor": monitor.stop(); break;
                        case "onCancelLongBufferingCheck": monitor.cancelLongBufferingCheck(); break;
                    }
                    if (method.getReturnType() == boolean.class) return true;
                    return null;
                });
        EpisodeExoPlaybackController controller = new EpisodeExoPlaybackController(callback, state);
        controller.setupPlayer(player);
        return controller;
    }

    @Test public void isPlayingFalseDuringBufferingDoesNotCancelTheWatchdog() {
        connectController();
        listener.onPlaybackStateChanged(Player.STATE_BUFFERING);
        listener.onIsPlayingChanged(false);
        assertEquals(8000L, queue.onlyDelay());
        intent = false; state.setUserPaused(true); listener.onIsPlayingChanged(false);
        assertTrue(queue.tasks.isEmpty());
    }
    @Test public void intentAndSuppressionChangesRearmBufferingWithoutAnIsPlayingTransition() {
        EpisodeExoPlaybackController controller = connectController(); monitor.onBuffering();
        intent = false; controller.handlePlaybackIntentChanged(player); assertTrue(queue.tasks.isEmpty());
        intent = true; controller.handlePlaybackIntentChanged(player); assertEquals(8000L, queue.onlyDelay());
        suppression = 1; controller.handlePlaybackIntentChanged(player); assertTrue(queue.tasks.isEmpty());
        suppression = 0; controller.handlePlaybackIntentChanged(player); assertEquals(8000L, queue.onlyDelay());
        state.setActivityPaused(true); intent = false; controller.handlePlaybackIntentChanged(player);
        assertTrue(queue.tasks.isEmpty());
        state.setActivityPaused(false); intent = true; controller.handlePlaybackIntentChanged(player);
        assertEquals(8000L, queue.onlyDelay());
    }
}
