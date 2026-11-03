package com.example.anime.player;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.models.Server;

import java.util.List;

/**
 * Configurador y gestor de bootstrap de reproducción en WebView (Fase 23).
 *
 * Responsabilidades:
 * - Configuración técnica de WebSettings (aceleración por hardware, mixed content, viewport, DOM storage, zoom disable).
 * - Enlace de JavascriptInterface ("Android") para sincronización de estado de reproducción.
 * - Implementación de WebChromeClient (supresión de fullscreen HTML5 a favor de controles nativos, diálogos JS).
 * - Implementación de WebViewClient (bloqueo de anuncios, estilos CSS, inyección JS, páginas caídas, reanudación y políticas de navegación).
 * - Bucle de verificación de bootstrap de reproducción web (ensureWebPlaybackStarts) y autoplay específico.
 */
public final class EpisodeWebViewSetupHelper {

    private static final String TAG = "EpisodeWebViewSetup";
    private static final long STARTUP_POLL_MS = 250L;
    private static final long STARTUP_WINDOW_MS = 12000L;

    public interface Callback {
        boolean isActivityFinishingOrDestroyed();
        boolean isWebViewValid(@NonNull WebView view);
        void onPlayStateChanged(boolean playing);
        void onCustomViewHidden();
        boolean isJKAnimeDirectUrl(@Nullable String url);
        void onServerLoadFailed();
        void onServerLoadSuccess();
        default void onWebVideoReady() { }
        default void onWebPlaybackUnconfirmed() { }
        boolean hasAnimeItem();
        long getSavedProgressMs();
        void showResumeFeedback(long savedMs);
        boolean isPageLoadedSuccessfully();
        void setPageLoadedSuccessfully(boolean loaded);
        @Nullable List<Server> getServerList();
        void simulateUserTapOnWebViewCenter(boolean oneShot);
        void dispatchCenterTap();
        boolean isFullscreenMode();
        void scheduleFullscreenReapply();
        boolean isCurrentServerMoonLike();
        boolean isCurrentServerVoeLike();
        @NonNull String getCurrentPlaybackHost();
        void setCurrentPlaybackHost(@NonNull String host);
        long getWebBootstrapGeneration();
        long incrementWebBootstrapGeneration();
        boolean isLatinoYTSource();
        boolean isJKAnimeNativePlayer();
        boolean isUltraStableWebViewMode();
        long getWebBootstrapVerifyIntervalMs();
        void cancelTimeout();
        void startWebViewProgressMonitor();
        void startWebViewEndDetector();
        void forceWebAutoplayLoop(@NonNull WebView view);
        void runOnUiThread(@NonNull Runnable r);
    }

    private final Callback callback;
    private final EpisodePlaybackState playbackState;
    private final EpisodePlaybackOrchestrator.Selection selection;
    private final WebJsExecutionGate webJsExecutionGate;
    private final EpisodePlayerScheduler mainHandler;
    private final java.util.function.LongSupplier clock;
    private boolean released;

    public EpisodeWebViewSetupHelper(@NonNull Callback callback, @NonNull WebJsExecutionGate webJsExecutionGate, EpisodePlaybackState playbackState, EpisodePlaybackOrchestrator.Selection selection) {
        this(callback, webJsExecutionGate, playbackState, selection, EpisodePlayerScheduler.mainThread(), android.os.SystemClock::uptimeMillis);
    }

    EpisodeWebViewSetupHelper(Callback callback, WebJsExecutionGate gate, EpisodePlaybackState state,
            EpisodePlaybackOrchestrator.Selection selection, EpisodePlayerScheduler scheduler, java.util.function.LongSupplier clock) {
        this.callback = callback;
        this.playbackState = state;
        this.selection = selection;
        this.webJsExecutionGate = gate;
        this.mainHandler = scheduler;
        this.clock = clock;
    }

    private long acquireWebJsSlot(boolean startup) {
        long minInterval = startup ? STARTUP_POLL_MS : callback.isUltraStableWebViewMode()
                ? EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_ULTRA_MS
                : EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_MS;
        return webJsExecutionGate.tryAcquireToken(minInterval);
    }

