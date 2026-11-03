package com.example.anime.player;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodeWebStartupGuardsTest {
    private final Web web = new Web();
    private final EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private final EpisodePlaybackOrchestrator.Selection selection = new EpisodePlaybackOrchestrator.Selection();
    private int kicks;
    private long bootstrap;
    private final EpisodePlaybackEngineCoordinator.Host host = (EpisodePlaybackEngineCoordinator.Host) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class[]{EpisodePlaybackEngineCoordinator.Host.class}, (p, method, args) -> {
                switch (method.getName()) {
                    case "getSavedProgressMs": return 0L;
                    case "incrementWebBootstrapGeneration": return ++bootstrap;
                    case "dispatchCenterTap": case "simulateUserTapOnWebViewCenter": case "forceWebAutoplayLoop":
                    case "forceJKAnimeAutoplay": kicks++; return null;
                }
                return method.getReturnType() == boolean.class ? false : null;
            });
    private final EpisodePlaybackEngineCoordinator engine = new EpisodePlaybackEngineCoordinator(host, views, state, selection);
    { views.webViewPlayer = web; selection.setCurrentServerIndex(0); }
    private void start() { engine.playWithWebView("https://byse.qa.invalid/embed"); }
    private void runPosted() { for (Runnable task : new ArrayList<>(web.posted)) task.run(); }

    @Test public void currentAttemptStillGetsItsAutoplayAttempts() {
        start(); runPosted(); assertTrue(kicks > 0);
    }
    @Test public void delayedStartupRespectsManualPause() {
        start(); state.setUserPaused(true); runPosted(); assertEquals(0, kicks);
    }
    @Test public void delayedStartupRespectsBackground() {
        start(); state.setActivityPaused(true); runPosted(); assertEquals(0, kicks);
    }
    @Test public void playingCandidateIsNotPausedByASyntheticTap() {
        start(); state.setWebPlaybackStarting(true); runPosted(); assertEquals(0, kicks);
    }
    @Test public void changingSelectionRejectsAnAlreadyDequeuedAttempt() {
        start(); selection.setCurrentServerIndex(1); int scripts = web.scripts.size(); runPosted();
        assertEquals(0, kicks); assertEquals(scripts, web.scripts.size());
    }
    @Test public void loadingAnotherPageOnTheSameViewInvalidatesOldStartupTasks() {
        start(); List<Runnable> old = new ArrayList<>(web.posted);
        engine.playWithWebView("https://byse.qa.invalid/new");
        for (Runnable task : old) task.run();
        assertEquals(0, kicks);
    }
    @Test public void releaseRejectsOldStartupAndResizeTasks() {
        start(); int scripts = web.scripts.size(); engine.release(); runPosted();
        assertEquals(0, kicks); assertEquals(scripts, web.scripts.size());
    }
    @Test public void hiddenWebSurfaceCannotReceiveAutoplay() {
        start(); web.visibility = android.view.View.GONE; runPosted(); assertEquals(0, kicks);
    }
}
