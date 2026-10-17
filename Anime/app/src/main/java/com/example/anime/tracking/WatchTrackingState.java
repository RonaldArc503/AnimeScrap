package com.example.anime.tracking;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Persistent observations, independent of the currently displayed continue card. */
public final class WatchTrackingState {
    public static final long BADGE_TTL_MS = 24L * 60 * 60 * 1000;
    public static final long MEANINGFUL_PROGRESS_MS = 15_000L;
    public Map<String, String> sources = new TreeMap<>();
    public Map<String, Long> checkedAt = new TreeMap<>();
    public Map<String, Long> resolveAttemptAt = new TreeMap<>();
    public Map<String, Map<Integer, String>> episodeUrls = new TreeMap<>();
    public Set<Integer> available = new TreeSet<>();
    public Map<Integer, Novelty> novelty = new TreeMap<>();
    public boolean initialized;
    public boolean finished;
    public String preferredSource = "";
    public long lastPlayedAt;

    public static final class Novelty {
        public long detectedAt;
        public long consumedAt;
    }

    /** Returns newly discovered releases; stale/repeated observations cannot renew a badge. */
    public Set<Integer> observe(String source, Set<Integer> episodes, Set<Integer> watched,
                                int legacyBaseline, long observedAt, boolean wasPending) {
        Set<Integer> releases = new TreeSet<>();
        if (source == null || episodes == null) return releases;
        if (checkedAt == null) checkedAt = new TreeMap<>();
        if (available == null) available = new TreeSet<>();
        if (novelty == null) novelty = new TreeMap<>();
        if (observedAt < checkedAt.getOrDefault(source, 0L)) return releases;
        int previousMax = maxAvailable();
        if (!initialized) previousMax = Math.max(previousMax, legacyBaseline);
        boolean caughtUp = previousMax > 0;
        Set<Integer> safeWatched = watched != null ? watched : new TreeSet<>();
        if (initialized) {
            for (int ep : available) if (!safeWatched.contains(ep)) caughtUp = false;
        } else {
            for (int ep = 1; ep <= previousMax; ep++) if (!safeWatched.contains(ep)) caughtUp = false;
        }
        for (int ep : episodes) {
            if (ep <= 0) continue;
            if (!available.contains(ep) && !safeWatched.contains(ep)
                    && ((caughtUp && ep > previousMax) || wasPending)) {
                Novelty event = novelty.get(ep);
                if (event == null) {
                    event = new Novelty();
                    event.detectedAt = observedAt;
                    novelty.put(ep, event);
                    releases.add(ep);
                }
            }
            available.add(ep);
        }
        initialized = true;
        checkedAt.put(source, Math.max(observedAt, checkedAt.getOrDefault(source, 0L)));
        return releases;
    }

    public int maxAvailable() {
        int max = 0;
        if (available != null) {
            for (int ep : available) max = Math.max(max, ep);
        }
        return max;
    }

    public boolean isNew(int episode, long progressMs, boolean watched, long now) {
        if (novelty == null) return false;
        Novelty event = novelty.get(episode);
        return !watched && progressMs < MEANINGFUL_PROGRESS_MS && event != null
                && event.detectedAt > 0 && event.consumedAt == 0
                && now >= event.detectedAt && now - event.detectedAt < BADGE_TTL_MS;
    }

    public boolean consume(int episode, long now) {
        if (episode <= 0) return false;
        if (novelty == null) novelty = new TreeMap<>();
        Novelty event = novelty.get(episode);
        if (event == null) { event = new Novelty(); novelty.put(episode, event); }
        if (event.consumedAt > 0) return false;
        event.consumedAt = now;
        return true;
    }

    /** Commutative episode events: consuming an episode wins over all older booleans. */
    public void merge(WatchTrackingState other) {
        if (other == null) return;
        if (sources == null) sources = new TreeMap<>();
        if (other.sources != null) sources.putAll(other.sources);
        if (episodeUrls == null) episodeUrls = new TreeMap<>();
        if (other.episodeUrls != null) {
            for (Map.Entry<String, Map<Integer, String>> entry : other.episodeUrls.entrySet()) {
                if (entry != null && entry.getKey() != null && entry.getValue() != null) {
                    episodeUrls.computeIfAbsent(entry.getKey(), ignored -> new TreeMap<>()).putAll(entry.getValue());
                }
            }
        }
        if (available == null) available = new TreeSet<>();
        if (other.available != null) available.addAll(other.available);
        initialized |= other.initialized;
        finished |= other.finished;
        lastPlayedAt = Math.max(lastPlayedAt, other.lastPlayedAt);
        if (preferredSource == null || preferredSource.isEmpty()) {
            preferredSource = other.preferredSource != null ? other.preferredSource : "";
        }
        if (checkedAt == null) checkedAt = new TreeMap<>();
        if (other.checkedAt != null) {
            for (Map.Entry<String, Long> entry : other.checkedAt.entrySet()) {
                if (entry != null && entry.getKey() != null && entry.getValue() != null) {
                    checkedAt.put(entry.getKey(), Math.max(checkedAt.getOrDefault(entry.getKey(), 0L), entry.getValue()));
                }
            }
        }
        if (novelty == null) novelty = new TreeMap<>();
        if (other.novelty != null) {
            for (Map.Entry<Integer, Novelty> entry : other.novelty.entrySet()) {
                if (entry == null || entry.getKey() == null || entry.getValue() == null) continue;
                Novelty ours = novelty.get(entry.getKey());
                if (ours == null) { ours = new Novelty(); novelty.put(entry.getKey(), ours); }
                Novelty theirs = entry.getValue();
                if (theirs.detectedAt > 0 && (ours.detectedAt == 0 || theirs.detectedAt < ours.detectedAt))
                    ours.detectedAt = theirs.detectedAt;
                ours.consumedAt = Math.max(ours.consumedAt, theirs.consumedAt);
            }
        }
    }

    public static int firstPending(Set<Integer> available, Set<Integer> watched) {
        if (available == null) return 0;
        int first = Integer.MAX_VALUE;
        for (int ep : available) {
            if (ep > 0 && (watched == null || !watched.contains(ep))) {
                first = Math.min(first, ep);
            }
        }
        return first == Integer.MAX_VALUE ? 0 : first;
    }
}
