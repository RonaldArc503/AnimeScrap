package com.example.anime.player;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageButton;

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
public final class EpisodePlaybackActionCoordinator {

    private static final String TAG = "EpisodeActionCoord";
    public static final long DEFAULT_CONTROLS_HIDE_DELAY_MS = 3500L;

    public interface Callback {
        boolean isHostFinishingOrDestroyed();
        @Nullable ExoPlayer getExoPlayer();
        boolean isPlaying();
        void setPlaying(boolean playing);
        boolean isUserPaused();
        void setUserPaused(boolean paused);
        void cancelExoLongBufferingCheck();
        long getExoPlayerPosition();
        @Nullable String getCurrentExoVideoUrl();
        void retryExoPlayback(@NonNull String videoUrl, long positionMs, boolean playWhenReady);
        long getPlaybackTimingGeneration();
        void applyWebTimingResult(@Nullable String result, boolean updateOverlay);
        void simulateUserTapOnWebViewCenter(boolean oneShot);
        void updateTimeDisplay();
        void updateTimeDisplayForCurrentPlayer();
        void syncOverlayFromRealPosition(long durationMs, long positionMs, boolean isPlaying);
        void updatePlayerNavControlsVisibility();
        void runOnUiThread(@NonNull Runnable r);
    }

    private final Callback callback;
    private final EpisodeUiInitializer.Views views;
    private final Handler controlsHandler;
    private final Runnable hideControlsRunnable;

    @Nullable private View customControlsContainer;
    @Nullable private FrameLayout playerContainer;
    @Nullable private ImageButton btnPlayerBack;
    @Nullable private ImageButton btnPlayerPrevEpisode;
    @Nullable private ImageButton btnPlayerNextEpisode;
    private boolean controlsVisible = false;

    public EpisodePlaybackActionCoordinator(@NonNull Callback callback, @NonNull EpisodeUiInitializer.Views views) {
        this.callback = callback;
        this.views = views;
        this.controlsHandler = new Handler(Looper.getMainLooper());
        this.hideControlsRunnable = () -> {
            if (!callback.isPlaying()) return;
            hidePlayerControlsImmediate();
        };
    }

    private void setPlayPauseIcon(boolean isPlayingNow) {
        if (views.btnPlayPause == null) return;
        views.btnPlayPause.setImageResource(isPlayingNow
                ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }

    public void bindViews(
            @Nullable View customControlsContainer,
            @Nullable FrameLayout playerContainer,
            @Nullable ImageButton btnPlayerBack,
            @Nullable ImageButton btnPlayerPrevEpisode,
            @Nullable ImageButton btnPlayerNextEpisode) {
        this.customControlsContainer = customControlsContainer;
        this.playerContainer = playerContainer;
        this.btnPlayerBack = btnPlayerBack;
        this.btnPlayerPrevEpisode = btnPlayerPrevEpisode;
        this.btnPlayerNextEpisode = btnPlayerNextEpisode;
    }

    public boolean isControlsVisible() {
        return controlsVisible;
    }

    public void setControlsVisible(boolean visible) {
        this.controlsVisible = visible;
    }

    public boolean areControlsVisible() {
        return controlsVisible && customControlsContainer != null && customControlsContainer.getVisibility() == View.VISIBLE;
    }

    public void togglePlayPause() {
        ExoPlayer exoPlayer = callback.getExoPlayer();
        if (exoPlayer != null) {
            if (exoPlayer.isPlaying()) {
                exoPlayer.pause();
                callback.setPlaying(false);
                callback.setUserPaused(true);
                setPlayPauseIcon(false);
                callback.cancelExoLongBufferingCheck();
            } else {
                callback.setUserPaused(false);
                // Si el reproductor quedó en error o IDLE tras pausa prolongada por socket cerrado:
                if (exoPlayer.getPlayerError() != null || exoPlayer.getPlaybackState() == Player.STATE_IDLE) {
                    long pos = Math.max(callback.getExoPlayerPosition(), exoPlayer.getCurrentPosition());
                    Log.d(TAG, "Reanudando ExoPlayer tras error/idle en " + pos + "ms");
                    String currentExoVideoUrl = callback.getCurrentExoVideoUrl();
                    if (currentExoVideoUrl != null && !currentExoVideoUrl.isEmpty()) {
                        callback.retryExoPlayback(currentExoVideoUrl, pos, true);
                        return;
                    }
                }
                exoPlayer.play();
                callback.setPlaying(true);
                setPlayPauseIcon(true);
            }
        } else {
            WebView webViewPlayer = views.webViewPlayer;
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                final WebView activeWebView = webViewPlayer;
                final long generation = callback.getPlaybackTimingGeneration();
                activeWebView.evaluateJavascript(
                        WebPlayerScriptProvider.SCRIPT_TOGGLE_PLAY_PAUSE,
                        result -> {
                            if (generation != callback.getPlaybackTimingGeneration() || views.webViewPlayer != activeWebView) {
                                return;
                            }
                            callback.applyWebTimingResult(result, true);
                        });
                if (!callback.isPlaying()) {
                    callback.simulateUserTapOnWebViewCenter(false);
                }
            }
        }
    }

