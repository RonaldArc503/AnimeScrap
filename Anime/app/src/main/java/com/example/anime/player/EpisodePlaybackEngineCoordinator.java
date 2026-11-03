package com.example.anime.player;

import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.webkit.WebView;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import com.example.anime.utils.AudioOptimizer;
import com.example.anime.utils.BufferOptimizer;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;

import java.util.List;
import java.util.Map;

/**
 * Coordinador desacoplado del motor de reproducción dual (ExoPlayer y WebView).
 * Responsable de la inicialización de bajo nivel, LoadControl, TrackSelector,
 * audio focus, preparación de MediaSource, carga de WebView con inyección de JS,
 * y despacho de taps virtuales de autoplay.
 * Extraído quirúrgicamente de EpisodeDetailActivity (Fase 28).
 */
@UnstableApi
public class EpisodePlaybackEngineCoordinator {

    private static final String TAG = "EpisodePlaybackEngine";

    public interface Host {
        default void ensureWebPlayerView() { }
        default void ensureNativePlayerView() { }
        @NonNull Context getContext();
        @Nullable ExoPlayer getExoPlayer();
        void setExoPlayer(@Nullable ExoPlayer player);
        @Nullable DefaultTrackSelector getTrackSelector();
        void setTrackSelector(@Nullable DefaultTrackSelector selector);
        @Nullable AudioTrackHelper getAudioTrackHelper();
        void setAudioTrackHelper(@Nullable AudioTrackHelper helper);
        long getSavedProgressMs();
        @Nullable AnimeItem getAnimeItem();
        @NonNull String getUserAgent();
        @Nullable List<Server> getServerList();
        @Nullable PlayerLanguageManager getLanguageManager();
        @Nullable AudioOptimizer getAudioOptimizer();
        long incrementWebBootstrapGeneration();
        void setCurrentPlaybackHost(@NonNull String host);
        void setCurrentExoVideoUrl(@Nullable String url);
        void resetExoErrorRetryCount();
        void setPageLoadedSuccessfully(boolean loaded);
        boolean isJKAnimeDirectUrl(@Nullable String url);
        boolean isFullscreenMode();
        void invalidatePlaybackTiming();
        void stopExoStallMonitor();
        void resetStallMonitor();
        void stopTimeUpdater();
        void startTimeUpdater();
        void startTimeout();
        void cancelTimeout();
        void startWebPlaybackProbe();
        void cancelWebPlaybackProbe();
        void startProgressAutoSave();
        void showResumeFeedback(long positionMs);
        void maybeAutoEnterFullscreen();
        void scheduleFullscreenReapply();
        void hidePlayerControlsImmediate();
        void postDelayedRevealPlayback(long delayMs);
        void setServerActive(int index);
        void syncPlayPauseIconFromCurrentPlayer();
        long getPlayPauseSyncDelayMs();
        void setupExoPlayerAutoNext(@NonNull ExoPlayer player);
        void stopAllWebMonitors();
        void dispatchCenterTap();
        void simulateUserTapOnWebViewCenter(boolean oneShot);
        void forceWebAutoplayLoop(@NonNull WebView view);
        void forceJKAnimeAutoplay(@NonNull WebView view);
    }

    private final Host host;
    private final EpisodePlaybackState playbackState;
    private final EpisodePlaybackOrchestrator.Selection selection;
    private final EpisodeUiInitializer.Views views;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private long surfaceGeneration;
    private boolean released;

    public EpisodePlaybackEngineCoordinator(@NonNull Host host, @NonNull EpisodeUiInitializer.Views views, EpisodePlaybackState playbackState, EpisodePlaybackOrchestrator.Selection selection) {
        this.host = host;
        this.playbackState = playbackState;
        this.selection = selection;
        this.views = views;
    }

    public void release() {
        released = true;
        surfaceGeneration++;
        mainHandler.removeCallbacksAndMessages(null);
        releaseExoPlayerForFallback();
    }

