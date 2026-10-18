package com.example.anime.player;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WebJsExecutionGateTest {
    private static final long START_MS = 10_000L;
    private WebJsExecutionGate gate;

    @Before
    public void setUp() {
        gate = new WebJsExecutionGate();
    }

    @Test
    public void initialSlotIsFreeAndFirstEvaluationCanAcquireIt() {
        assertFalse(gate.isInFlight());
        assertTrue(gate.tryAcquire(START_MS, 900L));
        assertTrue(gate.isInFlight());
    }

    @Test
    public void anotherEvaluationIsRejectedWhileSlotIsInFlight() {
        assertTrue(gate.tryAcquire(START_MS, 900L));

        assertFalse(gate.tryAcquire(START_MS + 1200L, 900L));
        assertTrue(gate.isInFlight());
    }

    @Test
    public void releaseFreesTheSlotButKeepsTheNormalThrottle() {
        assertTrue(gate.tryAcquire(START_MS, 900L));
        gate.release();

        assertFalse(gate.isInFlight());
        assertFalse(gate.tryAcquire(START_MS + 899L, 900L));
        assertFalse(gate.isInFlight());
        assertTrue(gate.tryAcquire(START_MS + 900L, 900L));
    }

    @Test
    public void ultraStableModeKeepsItsLongerInterval() {
        assertTrue(gate.tryAcquire(START_MS, 1200L));
        gate.release();

        assertFalse(gate.tryAcquire(START_MS + 900L, 1200L));
        assertFalse(gate.tryAcquire(START_MS + 1199L, 1200L));
        assertTrue(gate.tryAcquire(START_MS + 1200L, 1200L));
    }

    @Test
    public void rejectedRetriesDoNotPostponeTheNextAllowedExecution() {
        assertTrue(gate.tryAcquire(START_MS, 900L));
        gate.release();

        assertFalse(gate.tryAcquire(START_MS + 100L, 900L));
        assertFalse(gate.tryAcquire(START_MS + 500L, 900L));
        assertFalse(gate.tryAcquire(START_MS + 899L, 900L));
        assertTrue(gate.tryAcquire(START_MS + 900L, 900L));
    }

    @Test
    public void inFlightRetryDoesNotConsumeTheFollowingInterval() {
        assertTrue(gate.tryAcquire(START_MS, 900L));
        assertFalse(gate.tryAcquire(START_MS + 900L, 900L));
        gate.release();

        assertTrue(gate.tryAcquire(START_MS + 901L, 900L));
    }

    @Test
    public void slotDoesNotExpireAtTheExactTimeoutBoundary() {
        assertTrue(gate.tryAcquire(START_MS, 900L));

        assertFalse(gate.tryAcquire(START_MS + 2500L, 900L));
        assertTrue(gate.isInFlight());
    }

    @Test
    public void missingCallbackCanRecoverAfterTimeoutWithoutRelease() {
        assertTrue(gate.tryAcquire(START_MS, 900L));

        assertTrue(gate.tryAcquire(START_MS + 2501L, 900L));
        assertTrue(gate.isInFlight());
        assertFalse(gate.tryAcquire(START_MS + 2502L, 900L));
    }

    @Test
    public void recoveredEvaluationStartsItsOwnTimeoutWindow() {
        assertTrue(gate.tryAcquire(START_MS, 1200L));
        assertTrue(gate.tryAcquire(START_MS + 2501L, 1200L));

        assertFalse(gate.tryAcquire(START_MS + 5001L, 1200L));
        assertTrue(gate.tryAcquire(START_MS + 5002L, 1200L));
    }

    @Test
    public void releasedRecoveryStillRespectsItsStartTime() {
        assertTrue(gate.tryAcquire(START_MS, 900L));
        assertTrue(gate.tryAcquire(START_MS + 2501L, 900L));
        gate.release();

        assertFalse(gate.tryAcquire(START_MS + 3400L, 900L));
        assertTrue(gate.tryAcquire(START_MS + 3401L, 900L));
    }

    @Test
    public void repeatedReleaseIsSafeAndDoesNotEraseThrottleHistory() {
        gate.release();
        assertTrue(gate.tryAcquire(START_MS, 900L));
        gate.release();
        gate.release();

        assertFalse(gate.isInFlight());
        assertFalse(gate.tryAcquire(START_MS + 899L, 900L));
        assertTrue(gate.tryAcquire(START_MS + 900L, 900L));
    }

    @Test
    public void modeChangesUseTheCurrentIntervalWithoutResettingHistory() {
        assertTrue(gate.tryAcquire(START_MS, 900L));
        gate.release();

        assertFalse(gate.tryAcquire(START_MS + 900L, 1200L));
        assertTrue(gate.tryAcquire(START_MS + 1200L, 1200L));
        gate.release();
        assertTrue(gate.tryAcquire(START_MS + 2100L, 900L));
    }
}
