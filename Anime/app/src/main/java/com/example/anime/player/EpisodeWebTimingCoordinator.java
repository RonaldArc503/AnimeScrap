package com.example.anime.player;

import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Trace;
import android.util.Log;
import android.view.View;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.utils.PlaybackConstants;

/**
 * Coordinador desacoplado de tiempos, monitoreo continuo de progreso y detección de fin de reproducción en WebView (Fase 20).
 *
 * Responsabilidades:
 * - Ciclo de sondeo de progreso de video en WebView (SCRIPT_WEB_PROGRESS_MONITOR).
 * - Sondeo continuo de detección de fin de episodio (SCRIPT_WEB_END_DETECTOR) y disparador de eventos 'near' / 'ended'.
 * - Consulta puntual de refresco de barra de reproducción (SCRIPT_REFRESH_TIME_DISPLAY).
 * - Persistencia periódica de progreso en WebView (SCRIPT_GET_VIDEO_PROGRESS_SNAPSHOT).
 * - Desbloqueo forzado de audio HTML5 (SCRIPT_FORCE_AUDIO_UNMUTE).
 * - Cacheo y estimación reactiva de posición actual y duración en WebView.
 */
public final class EpisodeWebTimingCoordinator {

    private static final String TAG = "EpisodeWebTimingCoord";

    public static final long WEB_PROGRESS_ACTIVE_INTERVAL_MS = 1000L;
    public static final long WEB_PROGRESS_IDLE_INTERVAL_MS = 3500L;
    public static final long WEB_END_DETECTOR_INTERVAL_MS = 3000L;
    public static final long WEB_BOOTSTRAP_VERIFY_INTERVAL_MS = 1500L;
    public static final long WEB_PROGRESS_ACTIVE_INTERVAL_ULTRA_MS = 1000L;
    public static final long WEB_PROGRESS_IDLE_INTERVAL_ULTRA_MS = 5000L;
    public static final long WEB_END_DETECTOR_INTERVAL_ULTRA_MS = 4000L;
    public static final long WEB_BOOTSTRAP_VERIFY_INTERVAL_ULTRA_MS = 2000L;
    public static final long WEB_PLAYPAUSE_SYNC_DELAY_MS = 350L;
    public static final long WEB_PLAYPAUSE_SYNC_DELAY_ULTRA_MS = 900L;
    public static final long WEB_PROGRESS_AUTOSAVE_INTERVAL_MS = 8000L;
    public static final long WEB_PROGRESS_AUTOSAVE_INTERVAL_ULTRA_MS = 10000L;
    public static final long WEB_JS_MIN_INTERVAL_MS = 900L;
    public static final long WEB_JS_MIN_INTERVAL_ULTRA_MS = 1200L;
    public static final long WEB_PROGRESS_SAVE_MIN_INTERVAL_MS = EpisodeProgressSyncCoordinator.WEB_PROGRESS_SAVE_MIN_INTERVAL_MS;

    public interface Callback {
        boolean isPlaying();
        boolean isUserPaused();
        boolean isSeeking();
        boolean isActivityPaused();
        boolean isAutoNextTriggered();
        boolean isAutoNextAtEndEnabled();
        @Nullable Boolean getNextEpisodeAvailable();
        boolean isEpisodeMarkedWatched();
        void onRealTimingUpdated(float currentSec, float durationSec, boolean paused, boolean updateOverlay);
        void onMarkEpisodeWatched();
        void onTriggerAutoNext();
        void onReturnToOriginAfterFinalEpisode();
        void onSaveDuration(long durationMs);
        void onSaveProgressMs(long progressMs, @NonNull String episodeUrl);
        boolean shouldPersistProgress(long currentMs);
    }

    public static final class WebTimeSnapshot {
        public final long currentMs;
        public final long durationMs;
        public final int progressPercent;

        public WebTimeSnapshot(long currentMs, long durationMs, int progressPercent) {
            this.currentMs = currentMs;
            this.durationMs = durationMs;
            this.progressPercent = progressPercent;
        }
    }

    private final Callback callback;
    private final WebJsExecutionGate webJsExecutionGate;
    private final Handler progressHandler;
    private final Handler endHandler;

