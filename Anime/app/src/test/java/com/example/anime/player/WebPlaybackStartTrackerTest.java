package com.example.anime.player;

import org.junit.Test;
import static org.junit.Assert.*;

public class WebPlaybackStartTrackerTest {
    @Test public void restoredPausedPositionIsNeverAStart() {
        WebPlaybackStartTracker tracker = new WebPlaybackStartTracker();
        assertFalse(tracker.observe(24, false, 5000));
        assertFalse(tracker.observe(24, false, 7000));
    }
    @Test public void requiresTwoAdvancingPlayingSamples() {
        WebPlaybackStartTracker tracker = new WebPlaybackStartTracker();
        assertFalse(tracker.observe(24, true, 5000));
        assertFalse(tracker.observe(24, true, 7000));
        assertTrue(tracker.observe(26, true, 9000));
    }
    @Test public void restorationJumpAndBackwardsSeekRequireANewBaseline() {
        WebPlaybackStartTracker tracker = new WebPlaybackStartTracker();
        assertFalse(tracker.observe(0, true, 5000));
        assertFalse(tracker.observe(120, true, 7000));
        assertTrue(tracker.observe(122, true, 9000));
        assertFalse(tracker.observe(10, true, 11000));
        assertTrue(tracker.observe(12, true, 13000));
    }
    @Test public void pauseAndInvalidSamplesResetConfirmation() {
        WebPlaybackStartTracker tracker = new WebPlaybackStartTracker();
        tracker.observe(10, true, 5000);
        assertFalse(tracker.observe(11, false, 6000));
        assertFalse(tracker.observe(12, true, 7000));
        assertFalse(tracker.observe(Double.NaN, true, 8000));
        assertFalse(tracker.observe(Double.POSITIVE_INFINITY, true, 9000));
        assertFalse(tracker.observe(-1, true, 10000));
        assertFalse(tracker.observe(13, true, 11000));
    }
    @Test public void backToBackCallbacksCannotConfirmASeek() {
        WebPlaybackStartTracker tracker = new WebPlaybackStartTracker();
        tracker.observe(10, true, 5000);
        assertFalse(tracker.observe(11, true, 5001));
        assertTrue(tracker.observe(13, true, 7001));
    }
}
