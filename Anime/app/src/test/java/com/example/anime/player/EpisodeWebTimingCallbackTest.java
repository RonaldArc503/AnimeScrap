package com.example.anime.player;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class EpisodeWebTimingCallbackTest {
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private final List<Long> durations = new ArrayList<>();
    private boolean watched;
    private boolean autoNextAtEndEnabled = true;
    private final EpisodeWebTimingCallback callback = new EpisodeWebTimingCallback(
            state, () -> watched, () -> autoNextAtEndEnabled,
            new EpisodeWebProgressPresenter(new EpisodeUiInitializer.Views(), () -> null, Runnable::run, null),
            new EpisodeWebEndActions(Runnable::run, () -> null, () -> null, null), durations::add);

    @Test public void webPlaybackUpdatesSharedFlagsWithoutActivityAdapter() {
        state.setUserPaused(true);
        callback.onRealTimingUpdated(10, 120, false, false);
        assertTrue(state.isPlaying());
        assertFalse(state.isUserPaused());
    }

    @Test public void webPauseUpdatesBothFlagsAsBefore() {
        state.setPlaying(true);
        callback.onRealTimingUpdated(10, 120, true, false);
        assertFalse(state.isPlaying());
        assertTrue(state.isUserPaused());
    }

    @Test public void callbackReadsCurrentFlagsRatherThanConstructorSnapshot() {
        state.setPlaying(true);
        state.setUserPaused(true);
        state.setSeeking(true);
        state.setActivityPaused(true);
        assertTrue(callback.isPlaying());
        assertTrue(callback.isUserPaused());
        assertTrue(callback.isSeeking());
        assertTrue(callback.isActivityPaused());
        state.setSeeking(false);
        assertFalse(callback.isSeeking());
    }

    @Test public void webEventsDoNotOverwriteRecoveryOrInteractionFlags() {
        state.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(123_000, true));
        state.setSeeking(true);
        state.setActivityPaused(true);
        callback.onRealTimingUpdated(10, 120, true, false);
        assertEquals(123_000, state.getRecoveryPositionMs());
        assertTrue(state.wasPlayingBeforePause());
        assertTrue(state.isSeeking());
        assertTrue(state.isActivityPaused());
    }

    @Test public void watchedStatusKeepsItsSeparateOwner() {
        watched = true;
        assertTrue(callback.isEpisodeMarkedWatched());
        watched = false;
        assertFalse(callback.isEpisodeMarkedWatched());
    }

    @Test public void durationStillGoesToExistingPersistenceAction() {
        callback.onSaveDuration(120_000);
        assertEquals(1, durations.size());
        assertEquals(Long.valueOf(120_000), durations.get(0));
    }

    @Test public void endAutoplayReadsSettingChangesWithoutRecreatingPlayer() {
        assertTrue(callback.isAutoNextAtEndEnabled());
        autoNextAtEndEnabled = false;
        assertFalse(callback.isAutoNextAtEndEnabled());
        autoNextAtEndEnabled = true;
        assertTrue(callback.isAutoNextAtEndEnabled());
    }
}
