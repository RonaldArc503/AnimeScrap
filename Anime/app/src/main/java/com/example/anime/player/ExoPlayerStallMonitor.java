package com.example.anime.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

/**
 * Monitor desacoplado de stalling, buffering prolongado y estabilidad adaptativa de ExoPlayer.
 *
 * Responsabilidades:
 * - Detectar congelamiento del playback (posición de reproducción inmóvil mientras el estado es READY/PLAYING).
 * - Ejecutar recuperación de stalling mediante pequeño re-seek suave.
 * - Monitorear eventos repetidos de buffering y buffering prolongado.
 * - Aplicar fallbacks de estabilidad de bitrate de dos etapas (L1: 1.5 Mbps, L2: 900 Kbps ultra-estable).
 * - Disparar fallback a WebView o conmutación de servidor si el buffering prolongado persiste.
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 9).
 */
@OptIn(markerClass = UnstableApi.class)
public class ExoPlayerStallMonitor {

    private static final String TAG = "ExoPlayerStallMonitor";

    public static final long EXO_BUFFERING_BURST_WINDOW_MS = 20000L;
    public static final int EXO_REBUFFER_THRESHOLD = 2;
    public static final int EXO_STABILITY_MIN_BITRATE_BPS = 0;
    public static final int EXO_STABILITY_MAX_BITRATE_BPS = 1500000;
    public static final int EXO_STABILITY_STAGE2_MAX_BITRATE_BPS = 900000;
    public static final long EXO_STALL_CHECK_INTERVAL_MS = 2000L;
    public static final long EXO_STALL_MIN_ELAPSED_MS = 5000L;
    public static final long EXO_STALL_MIN_POSITION_ADVANCE_MS = 80L;
    public static final long EXO_STALL_RESET_WINDOW_MS = 60000L;
    public static final long EXO_LONG_BUFFERING_MS = 8000L;

    public interface Callback {
        @Nullable
        Player getPlayer();

        @Nullable
        DefaultTrackSelector getTrackSelector();


        boolean isPageLoadedSuccessfully();


        boolean isCurrentServerJkLike();

        void onFallbackToWebView();

        void onServerLoadFailed();
    }

    private final Context context;
    private final Callback callback;
    private final EpisodePlaybackState playbackState;
    private final EpisodePlayerScheduler mainHandler;
    private final java.util.function.LongSupplier clock;
    private int longBufferingStage;
    private long bufferingGeneration;

    @Nullable
    private Runnable exoStallRunnable;
    private long exoLastObservedPositionMs = -1L;
    private long exoLastObservedRealtimeMs = 0L;
    private int exoStallRecoveryAttempts = 0;
    private long exoLastRecoveryAtMs = 0L;

    @Nullable
    private Runnable exoLongBufferingRunnable;
    private long exoBufferingStartedAtMs = 0L;
    private long exoLastBufferingAtMs = 0L;
    private int exoRecentBufferingCount = 0;
    private boolean exoLowBitrateFallbackApplied = false;
    private int exoStabilityLevel = 0;

    public ExoPlayerStallMonitor(@NonNull Context context, @NonNull Callback callback, EpisodePlaybackState playbackState) {
        this(context, callback, playbackState, EpisodePlayerScheduler.mainThread(), android.os.SystemClock::uptimeMillis);
    }

    ExoPlayerStallMonitor(Context context, Callback callback, EpisodePlaybackState playbackState,
            EpisodePlayerScheduler scheduler, java.util.function.LongSupplier clock) {
        this.context = context == null ? null : context.getApplicationContext();
        this.callback = callback;
        this.playbackState = playbackState;
        this.mainHandler = scheduler;
        this.clock = clock;
    }

