package com.example.anime.offline;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Storage limits apply to queued, partial and completed media on this device. */
public final class OfflineStoragePolicy {
    public static final int MAX_PACKAGES = 2;
    public static final int MAX_EPISODES = 15;
    public static final int BLOCK_SIZE = 12;
    public static final long DAY_MS = 24L * 60 * 60 * 1000;
    private OfflineStoragePolicy() {}

    public static int retentionDays(int value) { return value == 7 ? 7 : 14; }
    public static long deadline(long startedAt, long completedAt, int days) {
        long base = completedAt > 0 ? completedAt : startedAt;
        return base > 0 ? base + retentionDays(days) * DAY_MS : Long.MAX_VALUE;
    }
    public static boolean expired(long startedAt, long completedAt, int days, long now) {
        return now >= deadline(startedAt, completedAt, days);
    }
    public static boolean canReserve(Map<String, Set<String>> occupied, String slot, Collection<String> ids) {
        if (ids.isEmpty()) return true;
        Set<String> existing = occupied.get(slot);
        Set<String> combined = new HashSet<>();
        if (existing != null) combined.addAll(existing);
        combined.addAll(ids);
        if (existing != null && existing.containsAll(ids)) return true;
        int slots = occupied.size() + (existing == null ? 1 : 0);
        if (slots > MAX_PACKAGES || combined.size() > MAX_EPISODES) return false;
        int total = combined.size();
        for (Map.Entry<String, Set<String>> entry : occupied.entrySet()) {
            if (!entry.getKey().equals(slot)) total += entry.getValue().size();
        }
        return total <= MAX_PACKAGES * MAX_EPISODES;
    }
}
