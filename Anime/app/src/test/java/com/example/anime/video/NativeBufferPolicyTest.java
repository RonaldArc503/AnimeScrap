package com.example.anime.video;

import org.junit.Test;
import static org.junit.Assert.*;

public class NativeBufferPolicyTest {
    @Test public void disabledPreloadKeepsPlaybackReserveWithoutExtraHorizon() {
        NativeBufferPolicy policy = new NativeBufferPolicy(false, 50);
        assertEquals(NativeBufferPolicy.MIN_BUFFER_MS, policy.maxBufferMs);
        assertEquals(-1, policy.targetBufferBytes);
        assertTrue(policy.maxBufferMs >= NativeBufferPolicy.REBUFFER_MS);
        assertTrue(policy.maxBufferMs >= NativeBufferPolicy.PLAYBACK_MS);
    }

    @Test public void enabledTargetsRespectBothEndsAndDefault() {
        for (int mb : new int[]{5, NativeBufferPolicy.DEFAULT_PRELOAD_MB, 50}) {
            NativeBufferPolicy policy = new NativeBufferPolicy(true, mb);
            assertEquals(mb * 1024 * 1024, policy.targetBufferBytes);
            assertTrue(policy.maxBufferMs > NativeBufferPolicy.MIN_BUFFER_MS);
        }
    }

    @Test public void invalidPersistedSizesCannotOverflowOrBreakTheSlider() {
        for (int value : new int[]{Integer.MIN_VALUE, -1, 0, 4})
            assertEquals(5, new NativeBufferPolicy(true, value).preloadMb);
        for (int value : new int[]{51, 1000, Integer.MAX_VALUE})
            assertEquals(50 * 1024 * 1024, new NativeBufferPolicy(true, value).targetBufferBytes);
    }
}