    private boolean ultraStableWebViewMode = true;
    private long currentGeneration = 0L;
    private long monitorGeneration;
    private long lastConfirmedWebRemainingMs = -1L;
    private long lastWebPlaybackProgressAt = 0L;
    private float lastKnownWebCurrentTimeSec = 0f;
    private float lastKnownWebDurationSec = 0f;
    private boolean lastKnownWebPaused = true;
    private boolean audioUnlocked = false;
    private long lastWebProgressSaveAtMs = 0L;

    public EpisodeWebTimingCoordinator(@NonNull Callback callback, @NonNull WebJsExecutionGate webJsExecutionGate) {
        this.callback = callback;
        this.webJsExecutionGate = webJsExecutionGate;
        this.progressHandler = new Handler(Looper.getMainLooper());
        this.endHandler = new Handler(Looper.getMainLooper());
    }

    public void setUltraStableWebViewMode(boolean ultraStable) {
        this.ultraStableWebViewMode = ultraStable;
    }

    private long acquireWebJsSlot() {
        long minInterval = ultraStableWebViewMode ? WEB_JS_MIN_INTERVAL_ULTRA_MS : WEB_JS_MIN_INTERVAL_MS;
        return webJsExecutionGate.tryAcquireToken(minInterval);
    }

    public boolean isUltraStableWebViewMode() {
        return ultraStableWebViewMode;
    }

    public float getLastKnownWebCurrentTimeSec() {
        return lastKnownWebCurrentTimeSec;
    }

    public void setLastKnownWebCurrentTimeSec(float sec) {
        this.lastKnownWebCurrentTimeSec = sec;
    }

    public float getLastKnownWebDurationSec() {
        return lastKnownWebDurationSec;
    }

    public void setLastKnownWebDurationSec(float sec) {
        this.lastKnownWebDurationSec = sec;
    }

    public boolean isLastKnownWebPaused() {
        return lastKnownWebPaused;
    }

    public void setLastKnownWebPaused(boolean paused) {
        this.lastKnownWebPaused = paused;
    }

    public long getLastWebPlaybackProgressAt() {
        return lastWebPlaybackProgressAt;
    }

    public void setLastWebPlaybackProgress(float sec, long atMs) {
        this.lastKnownWebCurrentTimeSec = sec;
        this.lastWebPlaybackProgressAt = atMs;
    }

    public long getLastConfirmedWebRemainingMs() {
        return lastConfirmedWebRemainingMs;
    }

    public boolean isAudioUnlocked() {
        return audioUnlocked;
    }

    public void setAudioUnlocked(boolean unlocked) {
        this.audioUnlocked = unlocked;
    }

    public void invalidateTiming() {
        currentGeneration++;
        lastKnownWebCurrentTimeSec = 0f;
        lastKnownWebDurationSec = 0f;
        lastKnownWebPaused = true;
        lastWebPlaybackProgressAt = 0L;
        lastConfirmedWebRemainingMs = -1L;
        stopAllMonitors();
    }

    public void stopAllMonitors() {
        monitorGeneration++; // Cancel presentation callbacks while allowing the final progress snapshot for this episode.
        progressHandler.removeCallbacksAndMessages(null);
        endHandler.removeCallbacksAndMessages(null);
    }

    public void release() {
        stopAllMonitors();
    }

    public long getWebProgressActiveIntervalMs() {
        return ultraStableWebViewMode ? WEB_PROGRESS_ACTIVE_INTERVAL_ULTRA_MS : WEB_PROGRESS_ACTIVE_INTERVAL_MS;
    }

    public long getWebProgressIdleIntervalMs() {
        return ultraStableWebViewMode ? WEB_PROGRESS_IDLE_INTERVAL_ULTRA_MS : WEB_PROGRESS_IDLE_INTERVAL_MS;
    }

    public long getWebOverlayProbeIntervalMs() {
        boolean nearThreshold = (lastKnownWebDurationSec > 0f && (lastKnownWebCurrentTimeSec / lastKnownWebDurationSec) >= PlaybackConstants.WATCHED_TRIGGER_PERCENTAGE)
                || (lastConfirmedWebRemainingMs > 0L && lastConfirmedWebRemainingMs <= 105_000L);
        return nearThreshold ? 250L : 500L;
    }

