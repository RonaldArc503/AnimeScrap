package com.example.anime.tracking;

import org.junit.Test;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import static org.junit.Assert.*;

public class WatchTrackingStateTest {
    private static final long NOW = 1_000_000L;
    private static Set<Integer> set(Integer... v) { return new TreeSet<>(Arrays.asList(v)); }
    private WatchTrackingState caughtUp() {
        WatchTrackingState s = new WatchTrackingState();
        s.observe("av1", set(1,2,3,4,5), set(1,2,3,4,5), 5, NOW, false);
        return s;
    }
    private WatchTrackingState released() {
        WatchTrackingState s = caughtUp();
        s.observe("jk", set(6), set(1,2,3,4,5), 6, NOW+1, false);
        return s;
    }
    @Test public void otherSourceDetectsGrowthEvenIfLegacyCounterAlreadyChanged() {
        assertTrue(released().isNew(6,0,false,NOW+2));
    }
    @Test public void noEvidenceDoesNotInventRelease() {
        WatchTrackingState s = new WatchTrackingState();
        s.observe("jk",set(1,2,3,4,5,6),set(1,2,3,4,5),0,NOW,false);
        assertFalse(s.isNew(6,0,false,NOW));
    }
    @Test public void legacyBaselineDetectsGrowth() {
        WatchTrackingState s = new WatchTrackingState();
        s.observe("jk",set(1,2,3,4,5,6),set(1,2,3,4,5),5,NOW,false);
        assertTrue(s.isNew(6,0,false,NOW));
    }
    @Test public void airingBacklogIsContinue() {
        WatchTrackingState s = new WatchTrackingState();
        s.observe("jk",set(1,2,3,4,5,6),set(1,2),6,NOW,false);
        s.observe("jk",set(7),set(1,2),6,NOW+1,false);
        assertFalse(s.isNew(3,0,false,NOW+2));
        assertFalse(s.isNew(7,0,false,NOW+2));
    }
    @Test public void batchOffersFirstPending() {
        WatchTrackingState s = caughtUp();
        assertEquals(set(6,7),s.observe("jk",set(6,7),set(1,2,3,4,5),5,NOW+1,false));
        assertEquals(6,WatchTrackingState.firstPending(s.available,set(1,2,3,4,5)));
    }
    @Test public void repeatedObservationDoesNotRenewOrNotifyAgain() {
        WatchTrackingState s = released();
        assertTrue(s.observe("jk",set(6),set(1,2,3,4,5),6,NOW+50,false).isEmpty());
        assertEquals(NOW+1,s.novelty.get(6).detectedAt);
    }
    @Test public void staleResponseCannotInventRelease() {
        WatchTrackingState s = caughtUp();
        assertTrue(s.observe("av1",set(6),set(1,2,3,4,5),5,NOW-1,false).isEmpty());
        assertFalse(s.available.contains(6));
    }
    @Test public void meaningfulProgressConsumesBadge() {
        WatchTrackingState s = released();
        assertTrue(s.isNew(6,14999,false,NOW+2));
        assertFalse(s.isNew(6,15000,false,NOW+2));
        s.consume(6,NOW+2);
        assertFalse(s.isNew(6,0,false,NOW+3));
    }
    @Test public void openingWithoutPlaybackKeepsBadge() { assertTrue(released().isNew(6,0,false,NOW+100)); }
    @Test public void watchedNeverGetsBadge() { assertFalse(released().isNew(6,0,true,NOW+2)); }
    @Test public void expiredRemainsPending() {
        WatchTrackingState s = released();
        assertFalse(s.isNew(6,0,false,NOW+1+WatchTrackingState.BADGE_TTL_MS));
        assertEquals(6,WatchTrackingState.firstPending(s.available,set(1,2,3,4,5)));
    }
    @Test public void staleCloudCannotResurrectConsumedEventInEitherMergeOrder() {
        WatchTrackingState cloud = released(), local = caughtUp();
        local.consume(6,NOW+2); local.merge(cloud);
        assertFalse(local.isNew(6,0,false,NOW+3));
        cloud.merge(local); assertFalse(cloud.isNew(6,0,false,NOW+3));
    }
    @Test public void nextEpisodeHasIndependentEvent() {
        WatchTrackingState s = released(); s.consume(6,NOW+2);
        assertFalse(s.isNew(7,0,false,NOW+3));
        s.observe("jk",set(7),set(1,2,3,4,5,6),6,NOW+4,true);
        assertTrue(s.isNew(7,0,false,NOW+4));
    }
    @Test public void maximumWatchedDoesNotHideGaps() {
        assertEquals(2,WatchTrackingState.firstPending(set(1,2,3,4,5),set(1,3,4,5)));
    }
    @Test public void sanitizeConvertsDoubleTypesToIntegerAndLong() {
        WatchTrackingState s = new WatchTrackingState();
        // Simular deserialización Gson con Double
        java.util.Set rawAvailable = new java.util.HashSet();
        rawAvailable.add(1.0);
        rawAvailable.add(2.0);
        rawAvailable.add("3");
        s.available = rawAvailable;

        java.util.Map rawCheckedAt = new java.util.HashMap();
        rawCheckedAt.put("jkanime", 123456.0);
        rawCheckedAt.put("animeav1", "78910");
        s.checkedAt = rawCheckedAt;

        s.sanitize();

        assertTrue(s.available.contains(1));
        assertTrue(s.available.contains(2));
        assertTrue(s.available.contains(3));
        assertEquals(Long.valueOf(123456L), s.checkedAt.get("jkanime"));
        assertEquals(Long.valueOf(78910L), s.checkedAt.get("animeav1"));
        assertEquals(3, s.maxAvailable());
    }
    @Test public void mergeSafelyHandlesDoubleTypesWithoutClassCastException() {
        WatchTrackingState local = new WatchTrackingState();
        WatchTrackingState remote = new WatchTrackingState();
        java.util.Map rawCheckedAt = new java.util.HashMap();
        rawCheckedAt.put("jkanime", 999999.0);
        remote.checkedAt = rawCheckedAt;

        java.util.Set rawAvailable = new java.util.HashSet();
        rawAvailable.add(10.0);
        rawAvailable.add(11.0);
        remote.available = rawAvailable;

        local.merge(remote);
        assertEquals(Long.valueOf(999999L), local.checkedAt.get("jkanime"));
        assertTrue(local.available.contains(10));
        assertTrue(local.available.contains(11));
    }
    @Test public void firstPendingHandlesDoubleSetsSafely() {
        java.util.Set rawAvailable = new java.util.HashSet();
        rawAvailable.add(1.0);
        rawAvailable.add(2.0);
        rawAvailable.add(3.0);
        assertEquals(1, WatchTrackingState.firstPending(rawAvailable, set(2, 3)));
    }

    @Test public void duplicateCloudTrackingHasStableProjectionFingerprint() {
        com.google.gson.Gson gson = new com.google.gson.Gson();
        WatchTrackingState local = released();
        String before = gson.toJson(local);
        WatchTrackingState remote = gson.fromJson(before, WatchTrackingState.class);
        remote.sanitize();
        local.merge(remote);
        assertEquals(before, gson.toJson(local));
        assertTrue(local.isNew(6, 0, false, NOW + 2));
    }

    @Test public void cloudConsumptionChangesProjectionEvenWithoutPlaybackProgressChange() {
        com.google.gson.Gson gson = new com.google.gson.Gson();
        WatchTrackingState local = released(), remote = released();
        String before = gson.toJson(local);
        remote.consume(6, NOW + 2);
        local.merge(remote);
        assertNotEquals(before, gson.toJson(local));
        assertFalse(local.isNew(6, 0, false, NOW + 3));
    }
}
