package com.example.anime.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.LongConsumer;

/** Adaptador de tiempos WebView con estado reducido, presentacion y acciones de fin separados. */
public final class EpisodeWebTimingCallback implements EpisodeWebTimingCoordinator.Callback {
    public interface Host {
        boolean isPlaying();
        boolean isUserPaused();
        boolean isSeeking();
        boolean isActivityPaused();
        boolean isEpisodeMarkedWatched();
        void onPlaybackPausedChanged(boolean paused);
    }

    private final Host host;
    private final EpisodeWebProgressPresenter progress;
    private final EpisodeWebEndActions endActions;
    private final LongConsumer saveDuration;

    public EpisodeWebTimingCallback(
            @NonNull Host host,
            @NonNull EpisodeWebProgressPresenter progress,
            @NonNull EpisodeWebEndActions endActions,
            @NonNull LongConsumer saveDuration) {
        this.host = host;
        this.progress = progress;
        this.endActions = endActions;
        this.saveDuration = saveDuration;
    }

    @Override public boolean isPlaying() { return host.isPlaying(); }
    @Override public boolean isUserPaused() { return host.isUserPaused(); }
    @Override public boolean isSeeking() { return host.isSeeking(); }
    @Override public boolean isActivityPaused() { return host.isActivityPaused(); }
    @Override public boolean isAutoNextTriggered() { return endActions.isAutoNextTriggered(); }
    @Nullable @Override public Boolean getNextEpisodeAvailable() { return endActions.getNextEpisodeAvailable(); }
    @Override public boolean isEpisodeMarkedWatched() { return host.isEpisodeMarkedWatched(); }

    @Override
    public void onRealTimingUpdated(float currentSec, float durationSec, boolean paused, boolean updateOverlay) {
        host.onPlaybackPausedChanged(paused);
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
