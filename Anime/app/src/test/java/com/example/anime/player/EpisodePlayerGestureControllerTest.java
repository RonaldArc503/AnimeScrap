package com.example.anime.player;

import android.view.MotionEvent;
import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodePlayerGestureControllerTest {
    private final Scheduler queue = new Scheduler();
    private final List<String> events = new ArrayList<>();
    private boolean visible;
    private final EpisodePlayerGestureController gestures = new EpisodePlayerGestureController(
            null, null, null, null, null, new EpisodePlayerGestureController.GestureListener() {
                @Override public void onSingleTapToggleControls() { events.add("toggle"); }
                @Override public void onSingleTapHideControlsImmediate() { events.add("hide"); }
                @Override public boolean areControlsVisible() { return visible; }
                @Override public void onDoubleTapSeek(long millis, boolean forward) { events.add("seek:" + millis + ":" + forward); }
                @Override public void onDoubleTapTogglePlayPause() { events.add("playPause"); }
            }, queue);

    @Test public void hiddenControlsWaitTwoHundredEightyMillisecondsForSingleTap() {
        tap(450, 1000);
        assertTrue(events.isEmpty());
        assertEquals(280, queue.onlyDelay());
        queue.runNext();
        assertEquals(Arrays.asList("toggle"), events);
    }

    @Test public void visibleControlsHideImmediately() {
        visible = true;
        tap(450, 1000);
        assertEquals(Arrays.asList("hide"), events);
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void doubleTapLeftHidesThenRewindsWithoutSingleTap() {
        doubleTap(100);
        assertEquals(Arrays.asList("hide", "seek:-10000:false"), events);
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void doubleTapRightHidesThenAdvances() {
        doubleTap(800);
        assertEquals(Arrays.asList("hide", "seek:10000:true"), events);
    }

    @Test public void doubleTapCenterHidesThenTogglesPlayback() {
        doubleTap(450);
        assertEquals(Arrays.asList("hide", "playPause"), events);
    }

    @Test public void threeHundredMillisecondBoundaryIsNotDoubleTap() {
        tap(450, 1000);
        tap(450, 1300);
        assertTrue(events.isEmpty());
        queue.runNext();
        assertEquals(Arrays.asList("toggle"), events);
    }

    @Test public void movementBeyondThresholdDoesNotTriggerTap() {
        touch(MotionEvent.ACTION_DOWN, 1, 100, 1000);
        touch(MotionEvent.ACTION_MOVE, 1, 125, 1020);
        touch(MotionEvent.ACTION_UP, 1, 125, 1030);
        assertTrue(events.isEmpty());
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void cancelledTouchDoesNotActOnSubsequentUp() {
        touch(MotionEvent.ACTION_DOWN, 1, 100, 1000);
        touch(MotionEvent.ACTION_CANCEL, 1, 100, 1010);
        touch(MotionEvent.ACTION_UP, 1, 100, 1020);
        assertTrue(events.isEmpty());
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void multitouchCancelsPendingSingleTapAndConsumesInput() {
        tap(100, 1000);
        assertEquals(1, queue.tasks.size());
        assertTrue(touch(MotionEvent.ACTION_MOVE, 2, 100, 1050));
        touch(MotionEvent.ACTION_UP, 1, 100, 1060);
        assertTrue(queue.tasks.isEmpty());
        assertTrue(events.isEmpty());
    }

    @Test public void longPressDoesNotTriggerTap() {
        touch(MotionEvent.ACTION_DOWN, 1, 100, 1000);
        touch(MotionEvent.ACTION_UP, 1, 100, 1500);
        assertTrue(events.isEmpty());
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void pauseCancellationRemovesPendingSingleTap() {
        tap(450, 1000);
        gestures.cancelPendingSingleTap();
        assertTrue(queue.tasks.isEmpty());
        assertTrue(events.isEmpty());
    }

    @Test public void destroyRejectsQueuedSingleTapAndFurtherInput() {
        tap(450, 1000);
        Runnable alreadyDequeued = queue.onlyTask();
        gestures.destroy();
        alreadyDequeued.run();
        doubleTap(100);
        assertTrue(events.isEmpty());
        assertTrue(queue.tasks.isEmpty());
        assertEquals(1, queue.clears);
    }

    @Test public void pauseCancellationDiscardsActiveTouchBeforeReturning() {
        touch(MotionEvent.ACTION_DOWN, 1, 450, 1000);
        gestures.cancelPendingSingleTap();
        touch(MotionEvent.ACTION_UP, 1, 450, 1020);
        assertTrue(events.isEmpty());
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void pauseCancellationDoesNotJoinTapsAcrossSessions() {
        tap(450, 1000);
        gestures.cancelPendingSingleTap();
        tap(450, 1100);
        assertTrue(events.isEmpty());
        assertEquals(280, queue.onlyDelay());
        queue.runNext();
        assertEquals(Arrays.asList("toggle"), events);
    }

    private void doubleTap(float x) { tap(x, 1000); tap(x, 1100); }
    private void tap(float x, long now) {
        touch(MotionEvent.ACTION_DOWN, 1, x, now);
        touch(MotionEvent.ACTION_UP, 1, x, now + 20);
    }
    private boolean touch(int action, int pointers, float x, long now) {
        return gestures.handleTouch(action, pointers, x, 100, now, 900);
    }
}
