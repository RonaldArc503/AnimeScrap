package com.example.anime.player;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class WebPlaybackProbeControllerTest {
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private final Scheduler queue = new Scheduler();
    private final Web web = new Web();
    private long now = 5000, progressAt;
    private float current;
    private int starts, stalls;
    private final WebJsExecutionGate gate = new WebJsExecutionGate(() -> now);
    private final WebPlaybackProbeController controller = new WebPlaybackProbeController(new WebPlaybackProbeController.ProbeCallback() {
        public boolean isPlaying() { return state.isPlaying(); }
        public boolean isUserPaused() { return state.isUserPaused(); }
        public boolean isActivityPaused() { return state.isActivityPaused(); }
        public boolean isWebPlaybackStarting() { return state.isWebPlaybackStarting(); }
        public void onPlaybackCandidate(boolean value) { state.setWebPlaybackStarting(value); }
        public boolean observePlaybackStart(double seconds, boolean candidate, long at) {
            return state.observeWebPlaybackStart(seconds, candidate, at);
        }
        public boolean isLastKnownWebPaused() { return false; }
        public boolean isUltraStableWebViewMode() { return false; }
        public float getLastKnownWebCurrentTimeSec() { return current; }
        public long getLastWebPlaybackProgressAt() { return progressAt; }
        public void onWebPlaybackProgress(float value, long at) { current = value; progressAt = at; }
        public boolean isCurrentServerMoonLike() { return false; }
        public long getCurrentServerStartedAtMs() { return 0; }
        public String getCurrentPlaybackHost() { return "byse.qa.invalid"; }
        public void onPlaybackStarted() { starts++; state.setPlaying(true); }
        public void onPlaybackStallTimeout() { stalls++; }
    }, gate, queue, () -> now);

    private void sample(String result) {
        now += 2500; queue.runNext(); web.reply(result);
    }

    @Test public void pausedRestoredPositionDoesNotConfirmPlayback() {
        controller.startProbe(web); sample("\"video,24,4,0\"");
        assertEquals(0, starts); assertEquals(0f, current, 0f);
    }
    @Test public void onlyAdvancementConfirmsAndDoesNotTapAPendingPlayingVideo() {
        controller.startProbe(web); sample("\"video,24,4,1\"");
        assertEquals(0, starts); assertTrue(state.isWebPlaybackStarting());
        controller.forceWebAutoplayLoop(web); controller.simulateUserTapOnWebViewCenter(web, false);
        assertEquals(1, web.scripts.size()); assertEquals(0, web.touches);
        sample("\"video,26.5,4,1\"");
        assertEquals(1, starts); assertEquals(26.5f, current, 0.01f); assertFalse(state.isWebPlaybackStarting());
    }
    @Test public void unpausedButFrozenVideoDoesNotConfirm() {
        controller.startProbe(web); sample("\"video,24,4,1\""); sample("\"video,24,4,1\"");
        assertEquals(0, starts);
    }
    @Test public void restoringASeekDoesNotDispatchAnAutoplayTouch() {
        controller.startProbe(web); sample("\"video,24,4,0,1\"");
        assertTrue(state.isWebPlaybackStarting()); assertEquals(0, starts); assertEquals(1, web.scripts.size());
    }
    @Test public void canceledInFlightResultCannotUpdateStateOrRestartTheProbe() {
        controller.startProbe(web); queue.runNext(); controller.cancelProbe();
        web.reply("\"video,24,4,1\"");
        assertEquals(0, starts); assertFalse(state.isWebPlaybackStarting());
        assertTrue(queue.tasks.isEmpty()); assertFalse(gate.isInFlight());
    }
    @Test public void oldResultCannotReleaseTheNewProbeSlot() {
        controller.startProbe(web); queue.runNext();
        controller.startProbe(web); now += 3000; queue.runNext();
        web.reply("\"video,24,4,1\"");
        assertTrue(gate.isInFlight()); assertFalse(state.isWebPlaybackStarting());
        web.reply("\"video,1,4,1\""); assertFalse(gate.isInFlight());
    }
    @Test public void pauseOrBackgroundBeforeResultRejectsIt() {
        controller.startProbe(web); queue.runNext(); state.setActivityPaused(true);
        web.reply("\"video,24,4,1\""); assertFalse(state.isWebPlaybackStarting());
        state.setActivityPaused(false); controller.startProbe(web); now += 2500; queue.runNext();
        state.setUserPaused(true); web.reply("\"video,26,4,1\"");
        assertEquals(0, starts); assertTrue(queue.tasks.isEmpty());
    }
    @Test public void autoplayAndTouchesRespectManualPauseAndBackground() {
        state.setUserPaused(true);
        controller.forceWebAutoplayLoop(web); controller.simulateUserTapOnWebViewCenter(web, false); controller.dispatchCenterTap(web);
        state.setUserPaused(false); state.setActivityPaused(true);
        controller.forceWebAutoplayLoop(web); controller.simulateUserTapOnWebViewCenter(web, false); controller.dispatchCenterTap(web);
        assertEquals(0, web.scripts.size()); assertEquals(0, web.touches);
        assertTrue(queue.tasks.isEmpty());
    }
    @Test public void alreadyDequeuedAutoplayTouchIsInvalidAfterCancellation() {
        controller.simulateUserTapOnWebViewCenter(web, false);
        Runnable old = queue.onlyTask(); controller.cancelProbe(); int reads = web.visibilityReads; old.run();
        assertEquals(reads, web.visibilityReads);
    }
    @Test public void releasedControllerCannotStartAgain() {
        controller.release(); controller.startProbe(web); controller.forceWebAutoplayLoop(web);
        assertTrue(queue.tasks.isEmpty()); assertTrue(web.scripts.isEmpty()); assertEquals(0, stalls);
    }
}
