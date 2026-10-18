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
import java.util.function.Consumer;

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
        @Nullable List<Server> getServerList();
        boolean isReplayFromStartRequested();
        void setReplayFromStartRequested(boolean requested);
        void stopLoadingAnimation();
        void stopTimeUpdater();
        void startTimeUpdater();
        void stopCountdownTicker();
        void stopExoStallMonitor();
        void startExoStallMonitor();
        void cancelExoLongBufferingCheck();
        void stopAllWebMonitors();
        void releaseAudioFocus();
        void requestAudioFocus();
        boolean isUltraStableWebViewMode();
        void startWebViewEndDetector();
        void startWebViewProgressMonitor();
        void notifyOverlayResume(boolean isActivityPaused);
        boolean isLastKnownWebPaused();
        @Nullable String getCurrentServerDirectUrl();
        void playWithExoPlayer(@NonNull String videoUrl);
    }

    private final Host host;
    private final EpisodeProgressSyncCoordinator progress;
    private final EpisodePlaybackState playbackState;
    private final EpisodePlaybackOrchestrator.Selection selection;
    private final EpisodeUiInitializer.Views views;
    private final WebJsExecutionGate webJsExecutionGate;
    private final Consumer<Boolean> setPlaybackSessionActive;

    public EpisodePlaybackLifecycleCoordinator(@NonNull Host host, @NonNull WebJsExecutionGate webJsExecutionGate,
            @NonNull EpisodeUiInitializer.Views views, EpisodePlaybackState playbackState, EpisodePlaybackOrchestrator.Selection selection, EpisodeProgressSyncCoordinator progress) {
        this(host, webJsExecutionGate, views, playbackState, ContinueWatchingTracker::setPlaybackSessionActive, selection, progress);
    }

    EpisodePlaybackLifecycleCoordinator(Host host, WebJsExecutionGate webJsExecutionGate,
            EpisodeUiInitializer.Views views, EpisodePlaybackState playbackState,
            Consumer<Boolean> setPlaybackSessionActive, EpisodePlaybackOrchestrator.Selection selection, EpisodeProgressSyncCoordinator progress) {
        this.host = host;
        this.progress = progress;
        this.playbackState = playbackState;
        this.selection = selection;
        this.views = views;
        this.webJsExecutionGate = webJsExecutionGate;
        this.setPlaybackSessionActive = setPlaybackSessionActive;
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
        playbackState.setActivityPaused(true);
        host.stopLoadingAnimation();
        host.stopTimeUpdater();
        host.stopCountdownTicker();
        progress.stopProgressAutoSave();
        host.stopExoStallMonitor();
        host.cancelExoLongBufferingCheck();
        host.stopAllWebMonitors();

        ExoPlayer exoPlayer = host.getExoPlayer();
        if (exoPlayer != null) {
            playbackState.setRecoveryPositionMs(exoPlayer.getCurrentPosition());
            playbackState.setPlayingBeforePause(exoPlayer.isPlaying());
            exoPlayer.pause();
        }

        progress.saveCurrentProgressSnapshot();
        progress.syncCloudPlaybackProgress(true);

        WebView webViewPlayer = views.webViewPlayer;
        if (webViewPlayer != null) {
            webViewPlayer.onPause();
            webViewPlayer.pauseTimers();
        }

        host.releaseAudioFocus();
    }

    public void onResume() {
        playbackState.setActivityPaused(false);

        ExoPlayer exoPlayer = host.getExoPlayer();
        boolean wasPlaying = playbackState.wasPlayingBeforePause();
        if (exoPlayer != null) {
            long currentPos = exoPlayer.getCurrentPosition();
            long savedPos = playbackState.getRecoveryPositionMs();
            if (savedPos > 0 && Math.abs(currentPos - savedPos) > 1500) {
                exoPlayer.seekTo(savedPos);
            }
            if (wasPlaying) {
                playbackState.setUserPaused(false);
                exoPlayer.play();
                host.startExoStallMonitor();
            } else {
                playbackState.setUserPaused(true);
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
            final boolean resumeWebPlaying = wasPlaying || (!host.isLastKnownWebPaused() && !playbackState.isUserPaused());
            webViewPlayer.postDelayed(() -> {
                if (!tryAcquireWebJsSlot()) return;
                long tMs = progress.getSavedProgressMs();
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
        setPlaybackSessionActive.accept(false);
        ExoPlayer exoPlayer = host.getExoPlayer();
        if (exoPlayer != null) {
            playbackState.setRecoveryPositionMs(exoPlayer.getCurrentPosition());
            playbackState.setPlayingBeforePause(exoPlayer.isPlaying());
            exoPlayer.pause();
        }
        progress.saveCurrentProgressSnapshot();
        progress.syncCloudPlaybackProgress(true);
        host.releaseAudioFocus();
    }

    public void onStart() {
        setPlaybackSessionActive.accept(true);
        ExoPlayer exoPlayer = host.getExoPlayer();
        boolean wasPlaying = playbackState.wasPlayingBeforePause();
        int serverIndex = selection.getCurrentServerIndex();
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
        EpisodePlaybackState.RecoverySnapshot recovery = playbackState.recoverySnapshot();
        outState.putLong("exoPlayerPosition", recovery.positionMs);
        outState.putBoolean("wasExoPlayerPlaying", recovery.wasPlaying);
        outState.putInt("currentServerIndex", selection.getCurrentServerIndex());
        AnimeItem animeItem = host.getAnimeItem();
        if (animeItem != null) {
            outState.putSerializable("animeItem", animeItem);
        }
        outState.putBoolean(ContinueWatchingManager.EXTRA_REPLAY_FROM_START, host.isReplayFromStartRequested());
    }

    public void onRestoreInstanceState(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null) return;
        playbackState.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(
                savedInstanceState.getLong("exoPlayerPosition", 0),
                savedInstanceState.getBoolean("wasExoPlayerPlaying", false)));
        selection.setCurrentServerIndex(savedInstanceState.getInt("currentServerIndex", -1));
        AnimeItem saved = (AnimeItem) savedInstanceState.getSerializable("animeItem");
        if (saved != null && host.getAnimeItem() == null) {
            host.setAnimeItem(saved);
        }
        host.setReplayFromStartRequested(savedInstanceState.getBoolean(ContinueWatchingManager.EXTRA_REPLAY_FROM_START, false));
    }
}