    public void seekBy(long millis) {
        seekBy(millis, true);
    }

    public void seekBy(long millis, boolean showControls) {
        ExoPlayer exoPlayer = callback.getExoPlayer();
        if (exoPlayer != null) {
            long duration = exoPlayer.getDuration();
            long maxDuration = (duration > 0 && duration != C.TIME_UNSET) ? duration : Long.MAX_VALUE;
            long newPos = Math.max(0, Math.min(exoPlayer.getCurrentPosition() + millis, maxDuration));
            exoPlayer.seekTo(newPos);
            callback.updateTimeDisplay();
            if (duration > 0 && duration != C.TIME_UNSET) {
                callback.syncOverlayFromRealPosition(duration, newPos, exoPlayer.isPlaying());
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
        ExoPlayer exoPlayer = callback.getExoPlayer();
        if (exoPlayer != null) {
            exoPlayer.seekTo(positionMs);
            callback.updateTimeDisplay();
            long durationMs = exoPlayer.getDuration();
            if (durationMs > 0 && durationMs != C.TIME_UNSET) {
                callback.syncOverlayFromRealPosition(durationMs, positionMs, exoPlayer.isPlaying());
            }
        } else {
            WebView webViewPlayer = views.webViewPlayer;
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                float s = positionMs / 1000.0f;
                final WebView activeWebView = webViewPlayer;
                final long generation = callback.getPlaybackTimingGeneration();
                activeWebView.evaluateJavascript(WebPlayerScriptProvider.buildSeekAbsoluteScript(s), result -> {
                    if (generation != callback.getPlaybackTimingGeneration() || views.webViewPlayer != activeWebView || result == null) {
                        return;
                    }
                    callback.applyWebTimingResult(result, true);
                });
            }
        }
        showControlsTemporarily();
    }

    public void toggleControls() {
        if (customControlsContainer == null) return;
        boolean isCurrentlyVisible = controlsVisible && customControlsContainer.getVisibility() == View.VISIBLE;
        if (isCurrentlyVisible) {
            hidePlayerControlsImmediate();
        } else {
            showControlsTemporarily();
        }
    }

    public void showControlsTemporarily() {
        if (customControlsContainer == null) return;
        callback.runOnUiThread(() -> {
            customControlsContainer.setVisibility(View.VISIBLE);
            customControlsContainer.bringToFront();
            callback.updateTimeDisplayForCurrentPlayer();
            if (btnPlayerBack != null) {
                btnPlayerBack.setVisibility(View.VISIBLE);
            }
            callback.updatePlayerNavControlsVisibility();
            if (playerContainer != null) {
                playerContainer.bringChildToFront(customControlsContainer);
                playerContainer.requestLayout();
                playerContainer.invalidate();
            }
            controlsVisible = true;
            controlsHandler.removeCallbacks(hideControlsRunnable);
            controlsHandler.postDelayed(hideControlsRunnable, DEFAULT_CONTROLS_HIDE_DELAY_MS);
        });
    }

    public void hidePlayerControlsImmediate() {
        if (customControlsContainer == null) return;
        callback.runOnUiThread(() -> {
            controlsHandler.removeCallbacks(hideControlsRunnable);
            customControlsContainer.setVisibility(View.GONE);
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
            if (btnPlayerPrevEpisode != null) btnPlayerPrevEpisode.setVisibility(View.GONE);
            if (btnPlayerNextEpisode != null) btnPlayerNextEpisode.setVisibility(View.GONE);
            controlsVisible = false;
        });
    }

    public void startControlsTimer() {
        startControlsTimer(DEFAULT_CONTROLS_HIDE_DELAY_MS);
    }

    public void startControlsTimer(long delayMs) {
        controlsHandler.removeCallbacks(hideControlsRunnable);
        controlsHandler.postDelayed(hideControlsRunnable, delayMs);
    }

    public void cancelControlsTimer() {
        controlsHandler.removeCallbacks(hideControlsRunnable);
    }

    public void destroy() {
        controlsHandler.removeCallbacksAndMessages(null);
    }
}
