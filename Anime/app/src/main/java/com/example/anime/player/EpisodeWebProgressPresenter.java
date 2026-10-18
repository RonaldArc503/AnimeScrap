package com.example.anime.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Presenta tiempos WebView y delega la persistencia en el coordinador de progreso. */
public final class EpisodeWebProgressPresenter {
    private final EpisodeUiInitializer.Views views;
    private final Supplier<EpisodePlaybackTimeCoordinator> playbackTime;
    private final Consumer<Runnable> runOnUiThread;
    private final EpisodeProgressSyncCoordinator progress;

    public EpisodeWebProgressPresenter(
            @NonNull EpisodeUiInitializer.Views views,
            @NonNull Supplier<EpisodePlaybackTimeCoordinator> playbackTime,
            @NonNull Consumer<Runnable> runOnUiThread,
            @Nullable EpisodeProgressSyncCoordinator progress) {
        this.views = views;
        // El coordinador de tiempos se inicializa despues del callback WebView.
        this.playbackTime = playbackTime;
        this.runOnUiThread = runOnUiThread;
        this.progress = progress;
    }

    public void onRealTimingUpdated(float currentSec, float durationSec, boolean paused, boolean updateOverlay) {
        runOnUiThread.accept(() -> {
            if (views.btnPlayPause != null) {
                views.btnPlayPause.setImageResource(paused
                        ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause);
            }
        });
        runOnUiThread.accept(() -> {
            EpisodePlaybackTimeCoordinator time = playbackTime.get();
            if (time == null) return;
            time.updateWebViewTimeFromCache();
            if (updateOverlay && durationSec > 0f && currentSec >= 0f) {
                time.syncOverlayFromRealPosition(
                        (long) (durationSec * 1000f), (long) (currentSec * 1000f), !paused);
            }
        });
    }

    public void saveProgressMs(long progressMs, @NonNull String episodeUrl) {
        if (progress != null) {
            progress.saveProgressMsForUrl(progressMs, episodeUrl);
        }
    }

    public boolean shouldPersistProgress(long currentMs) {
        return progress != null && progress.shouldPersistProgress(currentMs);
    }
}
