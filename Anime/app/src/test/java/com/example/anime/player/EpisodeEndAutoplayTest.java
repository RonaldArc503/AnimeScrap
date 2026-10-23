package com.example.anime.player;

import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import org.junit.Test;
import java.lang.reflect.Proxy;
import static org.junit.Assert.*;

/** Eventos reales de fin con motor y preferencias sustituidos, sin red ni datos del usuario. */
public class EpisodeEndAutoplayTest {
    private boolean enabled = true, triggered, watched;
    private Boolean nextAvailable = true;
    private int navigations, returns;
    private Player.Listener listener;

    private Object respond(String method) {
        switch (method) {
            case "isAutoNextAtEndEnabled": return enabled;
            case "isAutoNextTriggered": return triggered;
            case "isEpisodeMarkedWatched": return watched;
            case "getNextEpisodeAvailable": return nextAvailable;
            case "onMarkEpisodeWatched": watched = true; return null;
            case "onTriggerAutoNext": triggered = true; navigations++; return null;
            case "onReturnToOriginAfterFinalEpisode": triggered = true; returns++; return null;
            default: return null;
        }
    }

    private void nativePlayer() {
        EpisodeExoPlaybackController.Callback callback = (EpisodeExoPlaybackController.Callback)
                Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] { EpisodeExoPlaybackController.Callback.class },
                        (proxy, method, args) -> respond(method.getName()));
        ExoPlayer player = (ExoPlayer) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] { ExoPlayer.class }, (proxy, method, args) -> {
                    if (method.getName().equals("addListener")) listener = (Player.Listener) args[0];
                    return null;
                });
        new EpisodeExoPlaybackController(callback, new EpisodePlaybackState()).setupPlayer(player);
    }

    private EpisodeWebTimingCoordinator webPlayer() {
        EpisodeWebTimingCoordinator.Callback callback = (EpisodeWebTimingCoordinator.Callback)
                Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] { EpisodeWebTimingCoordinator.Callback.class },
                        (proxy, method, args) -> respond(method.getName()));
        return new EpisodeWebTimingCoordinator(callback, new WebJsExecutionGate());
    }

    @Test public void nativeEndWithAutoplayDisabledMarksWatchedAndStays() {
        enabled = false;
        nativePlayer();
        listener.onPlaybackStateChanged(Player.STATE_ENDED);
        assertTrue(watched);
        assertFalse(triggered);
        assertEquals(0, navigations);
    }

    @Test public void nativeEndWithAutoplayEnabledNavigatesOnlyOnce() {
        nativePlayer();
        listener.onPlaybackStateChanged(Player.STATE_ENDED);
        listener.onPlaybackStateChanged(Player.STATE_ENDED);
        assertEquals(1, navigations);
        assertTrue(watched);
    }

    @Test public void nativeEndReadsSettingAtEventTime() {
        nativePlayer();
        enabled = false;
        listener.onPlaybackStateChanged(Player.STATE_ENDED);
        assertEquals(0, navigations);
        enabled = true;
        listener.onPlaybackStateChanged(Player.STATE_ENDED);
        assertEquals(1, navigations);
    }

    @Test public void webEndWithAutoplayDisabledStaysWithNextAvailable() {
        enabled = false;
        webPlayer().onPlaybackEnded();
        assertEquals(0, navigations);
        assertEquals(0, returns);
        assertFalse(triggered);
    }

    @Test public void webFinalEpisodeDoesNotCloseScreenWhenAutoplayDisabled() {
        enabled = false;
        nextAvailable = false;
        webPlayer().onPlaybackEnded();
        assertEquals(0, returns);
        assertFalse(triggered);
    }

    @Test public void webEndWithAutoplayEnabledNavigatesOnlyOnce() {
        EpisodeWebTimingCoordinator web = webPlayer();
        web.onPlaybackEnded();
        web.onPlaybackEnded();
        assertEquals(1, navigations);
    }

    @Test public void webFinalEpisodeKeepsExistingReturnWhenAutoplayEnabled() {
        nextAvailable = false;
        webPlayer().onPlaybackEnded();
        assertEquals(0, navigations);
        assertEquals(1, returns);
    }

    @Test public void webEndReadsSettingAtEventTime() {
        EpisodeWebTimingCoordinator web = webPlayer();
        enabled = false;
        web.onPlaybackEnded();
        enabled = true;
        web.onPlaybackEnded();
        assertEquals(1, navigations);
    }
}