    public void releaseExoPlayerForFallback() {
        PlayerView exoPlayerView = views.exoPlayerView;
        if (exoPlayerView != null) exoPlayerView.setPlayer(null);
        ExoPlayer exoPlayer = host.getExoPlayer();
        if (exoPlayer != null) {
            try { exoPlayer.stop(); } catch (Exception ignored) {}
            exoPlayer.release();
            host.setExoPlayer(null);
        }
        playbackState.setPlayingBeforePause(false);
        host.setTrackSelector(null);
        host.setAudioTrackHelper(null);
    }

    public void playWithWebView(@NonNull String embedUrl) {
        if (released) return;
        final long surface = ++surfaceGeneration;
        final long attempt = selection.getGeneration();
        mainHandler.removeCallbacksAndMessages(null);
        host.ensureWebPlayerView();
        host.invalidatePlaybackTiming();
        host.stopExoStallMonitor();

        PlayerView exoPlayerView = views.exoPlayerView;
        if (exoPlayerView != null) exoPlayerView.setVisibility(View.GONE);

        ExoPlayer currentExo = host.getExoPlayer();
        if (currentExo != null) {
            try { currentExo.stop(); } catch (Exception ignored) {}
            if (exoPlayerView != null) exoPlayerView.setPlayer(null);
            currentExo.release();
            host.setExoPlayer(null);
        }

        playbackState.setPlayingBeforePause(false);
        host.setTrackSelector(null);
        host.setAudioTrackHelper(null);
        host.stopTimeUpdater();

        WebView webViewPlayer = views.webViewPlayer;
        if (webViewPlayer == null) return;
        java.util.function.BooleanSupplier canKick = () -> isCurrentWeb(webViewPlayer, surface, attempt)
                && !playbackState.isUserPaused() && !playbackState.isPlaying() && !playbackState.isWebPlaybackStarting();

        host.incrementWebBootstrapGeneration();
        try {
            webViewPlayer.onResume();
            webViewPlayer.resumeTimers();
        } catch (Exception ignored) {}
        webViewPlayer.setInitialScale(0);
        webViewPlayer.setVisibility(View.VISIBLE);
        playbackState.beginWebPlayback(host.getSavedProgressMs());

        try {
            Uri u = Uri.parse(embedUrl);
            host.setCurrentPlaybackHost(u.getHost() == null ? "" : u.getHost().toLowerCase());
        } catch (Exception e) {
            host.setCurrentPlaybackHost("");
        }

        String serverSpecificJs = WebPlayerScriptProvider.buildPreloadServerSpecificJs(embedUrl);
        webViewPlayer.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_POPUP_BLOCK_BASIC, null);
        if (!serverSpecificJs.isEmpty()) webViewPlayer.evaluateJavascript(serverSpecificJs, null);

        AnimeItem animeItem = host.getAnimeItem();
        Map<String, String> headers = EpisodeUrlHelper.buildPlaybackHeaders(animeItem != null ? animeItem.getDetailUrl() : null, embedUrl);
        webViewPlayer.loadUrl(EpisodeUrlHelper.prepareEmbedUrlForAutoplay(embedUrl), headers);

        webViewPlayer.postDelayed(() -> {
            if (canKick.getAsBoolean()) host.simulateUserTapOnWebViewCenter(true);
        }, 1200);

        if (embedUrl.contains("byse")) {
            webViewPlayer.postDelayed(() -> { if (canKick.getAsBoolean()) host.dispatchCenterTap(); }, 600);
            webViewPlayer.postDelayed(() -> { if (canKick.getAsBoolean()) host.dispatchCenterTap(); }, 1400);
            webViewPlayer.postDelayed(() -> { if (canKick.getAsBoolean()) host.dispatchCenterTap(); }, 2400);
            webViewPlayer.postDelayed(() -> { if (canKick.getAsBoolean()) host.dispatchCenterTap(); }, 3500);
        }
        if (embedUrl.contains("uns.bio") || embedUrl.contains("upnshare")) {
            webViewPlayer.postDelayed(() -> { if (canKick.getAsBoolean()) host.forceWebAutoplayLoop(webViewPlayer); }, 1500);
            webViewPlayer.postDelayed(() -> { if (canKick.getAsBoolean()) { host.forceWebAutoplayLoop(webViewPlayer); host.dispatchCenterTap(); } }, 2500);
            webViewPlayer.postDelayed(() -> { if (canKick.getAsBoolean()) { host.forceWebAutoplayLoop(webViewPlayer); host.dispatchCenterTap(); } }, 3500);
        }