    public long getWebEndDetectorIntervalMs() {
        return ultraStableWebViewMode ? WEB_END_DETECTOR_INTERVAL_ULTRA_MS : WEB_END_DETECTOR_INTERVAL_MS;
    }

    public long getWebBootstrapVerifyIntervalMs() {
        return ultraStableWebViewMode ? WEB_BOOTSTRAP_VERIFY_INTERVAL_ULTRA_MS : WEB_BOOTSTRAP_VERIFY_INTERVAL_MS;
    }

    public long getPlayPauseSyncDelayMs() {
        return ultraStableWebViewMode ? WEB_PLAYPAUSE_SYNC_DELAY_ULTRA_MS : WEB_PLAYPAUSE_SYNC_DELAY_MS;
    }

    public long getProgressAutosaveIntervalMs() {
        return ultraStableWebViewMode ? WEB_PROGRESS_AUTOSAVE_INTERVAL_ULTRA_MS : WEB_PROGRESS_AUTOSAVE_INTERVAL_MS;
    }

    public float getEstimatedCurrentWebTimeSec() {
        if (lastKnownWebDurationSec <= 0f) return 0f;
        float elapsed = lastKnownWebPaused ? 0f : (System.currentTimeMillis() - lastWebPlaybackProgressAt) / 1000f;
        return Math.min(lastKnownWebDurationSec, lastKnownWebCurrentTimeSec + elapsed);
    }

    @Nullable
    public WebTimeSnapshot getEstimatedWebTimeSnapshot() {
        if (lastKnownWebDurationSec <= 0f) return null;
        long elapsedSinceLastProbe = lastKnownWebPaused ? 0L
                : System.currentTimeMillis() - lastWebPlaybackProgressAt;
        float estimatedCurrent = lastKnownWebCurrentTimeSec + (elapsedSinceLastProbe / 1000f);
        if (estimatedCurrent > lastKnownWebDurationSec) estimatedCurrent = lastKnownWebDurationSec;
        long currentMs = (long) (estimatedCurrent * 1000f);
        long durationMs = (long) (lastKnownWebDurationSec * 1000f);
        int progress = (int) (estimatedCurrent * 1000f / lastKnownWebDurationSec);
        return new WebTimeSnapshot(currentMs, durationMs, progress);
    }

    public void applyRealWebViewTiming(float currentSec, float durationSec, boolean paused, boolean updateOverlay) {
        lastKnownWebPaused = paused;
        if (durationSec > 0f && currentSec >= 0f) {
            lastKnownWebCurrentTimeSec = Math.min(currentSec, durationSec);
            lastKnownWebDurationSec = durationSec;
            lastWebPlaybackProgressAt = System.currentTimeMillis();
            lastConfirmedWebRemainingMs = Math.max(0L,
                    (long) ((durationSec - lastKnownWebCurrentTimeSec) * 1000f));
        }
        callback.onRealTimingUpdated(currentSec, durationSec, paused, updateOverlay);
    }

    public void applyWebTimingResult(@Nullable String result, boolean updateOverlay) {
        if (result == null || result.equals("null") || result.isEmpty()) return;
        try {
            String[] parts = result.replace("\"", "").split(",");
            if (parts.length < 2) return;
            float current = Float.parseFloat(parts[0]);
            float duration = Float.parseFloat(parts[1]);
            boolean paused = parts.length >= 3 && "1".equals(parts[2]);
            applyRealWebViewTiming(current, duration, paused, updateOverlay);
        } catch (Exception ignored) {}
    }

