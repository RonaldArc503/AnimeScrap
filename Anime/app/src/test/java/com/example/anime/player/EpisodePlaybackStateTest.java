package com.example.anime.player;

import org.junit.Test;
import static org.junit.Assert.*;

public class EpisodePlaybackStateTest {
    @Test public void anotherWebSurfaceCannotReuseThePreviousStartProof() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.beginWebPlayback(0);
        assertFalse(state.observeWebPlaybackStart(24, true, 5000));
        state.beginWebPlayback(0);
        assertFalse(state.observeWebPlaybackStart(24.25, true, 5250));
        assertTrue(state.observeWebPlaybackStart(24.5, true, 5500));
    }

    @Test public void advancementBeforeTheSavedPositionDoesNotConfirmRestoration() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.beginWebPlayback(120_000);
        assertFalse(state.observeWebPlaybackStart(0, true, 5000));
        assertFalse(state.observeWebPlaybackStart(0.25, true, 5250));
        assertFalse(state.observeWebPlaybackStart(120, true, 5500));
        assertTrue(state.observeWebPlaybackStart(120.25, true, 5750));
        state.beginWebPlayback(0);
        assertTrue(state.isWebRestoreReady(0));
        assertFalse(state.isWebRestoreReady(Double.NaN));
    }

    @Test public void defaultsMatchFormerActivityFields() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        assertFalse(state.isPlaying());
        assertFalse(state.isUserPaused());
        assertFalse(state.isSeeking());
        assertFalse(state.isActivityPaused());
        assertEquals(0L, state.getRecoveryPositionMs());
        assertFalse(state.wasPlayingBeforePause());
    }

    @Test public void playingDoesNotImplicitlyEraseUserPause() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.setUserPaused(true);
        state.setPlaying(true);
        assertTrue(state.isPlaying());
        assertTrue(state.isUserPaused());
    }

    @Test public void bufferingFlagDoesNotOverwriteRecoveryIntent() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.setPlayingBeforePause(true);
        state.setPlaying(false);
        assertFalse(state.isPlaying());
        assertTrue(state.wasPlayingBeforePause());
    }

    @Test public void seekingAndScreenPauseRemainIndependent() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.setSeeking(true);
        state.setActivityPaused(true);
        assertTrue(state.isSeeking());
        state.setSeeking(false);
        assertTrue(state.isActivityPaused());
    }

    @Test public void recoverySnapshotIsImmutableAfterFurtherChanges() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.setRecoveryPositionMs(123_000);
        state.setPlayingBeforePause(true);
        EpisodePlaybackState.RecoverySnapshot saved = state.recoverySnapshot();
        state.setRecoveryPositionMs(0);
        state.setPlayingBeforePause(false);
        assertEquals(123_000, saved.positionMs);
        assertTrue(saved.wasPlaying);
    }

    @Test public void restoringRecoveryLeavesLiveInteractionFlagsAlone() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.setPlaying(true);
        state.setUserPaused(true);
        state.setSeeking(true);
        state.setActivityPaused(true);
        state.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(123_000, true));
        assertEquals(123_000, state.getRecoveryPositionMs());
        assertTrue(state.wasPlayingBeforePause());
        assertTrue(state.isPlaying());
        assertTrue(state.isUserPaused());
        assertTrue(state.isSeeking());
        assertTrue(state.isActivityPaused());
    }

    @Test public void replayRecoveryResetDoesNotInventOtherResets() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.setUserPaused(true);
        state.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(0, false));
        assertEquals(0, state.getRecoveryPositionMs());
        assertFalse(state.wasPlayingBeforePause());
        assertTrue(state.isUserPaused());
    }

    @Test public void recoveryValuesAreNotSilentlyClampedOrConverted() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.setRecoveryPositionMs(-1);
        assertEquals(-1, state.getRecoveryPositionMs());
        state.setRecoveryPositionMs(Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, state.recoverySnapshot().positionMs);
    }

    @Test public void separateScreensNeverShareState() {
        EpisodePlaybackState first = new EpisodePlaybackState();
        EpisodePlaybackState second = new EpisodePlaybackState();
        first.setPlaying(true);
        first.setRecoveryPositionMs(123_000);
        assertFalse(second.isPlaying());
        assertEquals(0, second.getRecoveryPositionMs());
    }

    @Test public void restoringPausedRecoveryDoesNotRequirePlayback() {
        EpisodePlaybackState state = new EpisodePlaybackState();
        state.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(123_000, false));
        assertEquals(123_000, state.getRecoveryPositionMs());
        assertFalse(state.wasPlayingBeforePause());
        assertFalse(state.isPlaying());
    }
}
