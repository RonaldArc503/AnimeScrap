package com.example.anime.player;

import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Controlador desacoplado para la sonda de reproducción y watchdog de inicio en WebView:
 * - Sondeo periódico con SCRIPT_WEB_PLAYBACK_PROBE.
 * - Disparo determinista de toques centrales (dispatchCenterTap) y bucle de kick autoplay (forceWebAutoplayLoop).
 * - Detección de arranque en servidores tipo Moon/Streamwish y timeout de reproducción.
 * - Coordinación de slots JS y temporizadores adaptativos.
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 14).
 */
public class WebPlaybackProbeController {

    private static final String TAG = "WebPlaybackProbe";

    public static final long WEB_PROBE_INTERVAL_MS = 1800L;
    public static final long WEB_PROBE_INTERVAL_ULTRA_MS = 2400L;

    public interface ProbeCallback {
        boolean isPlaying();
        boolean isUserPaused();
        boolean isActivityPaused();
        boolean isWebPlaybackStarting();
        void onPlaybackCandidate(boolean starting);
        boolean observePlaybackStart(double seconds, boolean candidate, long nowMs);
        boolean isLastKnownWebPaused();
        boolean isUltraStableWebViewMode();
        float getLastKnownWebCurrentTimeSec();
        long getLastWebPlaybackProgressAt();
        void onWebPlaybackProgress(float currentSec, long progressAtMs);
        boolean isCurrentServerMoonLike();
        long getCurrentServerStartedAtMs();
        @Nullable String getCurrentPlaybackHost();
        void onPlaybackStarted();
        void onPlaybackStallTimeout();
    }

    private final EpisodePlayerScheduler handler;
    private final java.util.function.LongSupplier clock;
    private final ProbeCallback callback;
    private final WebJsExecutionGate webJsExecutionGate;
    private Runnable probeRunnable;
    private long generation;
    private boolean released;

    private boolean autoplayGestureSent = false;
    private int autoplayKickCount = 0;
    private long lastAutoplayKickAtMs = 0L;

    public WebPlaybackProbeController(@NonNull ProbeCallback callback, @NonNull WebJsExecutionGate webJsExecutionGate) {
        this(callback, webJsExecutionGate, EpisodePlayerScheduler.mainThread(), android.os.SystemClock::uptimeMillis);
    }

    WebPlaybackProbeController(ProbeCallback callback, WebJsExecutionGate gate,
            EpisodePlayerScheduler scheduler, java.util.function.LongSupplier clock) {
        this.callback = callback;
        this.webJsExecutionGate = gate;
        this.handler = scheduler;
        this.clock = clock;
    }

    private long acquireWebJsSlot() {
        long minInterval = callback.isUltraStableWebViewMode()
                ? EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_ULTRA_MS
                : EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_MS;
        return webJsExecutionGate.tryAcquireToken(minInterval);
    }

    public long getWebProbeIntervalMs() {
        return callback.isUltraStableWebViewMode() ? WEB_PROBE_INTERVAL_ULTRA_MS : WEB_PROBE_INTERVAL_MS;
    }

    public void resetAutoplayState() {
        autoplayGestureSent = false;
        autoplayKickCount = 0;
        lastAutoplayKickAtMs = 0L;
    }

    public void setAutoplayGestureSent(boolean sent) {
        this.autoplayGestureSent = sent;
    }

    public boolean isAutoplayGestureSent() {
        return autoplayGestureSent;
    }

    public void cancelProbe() {
        generation++;
        handler.clear();
        probeRunnable = null;
    }