    public void startWebViewProgressMonitor(@Nullable WebView webView) {
        if (webView == null || webView.getVisibility() != View.VISIBLE) return;
        final WebView activeWebView = webView;
        final long generation = currentGeneration;
        final long monitor = monitorGeneration;
        progressHandler.removeCallbacksAndMessages(null);
        final Runnable[] progressChecker = {null};
        progressChecker[0] = () -> {
            if (generation != currentGeneration || monitor != monitorGeneration || callback.isActivityPaused() || callback.isSeeking() || activeWebView.getVisibility() != View.VISIBLE) {
                if (generation == currentGeneration && monitor == monitorGeneration && !callback.isActivityPaused()) {
                    progressHandler.postDelayed(progressChecker[0], getWebProgressIdleIntervalMs());
                }
                return;
            }
            final long jsToken = acquireWebJsSlot();
            if (jsToken == 0L) {
                long retryDelay = callback.isPlaying() ? getWebProgressActiveIntervalMs() : getWebProgressIdleIntervalMs();
                progressHandler.postDelayed(progressChecker[0], retryDelay);
                return;
            }
            try {
                if (activeWebView.getHandler() == null) {
                    webJsExecutionGate.release(jsToken);
                    progressHandler.removeCallbacksAndMessages(null);
                    return;
                }
                boolean traceVideo = Build.VERSION.SDK_INT >= 29 && Trace.isEnabled();
                activeWebView.evaluateJavascript(traceVideo
                                ? WebPlayerScriptProvider.SCRIPT_WEB_PROGRESS_MONITOR_TRACE
                                : WebPlayerScriptProvider.SCRIPT_WEB_PROGRESS_MONITOR,
                        result -> {
                            webJsExecutionGate.release(jsToken);
                            if (generation != currentGeneration || monitor != monitorGeneration || callback.isActivityPaused()) return;
                            if (result != null && !result.equals("null") && !result.isEmpty()) {
                                try {
                                    String clean = result.replace("\"", "");
                                    String[] parts = clean.split(",");
                                    if (parts.length >= 2) {
                                        float current = Float.parseFloat(parts[0]);
                                        float duration = Float.parseFloat(parts[1]);
                                        boolean paused = parts.length >= 3 && "1".equals(parts[2]);
                                        if (traceVideo && Build.VERSION.SDK_INT >= 29 && parts.length == 6) {
                                            Trace.setCounter("Episode.web.positionMs", (long) (current * 1000f));
                                            Trace.setCounter("Episode.web.bufferAheadMs", Long.parseLong(parts[3]));
                                            Trace.setCounter("Episode.web.readyState", Long.parseLong(parts[4]));
                                            Trace.setCounter("Episode.web.droppedFrames", Long.parseLong(parts[5]));
                                        }
                                        if (duration > 0 && current >= 0) {
                                            applyRealWebViewTiming(current, duration, paused, true);
                                            callback.onSaveDuration((long) (duration * 1000f));
                                        }
                                    }
                                } catch (Exception ignored) {}
                            }
                            long nextInterval = callback.isPlaying() ? getWebProgressActiveIntervalMs() : getWebProgressIdleIntervalMs();
                            progressHandler.postDelayed(progressChecker[0], nextInterval);
                        });
            } catch (Throwable t) {
                webJsExecutionGate.release(jsToken);
                Log.w(TAG, "WebView progress monitor stopped: " + t.getMessage());
                progressHandler.removeCallbacksAndMessages(null);
            }
        };
        progressHandler.postDelayed(progressChecker[0], 2500);
    }

    void onPlaybackEnded() {
        if (!callback.isAutoNextAtEndEnabled() || callback.isAutoNextTriggered()) return;
        if (Boolean.FALSE.equals(callback.getNextEpisodeAvailable())) {
            callback.onReturnToOriginAfterFinalEpisode();
        } else {
            callback.onTriggerAutoNext();
        }
    }