    public void start() {
        Player player = callback.getPlayer();
        if (player == null) return;
        stop();
        exoLastObservedPositionMs = player.getCurrentPosition();
        exoLastObservedRealtimeMs = clock.getAsLong();

        exoStallRunnable = new Runnable() {
            @Override
            public void run() {
                Player currentPlayer = callback.getPlayer();
                if (exoStallRunnable != this || currentPlayer == null || currentPlayer != player
                        || playbackState.isActivityPaused()) return;

                long now = clock.getAsLong();
                if (exoLastRecoveryAtMs > 0L && (now - exoLastRecoveryAtMs) > EXO_STALL_RESET_WINDOW_MS) {
                    exoStallRecoveryAttempts = 0;
                }

                long currentPosition = currentPlayer.getCurrentPosition();
                long duration = currentPlayer.getDuration();
                if (duration > 0 && duration != Long.MIN_VALUE && (duration - currentPosition) <= 2500) {
                    exoLastObservedPositionMs = currentPosition;
                    exoLastObservedRealtimeMs = now;
                    mainHandler.postDelayed(this, EXO_STALL_CHECK_INTERVAL_MS);
                    return;
                }

                boolean ready = currentPlayer.getPlaybackState() == Player.STATE_READY;
                boolean playing = currentPlayer.isPlaying();

                if (ready && playing && !playbackState.isSeeking() && callback.isPageLoadedSuccessfully()) {
                    long elapsed = now - exoLastObservedRealtimeMs;
                    long advanced = currentPosition - exoLastObservedPositionMs;
                    if (elapsed >= EXO_STALL_MIN_ELAPSED_MS && advanced < EXO_STALL_MIN_POSITION_ADVANCE_MS) {
                        recoverFromPlaybackStall();
                        Player p = callback.getPlayer();
                        exoLastObservedPositionMs = p != null ? p.getCurrentPosition() : currentPosition;
                        exoLastObservedRealtimeMs = now;
                    } else if (advanced >= EXO_STALL_MIN_POSITION_ADVANCE_MS) {
                        exoLastObservedPositionMs = currentPosition;
                        exoLastObservedRealtimeMs = now;
                    }
                } else {
                    exoLastObservedPositionMs = currentPosition;
                    exoLastObservedRealtimeMs = now;
                }

                if (exoStallRunnable == this) mainHandler.postDelayed(this, EXO_STALL_CHECK_INTERVAL_MS);
            }
        };

        mainHandler.postDelayed(exoStallRunnable, EXO_STALL_CHECK_INTERVAL_MS);
    }

    public void stop() {
        stopPositionMonitor();
        cancelLongBufferingCheck();
    }

    private void stopPositionMonitor() {
        if (exoStallRunnable != null) {
            mainHandler.remove(exoStallRunnable);
            exoStallRunnable = null;
        }
        exoLastObservedPositionMs = -1L;
        exoLastObservedRealtimeMs = 0L;
    }

    public void recoverFromPlaybackStall() {
        Player player = callback.getPlayer();
        if (player == null || playbackState.isUserPaused() || !player.getPlayWhenReady()) return;
        exoStallRecoveryAttempts++;
        exoLastRecoveryAtMs = clock.getAsLong();
        Log.w(TAG, "ExoPlayer stall detectado. Intento=" + exoStallRecoveryAttempts + " pos=" + player.getCurrentPosition() + "ms");

        if (exoStabilityLevel < 2) {
            applyStabilityFallback();
        }

        try {
            long currentPosition = player.getCurrentPosition();
            long duration = player.getDuration();
            if (duration > 0 && duration != Long.MIN_VALUE && currentPosition < duration - 500) {
                player.seekTo(currentPosition);
            }
            player.setPlayWhenReady(true);
        } catch (Exception e) {
            Log.w(TAG, "Stall recovery failed: " + e.getMessage());
        }
    }

    public void scheduleLongBufferingCheck() {
        cancelLongBufferingCheck();
        longBufferingStage = 0;
        final long generation = bufferingGeneration;
        final Player target = callback.getPlayer();
        exoLongBufferingRunnable = () -> {
            Player player = callback.getPlayer();
            if (generation != bufferingGeneration || player == null || player != target
                    || !EpisodeExoPlaybackController.shouldWatchBuffering(player, playbackState.isActivityPaused())) return;
            if (player.getPlaybackState() != Player.STATE_BUFFERING) return;
            if (playbackState.isUserPaused() || !player.getPlayWhenReady()) {
                Log.d(TAG, "ExoPlayer long buffering check ignorado porque la reproducción está en pausa");
                return;
            }

            // A single-file source cannot lower its bitrate through track selection.
            if (hasAdaptiveVideo(player) && longBufferingStage++ < 2) {
                applyStabilityFallback();
                mainHandler.postDelayed(exoLongBufferingRunnable, EXO_LONG_BUFFERING_MS);
                return;
            }

            if (callback.isCurrentServerJkLike()) {
                Log.w(TAG, "ExoPlayer prolonged buffering on JK-like server: switching to WebView fallback");
                callback.onFallbackToWebView();
                return;
            }

            Log.w(TAG, "ExoPlayer prolonged buffering: switching server");
            callback.onServerLoadFailed();
        };
        mainHandler.postDelayed(exoLongBufferingRunnable, EXO_LONG_BUFFERING_MS);
    }

