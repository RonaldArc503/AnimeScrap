package com.example.anime.player;

import java.lang.reflect.Proxy;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodeWebPlayPauseIntentTest {
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private final EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
    private final Web web = new Web();
    private int resumeTaps;
    private final Object host = Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{
            EpisodePlaybackActionCoordinator.Callback.class, EpisodePlaybackTimeCoordinator.TimeCoordinatorHost.class}, (p, method, args) -> {
                if (method.getName().equals("simulateUserTapOnWebViewCenter")) {
                    assertFalse("An explicit resume must clear manual pause before dispatch", state.isUserPaused());
                    resumeTaps++;
                }
                return method.getReturnType() == boolean.class ? false : null;
            });
    private final EpisodePlaybackTimeCoordinator time = new EpisodePlaybackTimeCoordinator(
            (EpisodePlaybackTimeCoordinator.TimeCoordinatorHost) host, views, null, null, null, new Scheduler(), state);
    private final EpisodePlaybackActionCoordinator actions = new EpisodePlaybackActionCoordinator(
            (EpisodePlaybackActionCoordinator.Callback) host, views, time, new Scheduler(), state);
    { views.webViewPlayer = web; }

    @Test public void manualResumeClearsPauseBeforeItsTrustedGesture() {
        state.setUserPaused(true); actions.togglePlayPause(); assertFalse(state.isUserPaused()); assertEquals(1, resumeTaps);
    }
    @Test public void manualPauseDuringConfirmationIsImmediateAndDoesNotTapAgain() {
        state.setWebPlaybackStarting(true); actions.togglePlayPause();
        assertTrue(state.isUserPaused()); assertFalse(state.isWebPlaybackStarting()); assertEquals(0, resumeTaps);
    }
}
