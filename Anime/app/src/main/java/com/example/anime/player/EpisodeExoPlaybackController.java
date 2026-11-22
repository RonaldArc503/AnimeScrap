package com.example.anime.player;

import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Controlador desacoplado de eventos, estados, reintentos y fin de reproducción de ExoPlayer (Fase 21).
 *
 * Responsabilidades:
 * - Implementación unificada de Player.Listener (onPlaybackStateChanged, onPlayerError, onIsPlayingChanged, onTracksChanged).
 * - Sondeo continuo y seguro de fin de reproducción (startExoPlayerEndChecker) con generación de timing.
 * - Gestión de reintentos por caída transitoria de red (MAX_EXO_ERROR_RETRIES).
 * - Detección de video en blanco a los 4 segundos tras STATE_READY con fallback a WebView.
 * - Desacople del ciclo de vida y callbacks de buffering hacia StallMonitor y overlay.
 */
public final class EpisodeExoPlaybackController {

    private static final String TAG = "EpisodeExoPlaybackCtrl";
    public static final int MAX_EXO_ERROR_RETRIES = 2;

    public interface Callback {
        boolean isPageLoadedSuccessfully();
        void setPageLoadedSuccessfully(boolean loaded);
        boolean isEpisodeMarkedWatched();
        void onMarkEpisodeWatched();
        boolean isAutoNextTriggered();
        boolean isAutoNextAtEndEnabled();
        void onTriggerAutoNext();
        @Nullable Boolean getNextEpisodeAvailable();
        void onServerLoadSuccess();
        void onServerLoadFailed();
        void onHideLoadingOverlay();
        void onSaveDuration(long durationMs);
        void onSyncOverlayFromRealPosition(long durationMs, long currentPosMs, boolean isPlaying);
        void onUpdateTimeDisplay();
        void onStartTimeUpdater();
        void onSetPlayPauseIcon(boolean isPlaying);
        void onResetControlsTimeout();
        boolean isControlsVisible();
        void onFallbackToWebView();
        void onRetryExoPlayback(@NonNull String videoUrl, long positionMs);
        @Nullable String getCurrentExoVideoUrl();
        long getSavedProgressMs();
        boolean shouldFallbackToWebViewOnExoError(@Nullable PlaybackException error);
        boolean isCurrentEpisodeAv1Playback();
        boolean isLatinoYTSource();
        void onTracksChanged(@NonNull Tracks tracks);
        void onStallBuffering();
        void onWatchBufferingIntent();
        void onStallReady();
        void onStartStallMonitor();
        void onStopStallMonitor();
        void onCancelLongBufferingCheck();
        void onCancelTimeout();
    }

    private final Callback callback;
    private final EpisodePlaybackState playbackState;
    private final EpisodePlayerScheduler mainHandler;
    private final EpisodePlayerScheduler countdownHandler;
    private final java.util.function.LongSupplier clock;
    private boolean released;

    private int errorRetryCount = 0;
    private boolean playbackConfirmed;
    private long currentGeneration = 0L;
    private long nextExoEndCheckTime = 0L;
    @Nullable private Player activePlayer = null;
    @Nullable private Player.Listener playerListener = null;
    @Nullable private Runnable blankVideoWatchdog = null;

    public EpisodeExoPlaybackController(@NonNull Callback callback, EpisodePlaybackState playbackState) {
        this(callback, playbackState, EpisodePlayerScheduler.mainThread(), EpisodePlayerScheduler.mainThread(),
                SystemClock::uptimeMillis);
    }

    EpisodeExoPlaybackController(Callback callback, EpisodePlaybackState playbackState,
            EpisodePlayerScheduler main, EpisodePlayerScheduler countdown, java.util.function.LongSupplier clock) {
        this.callback = callback;
        this.playbackState = playbackState;
        this.mainHandler = main;
        this.countdownHandler = countdown;
        this.clock = clock;
    }

    public void setupPlayer(@Nullable ExoPlayer player) {
        if (released) return;
        invalidateTiming();
        if (activePlayer != null && playerListener != null) {
            try {
                activePlayer.removeListener(playerListener);
            } catch (Exception ignored) {}
        }
        activePlayer = player;
        playbackConfirmed = false;
        if (player == null) return;
        final long generation = currentGeneration;

        playerListener = new Player.Listener() {
            @Override public void onEvents(@NonNull Player source, @NonNull Player.Events events) {
                if (!isCurrent(player, generation)) return;
                if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)
                        || events.contains(Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED)) handlePlaybackIntentChanged(source);
            }
            @Override
            public void onTracksChanged(@NonNull Tracks tracks) {
                if (!isCurrent(player, generation)) return;
                callback.onTracksChanged(tracks);
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (!isCurrent(player, generation)) return;
                handlePlaybackStateChanged(state);
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                if (!isCurrent(player, generation)) return;
                handlePlayerError(error);
            }

