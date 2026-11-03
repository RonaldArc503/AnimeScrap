package com.example.anime.player;

import java.lang.reflect.Proxy;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodeWebBootstrapTest {
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private final EpisodePlaybackOrchestrator.Selection selection = new EpisodePlaybackOrchestrator.Selection();
    private final Scheduler queue = new Scheduler();
    private final Web web = new Web();
    private long now = 5000, generation;
    private int successes, failures, kicks, unconfirmed, reveals;
    private final EpisodeWebViewSetupHelper.Callback callback = (EpisodeWebViewSetupHelper.Callback) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class[]{EpisodeWebViewSetupHelper.Callback.class}, (p, method, args) -> {
                switch (method.getName()) {
                    case "isWebViewValid": return args[0] == web;
                    case "getWebBootstrapGeneration": return generation;
                    case "incrementWebBootstrapGeneration": return ++generation;
                    case "getWebBootstrapVerifyIntervalMs": return 2000L;
                    case "onServerLoadSuccess": successes++; state.setPlaying(true); return null;
                    case "onServerLoadFailed": failures++; return null;
                    case "onWebPlaybackUnconfirmed": unconfirmed++; return null;
                    case "onWebVideoReady": reveals++; return null;
                    case "forceWebAutoplayLoop": kicks++; return null;
                }
                return method.getReturnType() == boolean.class ? false : null;
            });
    private final EpisodeWebViewSetupHelper helper = new EpisodeWebViewSetupHelper(callback,
            new WebJsExecutionGate(() -> now), state, selection, queue, () -> now);
    { selection.setCurrentServerIndex(0); }
    private void sample(String result) { now += 2100; queue.runNext(); web.reply(result); }

    @Test public void playingFlagAloneDoesNotConfirmOrKickAnAlreadyStartingVideo() {
        helper.ensureWebPlaybackStarts(web); sample("\"playing,24\"");
        assertEquals(0, successes); assertEquals(0, kicks); assertTrue(state.isWebPlaybackStarting());
        sample("\"playing,26.1\""); assertEquals(1, successes); assertTrue(state.isPlaying());
    }
    @Test public void unpausedFrozenPositionDoesNotConfirm() {
        helper.ensureWebPlaybackStarts(web); sample("\"playing,24\""); sample("\"playing,24\"");
        assertEquals(0, successes);
    }
    @Test public void restoredJumpDoesNotLookLikeNaturalProgress() {
        helper.ensureWebPlaybackStarts(web); sample("\"playing,0\""); sample("\"playing,120\"");
        assertEquals(0, successes); sample("\"playing,122.1\""); assertEquals(1, successes);
    }
    @Test public void opaqueIframeRemainsUnconfirmedAndAvailable() {
        helper.ensureWebPlaybackStarts(web); sample("\"iframe-ready\"");
        assertEquals(0, successes); assertEquals(0, failures); assertEquals(1, unconfirmed);
    }
    @Test public void seekingIsNotKickedOrMarkedAsPlaying() {
        helper.ensureWebPlaybackStarts(web); sample("\"seeking\"");
        assertTrue(state.isWebPlaybackStarting()); assertEquals(0, kicks); assertEquals(0, successes);
    }
    @Test public void serverSwitchRejectsInFlightBootstrap() {
        helper.ensureWebPlaybackStarts(web); queue.runNext(); selection.setCurrentServerIndex(1);
        web.reply("\"playing,24\"");
        assertFalse(state.isWebPlaybackStarting()); assertTrue(queue.tasks.isEmpty()); assertEquals(0, successes);
    }
    @Test public void releaseRejectsLateJavascriptResults() {
        helper.ensureWebPlaybackStarts(web); queue.runNext(); helper.release(); web.reply("\"playing,24\"");
        assertFalse(state.isWebPlaybackStarting()); assertEquals(0, successes); assertEquals(0, failures);
    }
    @Test public void pausePreventsBothBootstrapAndDedicatedAutoplay() {
        state.setUserPaused(true); helper.ensureWebPlaybackStarts(web); queue.runNext(); helper.forceJKAnimeAutoplay(web);
        assertTrue(web.scripts.isEmpty()); assertEquals(0, kicks);
    }
    @Test public void budgetExpiresWithoutDispatchingMoreJavascript() {
        helper.ensureWebPlaybackStarts(web); now += 46000; queue.runNext();
        assertEquals(1, failures); assertTrue(web.scripts.isEmpty()); assertTrue(queue.tasks.isEmpty());
    }

    @Test public void presentedFrameRevealsOnceWithoutClaimingFrozenPlaybackSucceeded() {
        helper.ensureWebPlaybackStarts(web); sample("\"playing,24,1\"");
        assertEquals(1, reveals); assertEquals(0, successes);
        now += 250; queue.runNext();
        assertEquals(WebPlayerScriptProvider.SCRIPT_WEB_START_FRAME_PROBE, web.scripts.get(1));
        web.reply("\"playing,24,1\"");
        assertEquals(1, reveals); assertEquals(0, successes);
    }

    @Test public void restoredPositionMustBeReadyBeforeRevealingOrConfirming() {
        state.beginWebPlayback(120_000);
        helper.ensureWebPlaybackStarts(web); sample("\"playing,0.2,1\"");
        assertEquals(0, reveals); assertEquals(0, successes);
        now += 250; queue.runNext(); web.reply("\"seeking\"");
        now += 250; queue.runNext(); web.reply("\"playing,120,1\"");
        assertEquals(1, reveals); assertEquals(0, successes);
        now += 250; queue.runNext(); web.reply("\"playing,120.25,1\"");
        assertEquals(1, successes);
    }

    @Test public void startupChecksShareAdvancementWithTheProbe() {
        assertFalse(state.observeWebPlaybackStart(24, true, now));
        helper.ensureWebPlaybackStarts(web); now += 600; queue.runNext(); web.reply("\"playing,24.6\"");
        assertEquals(1, successes);
    }

    @Test public void canceledOrPausedFrameResultCannotRevealTheVideo() {
        helper.ensureWebPlaybackStarts(web); queue.runNext(); state.setUserPaused(true);
        web.reply("\"playing,24,1\""); assertEquals(0, reveals);
        state.setUserPaused(false); helper.ensureWebPlaybackStarts(web); now += 2500; queue.runNext();
        selection.setCurrentServerIndex(1); web.reply("\"playing,24,1\"");
        assertEquals(0, reveals); assertEquals(0, successes);
    }

    @Test public void fastReadsDoNotMultiplyAutoplayOrConsumeItsAttempts() {
        helper.ensureWebPlaybackStarts(web); now += 600; queue.runNext(); web.reply("\"loading\"");
        for (int i = 0; i < 20; i++) {
            now += 250; queue.runNext(); web.reply("\"loading\"");
        }
        long autoplay = web.scripts.stream().filter(WebPlayerScriptProvider.SCRIPT_BOOTSTRAP_AUTOPLAY::equals).count();
        assertEquals(3, autoplay); assertEquals(3, kicks); assertEquals(0, failures);
        assertEquals(250L, queue.onlyDelay());
        now = 17_001; queue.runNext(); web.reply("\"loading\"");
        assertEquals(2000L, queue.onlyDelay());
    }
}
