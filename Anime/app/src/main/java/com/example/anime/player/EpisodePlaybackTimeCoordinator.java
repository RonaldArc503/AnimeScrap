package com.example.anime.player;

import android.view.View;
import android.webkit.WebView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Player;

import com.example.anime.utils.PlaybackConstants;

/**
 * Coordinador desacoplado para el seguimiento periódico de tiempo de reproducción (250 ms),
 * actualización de etiquetas de tiempo (tvCurrentTime / tvTotalTime), SeekBar
 * y sincronización del overlay de siguiente episodio.
 * Extraído quirúrgicamente de EpisodeDetailActivity.
 */
public class EpisodePlaybackTimeCoordinator {

    public interface TimeCoordinatorHost {
        @Nullable Player getExoPlayer();
        int getCurrentEpisodeNumber();
        @Nullable String getAnimeBaseUrl();
        @Nullable Boolean getNextEpisodeAvailable();
        boolean isEpisodeMarkedWatched();
        void markCurrentEpisodeWatched();
        default boolean isAutoNext90sEnabled() { return false; }
        default boolean isAutoNextTriggered() { return false; }
        default void onTriggerAutoNext() {}
    }

    private final TimeCoordinatorHost host;
    private final EpisodePlaybackState playbackState;
    private final EpisodeUiInitializer.Views views;
    private final EpisodePlayerScheduler timeHandler;
    @Nullable private final EpisodeWebTimingCoordinator webTiming;
    @Nullable private final EpisodeExoPlaybackController exoPlayback;
    @Nullable private final EpisodeNextOverlayController nextOverlay;
    private boolean destroyed;
    private long playbackTimingGeneration = 0L;
    private long displayedCurrentSecond = Long.MIN_VALUE;
    private long displayedDurationSecond = Long.MIN_VALUE;

