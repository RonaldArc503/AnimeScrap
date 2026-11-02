package com.example.anime.data.sync;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlaybackRefreshGateTest {
    private long now = 1000L;
    private int callbacks;
    private final PlaybackRefreshGate gate = new PlaybackRefreshGate(() -> now);
    private final Runnable completed = () -> callbacks++;

    @Test public void repeatedHomeVisitsJoinOneRunAndAllComplete() {
        assertTrue(gate.request("uid:1", completed));
        for (int i = 0; i < 5; i++) assertFalse(gate.request("uid:1", completed));
        gate.complete("uid:1", true);
        assertEquals(6, callbacks);
        assertFalse(gate.request("uid:1", completed)); assertEquals(7, callbacks);
        now += 60_000L; assertTrue(gate.request("uid:1", completed));
    }
    @Test public void failureNeverMarksFreshAndStillCompletesWaiters() {
        gate.request("uid:1", completed); gate.complete("uid:1", false);
        assertEquals(1, callbacks); assertTrue(gate.request("uid:1", completed));
    }
    @Test public void accountOrResetGenerationCannotReuseFreshness() {
        gate.request("uid:1", completed); gate.complete("uid:1", true);
        assertTrue(gate.request("other:1", completed)); gate.complete("other:1", true);
        assertTrue(gate.request("uid:1", completed)); gate.complete("uid:1", true);
        assertTrue(gate.request("uid:2", completed));
    }
    @Test public void invalidationDuringRunRequiresOneFollowupAndCannotMarkFresh() {
        gate.request("uid:1", completed); long version = gate.version(); gate.invalidate();
        gate.markSuccess("uid:1", version); assertFalse(gate.isFresh("uid:1"));
        assertFalse(gate.request("uid:1", completed));
        assertTrue(gate.complete("uid:1", true));
        assertEquals(2, callbacks); assertTrue(gate.request("uid:1", completed));
    }
    @Test public void staleCompletionCannotMakeTheNewAccountFresh() {
        gate.request("uid:1", completed); gate.request("other:1", completed);
        gate.complete("uid:1", true); assertFalse(gate.isFresh("other:1"));
        gate.complete("other:1", true); assertTrue(gate.isFresh("other:1"));
    }
}
