package com.example.anime.ui.scroll;

import org.junit.Test;
import static org.junit.Assert.*;

public class FlingProfileTest {
    @Test public void travelAndBrakingTimeGrowTogetherWithoutBoostingReleaseSpeed() {
        for (int velocity : new int[]{-24000, -5400, -1000, 1000, 5400, 24000}) {
            int distance = Integer.signum(velocity) * 1086;
            FlingProfile original = new FlingProfile(distance, velocity, 1);
            FlingProfile lighter = new FlingProfile(distance, velocity, .8f);
            assertEquals(1.179, (double) lighter.distance / original.distance, .002);
            assertEquals(1.179, (double) lighter.durationMs / original.durationMs, .015);
            double initial = lighter.distance * 1000d / lighter.durationMs * FlingProfile.slope(0);
            assertEquals(velocity, initial, Math.abs(velocity) * .015);
        }
    }
    @Test public void splineIsContinuousMonotonicAndDeceleratesToRest() {
        assertEquals(0, FlingProfile.position(0), 0);
        assertEquals(1, FlingProfile.position(1), 0);
        float previous = 0, previousSpeed = Float.MAX_VALUE;
        for (int sample = 0; sample <= 1000; sample++) {
            float time = sample / 1000f, position = FlingProfile.position(time), speed = FlingProfile.slope(time);
            assertTrue(position >= previous); assertTrue(speed >= 0); assertTrue(speed <= previousSpeed + .0001f);
            previous = position; previousSpeed = speed;
        }
        assertEquals(0, FlingProfile.slope(1), 0);
    }
    @Test public void endpointsAndExtremeValuesStayFiniteAndDoNotWrap() {
        assertEquals(0, FlingProfile.position(-1), 0); assertEquals(1, FlingProfile.position(2), 0);
        FlingProfile large = new FlingProfile(Integer.MAX_VALUE, 1, .8f);
        assertEquals(Integer.MAX_VALUE, large.distance); assertEquals(Integer.MAX_VALUE, large.durationMs);
        FlingProfile negative = new FlingProfile(Integer.MIN_VALUE, -1, .8f);
        assertEquals(Integer.MIN_VALUE, negative.distance); assertEquals(Integer.MAX_VALUE, negative.durationMs);
    }
    @Test(expected = IllegalArgumentException.class) public void zeroVelocityIsNotAFling() { new FlingProfile(100, 0, .8f); }
    @Test(expected = IllegalArgumentException.class) public void invalidFrictionIsRejected() { new FlingProfile(100, 100, Float.NaN); }
}