    public static boolean hasAdaptiveVideo(Player player) {
        androidx.media3.common.Tracks tracks = player.getCurrentTracks();
        if (tracks == null) return false;
        for (androidx.media3.common.Tracks.Group group : tracks.getGroups()) {
            if (group.isSelected() && group.getType() == androidx.media3.common.C.TRACK_TYPE_VIDEO
                    && group.isAdaptiveSupported()) return true;
        }
        return false;
    }

    public void cancelLongBufferingCheck() {
        bufferingGeneration++;
        if (exoLongBufferingRunnable != null) {
            mainHandler.remove(exoLongBufferingRunnable);
            exoLongBufferingRunnable = null;
        }
    }

    public void applyStabilityFallback() {
        Player player = callback.getPlayer();
        if (player == null || !hasAdaptiveVideo(player)) return;
        DefaultTrackSelector trackSelector = callback.getTrackSelector();
        if (trackSelector == null) return;
        try {
            if (exoStabilityLevel <= 0) {
                trackSelector.setParameters(trackSelector.buildUponParameters()
                        .setForceHighestSupportedBitrate(false)
                        .setForceLowestBitrate(false)
                        .setMinVideoBitrate(EXO_STABILITY_MIN_BITRATE_BPS)
                        .setMaxVideoBitrate(EXO_STABILITY_MAX_BITRATE_BPS));
                exoLowBitrateFallbackApplied = true;
                exoStabilityLevel = 1;
                Log.w(TAG, "ExoPlayer stability fallback L1 enabled. MaxBitrate=" + EXO_STABILITY_MAX_BITRATE_BPS + "bps");
                showToast("Ajustando calidad para evitar trabas");
                return;
            }

            if (exoStabilityLevel == 1) {
                trackSelector.setParameters(trackSelector.buildUponParameters()
                        .setForceHighestSupportedBitrate(false)
                        .setForceLowestBitrate(true)
                        .setMinVideoBitrate(0)
                        .setMaxVideoBitrate(EXO_STABILITY_STAGE2_MAX_BITRATE_BPS));
                exoStabilityLevel = 2;
                Log.w(TAG, "ExoPlayer stability fallback L2 enabled. MaxBitrate=" + EXO_STABILITY_STAGE2_MAX_BITRATE_BPS + "bps");
                showToast("Modo ultra estable activado");
            }
        } catch (Exception e) {
            Log.w(TAG, "ExoPlayer stability fallback failed: " + e.getMessage());
        }
    }

    public void onBuffering() {
        stopPositionMonitor();
        Player player = callback.getPlayer();
        if (exoBufferingStartedAtMs == 0L) {
            exoBufferingStartedAtMs = clock.getAsLong();
            long pos = player != null ? player.getCurrentPosition() : 0L;
            Log.w(TAG, "ExoPlayer BUFFERING at " + pos + "ms");
        }

        // Count only buffering events after playback has started.
        if (callback.isPageLoadedSuccessfully()) {
            long now = clock.getAsLong();
            if ((now - exoLastBufferingAtMs) > EXO_BUFFERING_BURST_WINDOW_MS) {
                exoRecentBufferingCount = 1;
            } else {
                exoRecentBufferingCount++;
            }
            exoLastBufferingAtMs = now;

            if (exoStabilityLevel == 0 && exoRecentBufferingCount >= EXO_REBUFFER_THRESHOLD) {
                applyStabilityFallback();
            } else if (exoStabilityLevel == 1 && exoRecentBufferingCount >= (EXO_REBUFFER_THRESHOLD + 2)) {
                applyStabilityFallback();
            }

            scheduleLongBufferingCheck();
        }
    }

    public void onReady() {
        cancelLongBufferingCheck();
        if (exoBufferingStartedAtMs > 0L) {
            long bufferingMs = clock.getAsLong() - exoBufferingStartedAtMs;
            Log.w(TAG, "ExoPlayer READY after buffering " + bufferingMs + "ms");
            exoBufferingStartedAtMs = 0L;
        }
    }

    public void reset() {
        exoBufferingStartedAtMs = 0L;
        exoLastBufferingAtMs = 0L;
        exoRecentBufferingCount = 0;
        exoLowBitrateFallbackApplied = false;
        exoStabilityLevel = 0;
        exoStallRecoveryAttempts = 0;
        exoLastRecoveryAtMs = 0L;
        stop();
    }

    public void release() {
        stop();
        mainHandler.clear();
    }

    public int getStabilityLevel() {
        return exoStabilityLevel;
    }

    public boolean isLowBitrateFallbackApplied() {
        return exoLowBitrateFallbackApplied;
    }

    private void showToast(String message) {
        if (context == null) return;
        mainHandler.post(() -> {
            try {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
        });
    }
}
