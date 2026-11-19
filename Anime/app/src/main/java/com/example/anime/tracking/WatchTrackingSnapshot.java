package com.example.anime.tracking;

import com.example.anime.data.local.entity.WatchTrackingEntity;

/** Read-only projection built with the Room load/save, never while binding Home cards. */
final class WatchTrackingSnapshot {
    final WatchTrackingEntity row;
    final String stateJson;
    private final WatchTrackingState state;

    WatchTrackingSnapshot(WatchTrackingEntity row) {
        this.row = row;
        this.stateJson = row.stateJson;
        this.state = WatchTrackingRepository.decode(stateJson);
    }

    boolean hasSource(String baseUrl) {
        return baseUrl != null && !baseUrl.isEmpty() && state.sources.containsValue(baseUrl);
    }

    boolean isNew(int episode, long progressMs, boolean watched, long now) {
        return state.isNew(episode, progressMs, watched, now);
    }

    long detectedAt(int episode) {
        WatchTrackingState.Novelty event = state.novelty.get(episode);
        return event == null ? 0L : event.detectedAt;
    }

    long lastPlayedAt() { return state.lastPlayedAt; }
}
