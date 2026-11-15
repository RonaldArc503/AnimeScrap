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
    private static final String STATE_BACKGROUNDED_AT = "playbackBackgroundedAt";
    private static final long BACKGROUND_TIMEOUT_MS = 60_000L;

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
        void startProgressAutoSave();
        void returnToHome();
        boolean isPictureInPictureEnabled();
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
        default boolean isHostFinishingOrDestroyed() { return false; }
        default boolean isInPictureInPicture() { return false; }
    }

    private final Host host;
    private final EpisodeProgressSyncCoordinator progress;
    private final EpisodePlaybackState playbackState;
    private final EpisodePlaybackOrchestrator.Selection selection;
    private final EpisodeUiInitializer.Views views;
    private final WebJsExecutionGate webJsExecutionGate;
    private final Consumer<Boolean> setPlaybackSessionActive;
    private boolean ownsPlaybackSession;
    private boolean suspended, restoredIntent, closed;
    private boolean webResumeRequested;
    private boolean pictureInPicturePlayback;
    private long backgroundedAtMs = -1L;
    private Runnable pendingWebResume;
    private int webResumeGeneration;
    private final EpisodePlayerScheduler resumeScheduler;
    private final java.util.function.LongSupplier clock;

    public EpisodePlaybackLifecycleCoordinator(@NonNull Host host, @NonNull WebJsExecutionGate webJsExecutionGate,
            @NonNull EpisodeUiInitializer.Views views, EpisodePlaybackState playbackState, EpisodePlaybackOrchestrator.Selection selection, EpisodeProgressSyncCoordinator progress) {
        this(host, webJsExecutionGate, views, playbackState, ContinueWatchingTracker::setPlaybackSessionActive, selection, progress);
    }

    EpisodePlaybackLifecycleCoordinator(Host host, WebJsExecutionGate webJsExecutionGate,
            EpisodeUiInitializer.Views views, EpisodePlaybackState playbackState,
            Consumer<Boolean> setPlaybackSessionActive, EpisodePlaybackOrchestrator.Selection selection, EpisodeProgressSyncCoordinator progress) {
        this(host, webJsExecutionGate, views, playbackState, setPlaybackSessionActive, selection, progress,
                EpisodePlayerScheduler.mainThread(), android.os.SystemClock::elapsedRealtime);
    }

    EpisodePlaybackLifecycleCoordinator(Host host, WebJsExecutionGate gate, EpisodeUiInitializer.Views views,
            EpisodePlaybackState state, Consumer<Boolean> active, EpisodePlaybackOrchestrator.Selection selection,
            EpisodeProgressSyncCoordinator progress, EpisodePlayerScheduler scheduler, java.util.function.LongSupplier clock) {
        this.host = host;
        this.progress = progress;
        this.playbackState = state;
        this.selection = selection;
        this.views = views;
        this.webJsExecutionGate = gate;
        this.setPlaybackSessionActive = active;
        this.resumeScheduler = scheduler;
        this.clock = clock;
    }

    private long acquireWebJsSlot() {
        long minInterval = host.isUltraStableWebViewMode()
                ? EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_ULTRA_MS
                : EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_MS;
        return webJsExecutionGate.tryAcquireToken(minInterval);
    }

    private void setPlayPauseIcon(boolean isPlayingNow) {
        if (views.btnPlayPause == null) return;
        views.btnPlayPause.setImageResource(isPlayingNow
                ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }

    public void onPause() {
        if (host.isInPictureInPicture() && !webVisible() && host.getExoPlayer() != null) {
            pictureInPicturePlayback = true;
            capturePictureInPicture();
            host.stopCountdownTicker();
            progress.saveCurrentProgressSnapshot();
            return;
        }
        cancelWebResume();
        playbackState.setActivityPaused(true);
        host.stopLoadingAnimation();
        host.stopTimeUpdater();
        host.stopCountdownTicker();
        progress.stopProgressAutoSave();
        host.stopExoStallMonitor();
        host.cancelExoLongBufferingCheck();
        host.stopAllWebMonitors();

        captureBeforeSystemPause();

        progress.saveCurrentProgressSnapshot();
        progress.syncCloudPlaybackProgress(true);

        WebView webViewPlayer = views.webViewPlayer;
        if (webViewPlayer != null) {
            webViewPlayer.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause();});", null);
            webViewPlayer.onPause();
            webViewPlayer.pauseTimers();
        }

        host.releaseAudioFocus();
    }

    public void onResume() {
        if (closed) return;
        if (pictureInPicturePlayback && !suspended) {
            pictureInPicturePlayback = false;
            playbackState.setActivityPaused(false);
            host.notifyOverlayResume(false);
            return;
        }
        pictureInPicturePlayback = false;
        cancelWebResume();
        final boolean preserveCapturedIntent = suspended || restoredIntent;
        playbackState.setActivityPaused(false);

        ExoPlayer exoPlayer = webVisible() ? null : host.getExoPlayer();
        boolean wasPlaying = playbackState.wasPlayingBeforePause();
        if (exoPlayer != null) {
            webResumeRequested = false;
            long currentPos = exoPlayer.getCurrentPosition();
            long savedPos = playbackState.getRecoveryPositionMs();
            if (savedPos > 0 && Math.abs(currentPos - savedPos) > 1500) {
                exoPlayer.seekTo(savedPos);
            }
            if (wasPlaying) {
                playbackState.setUserPaused(false);
                if (exoPlayer.getPlaybackState() == androidx.media3.common.Player.STATE_IDLE) exoPlayer.prepare();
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
            if (preserveCapturedIntent) playbackState.setUserPaused(!wasPlaying);
            webViewPlayer.onResume();
            webViewPlayer.resumeTimers();
            final boolean resumeWebPlaying = preserveCapturedIntent ? wasPlaying
                    : wasPlaying || (!host.isLastKnownWebPaused() && !playbackState.isUserPaused());
            webResumeRequested = resumeWebPlaying;
            final int generation = webResumeGeneration;
            final long serverGeneration = selection.getGeneration();
            final long deadline = clock.getAsLong() + 5000L;
            pendingWebResume = () -> {
                if (closed || generation != webResumeGeneration || playbackState.isActivityPaused()
                        || clock.getAsLong() >= deadline
                        || selection.getGeneration() != serverGeneration
                        || host.isHostFinishingOrDestroyed() || views.webViewPlayer != webViewPlayer
                        || webViewPlayer.getVisibility() != View.VISIBLE || !webViewPlayer.isAttachedToWindow()) return;
                final long jsToken = acquireWebJsSlot();
                if (jsToken == 0L) {
                    if (clock.getAsLong() < deadline) resumeScheduler.postDelayed(pendingWebResume, 250L);
                    return;
                }
                long tMs = progress.getSavedProgressMs();
                double t = tMs / 1000.0;
                String unifiedJs = WebPlayerScriptProvider.buildResumeOnResumeScript(tMs, t,
                        resumeWebPlaying && !playbackState.isUserPaused());
                webViewPlayer.evaluateJavascript(unifiedJs, value -> webJsExecutionGate.release(jsToken));
                host.startWebViewEndDetector();
                host.startWebViewProgressMonitor();
            };
            resumeScheduler.postDelayed(pendingWebResume, 800);
        }

        suspended = false; restoredIntent = false;
        if (exoPlayer != null || webVisible()) host.startProgressAutoSave();
        host.notifyOverlayResume(false);
    }

    public void onStop() {
        if (closed) return;
        if (host.isPictureInPictureEnabled()) backgroundedAtMs = -1L;
        else if (backgroundedAtMs < 0L) backgroundedAtMs = clock.getAsLong();
        playbackState.setActivityPaused(true);
        pictureInPicturePlayback = false;
        cancelWebResume();
        captureBeforeSystemPause();
        progress.saveCurrentProgressSnapshot();
        progress.syncCloudPlaybackProgress(true);
        host.releaseAudioFocus();
        releasePlaybackSession();
    }

    public void onStart() {
        if (closed) return;
        if (!host.isPictureInPictureEnabled() && hasBackgroundTimedOut(backgroundedAtMs, clock.getAsLong())) {
            close();
            host.returnToHome();
            return;
        }
        backgroundedAtMs = -1L;
        if (!ownsPlaybackSession) {
            ownsPlaybackSession = true;
            setPlaybackSessionActive.accept(true);
        }
        // A visible WebView already owns the video; its embed URL is not a native stream.
        if (webVisible()) return;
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
        // Older Android versions can save before onPause/onStop.
        outState.putLong(STATE_BACKGROUNDED_AT, host.isPictureInPictureEnabled() ? -1L
                : backgroundedAtMs >= 0L ? backgroundedAtMs : clock.getAsLong());
        if (pictureInPicturePlayback) capturePictureInPicture();
        EpisodePlaybackState.RecoverySnapshot recovery = playbackState.recoverySnapshot();
        outState.putLong("exoPlayerPosition", recovery.positionMs);
        outState.putBoolean("wasExoPlayerPlaying", recovery.wasPlaying);
        outState.putBoolean("playbackUserPaused", suspended ? !recovery.wasPlaying : playbackState.isUserPaused());
        outState.putInt("currentServerIndex", selection.getCurrentServerIndex());
        AnimeItem animeItem = host.getAnimeItem();
        if (animeItem != null) {
            outState.putSerializable("animeItem", animeItem);
        }
        outState.putBoolean(ContinueWatchingManager.EXTRA_REPLAY_FROM_START, host.isReplayFromStartRequested());
    }

    public void onRestoreInstanceState(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null) return;
        backgroundedAtMs = savedInstanceState.getLong(STATE_BACKGROUNDED_AT, -1L);
        playbackState.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(
                savedInstanceState.getLong("exoPlayerPosition", 0),
                savedInstanceState.getBoolean("wasExoPlayerPlaying", false)));
        restoredIntent = savedInstanceState.containsKey("wasExoPlayerPlaying");
        if (savedInstanceState.containsKey("playbackUserPaused")) playbackState.setUserPaused(savedInstanceState.getBoolean("playbackUserPaused"));
        selection.setCurrentServerIndex(savedInstanceState.getInt("currentServerIndex", -1));
        AnimeItem saved = (AnimeItem) savedInstanceState.getSerializable("animeItem");
        if (saved != null && host.getAnimeItem() == null) {
            host.setAnimeItem(saved);
        }
        host.setReplayFromStartRequested(savedInstanceState.getBoolean(ContinueWatchingManager.EXTRA_REPLAY_FROM_START, false));
    }

    public static boolean isBackgroundSessionExpired(@Nullable Bundle savedState, boolean pictureInPictureEnabled) {
        return !pictureInPictureEnabled && savedState != null && hasBackgroundTimedOut(savedState.getLong(STATE_BACKGROUNDED_AT, -1L),
                android.os.SystemClock.elapsedRealtime());
    }

    static boolean hasBackgroundTimedOut(long backgroundedAtMs, long nowMs) {
        return backgroundedAtMs >= 0L && (nowMs < backgroundedAtMs || nowMs - backgroundedAtMs >= BACKGROUND_TIMEOUT_MS);
    }

    private boolean webVisible() { return views.webViewPlayer != null && views.webViewPlayer.getVisibility() == View.VISIBLE; }
    private void capturePictureInPicture() {
        ExoPlayer player = host.getExoPlayer();
        if (player != null) {
            playbackState.setRecoveryPositionMs(player.getCurrentPosition());
            playbackState.setPlayingBeforePause(player.getPlayWhenReady() && !playbackState.isUserPaused());
        }
    }
    private void captureBeforeSystemPause() {
        ExoPlayer player = host.getExoPlayer();
        if (!suspended) {
            if (webVisible()) {
                // A second background switch can arrive before the delayed resume reaches the WebView.
                webResumeRequested = (webResumeRequested || playbackState.isWebPlaybackStarting()
                        || !host.isLastKnownWebPaused()) && !playbackState.isUserPaused();
                playbackState.setPlayingBeforePause(webResumeRequested);
            }
            else if (player != null) playbackState.setPlayingBeforePause(player.getPlayWhenReady() && !playbackState.isUserPaused());
        }
        suspended = true;
        if (player != null) {
            if (!webVisible()) playbackState.setRecoveryPositionMs(player.getCurrentPosition());
            player.pause();
        }
    }
    private void cancelWebResume() {
        webResumeGeneration++;
        if (pendingWebResume != null) resumeScheduler.remove(pendingWebResume);
        pendingWebResume = null;
    }
    private void releasePlaybackSession() {
        if (!ownsPlaybackSession) return;
        ownsPlaybackSession = false;
        setPlaybackSessionActive.accept(false);
    }

    public void close() {
        closed = true;
        webResumeRequested = false;
        cancelWebResume();
        releasePlaybackSession();
    }
}
