package com.example.anime.player;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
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

    public interface Callback {
        boolean isActivityFinishingOrDestroyed();
        boolean isWebViewValid(@NonNull WebView view);
        void onPlayStateChanged(boolean playing);
        void onCustomViewHidden();
        boolean isJKAnimeDirectUrl(@Nullable String url);
        void onServerLoadFailed();
        void onServerLoadSuccess();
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
    private final Handler mainHandler;

    public EpisodeWebViewSetupHelper(@NonNull Callback callback, @NonNull WebJsExecutionGate webJsExecutionGate, EpisodePlaybackState playbackState, EpisodePlaybackOrchestrator.Selection selection) {
        this.callback = callback;
        this.playbackState = playbackState;
        this.selection = selection;
        this.webJsExecutionGate = webJsExecutionGate;
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    private boolean tryAcquireWebJsSlot() {
        long minInterval = callback.isUltraStableWebViewMode()
                ? EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_ULTRA_MS
                : EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_MS;
        return webJsExecutionGate.tryAcquire(System.currentTimeMillis(), minInterval);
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
                EpisodeWebPolicyManager.injectAggressiveAdBlock(view, url);
                super.onPageStarted(view, url, favicon);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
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
                        Log.w(TAG, "Server page content indicates dead/deleted file, switching server");
                        callback.runOnUiThread(callback::onServerLoadFailed);
                    }
                });
                if (callback.hasAnimeItem()) {
                    long savedMs = callback.getSavedProgressMs();
                    double savedTime = savedMs / 1000.0;
                    view.postDelayed(() -> {
                        if (savedMs > 0) {
                            view.evaluateJavascript(WebPlayerScriptProvider.buildResumeProgressScript(savedTime), null);
                            if (savedMs >= 5000) {
                                callback.showResumeFeedback(savedMs);
                            }
                        } else {
                            view.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_INITIAL_MUTE_AUTOPLAY, null);
                        }
                    }, 1500);
                }
                callback.setPageLoadedSuccessfully(true);
                callback.forceWebAutoplayLoop(view);
                ensureWebPlaybackStarts(view);
                final int pageLoadServerIndex = selection.getCurrentServerIndex();
                mainHandler.postDelayed(() -> {
                    List<Server> servers = callback.getServerList();
                    if (!playbackState.isPlaying()
                            && selection.getCurrentServerIndex() == pageLoadServerIndex
                            && pageLoadServerIndex >= 0
                            && servers != null
                            && pageLoadServerIndex < servers.size()) {
                        view.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_CHECK_PLAYING_OR_PAUSED, r -> {
                            if (!playbackState.isPlaying() && selection.getCurrentServerIndex() == pageLoadServerIndex) {
                                String clean = r == null ? "" : r.replace("\"", "").toLowerCase();
                                if ("paused".equals(clean) || "no-video".equals(clean)) {
                                    callback.forceWebAutoplayLoop(view);
                                    if (!playbackState.isPlaying()) {
                                        callback.simulateUserTapOnWebViewCenter(false);
                                    }
                                } else if ("playing".equals(clean)) {
                                    Log.d(TAG, "Page loaded and playing: " + clean + ", completing load");
                                    callback.onServerLoadSuccess();
                                }
                            }
                        });
                    }
                }, 4500);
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
        final int pageServerIndex = selection.getCurrentServerIndex();
        final int[] attempts = {0};
        final int maxAttempts = callback.isLatinoYTSource() ? 4 : 14;
        final Runnable[] verifier = {null};
        verifier[0] = () -> {
            if (currentGen != callback.getWebBootstrapGeneration() || selection.getCurrentServerIndex() != pageServerIndex) return;
            if (callback.isActivityFinishingOrDestroyed() || !callback.isWebViewValid(view) || selection.getCurrentServerIndex() < 0 || playbackState.isPlaying()) return;
            attempts[0]++;
            List<Server> servers = callback.getServerList();
            final Server activeServer = (pageServerIndex >= 0 && servers != null && pageServerIndex < servers.size()) ? servers.get(pageServerIndex) : null;
            final String activeName = activeServer != null && activeServer.getNombre() != null ? activeServer.getNombre().toLowerCase() : "";
            final String activeUrl = activeServer != null && activeServer.getEmbedUrl() != null ? activeServer.getEmbedUrl().toLowerCase() : "";
            final boolean isMoonServer = activeName.contains("moon") || activeName.contains("descargar") || activeUrl.contains("filemoon") || activeUrl.contains("moonplayer");
            final boolean isJKNative = callback.isJKAnimeNativePlayer() || (activeUrl.contains("jkdesu") || activeUrl.contains("jkdesa") || activeUrl.contains("jkplayers") || activeUrl.contains("playmudos"));
            final boolean isByse = activeName.contains("byse") || activeUrl.contains("byse");

            if (!tryAcquireWebJsSlot()) {
                if (attempts[0] < maxAttempts) {
                    mainHandler.postDelayed(verifier[0], callback.getWebBootstrapVerifyIntervalMs());
                }
                return;
            }

            view.evaluateJavascript(
                    WebPlayerScriptProvider.SCRIPT_BOOTSTRAP_AUTOPLAY,
                    result -> {
                        webJsExecutionGate.release();
                        if (currentGen != callback.getWebBootstrapGeneration() || selection.getCurrentServerIndex() != pageServerIndex) return;
                        if (callback.isActivityFinishingOrDestroyed() || !callback.isWebViewValid(view) || selection.getCurrentServerIndex() < 0 || playbackState.isPlaying()) return;
                        String state = (result == null ? "" : result.replace("\"", "")).toLowerCase();
                        boolean playable;
                        if (isJKNative) {
                            playable = state.equals("playing") || (state.equals("ready-paused") && attempts[0] >= 3);
                        } else if (isMoonServer) {
                            playable = state.equals("playing");
                        } else {
                            playable = state.equals("playing") || (state.equals("ready-paused") && attempts[0] >= 5);
                        }

                        if (playable) {
                            callback.cancelTimeout();
                            callback.onServerLoadSuccess();
                            callback.startWebViewProgressMonitor();
                            callback.startWebViewEndDetector();
                            return;
                        }
                        if (state.equals("ready-paused") || state.equals("iframe-ready") || state.equals("loading") || state.equals("no-video") || state.equals("no-src")) {
                            callback.forceWebAutoplayLoop(view);
                            if (isByse || state.equals("iframe-ready") || (state.equals("ready-paused") && attempts[0] >= 2)) {
                                callback.dispatchCenterTap();
                            }
                        }
                        if (isJKNative && attempts[0] <= 4) {
                            forceJKAnimeAutoplay(view);
                        }
                        if (attempts[0] < maxAttempts) {
                            mainHandler.postDelayed(verifier[0], callback.getWebBootstrapVerifyIntervalMs());
                        } else if (!playbackState.isPlaying()) {
                            if (state.equals("iframe-ready") || state.equals("ready-paused")) {
                                Log.d(TAG, "Iframe/ready-paused after max attempts, assuming cross-origin or ready playback: " + state);
                                callback.onServerLoadSuccess();
                                callback.startWebViewProgressMonitor();
                                callback.startWebViewEndDetector();
                            } else {
                                Log.w(TAG, "Web playback bootstrap timed out without playing (state: " + state + ")");
                                callback.onServerLoadFailed();
                            }
                        }
                    });
        };
        mainHandler.postDelayed(verifier[0], 600);
    }

    public void forceJKAnimeAutoplay(@Nullable WebView view) {
        if (view == null) return;
        view.evaluateJavascript(
                WebPlayerScriptProvider.SCRIPT_JKANIME_AUTOPLAY,
                result -> Log.d(TAG, "forceJKAnimeAutoplay: " + result));
    }
}
