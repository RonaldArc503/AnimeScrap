package com.example.anime.player;

import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodeExoPlaybackControllerTest {
    private final Scheduler main = new Scheduler(), end = new Scheduler();
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private final List<String> retries = new ArrayList<>();
    private String url = "https://qa.invalid/a.mp4";
    private boolean loaded = true;
    private int fallbacks, successes;
    private final EpisodeExoPlaybackController.Callback callback = (EpisodeExoPlaybackController.Callback) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class[]{EpisodeExoPlaybackController.Callback.class}, (p, method, args) -> {
                switch (method.getName()) {
                    case "isPageLoadedSuccessfully": return loaded;
                    case "setPageLoadedSuccessfully": loaded = (boolean) args[0]; return null;
                    case "getCurrentExoVideoUrl": return url;
                    case "getSavedProgressMs": return 0L;
                    case "isCurrentEpisodeAv1Playback": return true;
                    case "onRetryExoPlayback": retries.add((String) args[0]); assertEquals(24000L, args[1]); return null;
                    case "onFallbackToWebView": fallbacks++; return null;
                    case "onServerLoadSuccess": successes++; return null;
                }
                return method.getReturnType() == boolean.class ? false : null;
            });
    private final EpisodeExoPlaybackController controller = new EpisodeExoPlaybackController(callback, state, main, end, () -> 5000L);
    private final Motor a = new Motor();
    { controller.setupPlayer(a.player); }

    private static final class Motor {
        Player.Listener listener;
        final ExoPlayer player = (ExoPlayer) Proxy.newProxyInstance(ExoPlayer.class.getClassLoader(), new Class[]{ExoPlayer.class}, (p, method, args) -> {
            switch (method.getName()) {
                case "addListener": listener = (Player.Listener) args[0]; return null;
                case "removeListener": return null;
                case "getCurrentPosition": return 24000L;
                case "getDuration": return 120000L;
                case "getPlayWhenReady": return true;
                case "getPlaybackState": return Player.STATE_READY;
            }
            return method.getReturnType() == boolean.class ? false : null;
        });
        void error() { listener.onPlayerError(new PlaybackException("test", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)); }
    }

    @Test public void currentErrorRetainsUrlAndPosition() {
        a.error(); main.runNext();
        assertEquals(java.util.Collections.singletonList(url), retries);
    }
    @Test public void dequeuedRetryCannotReplaceANewMotor() {
        a.error(); Runnable old = main.onlyTask();
        controller.invalidateTiming(); controller.setupPlayer(new Motor().player); url = "https://qa.invalid/b.mp4";
        old.run(); assertTrue(retries.isEmpty()); assertTrue(main.tasks.isEmpty());
    }
    @Test public void changedUrlRejectsRetryEvenIfTheMotorWasReused() {
        a.error(); url = "https://qa.invalid/b.mp4"; main.runNext(); assertTrue(retries.isEmpty());
    }
    @Test public void queuedRetryRespectsPauseAndBackground() {
        a.error(); state.setUserPaused(true); main.runNext(); assertTrue(retries.isEmpty());
        state.setUserPaused(false); a.error(); state.setActivityPaused(true); main.runNext(); assertTrue(retries.isEmpty());
    }
    @Test public void queuedFallbackAlsoBelongsToItsOriginalMotor() {
        loaded = false; a.error(); Runnable old = main.onlyTask();
        controller.setupPlayer(new Motor().player); old.run(); assertEquals(0, fallbacks);
    }
    @Test public void currentInitialErrorStillFallsBack() {
        loaded = false; a.error(); main.runNext(); assertEquals(1, fallbacks);
    }
    @Test public void oldListenerCannotConfirmANewAttempt() {
        Player.Listener old = a.listener; controller.setupPlayer(new Motor().player);
        old.onIsPlayingChanged(true); old.onPlaybackStateChanged(Player.STATE_READY);
        assertFalse(state.isPlaying()); assertEquals(0, successes); assertTrue(main.tasks.isEmpty());
    }
    @Test public void releaseRejectsEvenAnAlreadyDequeuedCallback() {
        a.error(); Runnable old = main.onlyTask(); controller.release(); old.run();
        assertTrue(retries.isEmpty()); assertTrue(main.tasks.isEmpty());
    }
    @Test public void retriesRemainBoundedForTheSameAttempt() {
        a.error(); main.runNext(); a.error(); main.runNext(); a.error(); main.runNext();
        assertEquals(2, retries.size()); assertEquals(1, fallbacks); assertEquals(2, controller.getErrorRetryCount());
    }
}
