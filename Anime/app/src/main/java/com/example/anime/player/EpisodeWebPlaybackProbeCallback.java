package com.example.anime.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.Supplier;

/** Conecta la sonda con el coordinador de tiempos y un contrato reducido del reproductor. */
public final class EpisodeWebPlaybackProbeCallback implements WebPlaybackProbeController.ProbeCallback {
    public interface Host {
        boolean isUltraStableWebViewMode();
        boolean isCurrentServerMoonLike();
        long getCurrentServerStartedAtMs();
        @Nullable String getCurrentPlaybackHost();
        void onPlaybackStarted();
        void onPlaybackStallTimeout();
    }

    private final Host host;
    private final EpisodePlaybackState playbackState;
    private final Supplier<EpisodeWebTimingCoordinator> webTiming;

    public EpisodeWebPlaybackProbeCallback(
            @NonNull Host host,
            @NonNull Supplier<EpisodeWebTimingCoordinator> webTiming, EpisodePlaybackState playbackState) {
        this.host = host;
        this.playbackState = playbackState;
        // El coordinador de tiempos se inicializa despues de crear la sonda.
        this.webTiming = webTiming;
    }

    @Override
    public boolean isPlaying() {
        return playbackState.isPlaying();
    }

    @Override
    public boolean isUserPaused() {
        return playbackState.isUserPaused();
    }

    @Override public boolean isActivityPaused() { return playbackState.isActivityPaused(); }
    @Override public boolean isWebPlaybackStarting() { return playbackState.isWebPlaybackStarting(); }
    @Override public void onPlaybackCandidate(boolean starting) { playbackState.setWebPlaybackStarting(starting); }
    @Override public boolean observePlaybackStart(double seconds, boolean candidate, long nowMs) {
        return playbackState.observeWebPlaybackStart(seconds, candidate, nowMs);
    }

    @Override
    public boolean isLastKnownWebPaused() {
        EpisodeWebTimingCoordinator timing = webTiming.get();
        return timing != null && timing.isLastKnownWebPaused();
    }

    @Override
    public boolean isUltraStableWebViewMode() {
        return host.isUltraStableWebViewMode();
    }

    @Override
    public float getLastKnownWebCurrentTimeSec() {
        EpisodeWebTimingCoordinator timing = webTiming.get();
        return timing != null ? timing.getLastKnownWebCurrentTimeSec() : 0f;
    }

    @Override
    public long getLastWebPlaybackProgressAt() {
        EpisodeWebTimingCoordinator timing = webTiming.get();
        return timing != null ? timing.getLastWebPlaybackProgressAt() : 0L;
    }

    @Override
    public void onWebPlaybackProgress(float currentSec, long progressAtMs) {
        EpisodeWebTimingCoordinator timing = webTiming.get();
        if (timing != null) {
            timing.setLastWebPlaybackProgress(currentSec, progressAtMs);
        }
    }

    @Override
    public boolean isCurrentServerMoonLike() {
        return host.isCurrentServerMoonLike();
    }

    @Override
    public long getCurrentServerStartedAtMs() {
        return host.getCurrentServerStartedAtMs();
    }

    @Nullable
    @Override
    public String getCurrentPlaybackHost() {
        return host.getCurrentPlaybackHost();
    }

    @Override
    public void onPlaybackStarted() {
        host.onPlaybackStarted();
    }

    @Override
    public void onPlaybackStallTimeout() {
        host.onPlaybackStallTimeout();
    }
}
