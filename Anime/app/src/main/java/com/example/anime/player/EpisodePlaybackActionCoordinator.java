package com.example.anime.player;

import android.util.Log;
import android.view.View;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Coordinador de acciones de control de reproducción y visibilidad de controles (Fase 25).
 *
 * Responsabilidades:
 * - Play/Pausa unificado para ExoPlayer y WebView (togglePlayPause).
 * - Adelanto y retroceso relativo (seekBy +/-10s, +87s skip opening).
 * - Salto de posición absoluto (seekToPosition por SeekBar).
 * - Ciclo de visibilidad y temporizador de auto-ocultado (toggleControls, showControlsTemporarily, hidePlayerControlsImmediate, startControlsTimer).
 */
public final class EpisodePlaybackActionCoordinator implements
        EpisodeControlsBinder.ControlCallbacks, EpisodePlayerGestureController.GestureListener {

    private static final String TAG = "EpisodeActionCoord";
    public static final long DEFAULT_CONTROLS_HIDE_DELAY_MS = 3500L;

    public interface Callback {
        boolean isHostFinishingOrDestroyed();
        @Nullable ExoPlayer getExoPlayer();
        void cancelExoLongBufferingCheck();
        @Nullable String getCurrentExoVideoUrl();
        void retryExoPlayback(@NonNull String videoUrl, long positionMs, boolean playWhenReady);
        void simulateUserTapOnWebViewCenter(boolean oneShot);
        void updatePlayerNavControlsVisibility();
        void runOnUiThread(@NonNull Runnable r);
        void onOpeningSkipped();
        void onLanguageSheetRequested();
        default void onVideoSettingsRequested() {}
    }

    private final Callback callback;
    private final EpisodePlaybackState playbackState;
    private final EpisodeUiInitializer.Views views;
    private final EpisodePlayerScheduler controlsHandler;
    private final EpisodePlaybackTimeCoordinator time;
    private boolean destroyed;
    private final Runnable hideControlsRunnable;

    private boolean controlsVisible = false;

    public EpisodePlaybackActionCoordinator(@NonNull Callback callback, @NonNull EpisodeUiInitializer.Views views,
            @NonNull EpisodePlaybackTimeCoordinator time, EpisodePlaybackState playbackState) {
        this(callback, views, time, EpisodePlayerScheduler.mainThread(), playbackState);
    }

    EpisodePlaybackActionCoordinator(Callback callback, EpisodeUiInitializer.Views views,
            EpisodePlaybackTimeCoordinator time, EpisodePlayerScheduler scheduler, EpisodePlaybackState playbackState) {
        this.callback = callback;
        this.playbackState = playbackState;
        this.views = views;
        this.time = time;
        this.controlsHandler = scheduler;
        this.hideControlsRunnable = () -> {
            if (destroyed || !playbackState.isPlaying()) return;
            hidePlayerControlsImmediate();
        };
    }

    private void setPlayPauseIcon(boolean isPlayingNow) {
        if (views.btnPlayPause == null) return;
        views.btnPlayPause.setImageResource(isPlayingNow
                ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }

    public boolean isControlsVisible() {
        return controlsVisible;
    }

    public void setControlsVisible(boolean visible) {
        this.controlsVisible = visible;
    }

    public boolean areControlsVisible() {
        return controlsVisible && views.customControlsContainer != null && views.customControlsContainer.getVisibility() == View.VISIBLE;
    }

    public void togglePlayPause() {
        if (destroyed) return;
        ExoPlayer exoPlayer = callback.getExoPlayer();
        if (exoPlayer != null) {
            if (exoPlayer.isPlaying()) {
                exoPlayer.pause();
                playbackState.setPlaying(false);
                playbackState.setUserPaused(true);
                setPlayPauseIcon(false);
                callback.cancelExoLongBufferingCheck();
            } else {
                playbackState.setUserPaused(false);
                // Si el reproductor quedó en error o IDLE tras pausa prolongada por socket cerrado:
                if (exoPlayer.getPlayerError() != null || exoPlayer.getPlaybackState() == Player.STATE_IDLE) {
                    long pos = Math.max(playbackState.getRecoveryPositionMs(), exoPlayer.getCurrentPosition());
                    Log.d(TAG, "Reanudando ExoPlayer tras error/idle en " + pos + "ms");
                    String currentExoVideoUrl = callback.getCurrentExoVideoUrl();
                    if (currentExoVideoUrl != null && !currentExoVideoUrl.isEmpty()) {
                        callback.retryExoPlayback(currentExoVideoUrl, pos, true);
                        return;
                    }
                }
                exoPlayer.play();
                playbackState.setPlaying(true);
                setPlayPauseIcon(true);
            }
        } else {
            WebView webViewPlayer = views.webViewPlayer;
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                final WebView activeWebView = webViewPlayer;
                final long generation = time.getPlaybackTimingGeneration();
                activeWebView.evaluateJavascript(
                        WebPlayerScriptProvider.SCRIPT_TOGGLE_PLAY_PAUSE,
                        result -> {
                            if (!isCurrentTimingGeneration(generation) || views.webViewPlayer != activeWebView) {
                                return;
                            }
                            time.applyWebTimingResult(result, true);
                        });
                if (!playbackState.isPlaying()) {
                    callback.simulateUserTapOnWebViewCenter(false);
                }
            }
        }
    }

    public void seekBy(long millis) {
        seekBy(millis, true);
    }

    public void seekBy(long millis, boolean showControls) {
        if (destroyed) return;
        ExoPlayer exoPlayer = callback.getExoPlayer();
        if (exoPlayer != null) {
            long duration = exoPlayer.getDuration();
            long maxDuration = (duration > 0 && duration != C.TIME_UNSET) ? duration : Long.MAX_VALUE;
            long newPos = Math.max(0, Math.min(exoPlayer.getCurrentPosition() + millis, maxDuration));
            exoPlayer.seekTo(newPos);
            time.updateTimeDisplay();
            if (duration > 0 && duration != C.TIME_UNSET) {
                time.syncOverlayFromRealPosition(duration, newPos, exoPlayer.isPlaying());
            }
            if (showControls) {
                showControlsTemporarily();
            }
        } else {
            WebView webViewPlayer = views.webViewPlayer;
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                float s = millis / 1000.0f;
                webViewPlayer.evaluateJavascript(WebPlayerScriptProvider.buildSeekRelativeScript(s), null);
                if (showControls) {
                    showControlsTemporarily();
                }
            }
        }
    }

    public void seekToPosition(long positionMs) {
        if (destroyed) return;
        ExoPlayer exoPlayer = callback.getExoPlayer();
        if (exoPlayer != null) {
            exoPlayer.seekTo(positionMs);
            time.updateTimeDisplay();
            long durationMs = exoPlayer.getDuration();
            if (durationMs > 0 && durationMs != C.TIME_UNSET) {
                time.syncOverlayFromRealPosition(durationMs, positionMs, exoPlayer.isPlaying());
            }
        } else {
            WebView webViewPlayer = views.webViewPlayer;
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                float s = positionMs / 1000.0f;
                final WebView activeWebView = webViewPlayer;
                final long generation = time.getPlaybackTimingGeneration();
                activeWebView.evaluateJavascript(WebPlayerScriptProvider.buildSeekAbsoluteScript(s), result -> {
                    if (!isCurrentTimingGeneration(generation) || views.webViewPlayer != activeWebView || result == null) {
                        return;
                    }
                    time.applyWebTimingResult(result, true);
                });
            }
        }
        showControlsTemporarily();
    }

    public void toggleControls() {
        if (destroyed) return;
        if (views.customControlsContainer == null) return;
        boolean isCurrentlyVisible = controlsVisible && views.customControlsContainer.getVisibility() == View.VISIBLE;
        if (isCurrentlyVisible) {
            hidePlayerControlsImmediate();
        } else {
            showControlsTemporarily();
        }
    }

    public void showControlsTemporarily() {
        if (destroyed) return;
        if (views.customControlsContainer == null) return;
        callback.runOnUiThread(() -> {
            if (destroyed) return;
            views.customControlsContainer.setVisibility(View.VISIBLE);
            views.customControlsContainer.bringToFront();
            time.updateTimeDisplayForCurrentPlayer();
            if (views.btnPlayerBack != null) {
                views.btnPlayerBack.setVisibility(View.VISIBLE);
            }
            callback.updatePlayerNavControlsVisibility();
            if (views.playerContainer != null) {
                views.playerContainer.bringChildToFront(views.customControlsContainer);
                views.playerContainer.requestLayout();
                views.playerContainer.invalidate();
            }
            controlsVisible = true;
            controlsHandler.remove(hideControlsRunnable);
            controlsHandler.postDelayed(hideControlsRunnable, DEFAULT_CONTROLS_HIDE_DELAY_MS);
        });
    }

    public void hidePlayerControlsImmediate() {
        if (destroyed) return;
        if (views.customControlsContainer == null) return;
        callback.runOnUiThread(() -> {
            if (destroyed) return;
            controlsHandler.remove(hideControlsRunnable);
            views.customControlsContainer.setVisibility(View.GONE);
            if (views.btnPlayerBack != null) views.btnPlayerBack.setVisibility(View.GONE);
            if (views.btnPlayerPrevEpisode != null) views.btnPlayerPrevEpisode.setVisibility(View.GONE);
            if (views.btnPlayerNextEpisode != null) views.btnPlayerNextEpisode.setVisibility(View.GONE);
            controlsVisible = false;
        });
    }

    public void startControlsTimer() {
        startControlsTimer(DEFAULT_CONTROLS_HIDE_DELAY_MS);
    }

    public void startControlsTimer(long delayMs) {
        if (destroyed) return;
        controlsHandler.remove(hideControlsRunnable);
        controlsHandler.postDelayed(hideControlsRunnable, delayMs);
    }

    public void cancelControlsTimer() {
        controlsHandler.remove(hideControlsRunnable);
    }

    boolean isCurrentTimingGeneration(long generation) {
        return !destroyed && generation == time.getPlaybackTimingGeneration();
    }

    private boolean canInteract() {
        return !destroyed && !playbackState.isActivityPaused() && !callback.isHostFinishingOrDestroyed();
    }

    @Override public void onPlayPauseClicked() {
        if (!canInteract()) return;
        togglePlayPause();
        startControlsTimer();
    }

    @Override public void onRewindClicked() {
        if (!canInteract()) return;
        seekBy(-10000L);
        startControlsTimer();
    }

    @Override public void onForwardClicked() {
        if (!canInteract()) return;
        seekBy(10000L);
        startControlsTimer();
    }

    @Override public void onSkipOpeningClicked() {
        if (!canInteract()) return;
        seekBy(87000L);
        callback.onOpeningSkipped();
        startControlsTimer();
    }

    @Override public void onLanguageSheetRequested() {
        if (canInteract()) callback.onLanguageSheetRequested();
    }

    @Override public void onVideoSettingsRequested() {
        if (canInteract()) callback.onVideoSettingsRequested();
    }

    @Override public void onSeekToPosition(long positionMs) {
        if (canInteract() && playbackState.isSeeking()) seekToPosition(positionMs);
    }

    @Override public void onSeekTrackingStarted() {
        if (!canInteract()) return;
        playbackState.setSeeking(true);
        cancelControlsTimer();
    }

    @Override public void onSeekTrackingStopped() {
        boolean wasSeeking = playbackState.isSeeking();
        playbackState.setSeeking(false);
        if (wasSeeking && canInteract()) startControlsTimer();
    }

    @Override public void onSeekProgressChanged(int progress, boolean fromUser) {}
    @Override public long getVideoDurationMs() { return time.getVideoDurationMs(); }
    @Override public String formatTime(long millis) { return EpisodePlaybackTimeCoordinator.formatTime(millis); }
    @Override public void onSingleTapToggleControls() { if (canInteract()) toggleControls(); }
    @Override public void onSingleTapHideControlsImmediate() { if (canInteract()) hidePlayerControlsImmediate(); }
    @Override public void onDoubleTapSeek(long millis, boolean forward) {
        if (canInteract()) seekBy(millis, false);
    }
    @Override public void onDoubleTapTogglePlayPause() { if (canInteract()) togglePlayPause(); }

    public void pauseInteraction() {
        playbackState.setSeeking(false);
        cancelControlsTimer();
    }

    public void destroy() {
        destroyed = true;
        playbackState.setSeeking(false);
        controlsHandler.clear();
        EpisodeControlsBinder.unbindPlaybackControls(views);
    }
}
