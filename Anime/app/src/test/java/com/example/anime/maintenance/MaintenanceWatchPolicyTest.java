package com.example.anime.maintenance;

import org.junit.Test;
import static org.junit.Assert.*;

public class MaintenanceWatchPolicyTest {
    @Test public void foregroundStartsOneListenerAndRepeatedChecksReuseIt() {
        MaintenanceWatchPolicy state = new MaintenanceWatchPolicy();
        assertEquals(0, state.begin(0, false));
        state.foreground();
        int request = state.begin(0, false);
        assertTrue(request > 0);
        assertEquals(0, state.begin(1, false));
        assertEquals(0, state.begin(2, true));
        state.verified(request);
        assertEquals(0, state.begin(20_000, true));
        assertEquals(-1, state.retryDelay(20_000));
        assertTrue(state.isCurrent(request));
    }

    @Test public void briefBackgroundVisitsReuseTheSameConnectionWithoutPendingDisconnect() {
        MaintenanceWatchPolicy state = new MaintenanceWatchPolicy();
        state.foreground();
        int request = state.begin(0, false);
        state.verified(request);
        long now = 0;
        for (int visit = 0; visit < 10; visit++) {
            state.background(now += 1_000);
            assertFalse(state.disconnectIfDue(now += 29_000));
            state.foreground();
            assertEquals(0, state.begin(now, false));
            // Even a delayed old callback cannot disconnect an active foreground session.
            assertFalse(state.disconnectIfDue(now += 2_000));
        }
        assertTrue(state.isCurrent(request));
    }

    @Test public void longBackgroundDisconnectsAtThirtySecondsAndRejectsLateCallbacks() {
        MaintenanceWatchPolicy state = new MaintenanceWatchPolicy();
        state.foreground();
        int oldRequest = state.begin(0, false);
        state.background(100);
        assertFalse(state.disconnectIfDue(30_099));
        assertTrue(state.disconnectIfDue(30_100));
        assertFalse(state.isCurrent(oldRequest));
        state.verified(oldRequest);
        assertEquals(0, state.begin(40_000, false)); // Still in background.
        state.foreground();
        int newRequest = state.begin(40_000, false);
        assertTrue(newRequest > oldRequest);
        assertTrue(state.isCurrent(newRequest));
        state.terminated(oldRequest, 41_000);
        assertFalse(state.failed());
        assertTrue(state.isCurrent(newRequest));
    }

    @Test public void timeoutsKeepTheLiveListenerAndItsEventualRecovery() {
        MaintenanceWatchPolicy state = new MaintenanceWatchPolicy();
        state.foreground();
        int request = state.begin(0, false);
        assertTrue(state.timeout(request));
        assertTrue(state.failed());
        assertFalse(state.timeout(request));
        assertEquals(-1, state.retryDelay(10_000));
        assertEquals(0, state.begin(10_000, false));
        assertTrue(state.isCurrent(request));
        state.verified(request);
        assertFalse(state.failed());
        assertFalse(state.timeout(request));
    }

    @Test public void terminalErrorsBackOffProgressivelyAndStopRetryingInBackground() {
        MaintenanceWatchPolicy state = new MaintenanceWatchPolicy();
        state.foreground();
        long now = 0;
        for (long expected : new long[] {30_000, 60_000, 120_000, 240_000, 300_000, 300_000}) {
            int request = state.begin(now, false);
            assertTrue(request > 0);
            state.terminated(request, now);
            assertTrue(state.failed());
            assertFalse(state.isCurrent(request));
            assertEquals(expected, state.retryDelay(now));
            assertEquals(0, state.begin(now + expected - 1, false));
            state.background(now + 1);
            assertEquals(-1, state.retryDelay(now + expected));
            assertEquals(0, state.begin(now + expected, false));
            state.foreground();
            now += expected;
        }
        int recovered = state.begin(now, false);
        state.verified(recovered);
        state.terminated(recovered, now);
        assertEquals(30_000, state.retryDelay(now));
    }

    @Test public void repeatedAppSwitchesDoNotBypassFailureCooldown() {
        MaintenanceWatchPolicy state = new MaintenanceWatchPolicy();
        state.foreground();
        int request = state.begin(0, false);
        state.terminated(request, 0);
        for (int now = 1_000; now < 30_000; now += 1_000) {
            state.background(now);
            state.foreground();
            assertEquals(0, state.begin(now, false));
        }
        assertEquals(1, state.retryDelay(29_999));
        assertTrue(state.begin(30_000, false) > request);
    }

    @Test public void manualRetryCannotDuplicatePendingRequestsOrRapidlyRestartFailures() {
        MaintenanceWatchPolicy state = new MaintenanceWatchPolicy();
        state.foreground();
        int request = state.begin(0, false);
        state.timeout(request);
        assertEquals(0, state.begin(9_999, true));
        int manual = state.begin(10_000, true);
        assertTrue(manual > request);
        assertFalse(state.isCurrent(request));
        assertFalse(state.failed());
        assertEquals(0, state.begin(10_001, true));
        state.terminated(manual, 10_002);
        assertEquals(0, state.begin(19_999, true));
        assertTrue(state.begin(20_000, true) > manual);
    }

    @Test public void malformedStatusKeepsTheListenerForAConfigurationCorrection() {
        MaintenanceWatchPolicy state = new MaintenanceWatchPolicy();
        state.foreground();
        int request = state.begin(0, false);
        state.verified(request);
        assertTrue(state.invalidStatus(request));
        assertFalse(state.invalidStatus(request));
        assertTrue(state.isCurrent(request));
        assertEquals(-1, state.retryDelay(1_000));
        state.verified(request);
        assertFalse(state.failed());
        assertFalse(state.timeout(request));
    }
}
