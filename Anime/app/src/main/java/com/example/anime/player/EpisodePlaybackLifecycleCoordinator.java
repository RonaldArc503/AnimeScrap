package com.example.anime.player;

import android.os.Bundle;
import android.view.View;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import com.example.anime.ContinueWatchingManager;
import com.example.anime.ContinueWatchingTracker;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;

import java.util.List;

/**
 * Coordinador desacoplado del ciclo de vida de reproducción (Fase 29):
 * - Gestión limpia de eventos del ciclo de vida Android (onPause, onResume, onStop, onStart).
 * - Sincronización y persistencia de estado de reproducción (ExoPlayer y WebView).
 * - Restauración y guardado de estado de instancia (onSaveInstanceState, onRestoreInstanceState).
 * - Control de timers, detectores web, buffers y audio focus en transiciones de ventana.
 */
@UnstableApi
public class EpisodePlaybackLifecycleCoordinator {

    public interface Host {
        @Nullable ExoPlayer getExoPlayer();
        @Nullable AnimeItem getAnimeItem();
        void setAnimeItem(@Nullable AnimeItem item);
        long getExoPlayerPosition();
        void setExoPlayerPosition(long positionMs);
        boolean wasExoPlayerPlaying();
        void setWasExoPlayerPlaying(boolean wasPlaying);
        boolean isUserPaused();
        void setUserPaused(boolean paused);
        int getCurrentServerIndex();
        void setCurrentServerIndex(int index);
        @Nullable List<Server> getServerList();
        boolean isReplayFromStartRequested();
        void setReplayFromStartRequested(boolean requested);
        void setActivityPaused(boolean paused);
        boolean isActivityPaused();
        void stopLoadingAnimation();
        void stopTimeUpdater();
        void startTimeUpdater();
        void stopCountdownTicker();
        void stopProgressAutoSave();
        void stopExoStallMonitor();
        void startExoStallMonitor();
        void cancelExoLongBufferingCheck();
        void stopAllWebMonitors();
        void saveCurrentProgressSnapshot();
        void syncCloudPlaybackProgress(boolean force);
        void releaseAudioFocus();
        void requestAudioFocus();
        boolean isUltraStableWebViewMode();
        long getSavedProgressMs();
        void startWebViewEndDetector();
        void startWebViewProgressMonitor();
        void notifyOverlayResume(boolean isActivityPaused);
        boolean isLastKnownWebPaused();
        @Nullable String getCurrentServerDirectUrl();
        void playWithExoPlayer(@NonNull String videoUrl);
    }

    private final Host host;
    private final EpisodeUiInitializer.Views views;
    private final WebJsExecutionGate webJsExecutionGate;

    public EpisodePlaybackLifecycleCoordinator(@NonNull Host host, @NonNull WebJsExecutionGate webJsExecutionGate,
            @NonNull EpisodeUiInitializer.Views views) {
        this.host = host;
        this.views = views;
        this.webJsExecutionGate = webJsExecutionGate;
    }

    private boolean tryAcquireWebJsSlot() {
        long minInterval = host.isUltraStableWebViewMode()
                ? EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_ULTRA_MS
                : EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_MS;
        return webJsExecutionGate.tryAcquire(System.currentTimeMillis(), minInterval);
    }

