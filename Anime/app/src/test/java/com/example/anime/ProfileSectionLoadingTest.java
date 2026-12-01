package com.example.anime;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ProfileSectionLoadingTest {
    @Test public void visibleSectionTakesPriorityOverSpeculativeLoads() {
        boolean[] dirty = {true, true, true};
        boolean[] loaded = {false, false, false};
        boolean[] failed = {false, false, false};

        assertEquals(0, ProfileFragment.nextSectionToLoad(-1, dirty, loaded, failed));
        assertEquals(2, ProfileFragment.nextSectionToLoad(2, dirty, loaded, failed));
    }

    @Test public void hiddenRefreshWaitsAndFailedSectionDoesNotRetryInALoop() {
        boolean[] dirty = {true, true, true};
        boolean[] loaded = {true, false, false};
        boolean[] failed = {false, true, false};

        assertEquals(2, ProfileFragment.nextSectionToLoad(1, dirty, loaded, failed));
        dirty[2] = false;
        assertEquals(-1, ProfileFragment.nextSectionToLoad(-1, dirty, loaded, failed));
        assertEquals(0, ProfileFragment.nextSectionToLoad(0, dirty, loaded, failed));

        failed[1] = false;
        assertEquals(1, ProfileFragment.nextSectionToLoad(1, dirty, loaded, failed));
    }
}