    private final Runnable timeUpdater = new Runnable() {
        @Override
        public void run() {
            if (destroyed || host == null) return;
            Player exoPlayer = host.getExoPlayer();
            WebView webViewPlayer = views.webViewPlayer;

            if (exoPlayer != null) {
                updateTimeDisplay();
                syncOverlayFromActiveExoPlayer(exoPlayer);
            } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                updateWebViewTimeFromCache();
                refreshWebViewTimeDisplay();
                EpisodeWebTimingCoordinator webTimingCoordinator = webTiming;
                if (webTimingCoordinator != null && webTimingCoordinator.getLastKnownWebDurationSec() > 0f) {
                    float curSec = webTimingCoordinator.getEstimatedCurrentWebTimeSec();
                    float durationSec = webTimingCoordinator.getLastKnownWebDurationSec();
                    syncOverlayFromRealPosition(
                            (long) (durationSec * 1000f),
                            (long) (curSec * 1000f),
                            playbackState.isPlaying() && !webTimingCoordinator.isLastKnownWebPaused()
                    );
                }
            }
            if (!destroyed) timeHandler.postDelayed(this, 250);
        }
    };

    public EpisodePlaybackTimeCoordinator(@NonNull TimeCoordinatorHost host, @NonNull EpisodeUiInitializer.Views views,
            @Nullable EpisodeWebTimingCoordinator webTiming, @Nullable EpisodeExoPlaybackController exoPlayback,
            @Nullable EpisodeNextOverlayController nextOverlay, EpisodePlaybackState playbackState) {
        this(host, views, webTiming, exoPlayback, nextOverlay, EpisodePlayerScheduler.mainThread(), playbackState);
    }

    EpisodePlaybackTimeCoordinator(TimeCoordinatorHost host, EpisodeUiInitializer.Views views,
            EpisodeWebTimingCoordinator webTiming, EpisodeExoPlaybackController exoPlayback,
            EpisodeNextOverlayController nextOverlay, EpisodePlayerScheduler scheduler, EpisodePlaybackState playbackState) {
        this.host = host;
        this.playbackState = playbackState;
        this.views = views;
        this.webTiming = webTiming;
        this.exoPlayback = exoPlayback;
        this.nextOverlay = nextOverlay;
        this.timeHandler = scheduler;
    }

    public void startTimeUpdater() {
        if (destroyed) return;
        timeHandler.remove(timeUpdater);
        updateTimeDisplayForCurrentPlayer();
        timeHandler.postDelayed(timeUpdater, 250);
    }

    public void stopTimeUpdater() {
        timeHandler.remove(timeUpdater);
    }

    public void destroy() {
        destroyed = true;
        timeHandler.clear();
    }

    public void updateTimeDisplay() {
        if (destroyed) return;
        if (!controlsShown()) return;
        if (host == null || playbackState.isSeeking()) return;
        Player exoPlayer = host.getExoPlayer();
        TextView tvCurrentTime = views.tvCurrentTime;
        TextView tvTotalTime = views.tvTotalTime;
        SeekBar seekBar = views.seekBar;

        if (exoPlayer != null && tvCurrentTime != null && tvTotalTime != null && seekBar != null) {
            long current = exoPlayer.getCurrentPosition();
            long total = exoPlayer.getDuration();
            if (total <= 0 || total == Long.MIN_VALUE) {
                displayTime(0L, 0L, 0);
                return;
            }
            displayTime(current, total, (int) (current * 1000 / total));
        }
    }

    public void updateWebViewTimeFromCache() {
        if (destroyed) return;
        if (!controlsShown()) return;
        if (host == null) return;
        EpisodeWebTimingCoordinator webTimingCoordinator = webTiming;
        if (webTimingCoordinator == null) return;
        EpisodeWebTimingCoordinator.WebTimeSnapshot snapshot = webTimingCoordinator.getEstimatedWebTimeSnapshot();
        TextView tvCurrentTime = views.tvCurrentTime;
        TextView tvTotalTime = views.tvTotalTime;
        SeekBar seekBar = views.seekBar;

        if (snapshot != null && tvCurrentTime != null && tvTotalTime != null && seekBar != null) {
            displayTime(snapshot.currentMs, snapshot.durationMs, snapshot.progressPercent);
        }
    }

    public void refreshWebViewTimeDisplay() {
        if (destroyed) return;
        if (!controlsShown()) return;
        if (host == null) return;
        WebView webViewPlayer = views.webViewPlayer;
        EpisodeWebTimingCoordinator webTimingCoordinator = webTiming;
        if (webTimingCoordinator != null && webViewPlayer != null) {
            webTimingCoordinator.refreshWebViewTimeDisplay(webViewPlayer);
        }
    }

    private boolean controlsShown() {
        return views.customControlsContainer != null && views.customControlsContainer.isShown();
    }

    private void displayTime(long current, long duration, int progress) {
        long second = Math.max(0L, current / 1000L);
        long durationSecond = duration > 0L ? duration / 1000L : -1L;
        if (second != displayedCurrentSecond) {
            views.tvCurrentTime.setText(formatTime(current));
            displayedCurrentSecond = second;
        }
        if (durationSecond != displayedDurationSecond) {
            views.tvTotalTime.setText(duration > 0L ? formatTime(duration) : "--:--");
            displayedDurationSecond = durationSecond;
        }
        if (views.seekBar.getProgress() != progress) views.seekBar.setProgress(progress);
    }

    public void applyWebTimingResult(@Nullable String result, boolean updateOverlay) {
        if (destroyed) return;
        if (host != null && webTiming != null) {
            webTiming.applyWebTimingResult(result, updateOverlay);
        }
    }

    public void updateTimeDisplayForCurrentPlayer() {
        if (destroyed) return;
        if (host == null) return;
        Player exoPlayer = host.getExoPlayer();
        TextView tvCurrentTime = views.tvCurrentTime;
        WebView webViewPlayer = views.webViewPlayer;

        if (exoPlayer != null && tvCurrentTime != null) {
            updateTimeDisplay();
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            updateWebViewTimeFromCache();
            refreshWebViewTimeDisplay();
        }
    }

    public void syncOverlayForRemainingMs(long remainingMs, boolean shouldShowOverlay) {
        if (destroyed) return;
        if (host == null) return;
        EpisodeNextOverlayController nextOverlayController = nextOverlay;
        if (nextOverlayController != null) {
            nextOverlayController.syncOverlayForRemainingMs(
                    remainingMs,
                    shouldShowOverlay,
                    host.getCurrentEpisodeNumber(),
                    host.getAnimeBaseUrl(),
                    host.getNextEpisodeAvailable()
            );
        }
    }

    public void syncOverlayForRemainingMs(long remainingMs) {
        syncOverlayForRemainingMs(remainingMs, remainingMs >= 0L && remainingMs <= 100_000L);
    }

    public void syncOverlayFromRealPosition(long durationMs, long positionMs, boolean advancing) {
        if (destroyed) return;
        if (durationMs <= 0L || durationMs == C.TIME_UNSET || host == null) return;
        long boundedPosition = Math.max(0L, Math.min(positionMs, durationMs));
        long remainingMs = durationMs - boundedPosition;
        float progress = (float) boundedPosition / durationMs;
        boolean reachedTrigger = progress >= PlaybackConstants.WATCHED_TRIGGER_PERCENTAGE;

        syncOverlayForRemainingMs(remainingMs, progress >= PlaybackConstants.NEXT_EPISODE_TRIGGER_PERCENTAGE);

        if (advancing && remainingMs > 0L && reachedTrigger && !host.isEpisodeMarkedWatched()) {
            host.markCurrentEpisodeWatched();
        }

        if (advancing && remainingMs > 0L && remainingMs <= 90_000L
                && host.isAutoNext90sEnabled()
                && !host.isAutoNextTriggered()
                && Boolean.TRUE.equals(host.getNextEpisodeAvailable())) {
            host.onTriggerAutoNext();
        }
    }

    public void syncOverlayFromActiveExoPlayer(@Nullable Player player) {
        if (destroyed) return;
        if (host == null || player == null || player != host.getExoPlayer()) return;
        long durationMs = player.getDuration();
        if (durationMs <= 0L || durationMs == C.TIME_UNSET) return;
        syncOverlayFromRealPosition(durationMs, player.getCurrentPosition(), player.isPlaying());
    }

    public void invalidatePlaybackTiming() {
        playbackTimingGeneration++;
        displayedCurrentSecond = displayedDurationSecond = Long.MIN_VALUE;
        if (host != null) {
            EpisodeWebTimingCoordinator webTimingCoordinator = webTiming;
            if (webTimingCoordinator != null) {
                webTimingCoordinator.invalidateTiming();
            }
            EpisodeExoPlaybackController exoPlaybackController = exoPlayback;
            if (exoPlaybackController != null) {
                exoPlaybackController.invalidateTiming();
            }
            EpisodeNextOverlayController nextOverlayController = nextOverlay;
            if (nextOverlayController != null) {
                nextOverlayController.stopCountdownTicker();
            }
        }
    }

    public long getPlaybackTimingGeneration() {
        return playbackTimingGeneration;
    }

    public long getVideoDurationMs() {
        if (host != null) {
            Player exoPlayer = host.getExoPlayer();
            if (exoPlayer != null) {
                long d = exoPlayer.getDuration();
                return (d > 0 && d != Long.MIN_VALUE) ? d : 0;
            }
            TextView tvTotalTime = views.tvTotalTime;
            if (tvTotalTime != null) {
                return parseTimeToMs(tvTotalTime.getText().toString());
            }
        }
        return 0;
    }

    public long getEstimatedRemainingSeconds() {
        if (host != null) {
            Player exoPlayer = host.getExoPlayer();
            if (exoPlayer != null) {
                long d = exoPlayer.getDuration();
                long c = exoPlayer.getCurrentPosition();
                if (d > 0 && d != Long.MIN_VALUE) return (d - c) / 1000;
            }
        }
        return -1;
    }

    public boolean isCurrentPlayerAdvancing() {
        if (host == null) return false;
        Player exoPlayer = host.getExoPlayer();
        if (exoPlayer != null) {
            return exoPlayer.isPlaying();
        }
        WebView webViewPlayer = views.webViewPlayer;
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            EpisodeWebTimingCoordinator webTimingCoordinator = webTiming;
            return playbackState.isPlaying() && (webTimingCoordinator == null || !webTimingCoordinator.isLastKnownWebPaused());
        }
        return false;
    }

    public static String formatTime(long ms) {
        long s = ms / 1000, m = s / 60, h = m / 60;
        s %= 60;
        m %= 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%02d:%02d", m, s);
    }

    public static long parseTimeToMs(@Nullable String time) {
        if (time == null || time.contains("--")) return 0;
        try {
            String[] parts = time.split(":");
            if (parts.length == 2) {
                return (Long.parseLong(parts[0]) * 60 + Long.parseLong(parts[1])) * 1000;
            }
            if (parts.length == 3) {
                return (Long.parseLong(parts[0]) * 3600 + Long.parseLong(parts[1]) * 60 + Long.parseLong(parts[2])) * 1000;
            }
        } catch (Exception ignored) {}
        return 0;
    }
}
