package com.example.anime.player;

import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import org.junit.Test;

import static org.junit.Assert.*;

/** Prueba el cierre de la barra de progreso y la visibilidad de los controles. */
public class EpisodeControlsBinderTest {
    @Test public void releaseSeeksAndClearsTracking() {
        RecordingCallbacks callbacks = started(120_000);
        EpisodeControlsBinder.finishSeekTracking(250, callbacks);
        assertEquals(30_000, callbacks.position);
        assertEquals(1, callbacks.seekCalls);
        assertStopped(callbacks, 1);
    }

    @Test public void zeroDurationStillClearsTrackingWithoutSeeking() {
        RecordingCallbacks callbacks = started(0);
        EpisodeControlsBinder.finishSeekTracking(500, callbacks);
        assertEquals(0, callbacks.seekCalls);
        assertStopped(callbacks, 1);
    }

    @Test public void unknownDurationStillClearsTrackingWithoutSeeking() {
        RecordingCallbacks callbacks = started(-9223372036854775807L);
        EpisodeControlsBinder.finishSeekTracking(500, callbacks);
        assertEquals(0, callbacks.seekCalls);
        assertStopped(callbacks, 1);
    }

    @Test public void repeatedDragsDoNotLeaveTrackingEnabled() {
        RecordingCallbacks callbacks = started(120_000);
        for (int i = 1; i <= 3; i++) {
            if (i > 1) callbacks.onSeekTrackingStarted();
            assertTrue(callbacks.seeking);
            EpisodeControlsBinder.finishSeekTracking(i * 100, callbacks);
            assertStopped(callbacks, i);
        }
        assertEquals(3, callbacks.seekCalls);
    }

    @Test public void beginningAndEndKeepExistingPositionScale() {
        RecordingCallbacks callbacks = started(120_000);
        EpisodeControlsBinder.finishSeekTracking(0, callbacks);
        assertEquals(0, callbacks.position);
        callbacks.onSeekTrackingStarted();
        EpisodeControlsBinder.finishSeekTracking(1000, callbacks);
        assertEquals(120_000, callbacks.position);
        assertStopped(callbacks, 2);
    }

    @Test public void durationCanBecomeKnownOnNextDrag() {
        RecordingCallbacks callbacks = started(0);
        EpisodeControlsBinder.finishSeekTracking(500, callbacks);
        assertStopped(callbacks, 1);
        callbacks.duration = 120_000;
        callbacks.onSeekTrackingStarted();
        EpisodeControlsBinder.finishSeekTracking(500, callbacks);
        assertEquals(60_000, callbacks.position);
        assertEquals(1, callbacks.seekCalls);
        assertStopped(callbacks, 2);
    }

    @Test public void seekFailureStillClosesTrackingAndPropagatesError() {
        RecordingCallbacks callbacks = started(120_000);
        callbacks.seekFailure = new IllegalStateException("seek failed");
        try {
            EpisodeControlsBinder.finishSeekTracking(500, callbacks);
            fail("Expected original seek error");
        } catch (IllegalStateException error) {
            assertSame(callbacks.seekFailure, error);
        }
        assertStopped(callbacks, 1);
    }

    @Test public void durationFailureStillClosesTrackingAndPropagatesError() {
        RecordingCallbacks callbacks = started(120_000);
        callbacks.durationFailure = new IllegalStateException("duration failed");
        try {
            EpisodeControlsBinder.finishSeekTracking(500, callbacks);
            fail("Expected original duration error");
        } catch (IllegalStateException error) {
            assertSame(callbacks.durationFailure, error);
        }
        assertEquals(0, callbacks.seekCalls);
        assertStopped(callbacks, 1);
    }

    @Test public void fullscreenOnlyControlsStayHiddenWhenAvailabilityChangesInPortrait() {
        EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
        RecordingButton back = new RecordingButton();
        RecordingButton previous = new RecordingButton();
        RecordingButton next = new RecordingButton();
        RecordingTitle title = new RecordingTitle();
        views.btnPlayerBack = back;
        views.btnPlayerPrevEpisode = previous;
        views.btnPlayerNextEpisode = next;
        views.tvPlayerTitle = title;

        EpisodeControlsBinder.updateFullscreenControlsVisibility(views, true);
        assertEquals(View.VISIBLE, back.visibility);
        assertEquals(View.VISIBLE, previous.visibility);
        assertEquals(View.VISIBLE, next.visibility);
        assertEquals(View.VISIBLE, title.visibility);

        EpisodeControlsBinder.updateFullscreenControlsVisibility(views, false);
        EpisodeControlsBinder.updateNavButtonsState(previous, null, next, null, 2, true);
        assertEquals(View.GONE, back.visibility);
        assertEquals(View.GONE, previous.visibility);
        assertEquals(View.GONE, next.visibility);
        assertEquals(View.GONE, title.visibility);
        assertTrue(previous.enabled);
        assertTrue(next.enabled);

        EpisodeControlsBinder.updateFullscreenControlsVisibility(views, true);
        assertEquals(View.VISIBLE, next.visibility);
    }

    private static final class RecordingButton extends ImageButton {
        int visibility = View.INVISIBLE;
        boolean enabled;

        RecordingButton() { super(null); }
        @Override public void setVisibility(int visibility) { this.visibility = visibility; }
        @Override public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    private static final class RecordingTitle extends TextView {
        int visibility = View.INVISIBLE;

        RecordingTitle() { super(null); }
        @Override public void setVisibility(int visibility) { this.visibility = visibility; }
    }

    private static RecordingCallbacks started(long duration) {
        RecordingCallbacks callbacks = new RecordingCallbacks();
        callbacks.duration = duration;
        callbacks.onSeekTrackingStarted();
        assertTrue(callbacks.seeking);
        return callbacks;
    }

    private static void assertStopped(RecordingCallbacks callbacks, int stopCalls) {
        assertFalse("Tracking must end independently of seeking", callbacks.seeking);
        assertEquals(stopCalls, callbacks.stopCalls);
    }

    private static final class RecordingCallbacks implements EpisodeControlsBinder.ControlCallbacks {
        long duration, position;
        int seekCalls, stopCalls;
        boolean seeking;
        IllegalStateException seekFailure, durationFailure;
        @Override public void onSeekTrackingStarted() { seeking = true; }
        @Override public void onSeekTrackingStopped() { seeking = false; stopCalls++; }
        @Override public void onSeekToPosition(long positionMs) {
            seekCalls++;
            if (seekFailure != null) throw seekFailure;
            position = positionMs;
        }
        @Override public long getVideoDurationMs() {
            if (durationFailure != null) throw durationFailure;
            return duration;
        }
        @Override public void onPlayPauseClicked() {}
        @Override public void onRewindClicked() {}
        @Override public void onForwardClicked() {}
        @Override public void onSkipOpeningClicked() {}
        @Override public void onLanguageSheetRequested() {}
        @Override public void onSeekProgressChanged(int progress, boolean fromUser) {}
        @Override public String formatTime(long millis) { return Long.toString(millis); }
    }
}
