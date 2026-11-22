package com.example.anime.offline;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class OfflineStoragePolicyTest {
    private Set<String> ids(String prefix, int count) {
        Set<String> ids = new HashSet<>(); for (int i = 0; i < count; i++) ids.add(prefix + i); return ids;
    }
    @Test public void pendingPackagesAlreadyReserveBothSlotsAndBlockAThirdAnime() {
        Map<String, Set<String>> pending = new HashMap<>();
        pending.put("anime-a-season1-es", ids("a", 12));
        assertTrue(OfflineStoragePolicy.canReserve(pending, "anime-b-season1-es", ids("b", 15)));
        pending.put("anime-b-season1-es", ids("b", 15));
        assertFalse(OfflineStoragePolicy.canReserve(pending, "anime-c-season1-es", ids("c", 1)));
        assertFalse(OfflineStoragePolicy.canReserve(pending, "anime-a-season1-ja", ids("dub", 12)));
    }
    @Test public void twoPackagesCannotExceedThirtyStoredOrQueuedFiles() {
        Map<String, Set<String>> slots = new HashMap<>(); slots.put("first", ids("a", 15));
        assertTrue(OfflineStoragePolicy.canReserve(slots, "second", ids("b", 15)));
        assertFalse(OfflineStoragePolicy.canReserve(slots, "second", ids("b", 16)));
        assertFalse(OfflineStoragePolicy.canReserve(slots, "first", Collections.singleton("new-episode")));
        assertTrue(OfflineStoragePolicy.canReserve(slots, "first", ids("a", 15)));
    }
    @Test public void deletingAPackageReleasesItsSlotAndEmptyRequestsConsumeNothing() {
        Map<String, Set<String>> slots = new HashMap<>(); slots.put("a", ids("a", 12)); slots.put("b", ids("b", 12));
        assertTrue(OfflineStoragePolicy.canReserve(slots, "c", Collections.emptySet()));
        slots.remove("a"); assertTrue(OfflineStoragePolicy.canReserve(slots, "c", ids("c", 12)));
    }
    @Test public void retentionStartsAtCompletionAndChangingTheSettingDoesNotResetTheClock() {
        long day = OfflineStoragePolicy.DAY_MS, queued = 100 * day, completed = 102 * day;
        assertFalse(OfflineStoragePolicy.expired(queued, completed, 14, 112 * day));
        assertTrue(OfflineStoragePolicy.expired(queued, completed, 7, 112 * day));
        assertFalse(OfflineStoragePolicy.expired(queued, completed, 7, 109 * day - 1));
        assertTrue(OfflineStoragePolicy.expired(queued, completed, 7, 109 * day));
    }
    @Test public void partialDownloadsAlsoExpireAndTheMaximumRetentionIsTwoWeeks() {
        long day = OfflineStoragePolicy.DAY_MS;
        assertFalse(OfflineStoragePolicy.expired(100 * day, 0, 14, 114 * day - 1));
        assertTrue(OfflineStoragePolicy.expired(100 * day, 0, 14, 114 * day));
        assertEquals(14, OfflineStoragePolicy.retentionDays(30));
        assertEquals(14, OfflineStoragePolicy.retentionDays(0));
        assertEquals(7, OfflineStoragePolicy.retentionDays(7));
    }
}
