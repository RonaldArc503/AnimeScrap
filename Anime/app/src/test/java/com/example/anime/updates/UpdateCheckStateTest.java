package com.example.anime.updates;

import org.junit.Test;
import static org.junit.Assert.*;

public class UpdateCheckStateTest {
    private UpdateRelease release(long code) {
        return new UpdateRelease("1.0.2", code,
                "https://github.com/RonaldArc503/Otaku-Verso/releases/download/v1.0.2/otaku-verso.apk",
                2048, "a".repeat(64), "Novedades de esta versión");
    }

    @Test public void resultReceivedAwayFromScreenRemainsPendingUntilReturn() {
        UpdateCheckState state = new UpdateCheckState(4);
        assertTrue(state.beginCheck(false, 100));
        // Network finishes while MainActivity is paused. No UI consumes this result.
        state.succeed(release(5));
        state.startVisit();
        assertEquals(5, state.pendingRelease().versionCode);
        assertEquals(5, state.pendingRelease().versionCode);
    }

    @Test public void cachedReleaseSurvivesControllerRecreationAndOfflineFailure() {
        String cached = release(5).toJson();
        UpdateCheckState recreated = new UpdateCheckState(4);
        recreated.setLatest(UpdateRelease.fromJson(cached));
        recreated.beginCheck(false, 0);
        recreated.fail();
        assertEquals(5, recreated.pendingRelease().versionCode);
    }

    @Test public void laterOnlyDismissesCurrentVisitAndReturnChecksImmediately() {
        UpdateCheckState state = new UpdateCheckState(4);
        state.beginCheck(false, 100);
        state.succeed(release(5));
        state.dismiss(state.pendingRelease());
        assertNull(state.pendingRelease());
        assertFalse(state.beginCheck(false, 200));
        state.startVisit();
        assertEquals(5, state.pendingRelease().versionCode);
        assertTrue(state.beginCheck(false, 200));
    }

    @Test public void successfulCheckWithoutUpdateDoesNotBlockNextVisit() {
        UpdateCheckState state = new UpdateCheckState(5);
        state.beginCheck(false, 100);
        state.succeed(release(5));
        assertNull(state.pendingRelease());
        state.startVisit();
        assertTrue(state.beginCheck(false, 101));
    }

    @Test public void failuresRetryAfterOneMinuteWithoutManualSearch() {
        UpdateCheckState state = new UpdateCheckState(4);
        state.beginCheck(false, 100);
        state.fail();
        assertEquals(60000, state.nextCheckDelay(100));
        assertFalse(state.beginCheck(false, 60099));
        assertTrue(state.beginCheck(false, 60100));
    }

    @Test public void activeScreenChecksAgainAfterFifteenMinutes() {
        UpdateCheckState state = new UpdateCheckState(4);
        state.beginCheck(false, 100);
        state.succeed(release(4));
        assertEquals(900000, state.nextCheckDelay(100));
        assertFalse(state.beginCheck(false, 900099));
        assertTrue(state.beginCheck(false, 900100));
    }

    @Test public void resumeAndManualClickCannotDuplicateInflightRequest() {
        UpdateCheckState state = new UpdateCheckState(4);
        assertTrue(state.beginCheck(false, 100));
        state.startVisit();
        assertFalse(state.beginCheck(false, 101));
        assertFalse(state.beginCheck(true, 101));
        assertTrue(state.isChecking());
        state.succeed(release(5));
        assertFalse(state.isChecking());
        assertFalse(state.beginCheck(false, 102));
    }

    @Test public void newerPublicationBypassesDismissalOfPreviousRelease() {
        UpdateCheckState state = new UpdateCheckState(4);
        state.setLatest(release(5));
        state.dismiss(state.pendingRelease());
        state.succeed(release(6));
        assertEquals(6, state.pendingRelease().versionCode);
    }

    @Test public void installedOrWithdrawnReleaseClearsPendingPrompt() {
        UpdateCheckState upgraded = new UpdateCheckState(5);
        upgraded.setLatest(release(5));
        assertNull(upgraded.pendingRelease());
        upgraded.setLatest(release(4));
        assertNull(upgraded.pendingRelease());
        UpdateCheckState state = new UpdateCheckState(4);
        state.setLatest(release(5));
        state.succeed(release(4));
        assertNull(state.pendingRelease());
    }

    @Test public void manualSearchBypassesAutomaticInterval() {
        UpdateCheckState state = new UpdateCheckState(4);
        state.beginCheck(false, 100);
        state.succeed(release(4));
        assertTrue(state.beginCheck(true, 101));
    }
}