        boolean isJKNativeEmbed = host.isJKAnimeDirectUrl(embedUrl);
        if (isJKNativeEmbed) {
            webViewPlayer.postDelayed(() -> {
                if (canKick.getAsBoolean()) {
                    host.simulateUserTapOnWebViewCenter(false);
                    if (webViewPlayer != null) host.forceJKAnimeAutoplay(webViewPlayer);
                }
            }, 1500);
            webViewPlayer.postDelayed(() -> {
                if (canKick.getAsBoolean()) {
                    host.simulateUserTapOnWebViewCenter(false);
                    if (webViewPlayer != null) host.forceJKAnimeAutoplay(webViewPlayer);
                }
            }, 3000);
        }

        webViewPlayer.postDelayed(() -> {
            if (isCurrentWeb(webViewPlayer, surface, attempt))
                webViewPlayer.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_RESIZE_CONTAIN_VIDEO, null);
        }, 800);

        host.startTimeout();
        host.startWebPlaybackProbe();
        host.startProgressAutoSave();
    }

    public void playWithExoPlayer(@NonNull String videoUrl) {
        if (released) return;
        surfaceGeneration++;
        mainHandler.removeCallbacksAndMessages(null);
        host.ensureNativePlayerView();
        host.invalidatePlaybackTiming();
        host.cancelTimeout();
        host.setCurrentExoVideoUrl(videoUrl);
        host.resetExoErrorRetryCount();
        playbackState.setPlaying(false);
        playbackState.setUserPaused(false);
        host.setPageLoadedSuccessfully(false);
        host.resetStallMonitor();
        host.setTrackSelector(null);
        host.stopAllWebMonitors();
        host.cancelWebPlaybackProbe();

        WebView webViewPlayer = views.webViewPlayer;
        if (webViewPlayer != null) {
            webViewPlayer.setVisibility(View.GONE);
            try {
                webViewPlayer.onPause();
                webViewPlayer.pauseTimers();
                webViewPlayer.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_STOP_MEDIA_ELEMENTS, null);
            } catch (Exception ignored) {}
        }

        ExoPlayer currentExo = host.getExoPlayer();
        PlayerView exoPlayerView = views.exoPlayerView;
        if (currentExo != null) {
            if (exoPlayerView != null) exoPlayerView.setPlayer(null);
            currentExo.release();
        }

        AudioOptimizer audioOptimizer = host.getAudioOptimizer();
        if (audioOptimizer != null) {
            audioOptimizer.requestAudioFocus();
        }

        Context context = host.getContext();
        LoadControl loadControl = BufferOptimizer.createOptimalLoadControl(context);
        DefaultTrackSelector exoTrackSelector = new DefaultTrackSelector(context);
        host.setTrackSelector(exoTrackSelector);

        PlayerLanguageManager languageManager = host.getLanguageManager();
        String preferredLang = languageManager != null ? languageManager.getCurrentLanguage() : "es";
        EpisodeMediaSourceHelper.configureTrackSelectorQuality(exoTrackSelector, context, preferredLang);

        ExoPlayer exoPlayer = new ExoPlayer.Builder(context)
                .setLoadControl(loadControl)
                .setTrackSelector(exoTrackSelector)
                .setSeekBackIncrementMs(10000)
                .setSeekForwardIncrementMs(10000)
                .build();
        host.setExoPlayer(exoPlayer);
        final long prepareStartedAt = android.os.SystemClock.elapsedRealtime();
        exoPlayer.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener() {
            private boolean firstFrameReported;
            @Override public void onVideoDecoderInitialized(EventTime eventTime, String decoderName,
                    long initializedTimestampMs, long initializationDurationMs) {
                Log.d("EpisodePlaybackPerf", "decoder=" + decoderName + " initMs=" + initializationDurationMs);
            }
            @Override public void onRenderedFirstFrame(EventTime eventTime, Object output, long renderTimeMs) {
                if (firstFrameReported) return;
                firstFrameReported = true;
                androidx.media3.common.Format format = exoPlayer.getVideoFormat();
                Log.d("EpisodePlaybackPerf", "firstFrameMs="
                        + (android.os.SystemClock.elapsedRealtime() - prepareStartedAt)
                        + " format=" + (format != null ? format.sampleMimeType + " " + format.width + "x" + format.height : "unknown"));
            }
            @Override public void onDroppedVideoFrames(EventTime eventTime, int droppedFrames, long elapsedMs) {
                Log.d("EpisodePlaybackPerf", "droppedVideoFrames=" + droppedFrames + " elapsedMs=" + elapsedMs);
            }
        });

        if (audioOptimizer != null) {
            audioOptimizer.optimizeExoPlayerAudio(exoPlayer);
        }

        AudioTrackHelper audioTrackHelper = new AudioTrackHelper(exoPlayer, exoTrackSelector, languageManager);
        host.setAudioTrackHelper(audioTrackHelper);
        audioTrackHelper.configurePreferredLanguage(preferredLang);
        audioTrackHelper.setTrackChangeListener(tracks -> {
            if (tracks != null && !tracks.isEmpty()) {
                Log.d(TAG, "Available audio tracks: " + tracks.size());
            }
        });

        if (exoPlayerView != null) {
            exoPlayerView.setPlayer(exoPlayer);
            exoPlayerView.setVisibility(View.VISIBLE);
            exoPlayerView.setUseController(false);
            exoPlayerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
            exoPlayerView.setKeepContentOnPlayerReset(true);
            exoPlayerView.setShutterBackgroundColor(Color.BLACK);
        }

        host.setupExoPlayerAutoNext(exoPlayer);
        AnimeItem animeItem = host.getAnimeItem();
        exoPlayer.setMediaSource(EpisodeMediaSourceHelper.buildMediaSource(context, videoUrl, animeItem, host.getUserAgent()));
        exoPlayer.prepare();
        host.startTimeout();

        long savedMs = host.getSavedProgressMs();
        long targetPositionMs = Math.max(playbackState.getRecoveryPositionMs(), savedMs);
        if (targetPositionMs > 500) {
            Log.d(TAG, "Restoring playback position: " + targetPositionMs + "ms");
            exoPlayer.seekTo(targetPositionMs);
            if (targetPositionMs >= 5000) {
                host.showResumeFeedback(targetPositionMs);
            }
        }
        exoPlayer.setPlayWhenReady(true);

        ImageButton btnPlayPause = views.btnPlayPause;
        if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);

        host.hidePlayerControlsImmediate();
        host.startTimeUpdater();

        View loadingOverlay = views.loadingOverlay;
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);

        host.postDelayedRevealPlayback(300L);

        int currentServerIndex = selection.getCurrentServerIndex();
        List<Server> serverList = host.getServerList();
        if (serverList != null && currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
            host.setServerActive(currentServerIndex);
            String serverName = serverList.get(currentServerIndex).getNombre();
            TextView tvCurrentServer = views.tvCurrentServer;
            if (tvCurrentServer != null) {
                tvCurrentServer.setText(String.format(context.getString(R.string.trying_server), serverName));
                tvCurrentServer.setTextColor(ContextCompat.getColor(context, R.color.warning));
                tvCurrentServer.setVisibility(View.VISIBLE);
            }
        }

        host.maybeAutoEnterFullscreen();
        if (host.isFullscreenMode()) host.scheduleFullscreenReapply();
        host.syncPlayPauseIconFromCurrentPlayer();
        mainHandler.postDelayed(host::syncPlayPauseIconFromCurrentPlayer, host.getPlayPauseSyncDelayMs());
        host.startProgressAutoSave();
    }

    private boolean isCurrentWeb(WebView view, long surface, long attempt) {
        return !released && surfaceGeneration == surface && selection.getGeneration() == attempt
                && views.webViewPlayer == view && view.getVisibility() == View.VISIBLE
                && !playbackState.isActivityPaused();
    }
}
