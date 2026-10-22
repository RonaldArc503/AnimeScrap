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
                @Override public void onSingleTapToggleControls() { visible = !visible; events.add("toggle"); }
                @Override public void onSingleTapHideControlsImmediate() { visible = false; events.add("hide"); }
                @Override public boolean areControlsVisible() { return visible; }
                @Override public void onDoubleTapSeek(long millis, boolean forward) { events.add("seek:" + millis + ":" + forward); }
                @Override public void onDoubleTapTogglePlayPause() { events.add("playPause"); }
            }, queue);

    @Test public void hiddenControlsShowOnReleaseWithoutWaiting() {
        tap(450, 1000);
        assertEquals(Arrays.asList("toggle"), events);
        assertTrue(visible);
    }

    @Test public void visibleControlsHideOnRelease() {
        visible = true;
        tap(450, 1000);
        assertEquals(Arrays.asList("hide"), events);
        assertFalse(visible);
    }

    @Test public void touchDownDoesNotActBeforeTapIsValidated() {
        touch(MotionEvent.ACTION_DOWN, 1, 450, 1000);
        assertTrue(events.isEmpty());
        touch(MotionEvent.ACTION_UP, 1, 450, 1020);
        assertEquals(Arrays.asList("toggle"), events);
    }

    @Test public void doubleTapLeftHidesThenRewindsOnce() {
        doubleTap(100);
        assertEquals(Arrays.asList("hide", "seek:-10000:false"), events);
        assertFalse(visible);
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void doubleTapRightHidesThenAdvancesOnce() {
        doubleTap(800);
        assertEquals(Arrays.asList("hide", "seek:10000:true"), events);
        assertFalse(visible);
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void doubleTapCenterHidesThenTogglesPlaybackOnce() {
        doubleTap(450);
        assertEquals(Arrays.asList("toggle", "hide", "playPause"), events);
        assertFalse(visible);
    }

    @Test public void doubleTapStillWorksWhenControlsStartVisible() {
        visible = true;
        doubleTap(800);
        assertEquals(Arrays.asList("hide", "hide", "seek:10000:true"), events);
        assertFalse(visible);
    }

    @Test public void secondTapOverNewlyShownButtonIsIntercepted() {
        assertFalse(intercept(450, 1000));
        tap(450, 1000);
        assertTrue(visible);
        assertTrue(intercept(450, 1100));
        tap(450, 1100);
        assertEquals(Arrays.asList("toggle", "hide", "playPause"), events);
        assertFalse(intercept(450, 1200));
    }

    @Test public void unrelatedButtonTouchKeepsNormalDispatch() {
        tap(450, 1000);
        assertFalse(intercept(800, 1100));
        assertFalse(intercept(450, 1320));
        assertFalse(gestures.shouldInterceptDoubleTap(MotionEvent.ACTION_DOWN, 1, 450, 146, 1100));
        assertFalse(gestures.shouldInterceptDoubleTap(MotionEvent.ACTION_MOVE, 1, 450, 100, 1100));
        assertFalse(gestures.shouldInterceptDoubleTap(MotionEvent.ACTION_DOWN, 2, 450, 100, 1100));
    }

    @Test public void doubleTapRemainsAvailableAfterOldDelay() {
        tap(450, 1000);
        assertTrue(intercept(450, 1299));
        tap(450, 1299); // Segundo ACTION_UP a 299 ms del primero.
        assertEquals(Arrays.asList("toggle", "hide", "playPause"), events);
    }

    @Test public void threeHundredMillisecondBoundaryIsIndependentSingleTap() {
        tap(450, 1000);
        tap(450, 1300);
        assertEquals(Arrays.asList("toggle", "hide"), events);
        assertFalse(visible);
    }

    @Test public void distantRapidSideTapsDoNotSeek() {
        tap(100, 1000);
        tap(800, 1100);
        assertTrue(events.isEmpty());
        queue.runNext();
        assertEquals(Arrays.asList("toggle"), events);
    }

    @Test public void thirdTapStartsNewSequence() {
        doubleTap(450);
        tap(450, 1200);
        assertEquals(Arrays.asList("toggle", "hide", "playPause", "toggle"), events);
        assertTrue(visible);
    }

    @Test public void firstTapNearClockOriginIsNotDoubleTap() {
        tap(0, 0);
        assertTrue(events.isEmpty());
        queue.runNext();
        assertEquals(Arrays.asList("toggle"), events);
    }

    @Test public void movementBeyondThresholdDoesNotTriggerTap() {
        touch(MotionEvent.ACTION_DOWN, 1, 100, 1000);
        touch(MotionEvent.ACTION_MOVE, 1, 125, 1020);
        touch(MotionEvent.ACTION_UP, 1, 125, 1030);
        assertTrue(events.isEmpty());
    }

    @Test public void cancelledTouchDoesNotActOnSubsequentUp() {
        touch(MotionEvent.ACTION_DOWN, 1, 100, 1000);
        touch(MotionEvent.ACTION_CANCEL, 1, 100, 1010);
        touch(MotionEvent.ACTION_UP, 1, 100, 1020);
        assertTrue(events.isEmpty());
    }

    @Test public void cancelledSecondTouchDoesNotJoinFollowingTap() {
        tap(450, 1000);
        touch(MotionEvent.ACTION_DOWN, 1, 450, 1100);
        touch(MotionEvent.ACTION_CANCEL, 1, 450, 1110);
        tap(450, 1200);
        assertEquals(Arrays.asList("toggle", "hide"), events);
    }

    @Test public void multitouchCancelsTapAndDoubleTapSequence() {
        tap(100, 1000);
        touch(MotionEvent.ACTION_DOWN, 1, 100, 1040);
        assertTrue(touch(MotionEvent.ACTION_POINTER_DOWN, 2, 100, 1050));
        touch(MotionEvent.ACTION_UP, 1, 100, 1060);
        assertTrue(events.isEmpty());
        assertFalse(intercept(100, 1100));
        tap(100, 1100);
        queue.runNext();
        assertEquals(Arrays.asList("toggle"), events);
    }

    @Test public void longPressDoesNotTriggerTap() {
        touch(MotionEvent.ACTION_DOWN, 1, 100, 1000);
        touch(MotionEvent.ACTION_UP, 1, 100, 1500);
        assertTrue(events.isEmpty());
    }

    @Test public void destroyRejectsFurtherInputAndInterception() {
        tap(450, 1000);
        gestures.destroy();
        assertFalse(intercept(450, 1100));
        doubleTap(450);
        assertEquals(Arrays.asList("toggle"), events);
    }

    @Test public void pauseCancellationDiscardsActiveTouchBeforeReturning() {
        touch(MotionEvent.ACTION_DOWN, 1, 450, 1000);
        gestures.cancelPendingSingleTap();
        touch(MotionEvent.ACTION_UP, 1, 450, 1020);
        assertTrue(events.isEmpty());
    }

    @Test public void pauseCancellationDoesNotJoinTapsAcrossSessions() {
        tap(450, 1000);
        gestures.cancelPendingSingleTap();
        assertFalse(intercept(450, 1100));
        tap(450, 1100);
        assertEquals(Arrays.asList("toggle", "hide"), events);
    }

    @Test public void lateralSingleTapWaitsForDoubleTapConfirmation() {
        tap(100, 1000);
        assertTrue(events.isEmpty());
        assertFalse(visible);
        assertEquals(300, queue.onlyDelay());
        queue.runNext();
        assertEquals(Arrays.asList("toggle"), events);
        assertTrue(visible);
    }

    @Test public void visibleControlsStillHideImmediatelyOnSideTap() {
        visible = true;
        tap(800, 1000);
        assertEquals(Arrays.asList("hide"), events);
        assertFalse(visible);
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void secondSideDownCancelsRevealBeforeItCanFlash() {
        tap(100, 1000);
        Runnable reveal = queue.onlyTask();
        touch(MotionEvent.ACTION_DOWN, 1, 100, 1299);
        assertTrue(queue.tasks.isEmpty());
        reveal.run(); // Incluso un callback ya retirado de la cola debe ignorarse.
        assertTrue(events.isEmpty());
        assertFalse(visible);
        touch(MotionEvent.ACTION_UP, 1, 100, 1319);
        assertEquals(Arrays.asList("hide", "seek:-10000:false"), events);
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void doubleTapCannotRevealControlsFromLateCallback() {
        tap(800, 1000);
        Runnable reveal = queue.onlyTask();
        tap(800, 1100);
        reveal.run();
        assertEquals(Arrays.asList("hide", "seek:10000:true"), events);
        assertFalse(visible);
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void centralTapCancelsPendingSideRevealAndRespondsImmediately() {
        tap(100, 1000);
        Runnable reveal = queue.onlyTask();
        tap(450, 1100);
        assertEquals(Arrays.asList("toggle"), events);
        assertTrue(visible);
        assertTrue(queue.tasks.isEmpty());
        reveal.run();
        assertTrue(visible);
        assertEquals(Arrays.asList("toggle"), events);
    }

    @Test public void oldRevealCannotConsumeNewTapAfterPause() {
        tap(100, 1000);
        Runnable reveal = queue.onlyTask();
        gestures.cancelPendingSingleTap();
        tap(100, 1100);
        reveal.run();
        assertTrue(events.isEmpty());
        assertEquals(1, queue.tasks.size());
        queue.runNext();
        assertEquals(Arrays.asList("toggle"), events);
    }

    @Test public void destroyRejectsQueuedSideReveal() {
        tap(100, 1000);
        Runnable reveal = queue.onlyTask();
        gestures.destroy();
        reveal.run();
        assertTrue(events.isEmpty());
        assertTrue(queue.tasks.isEmpty());
    }

    private boolean intercept(float x, long now) {
        return gestures.shouldInterceptDoubleTap(MotionEvent.ACTION_DOWN, 1, x, 100, now);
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