            @Override
            public void onIsPlayingChanged(boolean isPlayingNow) {
                if (!isCurrent(player, generation)) return;
                handleIsPlayingChanged(isPlayingNow);
            }
        };

        player.addListener(playerListener);
    }

    void handlePlaybackIntentChanged(@NonNull Player source) {
        if (source != activePlayer) return;
        if (shouldWatchBuffering(source, playbackState.isActivityPaused())) {
            callback.onWatchBufferingIntent();
        } else if (!source.isPlaying()) {
            callback.onStopStallMonitor();
            callback.onCancelLongBufferingCheck();
        }
    }

    private void handlePlaybackStateChanged(int state) {
        if (state == Player.STATE_BUFFERING) {
            callback.onStallBuffering();
        } else if (state == Player.STATE_READY) {
            callback.onStallReady();

            if (!callback.isPageLoadedSuccessfully()) {
                callback.setPageLoadedSuccessfully(true);
            }
            postForCurrent(callback::onHideLoadingOverlay);

            if (activePlayer != null) {
                long durationMs = activePlayer.getDuration();
                if (durationMs > 0 && durationMs != C.TIME_UNSET) {
                    callback.onSaveDuration(durationMs);
                    long currentPos = activePlayer.getCurrentPosition();
                    callback.onSyncOverlayFromRealPosition(durationMs, currentPos, activePlayer.isPlaying());
                }
            }

            postForCurrent(() -> {
                callback.onUpdateTimeDisplay();
                callback.onStartTimeUpdater();
                startExoPlayerEndChecker(activePlayer);
            });
            callback.onStartStallMonitor();

            cancelBlankVideoWatchdog();
            final Player target = activePlayer;
            final long generation = currentGeneration;
            blankVideoWatchdog = () -> {
                if (isCurrent(target, generation) && !playbackState.isActivityPaused() && target.isPlaying()) {
                    VideoSize vs = target.getVideoSize();
                    if (vs.width == 0 || vs.height == 0) {
                        Log.w(TAG, "ExoPlayer: video en blanco, cambiando a WebView");
                        postForCurrent(callback::onFallbackToWebView);
                    }
                }
            };
            mainHandler.postDelayed(blankVideoWatchdog, 4000);
        } else if (state == Player.STATE_ENDED) {
            cancelBlankVideoWatchdog();
            callback.onStopStallMonitor();
            callback.onCancelLongBufferingCheck();
            if (!callback.isEpisodeMarkedWatched()) {
                callback.onMarkEpisodeWatched();
            }
            if (callback.isAutoNextAtEndEnabled() && !callback.isAutoNextTriggered()) {
                callback.onTriggerAutoNext();
            }
        }
    }

    private void handlePlayerError(@NonNull PlaybackException error) {
        if (com.example.anime.offline.OfflineDownloads.isOfflineUri(callback.getCurrentExoVideoUrl())) {
            callback.onStopStallMonitor();
            callback.onCancelTimeout();
            callback.onServerLoadFailed();
            return;
        }
        cancelBlankVideoWatchdog();
        callback.onStopStallMonitor();
        callback.onCancelLongBufferingCheck();
        Log.e(TAG, "ExoPlayer error: " + error.getMessage() + " (isUserPaused=" + playbackState.isUserPaused() + ", pageLoadedSuccessfully=" + callback.isPageLoadedSuccessfully() + ")");
        playbackState.setPlaying(false);

        if (playbackState.isUserPaused() || playbackState.isActivityPaused()) {
            Log.d(TAG, "ExoPlayer error ignorado porque el usuario tiene el video en pausa (socket cerrado por inactividad).");
            if (activePlayer != null) {
                playbackState.setRecoveryPositionMs(Math.max(playbackState.getRecoveryPositionMs(), activePlayer.getCurrentPosition()));
            }
            postForCurrent(() -> callback.onSetPlayPauseIcon(false));
            return;
        }

        if (callback.isPageLoadedSuccessfully() && errorRetryCount < MAX_EXO_ERROR_RETRIES) {
            errorRetryCount++;
            long retryPos = activePlayer != null ? Math.max(0, activePlayer.getCurrentPosition()) : playbackState.getRecoveryPositionMs();
            if (retryPos <= 0) retryPos = callback.getSavedProgressMs();
            final long finalRetryPos = retryPos;
            Log.w(TAG, "ExoPlayer error en stream activo. Reintentando reconexión (" + errorRetryCount + "/" + MAX_EXO_ERROR_RETRIES + ") en " + finalRetryPos + "ms");
            final String videoUrl = callback.getCurrentExoVideoUrl();
            postForCurrent(() -> {
                if (!canRecover(videoUrl)) return;
                if (videoUrl != null && !videoUrl.isEmpty()) {
                    callback.onRetryExoPlayback(videoUrl, finalRetryPos);
                } else {
                    callback.onFallbackToWebView();
                }
            });
            return;
        }

        final boolean shouldFallbackWebView = callback.shouldFallbackToWebViewOnExoError(error);
        final String failedUrl = callback.getCurrentExoVideoUrl();
        postForCurrent(() -> {
            if (!canRecover(failedUrl)) return;
            if (shouldFallbackWebView) {
                Log.w(TAG, "ExoPlayer auth-like error. Falling back to WebView for current server.");
                callback.onFallbackToWebView();
                return;
            }
            if (callback.isCurrentEpisodeAv1Playback()) {
                Log.w(TAG, "ExoPlayer error on AV1. Falling back to WebView: " + error.getMessage());
                callback.onFallbackToWebView();
                return;
            }
            if (!callback.isLatinoYTSource()) {
                callback.onServerLoadFailed();
            } else {
                callback.onFallbackToWebView();
            }
        });
    }

    private void handleIsPlayingChanged(boolean isPlayingNow) {
        playbackState.setPlaying(isPlayingNow);
        if (isPlayingNow) {
            playbackState.setUserPaused(false);
            if (!playbackConfirmed) {
                playbackConfirmed = true;
                callback.onServerLoadSuccess();
            }
            callback.onStartStallMonitor();
            callback.onCancelTimeout();
            callback.onCancelLongBufferingCheck();
            postForCurrent(callback::onHideLoadingOverlay);
            if (callback.isControlsVisible()) {
                postForCurrent(callback::onResetControlsTimeout);
            }
        } else {
            // Buffering also reports isPlaying=false; it must keep its recovery watchdog.
            if (!shouldWatchBuffering(activePlayer, playbackState.isActivityPaused())) {
                callback.onStopStallMonitor();
                callback.onCancelLongBufferingCheck();
            }
            if (activePlayer != null && !activePlayer.getPlayWhenReady()) {
                playbackState.setUserPaused(true);
            }
        }
        postForCurrent(() -> {
            callback.onSetPlayPauseIcon(isPlayingNow);
            callback.onUpdateTimeDisplay();
        });
    }

    static boolean shouldWatchBuffering(@Nullable Player player, boolean activityPaused) {
        return player != null && !activityPaused && player.getPlayWhenReady()
                && player.getPlaybackState() == Player.STATE_BUFFERING
                && player.getPlaybackSuppressionReason() == Player.PLAYBACK_SUPPRESSION_REASON_NONE;
    }

    public void startExoPlayerEndChecker(@Nullable Player player) {
        countdownHandler.clear();
        nextExoEndCheckTime = 0L;
        if (player == null) return;
        final Player targetPlayer = player;
        final long generation = currentGeneration;
        final Runnable[] checker = {null};
        checker[0] = () -> {
            long now = clock.getAsLong();
            nextExoEndCheckTime = now + 500L;

            if (generation != currentGeneration || activePlayer != targetPlayer || targetPlayer == null) {
                return;
            }

            long current = targetPlayer.getCurrentPosition();
            long duration = targetPlayer.getDuration();

            if (duration > 0 && duration != C.TIME_UNSET) {
                Boolean nextAvailable = callback.getNextEpisodeAvailable();
                if ((duration - current) <= 0L && callback.isAutoNextAtEndEnabled()
                        && !callback.isAutoNextTriggered() && !Boolean.FALSE.equals(nextAvailable)) {
                    callback.onTriggerAutoNext();
                }
            }

            if (!callback.isAutoNextTriggered()) {
                long delay = Math.max(0L, nextExoEndCheckTime - clock.getAsLong());
                countdownHandler.postDelayed(checker[0], Math.min(delay, 500L));
            }
        };
        countdownHandler.postDelayed(checker[0], 500L);
    }

    public void stopExoPlayerEndChecker() {
        countdownHandler.clear();
        nextExoEndCheckTime = 0L;
    }

    public void invalidateTiming() {
        currentGeneration++;
        mainHandler.clear();
        stopExoPlayerEndChecker();
        cancelBlankVideoWatchdog();
    }

    private void cancelBlankVideoWatchdog() {
        if (blankVideoWatchdog != null) {
            mainHandler.remove(blankVideoWatchdog);
            blankVideoWatchdog = null;
        }
    }

    public void resetErrorRetryCount() {
        errorRetryCount = 0;
    }

    public int getErrorRetryCount() {
        return errorRetryCount;
    }

    public void release() {
        released = true;
        invalidateTiming();
        if (activePlayer != null && playerListener != null) {
            try {
                activePlayer.removeListener(playerListener);
            } catch (Exception ignored) {}
            activePlayer = null;
            playerListener = null;
        }
    }

    private boolean isCurrent(Player player, long generation) {
        return !released && player != null && player == activePlayer && generation == currentGeneration;
    }

    private void postForCurrent(Runnable task) {
        final Player player = activePlayer;
        final long generation = currentGeneration;
        mainHandler.post(() -> { if (isCurrent(player, generation)) task.run(); });
    }

    private boolean canRecover(String url) {
        return !playbackState.isActivityPaused() && !playbackState.isUserPaused()
                && java.util.Objects.equals(url, callback.getCurrentExoVideoUrl());
    }
}
