package com.example.anime.calendar;

import org.junit.Test;
import static org.junit.Assert.*;

public class CalendarEdgeGestureTest {
    private final CalendarEdgeGesture gesture = new CalendarEdgeGesture(88);

    @Test public void bottomExtraDragGoesToNextDayOnlyOnce() {
        gesture.begin(0, 100, 0, false, true, true);
        assertEquals(1f, gesture.move(0, 0), 0f);
        assertEquals(1, gesture.release(250));
        assertEquals(0, gesture.release(500));
    }
    @Test public void topDownwardDragGoesToPreviousDay() {
        gesture.begin(0, 0, 0, true, false, true);
        gesture.move(0, 100);
        assertEquals(-1, gesture.release(250));
    }
    @Test public void reachingEdgeDuringNormalScrollCannotChangeDay() {
        gesture.begin(0, 0, 0, false, false, true);
        gesture.move(0, -200);
        assertEquals(0, gesture.release(300));
    }
    @Test public void shortFastDiagonalAndSettlingDragsAreIgnored() {
        gesture.begin(0, 0, 0, true, true, true);
        gesture.move(0, 60); assertEquals(0, gesture.release(300));
        gesture.begin(0, 0, 0, true, true, true);
        gesture.move(0, 120); assertEquals(0, gesture.release(100));
        gesture.begin(0, 0, 0, true, true, true);
        gesture.move(120, 100); assertEquals(0, gesture.release(300));
        gesture.begin(0, 0, 0, true, true, false);
        gesture.move(0, 120); assertEquals(0, gesture.release(300));
    }
    @Test public void reversingOrCancellingAnArmedPullDoesNotChangeDay() {
        gesture.begin(0, 0, 0, true, false, true);
        gesture.move(0, 120); gesture.move(0, 20);
        assertEquals(0, gesture.release(300));
        gesture.begin(0, 0, 0, true, true, true);
        gesture.move(0, 120); gesture.cancel();
        assertEquals(0, gesture.release(300));
    }
    @Test public void emptyDayAllowsBothDirections() {
        gesture.begin(0, 0, 0, true, true, true);
        gesture.move(0, -100); assertEquals(1, gesture.release(300));
        gesture.begin(0, 0, 0, true, true, true);
        gesture.move(0, 100); assertEquals(-1, gesture.release(300));
    }
}
