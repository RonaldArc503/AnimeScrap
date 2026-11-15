package com.example.anime.player;

import java.lang.reflect.Proxy;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodeWebResumeTest {
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private final EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
    private final EpisodePlaybackOrchestrator.Selection selection = new EpisodePlaybackOrchestrator.Selection();
    private final Scheduler queue = new Scheduler();
    private final Web web = new Web();
    private long now = 5000;
    private int monitors;
    private int nativeStarts;
    private int serverReads;
    private final WebJsExecutionGate gate = new WebJsExecutionGate(() -> now);
    private final EpisodePlaybackLifecycleCoordinator.Host host = (EpisodePlaybackLifecycleCoordinator.Host) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class[]{EpisodePlaybackLifecycleCoordinator.Host.class}, (p, method, args) -> {
                switch (method.getName()) {
                    case "getServerList": serverReads++; return java.util.Arrays.asList((com.example.anime.models.Server) null);
                    case "getCurrentServerDirectUrl": return "https://qa.invalid/embed";
                    case "playWithExoPlayer": nativeStarts++; return null;
                    case "isUltraStableWebViewMode": return true;
                    case "startWebViewProgressMonitor": monitors++; return null;
                }
                return method.getReturnType() == boolean.class ? false : null;
            });
    private final EpisodePlaybackLifecycleCoordinator lifecycle = new EpisodePlaybackLifecycleCoordinator(host, gate, views,
            state, active -> {}, selection, progress(() -> {}, force -> {}, () -> {}), queue, () -> now);
    { views.webViewPlayer = web; state.setPlayingBeforePause(true); lifecycle.onPause(); }

    @Test public void returningToAnExistingWebVideoDoesNotOpenItsEmbedInExoPlayer() {
        selection.setCurrentServerIndex(0);
        lifecycle.onStop(); now += 30_000;
        lifecycle.onStart(); lifecycle.onResume();
        assertEquals(0, nativeStarts);
        assertEquals(0, serverReads);
        now += 800; queue.runNext();
        assertEquals(1, monitors);
        assertTrue(web.scripts.get(web.scripts.size() - 1).contains("v.play();"));
    }

    @Test public void busyGateRequeuesAndResumesOnceItIsAvailable() {
        long token = gate.tryAcquireToken(0L); lifecycle.onResume();
        now += 800; queue.runNext(); assertEquals(250L, queue.onlyDelay()); assertEquals(1, web.scripts.size());
        gate.release(token); now += 500; queue.runNext();
        assertEquals(2, web.scripts.size()); assertEquals(1, monitors); assertTrue(queue.tasks.isEmpty());
        web.reply("null"); assertFalse(gate.isInFlight());
    }
    @Test public void repeatedBusySlotsStopAtTheDeadline() {
        gate.tryAcquireToken(0L); lifecycle.onResume(); now += 800; queue.runNext();
        now = 10000; queue.runNext();
        assertTrue(queue.tasks.isEmpty()); assertEquals(1, web.scripts.size()); assertEquals(0, monitors);
    }
    @Test public void pauseInvalidatesAnAlreadyDequeuedResume() {
        lifecycle.onResume(); Runnable old = queue.onlyTask(); lifecycle.onPause(); old.run();
        assertEquals(2, web.scripts.size()); assertEquals(0, monitors); assertTrue(queue.tasks.isEmpty());
    }
    @Test public void switchingServerRejectsTheOldRestorePosition() {
        lifecycle.onResume(); selection.setCurrentServerIndex(1); now += 800; queue.runNext();
        assertEquals(1, web.scripts.size()); assertEquals(0, monitors);
    }
    @Test public void manualPauseWhileWaitingIsPreserved() {
        gate.tryAcquireToken(0L); lifecycle.onResume(); now += 800; queue.runNext();
        state.setUserPaused(true); now += 2500; queue.runNext();
        String resume = web.scripts.get(web.scripts.size() - 1);
        assertEquals(WebPlayerScriptProvider.buildResumeOnResumeScript(0, 0, false), resume);
        assertTrue(state.isUserPaused());
    }
    @Test public void closeCancelsAllResumeRetries() {
        gate.tryAcquireToken(0L); lifecycle.onResume(); now += 800; queue.runNext();
        Runnable old = queue.onlyTask(); lifecycle.close(); old.run();
        assertTrue(queue.tasks.isEmpty()); assertEquals(0, monitors);
    }
}
