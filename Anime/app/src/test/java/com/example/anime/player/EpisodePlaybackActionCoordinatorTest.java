package com.example.anime.player;

import org.junit.Test;

import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodePlaybackActionCoordinatorTest {
    @Test public void buttonsKeepTenSecondSeeksAndDefaultTimer() {
        Fixture f = new Fixture();
        f.actions.onRewindClicked();
        assertEquals(40_000, f.host.position);
        assertEquals(3500, f.controlsQueue.onlyDelay());
        f.actions.onForwardClicked();
        assertEquals(50_000, f.host.position);
        assertEquals(1, f.controlsQueue.tasks.size());
    }

    @Test public void openingKeepsEightySevenSecondsAndSessionToast() {
        Fixture f = new Fixture();
        f.actions.onSkipOpeningClicked();
        assertEquals(137_000, f.host.position);
        assertEquals("seek:137000", f.host.events.get(0));
        assertEquals("opening", f.host.events.get(1));
        f.actions.onSkipOpeningClicked();
        assertEquals(200_000, f.host.position);
        assertEquals(1, f.host.openingToasts);
        // La transicion de episodio conserva la propiedad del reset de esta bandera.
        f.host.openingToastShown = false;
        f.actions.onSkipOpeningClicked();
        assertEquals(2, f.host.openingToasts);
    }

    @Test public void nativePlayPauseKeepsUserPauseAndTimer() {
        Fixture f = new Fixture();
        f.actions.onPlayPauseClicked();
        assertFalse(f.host.playing);
        assertTrue(f.host.state.isUserPaused());
        assertTrue(f.host.events.contains("cancelBuffering"));
        assertEquals(3500, f.controlsQueue.onlyDelay());
        f.actions.onPlayPauseClicked();
        assertTrue(f.host.playing);
        assertFalse(f.host.state.isUserPaused());
    }

    @Test public void doubleTapSeeksWithoutShowingControlsOrStartingTimer() {
        Fixture f = new Fixture();
        f.actions.onDoubleTapSeek(-10000, false);
        assertEquals(40_000, f.host.position);
        f.actions.onDoubleTapSeek(10000, true);
        assertEquals(50_000, f.host.position);
        assertTrue(f.controlsQueue.tasks.isEmpty());
    }

    @Test public void doubleTapCenterTogglesWithoutStartingTimer() {
        Fixture f = new Fixture();
        f.actions.onDoubleTapTogglePlayPause();
        assertFalse(f.host.playing);
        assertTrue(f.host.state.isUserPaused());
        assertTrue(f.controlsQueue.tasks.isEmpty());
    }

    @Test public void seekBarBindsToActionsAndTimeWithoutActivityBridge() {
        Fixture f = new Fixture();
        f.actions.startControlsTimer();
        f.actions.onSeekTrackingStarted();
        assertTrue(f.host.state.isSeeking());
        assertTrue(f.controlsQueue.tasks.isEmpty());
        assertEquals(200_000, f.actions.getVideoDurationMs());
        EpisodeControlsBinder.finishSeekTracking(750, f.actions);
        assertEquals(150_000, f.host.position);
        assertFalse(f.host.state.isSeeking());
        assertEquals(3500, f.controlsQueue.onlyDelay());
    }

    @Test public void unknownDurationClosesActualActionTracking() {
        Fixture f = new Fixture();
        f.host.duration = 0;
        f.actions.onSeekTrackingStarted();
        EpisodeControlsBinder.finishSeekTracking(750, f.actions);
        assertEquals(50_000, f.host.position);
        assertFalse(f.host.state.isSeeking());
        assertEquals(3500, f.controlsQueue.onlyDelay());
    }

    @Test public void seekWhilePausedDoesNotResumePlayback() {
        Fixture f = new Fixture();
        f.actions.onPlayPauseClicked();
        f.actions.onSeekTrackingStarted();
        EpisodeControlsBinder.finishSeekTracking(750, f.actions);
        assertFalse(f.host.playing);
        assertTrue(f.host.state.isUserPaused());
        assertEquals(150_000, f.host.position);
    }

    @Test public void cancelledDragDoesNotSeekOrScheduleWhenResuming() {
        Fixture f = new Fixture();
        f.actions.onSeekTrackingStarted();
        f.host.state.setActivityPaused(true);
        f.actions.pauseInteraction();
        assertFalse(f.host.state.isSeeking());
        assertTrue(f.controlsQueue.tasks.isEmpty());
        f.host.state.setActivityPaused(false);
        EpisodeControlsBinder.finishSeekTracking(750, f.actions);
        assertEquals(50_000, f.host.position);
        assertTrue(f.controlsQueue.tasks.isEmpty());
    }

    @Test public void pausedScreenDoesNotHandleButtonsOrGestures() {
        Fixture f = new Fixture();
        f.host.state.setActivityPaused(true);
        pressAll(f.actions);
        assertEquals(50_000, f.host.position);
        assertTrue(f.host.playing);
        assertFalse(f.host.state.isSeeking());
        assertFalse(f.host.events.contains("language"));
        assertTrue(f.controlsQueue.tasks.isEmpty());
    }

    @Test public void finishingScreenDoesNotHandleButtons() {
        Fixture f = new Fixture();
        f.host.finishing = true;
        pressAll(f.actions);
        assertEquals(50_000, f.host.position);
        assertTrue(f.controlsQueue.tasks.isEmpty());
    }

    @Test public void languageActionIsDelegatedOnce() {
        Fixture f = new Fixture();
        f.actions.onLanguageSheetRequested();
        assertEquals(1, f.host.events.size());
        assertEquals("language", f.host.events.get(0));
    }

    @Test public void timerRestartAndCustomDelayKeepSinglePendingTask() {
        Fixture f = new Fixture();
        f.actions.startControlsTimer();
        f.actions.startControlsTimer(3000);
        assertEquals(1, f.controlsQueue.tasks.size());
        assertEquals(3000, f.controlsQueue.onlyDelay());
        f.actions.cancelControlsTimer();
        assertTrue(f.controlsQueue.tasks.isEmpty());
    }

    @Test public void generationChangeInvalidatesDelayedWebResult() {
        Fixture f = new Fixture();
        long generation = f.time.getPlaybackTimingGeneration();
        assertTrue(f.actions.isCurrentTimingGeneration(generation));
        f.time.invalidatePlaybackTiming();
        assertFalse(f.actions.isCurrentTimingGeneration(generation));
        assertTrue(f.actions.isCurrentTimingGeneration(f.time.getPlaybackTimingGeneration()));
    }

    @Test public void destroyClearsPendingWorkAndRejectsLateActions() {
        Fixture f = new Fixture();
        f.actions.startControlsTimer();
        Runnable alreadyDequeued = f.controlsQueue.onlyTask();
        f.actions.onSeekTrackingStarted();
        f.actions.destroy();
        assertFalse(f.host.state.isSeeking());
        assertEquals(1, f.controlsQueue.clears);
        alreadyDequeued.run();
        pressAll(f.actions);
        f.actions.startControlsTimer();
        assertEquals(50_000, f.host.position);
        assertTrue(f.controlsQueue.tasks.isEmpty());
        assertFalse(f.actions.isCurrentTimingGeneration(f.time.getPlaybackTimingGeneration()));
    }

    @Test public void restoringSharedStateDoesNotReviveInvalidatedWebGeneration() {
        Fixture f = new Fixture();
        long previousGeneration = f.time.getPlaybackTimingGeneration();
        f.time.invalidatePlaybackTiming();
        f.host.state.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(123_000, true));
        f.host.state.setPlaying(true);
        f.host.state.setUserPaused(false);
        assertFalse(f.actions.isCurrentTimingGeneration(previousGeneration));
        assertTrue(f.actions.isCurrentTimingGeneration(f.time.getPlaybackTimingGeneration()));
    }

    private static void pressAll(EpisodePlaybackActionCoordinator actions) {
        actions.onPlayPauseClicked();
        actions.onRewindClicked();
        actions.onForwardClicked();
        actions.onSkipOpeningClicked();
        actions.onLanguageSheetRequested();
        actions.onSeekTrackingStarted();
        actions.onSeekToPosition(150_000);
        actions.onSeekTrackingStopped();
        actions.onDoubleTapSeek(10_000, true);
        actions.onDoubleTapTogglePlayPause();
        actions.onSingleTapToggleControls();
        actions.onSingleTapHideControlsImmediate();
    }
}
