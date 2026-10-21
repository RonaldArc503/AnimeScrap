package com.example.anime.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class DetailHeaderStateTest {
    @Test public void originalTitleMustPassCompletelyBeforeCompactTitleAppears() {
        DetailHeaderState state = new DetailHeaderState();
        assertFalse(state.updateTitle(180, 56, 6));
        assertFalse(state.updateTitle(57, 56, 6));
        assertTrue(state.updateTitle(56, 56, 6));
    }

    @Test public void reversingScrollHidesTheTitleWithoutFlickeringAtTheBoundary() {
        DetailHeaderState state = new DetailHeaderState();
        assertTrue(state.updateTitle(50, 56, 6));
        assertTrue(state.updateTitle(59, 56, 6));
        assertTrue(state.updateTitle(55, 56, 6));
        assertFalse(state.updateTitle(63, 56, 6));
        assertFalse(state.updateTitle(59, 56, 6));
    }

    @Test public void multilineTitleAndWindowInsetsUseTheSameVisibleCoordinates() {
        DetailHeaderState state = new DetailHeaderState();
        assertFalse(state.updateTitle(160, 80, 6));
        assertTrue(state.updateTitle(80, 80, 6));
    }

    @Test public void surfaceOverlaysTheBannerWithoutReservingExtraSpaceAtTheStart() {
        assertEquals(0f, DetailHeaderState.surfaceProgress(200, 56, 24), 0f);
        assertEquals(0.5f, DetailHeaderState.surfaceProgress(68, 56, 24), 0f);
        assertEquals(1f, DetailHeaderState.surfaceProgress(56, 56, 24), 0f);
        assertEquals(1f, DetailHeaderState.surfaceProgress(-100, 56, 24), 0f);
    }

    @Test public void surfaceTransitionIsReversibleAndNeverProducesAnInvalidAlpha() {
        assertEquals(1f, DetailHeaderState.surfaceProgress(0, 56, 24), 0f);
        assertEquals(0.5f, DetailHeaderState.surfaceProgress(68, 56, 24), 0f);
        assertEquals(0f, DetailHeaderState.surfaceProgress(80, 56, 24), 0f);
        assertEquals(1f, DetailHeaderState.surfaceProgress(56, 56, 0), 0f);
    }
}