    @SuppressLint("SetJavaScriptEnabled")
    public void setupWebView(@NonNull WebView webViewPlayer, @NonNull String userAgent) {
        WebSettings settings = webViewPlayer.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString(userAgent);
        // Deshabilitar zoom y gestos de pinch para evitar cambio de dimensión del video
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        // Optimized WebView settings for smoother video playback
        settings.setDatabaseEnabled(true);
        settings.setEnableSmoothTransition(true);
        settings.setPluginState(WebSettings.PluginState.ON);
        webViewPlayer.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webViewPlayer.setScrollContainer(false);
        webViewPlayer.setHorizontalScrollBarEnabled(false);
        webViewPlayer.setVerticalScrollBarEnabled(false);

        webViewPlayer.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void onPlayStateChanged(boolean playing) {
                callback.runOnUiThread(() -> callback.onPlayStateChanged(playing));
            }
        }, "Android");

        webViewPlayer.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback chromeCallback) {
                Log.d(TAG, "Suppressed HTML5 onShowCustomView - using native fullscreen and custom controls");
                if (chromeCallback != null) {
                    try {
                        chromeCallback.onCustomViewHidden();
                    } catch (Exception ignored) {}
                }
            }

            @Override
            public void onHideCustomView() {
                callback.onCustomViewHidden();
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                return false;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                result.confirm();
                return true;
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                result.confirm();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView view, String url, String message, String defaultValue, android.webkit.JsPromptResult result) {
                result.confirm();
                return true;
            }

            @Override
            public boolean onJsBeforeUnload(WebView view, String url, String message, JsResult result) {
                result.confirm();
                return true;
            }

            @Nullable
            @Override
            public Bitmap getDefaultVideoPoster() {
                return null;
            }
        });

        webViewPlayer.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                callback.incrementWebBootstrapGeneration();
                playbackState.beginWebPlayback(callback.hasAnimeItem() ? callback.getSavedProgressMs() : 0L);
                EpisodeWebPolicyManager.injectAggressiveAdBlock(view, url);
                super.onPageStarted(view, url, favicon);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (released || !callback.isWebViewValid(view) || (url != null && !url.equals(view.getUrl()))) return;
                final long page = callback.incrementWebBootstrapGeneration();
                final long attempt = selection.getGeneration();
                if (!callback.isJKAnimeDirectUrl(url)) {
                    EpisodeWebPolicyManager.injectJavaScriptToKillMessages(view);
                } else {
                    EpisodeWebPolicyManager.injectJKAnimePopupBlockOnly(view);
                }
                EpisodeWebPolicyManager.injectAggressiveAdBlock(view, url);
                EpisodeWebPolicyManager.injectByseEmbedMode(view);
                EpisodeWebPolicyManager.injectServerSpecificStyles(view, url);
                view.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_VIEWPORT_AND_FULLSCREEN_PROTECTION, null);
                view.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_DETECT_DEAD_PAGE, r -> {
                    if (r != null && r.contains("dead")) {
                        if (!isCurrentPage(view, page, attempt)) return;
                        Log.w(TAG, "Server page content indicates dead/deleted file, switching server");
                        callback.runOnUiThread(callback::onServerLoadFailed);
                    }
                });
                if (callback.hasAnimeItem()) {
                    long savedMs = callback.getSavedProgressMs();
                    double savedTime = savedMs / 1000.0;
                    view.postDelayed(() -> {
                        if (!isCurrentPage(view, page, attempt) || playbackState.isUserPaused()) return;
                        if (savedMs > 0) {
                            view.evaluateJavascript(WebPlayerScriptProvider.buildResumeProgressScript(savedTime), null);
                            if (savedMs >= 5000) {
                                callback.showResumeFeedback(savedMs);
                            }
                        } else {
                            view.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_INITIAL_MUTE_AUTOPLAY, null);
                        }
                    }, savedMs > 0 ? 1500L : 0L);
                }
                callback.setPageLoadedSuccessfully(true);
                if (isCurrentPage(view, page, attempt) && !playbackState.isUserPaused()) callback.forceWebAutoplayLoop(view);
                ensureWebPlaybackStarts(view, page, attempt);
                if (callback.isFullscreenMode()) {
                    callback.scheduleFullscreenReapply();
                }
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                    if (callback.isCurrentServerMoonLike()) {
                        Log.w(TAG, "Ignored onReceivedError for Moon: " + failingUrl);
                        return;
                    }
                    if (playbackState.isUserPaused() || callback.isPageLoadedSuccessfully()) {
                        Log.w(TAG, "Ignored onReceivedError because playback is paused or already loaded: " + failingUrl);
                        return;
                    }
                    callback.onServerLoadFailed();
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                super.onReceivedHttpError(view, request, errorResponse);
                if (request != null && request.isForMainFrame()) {
                    int code = errorResponse != null ? errorResponse.getStatusCode() : 0;
                    if (code == 404 || code == 410) {
                        if (playbackState.isUserPaused() || callback.isPageLoadedSuccessfully()) {
                            Log.w(TAG, "Ignored onReceivedHttpError because playback is paused or already loaded: " + code);
                            return;
                        }
                        Log.w(TAG, "Main frame HTTP error " + code + " on " + request.getUrl());
                        callback.runOnUiThread(callback::onServerLoadFailed);
                    }
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return true;
                EpisodeWebPolicyManager.NavigationResult result =
                        EpisodeWebPolicyManager.evaluateNavigation(
                                request.getUrl(),
                                callback.getCurrentPlaybackHost(),
                                callback.isCurrentServerVoeLike());
                if (result.updatedPlaybackHost != null) {
                    callback.setCurrentPlaybackHost(result.updatedPlaybackHost);
                }
                return result.shouldOverride;
            }

            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request == null) return super.shouldInterceptRequest(view, request);
                WebResourceResponse blocked =
                        EpisodeWebPolicyManager.shouldInterceptRequest(
                                request.getUrl(),
                                callback.isCurrentServerMoonLike());
                if (blocked != null) {
                    return blocked;
                }
                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    public void ensureWebPlaybackStarts(@NonNull WebView view) {
        final long currentGen = callback.incrementWebBootstrapGeneration();
        ensureWebPlaybackStarts(view, currentGen, selection.getGeneration());
    }

    private void ensureWebPlaybackStarts(WebView view, long currentGen, long attempt) {
        final int pageServerIndex = selection.getCurrentServerIndex();
        final long startupDeadline = clock.getAsLong() + STARTUP_WINDOW_MS;
        final long[] lastAutoplayAt = {clock.getAsLong() - callback.getWebBootstrapVerifyIntervalMs()};
        final WebBootstrapBudget budget = new WebBootstrapBudget(
                callback.isLatinoYTSource() ? 4 : 14, clock.getAsLong());
        final boolean[] resolved = {false};
        final boolean[] revealed = {false};
        final Runnable[] verifier = {null};
        verifier[0] = () -> {
            if (resolved[0] || !isCurrentPage(view, currentGen, attempt)
                    || selection.getCurrentServerIndex() != pageServerIndex) return;
            if (callback.isActivityFinishingOrDestroyed() || !callback.isWebViewValid(view)
                    || pageServerIndex < 0 || playbackState.isPlaying()
                    || playbackState.isUserPaused() || playbackState.isActivityPaused()) return;
            if (!budget.canRetry(clock.getAsLong())) {
                resolved[0] = true;
                callback.onServerLoadFailed();
                return;
            }
            boolean startup = clock.getAsLong() < startupDeadline;
            final long nextDelay = startup ? STARTUP_POLL_MS : callback.getWebBootstrapVerifyIntervalMs();
            final long jsToken = acquireWebJsSlot(startup);
            if (jsToken == 0L) {
                mainHandler.postDelayed(verifier[0], nextDelay);
                return;
            }
            final boolean autoplayDue = clock.getAsLong() - lastAutoplayAt[0] >= callback.getWebBootstrapVerifyIntervalMs();
            // Fast startup reads are passive; autoplay retains its original cadence and budget.
            if (autoplayDue) {
                lastAutoplayAt[0] = clock.getAsLong();
                budget.evaluationSent();
            }
            try {
                view.evaluateJavascript(autoplayDue ? WebPlayerScriptProvider.SCRIPT_BOOTSTRAP_AUTOPLAY
                        : WebPlayerScriptProvider.SCRIPT_WEB_START_FRAME_PROBE, result -> {
                    webJsExecutionGate.release(jsToken);
                    if (resolved[0] || !isCurrentPage(view, currentGen, attempt)
                            || selection.getCurrentServerIndex() != pageServerIndex) return;
                    if (callback.isActivityFinishingOrDestroyed() || !callback.isWebViewValid(view)
                            || playbackState.isPlaying() || playbackState.isUserPaused()
                            || playbackState.isActivityPaused()) return;
                    String[] sample = (result == null ? "" : result.replace("\"", "").toLowerCase(java.util.Locale.ROOT)).split(",", 3);
                    String state = sample[0];
                    double current = Double.NaN;
                    try { if (sample.length > 1) current = Double.parseDouble(sample[1]); }
                    catch (NumberFormatException ignored) { }
                    boolean candidate = state.equals("playing");
                    playbackState.setWebPlaybackStarting(candidate || state.equals("seeking"));
                    if (!revealed[0] && candidate && sample.length > 2 && sample[2].equals("1")
                            && playbackState.isWebRestoreReady(current)) {
                        revealed[0] = true;
                        callback.onWebVideoReady();
                    }
                    if (playbackState.observeWebPlaybackStart(current, candidate, clock.getAsLong())) {
                        resolved[0] = true;
                        callback.cancelTimeout();
                        callback.onServerLoadSuccess();
                        callback.startWebViewProgressMonitor();
                        callback.startWebViewEndDetector();
                        return;
                    }
                    if (autoplayDue && state.equals("iframe-ready")) {
                        callback.cancelTimeout();
                        callback.onWebPlaybackUnconfirmed();
                    }
                    if (autoplayDue && !candidate && !state.equals("seeking")) callback.forceWebAutoplayLoop(view);
                    if (autoplayDue && (state.equals("iframe-ready") || (state.equals("ready-paused") && budget.attempts() >= 2))) {
                        callback.dispatchCenterTap();
                    }
                    if (autoplayDue && callback.isJKAnimeNativePlayer() && budget.attempts() <= 4) forceJKAnimeAutoplay(view);
                    if (budget.canRetry(clock.getAsLong())) {
                        mainHandler.postDelayed(verifier[0], nextDelay);
                    } else {
                        resolved[0] = true;
                        if (state.equals("iframe-ready") || state.equals("ready-paused")) {
                            // Cross-origin playback may be valid but unobservable. Keep it available for the user.
                            callback.cancelTimeout();
                            callback.onWebPlaybackUnconfirmed();
                            callback.startWebViewProgressMonitor();
                            callback.startWebViewEndDetector();
                        } else callback.onServerLoadFailed();
                    }
                });
            } catch (RuntimeException error) {
                webJsExecutionGate.release(jsToken);
                resolved[0] = true;
                callback.onServerLoadFailed();
            }
        };
        mainHandler.postDelayed(verifier[0], 600);
    }

    public void release() {
        released = true;
        callback.incrementWebBootstrapGeneration();
        mainHandler.clear();
    }

    public void forceJKAnimeAutoplay(@Nullable WebView view) {
        if (view == null || released || playbackState.isUserPaused() || playbackState.isActivityPaused()
                || playbackState.isWebPlaybackStarting()
                || !callback.isWebViewValid(view) || view.getVisibility() != View.VISIBLE) return;
        view.evaluateJavascript(
                WebPlayerScriptProvider.SCRIPT_JKANIME_AUTOPLAY,
                result -> Log.d(TAG, "forceJKAnimeAutoplay: " + result));
    }

    private boolean isCurrentPage(WebView view, long page, long attempt) {
        return !released && page == callback.getWebBootstrapGeneration() && attempt == selection.getGeneration()
                && !playbackState.isActivityPaused() && !callback.isActivityFinishingOrDestroyed()
                && callback.isWebViewValid(view) && view.getVisibility() == View.VISIBLE;
    }
}
