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
        if (source == null) return new TreeSet<>();
        return observeEpisodes(source, episodes, watched, legacyBaseline, observedAt, wasPending);
    }

    /** A push confirms specific episodes without checking a provider's entire episode list. */
    boolean observePublished(Set<Integer> episodes, Set<Integer> watched, int legacyBaseline, long observedAt) {
        int latest = initialized ? maxAvailable() : Math.max(maxAvailable(), legacyBaseline);
        for (int episode : watched) latest = Math.max(latest, episode);
        for (int episode : new TreeSet<>(episodes)) {
            if (episode > latest + 1) return false;
            latest = Math.max(latest, episode);
        }
        observeEpisodes(null, episodes, watched, legacyBaseline, observedAt, false);
        return true;
    }

    private Set<Integer> observeEpisodes(String source, Set<Integer> episodes, Set<Integer> watched,
                                         int legacyBaseline, long observedAt, boolean wasPending) {
        Set<Integer> releases = new TreeSet<>();
        if (episodes == null) return releases;
        if (checkedAt == null) checkedAt = new TreeMap<>();
        if (available == null) available = new TreeSet<>();
        if (novelty == null) novelty = new TreeMap<>();
        long lastCheck = 0L;
        if (source != null && checkedAt.containsKey(source)) {
            Object chk = checkedAt.get(source);
            if (chk instanceof Number) lastCheck = ((Number) chk).longValue();
        }
        if (observedAt < lastCheck) return releases;
        int previousMax = maxAvailable();
        if (!initialized || (source == null && previousMax == 0)) {
            previousMax = Math.max(previousMax, legacyBaseline);
        }
        boolean caughtUp = previousMax > 0;
        Set<Integer> safeWatched = watched != null ? watched : new TreeSet<>();
        if (initialized) {
            for (Object obj : available) {
                int ep = obj instanceof Number ? ((Number) obj).intValue() : -1;
                if (ep > 0 && !safeWatched.contains(ep)) caughtUp = false;
            }
        } else {
            for (int ep = 1; ep <= previousMax; ep++) if (!safeWatched.contains(ep)) caughtUp = false;
        }
        // A watched latest release is enough to follow future premieres, without
        // marking earlier gaps as watched or treating an existing backlog as new.
        boolean latestKnownWatched = !finished && previousMax > 0 && safeWatched.contains(previousMax);
        Novelty previousPremiere = novelty.get(previousMax);
        boolean continuingPremiere = source == null && !finished && previousPremiere != null
                && previousPremiere.detectedAt > 0 && observedAt >= previousPremiere.detectedAt
                && observedAt - previousPremiere.detectedAt < BADGE_TTL_MS;
        for (Object obj : episodes) {
            int ep = obj instanceof Number ? ((Number) obj).intValue() : -1;
            if (ep <= 0) continue;
            if (!available.contains(ep) && !safeWatched.contains(ep)
                    && (((caughtUp || latestKnownWatched || continuingPremiere) && ep > previousMax) || wasPending)) {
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
        if (source != null) checkedAt.put(source, Math.max(observedAt, lastCheck));
        return releases;
    }

    public int maxAvailable() {
        int max = 0;
        if (available != null) {
            for (Object epObj : available) {
                int ep = epObj instanceof Number ? ((Number) epObj).intValue() : 0;
                max = Math.max(max, ep);
            }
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

    /** Normaliza colecciones para garantizar tipos estrictos Integer/Long frente a des-serialización de Gson. */
    public void sanitize() {
        if (sources == null) {
            sources = new TreeMap<>();
        } else {
            Map<String, String> clean = new TreeMap<>();
            for (Map.Entry<?, ?> entry : sources.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    clean.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                }
            }
            sources = clean;
        }
        if (checkedAt == null) {
            checkedAt = new TreeMap<>();
        } else {
            Map<String, Long> clean = new TreeMap<>();
            for (Map.Entry<?, ?> entry : checkedAt.entrySet()) {
                if (entry.getKey() != null) {
                    if (entry.getValue() instanceof Number) {
                        clean.put(String.valueOf(entry.getKey()), ((Number) entry.getValue()).longValue());
                    } else if (entry.getValue() instanceof String) {
                        try {
                            clean.put(String.valueOf(entry.getKey()), Long.parseLong(((String) entry.getValue()).trim()));
                        } catch (Exception ignored) {}
                    }
                }
            }
            checkedAt = clean;
        }
        if (resolveAttemptAt == null) {
            resolveAttemptAt = new TreeMap<>();
        } else {
            Map<String, Long> clean = new TreeMap<>();
            for (Map.Entry<?, ?> entry : resolveAttemptAt.entrySet()) {
                if (entry.getKey() != null) {
                    if (entry.getValue() instanceof Number) {
                        clean.put(String.valueOf(entry.getKey()), ((Number) entry.getValue()).longValue());
                    } else if (entry.getValue() instanceof String) {
                        try {
                            clean.put(String.valueOf(entry.getKey()), Long.parseLong(((String) entry.getValue()).trim()));
                        } catch (Exception ignored) {}
                    }
                }
            }
            resolveAttemptAt = clean;
        }
        if (available == null) {
            available = new TreeSet<>();
        } else {
            Set<Integer> clean = new TreeSet<>();
            for (Object obj : available) {
                if (obj instanceof Number) {
                    clean.add(((Number) obj).intValue());
                } else if (obj instanceof String) {
                    try { clean.add(Integer.parseInt(((String) obj).trim())); } catch (Exception ignored) {}
                }
            }
            available = clean;
        }
        if (novelty == null) {
            novelty = new TreeMap<>();
        } else {
            Map<Integer, Novelty> clean = new TreeMap<>();
            for (Map.Entry<?, ?> entry : novelty.entrySet()) {
                int key = -1;
                if (entry.getKey() instanceof Number) {
                    key = ((Number) entry.getKey()).intValue();
                } else if (entry.getKey() instanceof String) {
                    try { key = Integer.parseInt(((String) entry.getKey()).trim()); } catch (Exception ignored) {}
                }
                if (key > 0 && entry.getValue() instanceof Novelty) {
                    clean.put(key, (Novelty) entry.getValue());
                }
            }
            novelty = clean;
        }
        if (episodeUrls == null) {
            episodeUrls = new TreeMap<>();
        } else {
            Map<String, Map<Integer, String>> clean = new TreeMap<>();
            for (Map.Entry<?, ?> entry : episodeUrls.entrySet()) {
                if (entry.getKey() != null && entry.getValue() instanceof Map) {
                    Map<Integer, String> innerClean = new TreeMap<>();
                    for (Map.Entry<?, ?> inner : ((Map<?, ?>) entry.getValue()).entrySet()) {
                        int epNum = -1;
                        if (inner.getKey() instanceof Number) {
                            epNum = ((Number) inner.getKey()).intValue();
                        } else if (inner.getKey() instanceof String) {
                            try { epNum = Integer.parseInt(((String) inner.getKey()).trim()); } catch (Exception ignored) {}
                        }
                        if (epNum > 0 && inner.getValue() != null) {
                            innerClean.put(epNum, String.valueOf(inner.getValue()));
                        }
                    }
                    clean.put(String.valueOf(entry.getKey()), innerClean);
                }
            }
            episodeUrls = clean;
        }
    }

    /** Commutative episode events: consuming an episode wins over all older booleans. */
    public void merge(WatchTrackingState other) {
        if (other == null) return;
        sanitize();
        other.sanitize();
        if (other.sources != null) sources.putAll(other.sources);
        if (other.episodeUrls != null) {
            for (Map.Entry<?, ?> entry : other.episodeUrls.entrySet()) {
                if (entry != null && entry.getKey() != null && entry.getValue() instanceof Map) {
                    String src = String.valueOf(entry.getKey());
                    Map<Integer, String> target = episodeUrls.computeIfAbsent(src, ignored -> new TreeMap<>());
                    for (Map.Entry<?, ?> inner : ((Map<?, ?>) entry.getValue()).entrySet()) {
                        int ep = inner.getKey() instanceof Number ? ((Number) inner.getKey()).intValue() : -1;
                        if (ep > 0 && inner.getValue() != null) {
                            target.put(ep, String.valueOf(inner.getValue()));
                        }
                    }
                }
            }
        }
        if (other.available != null) {
            for (Object obj : other.available) {
                if (obj instanceof Number) {
                    available.add(((Number) obj).intValue());
                }
            }
        }
        initialized |= other.initialized;
        finished |= other.finished;
        lastPlayedAt = Math.max(lastPlayedAt, other.lastPlayedAt);
        if (preferredSource == null || preferredSource.isEmpty()) {
            preferredSource = other.preferredSource != null ? other.preferredSource : "";
        }
        if (other.checkedAt != null) {
            for (Map.Entry<?, ?> entry : other.checkedAt.entrySet()) {
                if (entry != null && entry.getKey() != null && entry.getValue() != null) {
                    String key = String.valueOf(entry.getKey());
                    long otherVal = entry.getValue() instanceof Number ? ((Number) entry.getValue()).longValue() : 0L;
                    long ourVal = (checkedAt.containsKey(key) && checkedAt.get(key) != null) ? checkedAt.get(key) : 0L;
                    checkedAt.put(key, Math.max(ourVal, otherVal));
                }
            }
        }
        if (other.resolveAttemptAt != null) {
            for (Map.Entry<?, ?> entry : other.resolveAttemptAt.entrySet()) {
                if (entry != null && entry.getKey() != null && entry.getValue() != null) {
                    String key = String.valueOf(entry.getKey());
                    long otherVal = entry.getValue() instanceof Number ? ((Number) entry.getValue()).longValue() : 0L;
                    long ourVal = (resolveAttemptAt.containsKey(key) && resolveAttemptAt.get(key) != null) ? resolveAttemptAt.get(key) : 0L;
                    resolveAttemptAt.put(key, Math.max(ourVal, otherVal));
                }
            }
        }
        if (other.novelty != null) {
            for (Map.Entry<?, ?> entry : other.novelty.entrySet()) {
                if (entry == null || entry.getKey() == null || !(entry.getValue() instanceof Novelty)) continue;
                int key = entry.getKey() instanceof Number ? ((Number) entry.getKey()).intValue() : -1;
                if (key <= 0) continue;
                Novelty ours = novelty.get(key);
                if (ours == null) { ours = new Novelty(); novelty.put(key, ours); }
                Novelty theirs = (Novelty) entry.getValue();
                if (theirs.detectedAt > 0 && (ours.detectedAt == 0 || theirs.detectedAt < ours.detectedAt))
                    ours.detectedAt = theirs.detectedAt;
                ours.consumedAt = Math.max(ours.consumedAt, theirs.consumedAt);
            }
        }
    }

    /** Resume wins; only a recorded premiere may take precedence over earlier gaps. */
    public int selectContinueEpisode(Set<Integer> watched, int partialEpisode) {
        if (partialEpisode > 0 && (watched == null || !watched.contains(partialEpisode))) return partialEpisode;
        int maxWatched = 0;
        if (watched != null) for (Object obj : watched) {
            if (obj instanceof Number) maxWatched = Math.max(maxWatched, ((Number) obj).intValue());
        }
        int next = maxWatched + 1;
        Novelty release = novelty == null ? null : novelty.get(next);
        // Badge expiry/consumption must not send an unwatched release back to an old gap.
        if (maxWatched > 0 && available != null && available.contains(next)
                && release != null && release.detectedAt > 0) return next;
        return firstPending(available, watched);
    }

    public static int firstPending(Set<Integer> available, Set<Integer> watched) {
        if (available == null) return 0;
        int first = Integer.MAX_VALUE;
        for (Object obj : available) {
            int ep = obj instanceof Number ? ((Number) obj).intValue() : 0;
            if (ep > 0 && (watched == null || !watched.contains(ep))) {
                first = Math.min(first, ep);
            }
        }
        return first == Integer.MAX_VALUE ? 0 : first;
    }
}
