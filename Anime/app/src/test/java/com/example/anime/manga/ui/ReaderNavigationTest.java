package com.example.anime.manga.ui;

import org.junit.Test;

import static org.junit.Assert.*;

public class ReaderNavigationTest {
    @Test public void tapsAdvanceChronologicallyInBothReadingDirections() {
        int page = 8;
        assertEquals(9, page + ReaderNavigation.pageDeltaForTap(false, false));
        assertEquals(7, page + ReaderNavigation.pageDeltaForTap(false, true));
        assertEquals(9, page + ReaderNavigation.pageDeltaForTap(true, true));
        assertEquals(7, page + ReaderNavigation.pageDeltaForTap(true, false));
    }

    @Test public void edgePullsFollowTheSameDirectionAsPageTaps() {
        float dragToLeft = 160f;
        float dragToRight = -160f;
        assertTrue(dragToLeft * ReaderNavigation.forwardDirection(false) > 0);
        assertTrue(dragToRight * ReaderNavigation.forwardDirection(true) > 0);
        assertTrue(dragToRight * ReaderNavigation.forwardDirection(false) < 0);
        assertTrue(dragToLeft * ReaderNavigation.forwardDirection(true) < 0);
    }
}