    public void startProbe(@Nullable WebView webViewPlayer) {
        cancelProbe();
        if (webViewPlayer == null || released) return;
        final long attempt = generation;

        probeRunnable = new Runnable() {
            @Override
            public void run() {
                if (!canObserve(webViewPlayer) || attempt != generation || callback.isPlaying()) {
                    return;
                }
                if (webViewPlayer.getHandler() == null) {
                    return;
                }
                final long jsToken = acquireWebJsSlot();
                if (jsToken == 0L) {
                    handler.postDelayed(this, getWebProbeIntervalMs());
                    return;
                }

                try {
                    webViewPlayer.evaluateJavascript(
                            WebPlayerScriptProvider.SCRIPT_WEB_PLAYBACK_PROBE,
                            result -> {
                                webJsExecutionGate.release(jsToken);
                                if (attempt != generation || !canObserve(webViewPlayer) || callback.isPlaying()) return;

                                String clean = result == null ? "" : result.replace("\"", "");
                                String[] p = clean.split(",");
                                String kind = p.length > 0 ? p[0] : "none";
                                float current = 0f;
                                int ready = 0;
                                boolean playing = false;
                                boolean seeking = false;
                                try {
                                    if (p.length > 1) current = Float.parseFloat(p[1]);
                                    if (p.length > 2) ready = Integer.parseInt(p[2]);
                                    if (p.length > 3) playing = "1".equals(p[3]);
                                    if (p.length > 4) seeking = "1".equals(p[4]);
                                } catch (Exception ignored) {}

                                boolean candidate = "video".equals(kind) && playing && ready >= 2;
                                callback.onPlaybackCandidate(candidate || seeking);
                                boolean advancing = callback.observePlaybackStart(current, candidate,
                                        clock.getAsLong());
                                if (advancing && current > callback.getLastKnownWebCurrentTimeSec() + 0.1f) {
                                    callback.onWebPlaybackProgress(current, System.currentTimeMillis());
                                }

                                if (advancing) {
                                    callback.onPlaybackStarted();
                                    return;
                                }

                                if (callback.isCurrentServerMoonLike()) {
                                    if (!callback.isLastKnownWebPaused() && !callback.isUserPaused()) {
                                        long now = System.currentTimeMillis();
                                        long startedAt = callback.getCurrentServerStartedAtMs();
                                        long progressAt = callback.getLastWebPlaybackProgressAt();
                                        if (now - startedAt > 18000 && progressAt == 0L) {
                                            callback.onPlaybackStallTimeout();
                                            return;
                                        }
                                        if (progressAt > 0L && (now - progressAt) > 12000) {
                                            callback.onPlaybackStallTimeout();
                                            return;
                                        }
                                    }
                                }

                                if ("video".equals(kind) && ready >= 2 && !playing) {
                                    forceWebAutoplayLoop(webViewPlayer);
                                }
                                if ("iframe".equals(kind)) {
                                    forceWebAutoplayLoop(webViewPlayer);
                                }
                                if (attempt == generation) handler.postDelayed(this, getWebProbeIntervalMs());
                            });
                } catch (Throwable t) {
                    webJsExecutionGate.release(jsToken);
                    if (attempt == generation && canObserve(webViewPlayer))
                        handler.postDelayed(this, getWebProbeIntervalMs());
                }
            }
        };

        handler.postDelayed(probeRunnable, getWebProbeIntervalMs());
    }

    public void dispatchCenterTap(@Nullable WebView webViewPlayer) {
        if (!canAutoplay(webViewPlayer)) return;
        try {
            long downTime = android.os.SystemClock.uptimeMillis();
            float w = webViewPlayer.getWidth();
            float h = webViewPlayer.getHeight();
            if (w <= 0 || h <= 0) {
                android.util.DisplayMetrics dm = webViewPlayer.getContext().getResources().getDisplayMetrics();
                w = dm.widthPixels;
                h = dm.heightPixels * 0.35f;
            }
            float x = w / 2f;
            float y = h / 2f;
            MotionEvent down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0);
            MotionEvent up = MotionEvent.obtain(downTime, downTime + 60, MotionEvent.ACTION_UP, x, y, 0);
            webViewPlayer.onTouchEvent(down);
            webViewPlayer.onTouchEvent(up);
            down.recycle();
            up.recycle();
        } catch (Throwable t) {
            Log.w(TAG, "dispatchCenterTap failed: " + t.getMessage());
        }
    }

    public void simulateUserTapOnWebViewCenter(@Nullable WebView webViewPlayer, boolean oneShot) {
        if (!canAutoplay(webViewPlayer)) return;
        if (callback.isPlaying()) return;
        if (oneShot && autoplayGestureSent) return;
        if (oneShot) autoplayGestureSent = true;

        dispatchCenterTap(webViewPlayer);

        String host = callback.getCurrentPlaybackHost();
        String hostLower = host == null ? "" : host.toLowerCase();
        if (hostLower.contains("byse") || hostLower.contains("uns.bio") || hostLower.contains("upnshare")) {
            final long attempt = generation;
            handler.postDelayed(() -> {
                if (attempt == generation && !callback.isPlaying() && canAutoplay(webViewPlayer)) {
                    dispatchCenterTap(webViewPlayer);
                }
            }, 350);
        }
    }

    public void forceWebAutoplayLoop(@Nullable WebView view) {
        if (!canAutoplay(view) || callback.isPlaying()) return;
        long now = clock.getAsLong();
        if (now - lastAutoplayKickAtMs < 1200) return;
        lastAutoplayKickAtMs = now;
        view.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_WEB_AUTOPLAY_LOOP, null);
        if (autoplayKickCount < 3 && !callback.isPlaying()) {
            autoplayKickCount++;
            simulateUserTapOnWebViewCenter(view, false);
        }
    }

    public void release() {
        released = true;
        cancelProbe();
    }

    private boolean canAutoplay(@Nullable WebView view) {
        return canObserve(view) && !callback.isWebPlaybackStarting();
    }

    private boolean canObserve(@Nullable WebView view) {
        return !released && view != null && view.getVisibility() == View.VISIBLE
                && !callback.isUserPaused() && !callback.isActivityPaused();
    }
}