    private void setPlayPauseIcon(boolean isPlayingNow) {
        if (views.btnPlayPause == null) return;
        views.btnPlayPause.setImageResource(isPlayingNow
                ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }

    public void onPause() {
        host.setActivityPaused(true);
        host.stopLoadingAnimation();
        host.stopTimeUpdater();
        host.stopCountdownTicker();
        host.stopProgressAutoSave();
        host.stopExoStallMonitor();
        host.cancelExoLongBufferingCheck();
        host.stopAllWebMonitors();

        ExoPlayer exoPlayer = host.getExoPlayer();
        if (exoPlayer != null) {
            host.setExoPlayerPosition(exoPlayer.getCurrentPosition());
            host.setWasExoPlayerPlaying(exoPlayer.isPlaying());
            exoPlayer.pause();
        }

        host.saveCurrentProgressSnapshot();
        host.syncCloudPlaybackProgress(true);

        WebView webViewPlayer = views.webViewPlayer;
        if (webViewPlayer != null) {
            webViewPlayer.onPause();
            webViewPlayer.pauseTimers();
        }

        host.releaseAudioFocus();
    }

    public void onResume() {
        host.setActivityPaused(false);

        ExoPlayer exoPlayer = host.getExoPlayer();
        boolean wasPlaying = host.wasExoPlayerPlaying();
        if (exoPlayer != null) {
            long currentPos = exoPlayer.getCurrentPosition();
            long savedPos = host.getExoPlayerPosition();
            if (savedPos > 0 && Math.abs(currentPos - savedPos) > 1500) {
                exoPlayer.seekTo(savedPos);
            }
            if (wasPlaying) {
                host.setUserPaused(false);
                exoPlayer.play();
                host.startExoStallMonitor();
            } else {
                host.setUserPaused(true);
                exoPlayer.pause();
                host.stopExoStallMonitor();
            }
            setPlayPauseIcon(wasPlaying);
            host.startTimeUpdater();
        }

        WebView webViewPlayer = views.webViewPlayer;
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.onResume();
            webViewPlayer.resumeTimers();
            final boolean resumeWebPlaying = wasPlaying || (!host.isLastKnownWebPaused() && !host.isUserPaused());
            webViewPlayer.postDelayed(() -> {
                if (!tryAcquireWebJsSlot()) return;
                long tMs = host.getSavedProgressMs();
                double t = tMs / 1000.0;
                String unifiedJs = WebPlayerScriptProvider.buildResumeOnResumeScript(tMs, t, resumeWebPlaying);
                webViewPlayer.evaluateJavascript(unifiedJs, value -> webJsExecutionGate.release());
                host.startWebViewEndDetector();
                host.startWebViewProgressMonitor();
            }, 800);
        }

        host.notifyOverlayResume(false);
    }

    public void onStop() {
        ContinueWatchingTracker.setPlaybackSessionActive(false);
        ExoPlayer exoPlayer = host.getExoPlayer();
        if (exoPlayer != null) {
            host.setExoPlayerPosition(exoPlayer.getCurrentPosition());
            host.setWasExoPlayerPlaying(exoPlayer.isPlaying());
            exoPlayer.pause();
        }
        host.saveCurrentProgressSnapshot();
        host.syncCloudPlaybackProgress(true);
        host.releaseAudioFocus();
    }

    public void onStart() {
        ContinueWatchingTracker.setPlaybackSessionActive(true);
        ExoPlayer exoPlayer = host.getExoPlayer();
        boolean wasPlaying = host.wasExoPlayerPlaying();
        int serverIndex = host.getCurrentServerIndex();
        List<Server> serverList = host.getServerList();

        if (exoPlayer == null && wasPlaying && serverList != null && serverIndex >= 0 && serverIndex < serverList.size()) {
            String videoUrl = host.getCurrentServerDirectUrl();
            if (videoUrl != null) {
                host.playWithExoPlayer(videoUrl);
            }
        } else if (exoPlayer != null && wasPlaying) {
            exoPlayer.play();
            host.startExoStallMonitor();
            host.startTimeUpdater();
        }

        if (exoPlayer != null) {
            host.requestAudioFocus();
        }
    }

    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putLong("exoPlayerPosition", host.getExoPlayerPosition());
        outState.putBoolean("wasExoPlayerPlaying", host.wasExoPlayerPlaying());
        outState.putInt("currentServerIndex", host.getCurrentServerIndex());
        AnimeItem animeItem = host.getAnimeItem();
        if (animeItem != null) {
            outState.putSerializable("animeItem", animeItem);
        }
        outState.putBoolean(ContinueWatchingManager.EXTRA_REPLAY_FROM_START, host.isReplayFromStartRequested());
    }

    public void onRestoreInstanceState(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null) return;
        host.setExoPlayerPosition(savedInstanceState.getLong("exoPlayerPosition", 0));
        host.setWasExoPlayerPlaying(savedInstanceState.getBoolean("wasExoPlayerPlaying", false));
        host.setCurrentServerIndex(savedInstanceState.getInt("currentServerIndex", -1));
        AnimeItem saved = (AnimeItem) savedInstanceState.getSerializable("animeItem");
        if (saved != null && host.getAnimeItem() == null) {
            host.setAnimeItem(saved);
        }
        host.setReplayFromStartRequested(savedInstanceState.getBoolean(ContinueWatchingManager.EXTRA_REPLAY_FROM_START, false));
    }
}