    public void startWebViewEndDetector(@Nullable WebView webView) {
        endHandler.removeCallbacksAndMessages(null);
        if (webView == null) return;
        final WebView activeWebView = webView;
        final long generation = currentGeneration;
        final long monitor = monitorGeneration;
        final Runnable[] checker = {null};
        checker[0] = () -> {
            if (generation != currentGeneration || monitor != monitorGeneration || callback.isActivityPaused() || callback.isActivityPaused() || activeWebView == null
                    || activeWebView.getVisibility() != View.VISIBLE
                    || callback.isAutoNextTriggered()) {
                if (generation == currentGeneration && monitor == monitorGeneration && !callback.isActivityPaused() && !callback.isAutoNextTriggered() && !callback.isActivityPaused()) {
                    endHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
                }
                return;
            }
            if (!callback.isPlaying()) {
                endHandler.postDelayed(checker[0], getWebProgressIdleIntervalMs());
                return;
            }
            final long jsToken = acquireWebJsSlot();
            if (jsToken == 0L) {
                endHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
                return;
            }
            try {
                activeWebView.evaluateJavascript(
                        WebPlayerScriptProvider.SCRIPT_WEB_END_DETECTOR,
                        result -> {
                            webJsExecutionGate.release(jsToken);
                            if (generation != currentGeneration || monitor != monitorGeneration || callback.isActivityPaused() || callback.isAutoNextTriggered() || result == null) return;
                            String clean = result.replace("\"", "");
                            String[] parts = clean.split(",");
                            String state = parts[0];

                            if (state.equals("retry") || state.equals("none")) {
                                endHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
                                return;
                            }

                            try {
                                float current = parts.length > 1 ? Float.parseFloat(parts[1]) : 0f;
                                float duration = parts.length > 2 ? Float.parseFloat(parts[2]) : 0f;
                                boolean paused = parts.length > 3 && "1".equals(parts[3]);
                                if (duration > 0f && current >= 0f) {
                                    applyRealWebViewTiming(current, duration, paused, true);
                                }
                            } catch (Exception ignored) {}

                            if ((state.equals("near") || state.equals("ended"))
                                    && !callback.isEpisodeMarkedWatched()) {
                                callback.onMarkEpisodeWatched();
                            }

                            if (state.equals("ended")) onPlaybackEnded();
                            if (generation == currentGeneration && monitor == monitorGeneration && !callback.isActivityPaused() && !callback.isAutoNextTriggered()) {
                                endHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
                            }
                        });
            } catch (Throwable t) {
                webJsExecutionGate.release(jsToken);
                if (generation == currentGeneration && monitor == monitorGeneration && !callback.isActivityPaused() && !callback.isAutoNextTriggered()) {
                    endHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
                }
            }
        };
        endHandler.postDelayed(checker[0], 500);
    }

    public void refreshWebViewTimeDisplay(@Nullable WebView webView) {
        if (webView == null || webView.getVisibility() != View.VISIBLE) return;
        final long jsToken = acquireWebJsSlot();
        if (jsToken == 0L) return;
        final WebView activeWebView = webView;
        final long generation = currentGeneration;
        final long monitor = monitorGeneration;
        activeWebView.evaluateJavascript(
                WebPlayerScriptProvider.SCRIPT_REFRESH_TIME_DISPLAY,
                result -> {
                    webJsExecutionGate.release(jsToken);
                    if (generation != currentGeneration || monitor != monitorGeneration || callback.isActivityPaused()) return;
                    applyWebTimingResult(result, false);
                });
    }

    public void forceWebAudioUnmuteOnce(@Nullable WebView webView) {
        if (webView == null || webView.getVisibility() != View.VISIBLE) return;
        final long jsToken = acquireWebJsSlot();
        if (jsToken == 0L) return;
        webView.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_FORCE_AUDIO_UNMUTE, value -> {
            webJsExecutionGate.release(jsToken);
            if (value != null && value.contains("1")) {
                audioUnlocked = true;
            }
        });
    }

    public long getGeneration() { return currentGeneration; }

    public void saveWebViewProgress(@Nullable WebView webView, @Nullable String episodeUrl) {
        if (webView == null || episodeUrl == null || episodeUrl.trim().isEmpty()) return;
        long now = System.currentTimeMillis();
        if ((now - lastWebProgressSaveAtMs) < WEB_PROGRESS_SAVE_MIN_INTERVAL_MS) return;
        final long jsToken = acquireWebJsSlot();
        if (jsToken == 0L) return;
        lastWebProgressSaveAtMs = now;
        final long generation = currentGeneration;
        webView.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_GET_VIDEO_PROGRESS_SNAPSHOT,
                value -> {
                    webJsExecutionGate.release(jsToken);
                    if (generation != currentGeneration) return;
                    try {
                        if (value != null && !"null".equals(value)) {
                            String clean = value.replace("\"", "");
                            String[] parts = clean.split(",");
                            long ms = parts.length > 0 ? Long.parseLong(parts[0]) : 0L;
                            boolean ended = parts.length > 2 && "1".equals(parts[2]);
                            if (ended && !callback.isEpisodeMarkedWatched()) {
                                callback.onMarkEpisodeWatched();
                            }
                            if (callback.shouldPersistProgress(ms)) {
                                callback.onSaveProgressMs(ms, episodeUrl);
                            }
                        }
                    } catch (Exception ignored) {}
                });
    }
}
