package com.example.anime.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.LongConsumer;
import java.util.function.BooleanSupplier;

/** Adaptador de tiempos WebView con estado reducido, presentacion y acciones de fin separados. */
public final class EpisodeWebTimingCallback implements EpisodeWebTimingCoordinator.Callback {
    private final EpisodePlaybackState playbackState;
    private final BooleanSupplier episodeMarkedWatched;
    private final BooleanSupplier autoNextAtEndEnabled;
    private final EpisodeWebProgressPresenter progress;
    private final EpisodeWebEndActions endActions;
    private final LongConsumer saveDuration;

    public EpisodeWebTimingCallback(
            @NonNull EpisodePlaybackState playbackState,
            @NonNull BooleanSupplier episodeMarkedWatched,
            @NonNull BooleanSupplier autoNextAtEndEnabled,
            @NonNull EpisodeWebProgressPresenter progress,
            @NonNull EpisodeWebEndActions endActions,
            @NonNull LongConsumer saveDuration) {
        this.playbackState = playbackState;
        this.episodeMarkedWatched = episodeMarkedWatched;
        this.autoNextAtEndEnabled = autoNextAtEndEnabled;
        this.progress = progress;
        this.endActions = endActions;
        this.saveDuration = saveDuration;
    }

    @Override public boolean isPlaying() { return playbackState.isPlaying(); }
    @Override public boolean isUserPaused() { return playbackState.isUserPaused(); }
    @Override public boolean isSeeking() { return playbackState.isSeeking(); }
    @Override public boolean isActivityPaused() { return playbackState.isActivityPaused(); }
    @Override public boolean isAutoNextTriggered() { return endActions.isAutoNextTriggered(); }
    @Override public boolean isAutoNextAtEndEnabled() { return autoNextAtEndEnabled.getAsBoolean(); }
    @Nullable @Override public Boolean getNextEpisodeAvailable() { return endActions.getNextEpisodeAvailable(); }
    @Override public boolean isEpisodeMarkedWatched() { return episodeMarkedWatched.getAsBoolean(); }

    @Override
    public void onRealTimingUpdated(float currentSec, float durationSec, boolean paused, boolean updateOverlay) {
        playbackState.setPlaying(!paused);
        playbackState.setUserPaused(paused);
        progress.onRealTimingUpdated(currentSec, durationSec, paused, updateOverlay);
    }

    @Override public void onMarkEpisodeWatched() { endActions.markEpisodeWatched(); }
    @Override public void onTriggerAutoNext() { endActions.triggerAutoNext(); }
    @Override public void onReturnToOriginAfterFinalEpisode() { endActions.returnToOriginAfterFinalEpisode(); }
    @Override public void onSaveDuration(long durationMs) { saveDuration.accept(durationMs); }

    @Override
    public void onSaveProgressMs(long progressMs, @NonNull String episodeUrl) {
        progress.saveProgressMs(progressMs, episodeUrl);
    }

    @Override
    public boolean shouldPersistProgress(long currentMs) {
        return progress.shouldPersistProgress(currentMs);
    }
}
