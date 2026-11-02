package com.example.anime.player;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WebJsExecutionGateTest {
    private static final long START_MS = 10_000L;
    private WebJsExecutionGate gate;
    private long token;
    private boolean acquire(long now, long interval) {
        long acquired = gate.tryAcquireToken(now, interval);
        if (acquired != 0) token = acquired;
        return acquired != 0;
    }

    @Before
    public void setUp() {
        gate = new WebJsExecutionGate();
    }

    @Test
    public void initialSlotIsFreeAndFirstEvaluationCanAcquireIt() {
        assertFalse(gate.isInFlight());
        assertTrue(acquire(START_MS, 900L));
        assertTrue(gate.isInFlight());
    }

    @Test
    public void anotherEvaluationIsRejectedWhileSlotIsInFlight() {
        assertTrue(acquire(START_MS, 900L));

        assertFalse(acquire(START_MS + 1200L, 900L));
        assertTrue(gate.isInFlight());
    }

    @Test
    public void releaseFreesTheSlotButKeepsTheNormalThrottle() {
        assertTrue(acquire(START_MS, 900L));
        gate.release(token);

        assertFalse(gate.isInFlight());
        assertFalse(acquire(START_MS + 899L, 900L));
        assertFalse(gate.isInFlight());
        assertTrue(acquire(START_MS + 900L, 900L));
    }

    @Test
    public void ultraStableModeKeepsItsLongerInterval() {
        assertTrue(acquire(START_MS, 1200L));
        gate.release(token);

        assertFalse(acquire(START_MS + 900L, 1200L));
        assertFalse(acquire(START_MS + 1199L, 1200L));
        assertTrue(acquire(START_MS + 1200L, 1200L));
    }

    @Test
    public void rejectedRetriesDoNotPostponeTheNextAllowedExecution() {
        assertTrue(acquire(START_MS, 900L));
        gate.release(token);

        assertFalse(acquire(START_MS + 100L, 900L));
        assertFalse(acquire(START_MS + 500L, 900L));
        assertFalse(acquire(START_MS + 899L, 900L));
        assertTrue(acquire(START_MS + 900L, 900L));
    }

    @Test
    public void inFlightRetryDoesNotConsumeTheFollowingInterval() {
        assertTrue(acquire(START_MS, 900L));
        assertFalse(acquire(START_MS + 900L, 900L));
        gate.release(token);

        assertTrue(acquire(START_MS + 901L, 900L));
    }

    @Test
    public void slotDoesNotExpireAtTheExactTimeoutBoundary() {
        assertTrue(acquire(START_MS, 900L));

        assertFalse(acquire(START_MS + 2500L, 900L));
        assertTrue(gate.isInFlight());
    }

    @Test
    public void missingCallbackCanRecoverAfterTimeoutWithoutRelease() {
        assertTrue(acquire(START_MS, 900L));

        assertTrue(acquire(START_MS + 2501L, 900L));
        assertTrue(gate.isInFlight());
        assertFalse(acquire(START_MS + 2502L, 900L));
    }

    @Test
    public void recoveredEvaluationStartsItsOwnTimeoutWindow() {
        assertTrue(acquire(START_MS, 1200L));
        assertTrue(acquire(START_MS + 2501L, 1200L));

        assertFalse(acquire(START_MS + 5001L, 1200L));
        assertTrue(acquire(START_MS + 5002L, 1200L));
    }

    @Test
    public void releasedRecoveryStillRespectsItsStartTime() {
        assertTrue(acquire(START_MS, 900L));
        assertTrue(acquire(START_MS + 2501L, 900L));
        gate.release(token);

        assertFalse(acquire(START_MS + 3400L, 900L));
        assertTrue(acquire(START_MS + 3401L, 900L));
    }

    @Test
    public void repeatedReleaseIsSafeAndDoesNotEraseThrottleHistory() {
        gate.release(token);
        assertTrue(acquire(START_MS, 900L));
        gate.release(token);
        gate.release(token);

        assertFalse(gate.isInFlight());
        assertFalse(acquire(START_MS + 899L, 900L));
        assertTrue(acquire(START_MS + 900L, 900L));
    }

    @Test
    public void modeChangesUseTheCurrentIntervalWithoutResettingHistory() {
        assertTrue(acquire(START_MS, 900L));
        gate.release(token);

        assertFalse(acquire(START_MS + 900L, 1200L));
        assertTrue(acquire(START_MS + 1200L, 1200L));
        gate.release(token);
        assertTrue(acquire(START_MS + 2100L, 900L));
    }
    @Test public void lateCallbackCannotReleaseNewOwner() {
        long old = gate.tryAcquireToken(START_MS, 900L);
        long next = gate.tryAcquireToken(START_MS + 2501L, 900L);
        gate.release(old);
        assertTrue(gate.isInFlight());
        gate.release(next);
        assertFalse(gate.isInFlight());
    }
}
