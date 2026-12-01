package com.example.anime.player;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import com.example.anime.R;
import com.example.anime.models.Server;

/**
 * Controlador desacoplado de pantalla completa, orientación y modo inmersivo:
 * - Conmutación entre modo Portrait (220dp) y Landscape (MATCH_PARENT).
 * - Aplicación de flags del sistema (IMMERSIVE_STICKY, HIDE_NAVIGATION, FLAG_FULLSCREEN).
 * - Inyección JS de pantalla completa para WebView y parche para servidores tipo Alpha.
 * - Soporte para vistas CustomView de WebChromeClient (HTML5 fullscreen fallback).
 * - Reaplicación diferida y debounced del layout de pantalla completa.
 * - Detección de servidores con comportamiento especial en pantalla completa.
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 13).
 */
public class EpisodeFullscreenController {

    private static final String TAG = "EpisodeFullscreen";

    public static final long FULLSCREEN_REAPPLY_DEBOUNCE_MS = 1800L;
    public static final long FULLSCREEN_REAPPLY_DEBOUNCE_ULTRA_MS = 2500L;

    public interface FullscreenCallback {
        boolean isControlsVisible();
        boolean isUltraStableWebViewMode();
        boolean isWebPlayerVisible();
        boolean isProblematicWebFullscreenServer();
        boolean isCurrentServerAlphaLike();
        void postWebAudioUnmute(long delayMs);
        boolean isActivityFinishingOrDestroyed();
        void onFullscreenChanged(boolean isFullscreen);
    }

    private final Activity activity;
    private final FullscreenCallback callback;
    private final WebJsExecutionGate webJsExecutionGate;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private boolean isFullscreenMode = false;
    private boolean autoEnterFullscreenPending = true;
    private boolean lastAppliedWebFullscreenState = false;
    private long lastFullscreenReapplyScheduledAtMs = 0L;

    @Nullable
    private View customView;
    @Nullable
    private WebChromeClient.CustomViewCallback customViewCallback;

    // Vistas vinculadas
    @Nullable private FrameLayout playerContainer;
    @Nullable private ImageView btnFullscreen;
    @Nullable private View toolbar;
    @Nullable private NestedScrollView scrollContent;
    @Nullable private View episodeDetails;
    private final View.OnLayoutChangeListener scrollLayoutListener = (view, left, top, right, bottom,
            oldLeft, oldTop, oldRight, oldBottom) -> {
        if (isFullscreenMode && bottom > top) setVideoHeight(bottom - top);
    };
    @Nullable private ImageButton btnPlayerBack;
    @Nullable private WebView webViewPlayer;
    @Nullable private PlayerView exoPlayerView;

    public EpisodeFullscreenController(@NonNull Activity activity, @NonNull FullscreenCallback callback, @NonNull WebJsExecutionGate webJsExecutionGate) {
        this.activity = activity;
        this.callback = callback;
        this.webJsExecutionGate = webJsExecutionGate;
    }

    private long acquireWebJsSlot() {
        long minInterval = callback.isUltraStableWebViewMode()
                ? EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_ULTRA_MS
                : EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_MS;
        return webJsExecutionGate.tryAcquireToken(minInterval);
    }

    public void bindViews(
            @Nullable FrameLayout playerContainer,
            @Nullable ImageView btnFullscreen,
            @Nullable View toolbar,
            @Nullable NestedScrollView scrollContent,
            @Nullable ImageButton btnPlayerBack,
            @Nullable WebView webViewPlayer,
            @Nullable PlayerView exoPlayerView) {
        this.playerContainer = playerContainer;
        this.btnFullscreen = btnFullscreen;
        this.toolbar = toolbar;
        if (this.scrollContent != scrollContent) {
            if (this.scrollContent != null) this.scrollContent.removeOnLayoutChangeListener(scrollLayoutListener);
            this.scrollContent = scrollContent;
            episodeDetails = scrollContent == null ? null : scrollContent.findViewById(R.id.episodeDetails);
            if (scrollContent != null) scrollContent.addOnLayoutChangeListener(scrollLayoutListener);
        }
        this.btnPlayerBack = btnPlayerBack;
        this.webViewPlayer = webViewPlayer;
        this.exoPlayerView = exoPlayerView;
    }

    @Nullable
    private View getToolbar() {
        if (toolbar == null && activity != null) {
            toolbar = activity.findViewById(R.id.toolbar);
        }
        return toolbar;
    }

    private void setActionBarVisibility(boolean visible) {
        if (activity instanceof AppCompatActivity) {
            ActionBar ab = ((AppCompatActivity) activity).getSupportActionBar();
            if (ab != null) {
                if (visible) {
                    ab.show();
                } else {
                    ab.hide();
                }
            }
        }
    }

    public boolean isFullscreen() {
        return isFullscreenMode;
    }

    public void setFullscreenMode(boolean fullscreen) {
        this.isFullscreenMode = fullscreen;
    }

    public boolean isAutoEnterFullscreenPending() {
        return autoEnterFullscreenPending;
    }

    public void setAutoEnterFullscreenPending(boolean pending) {
        this.autoEnterFullscreenPending = pending;
    }

    public void resetWebFullscreenState() {
        this.lastAppliedWebFullscreenState = false;
    }

    public static boolean isProblematicWebFullscreenServer(@Nullable Server s) {
        if (s == null) return false;
        try {
            String name = s.getNombre() == null ? "" : s.getNombre().toLowerCase();
            String url = s.getEmbedUrl() == null ? "" : s.getEmbedUrl().toLowerCase();
            return name.contains("alpha") || name.contains("moon") || name.contains("streamwish")
                    || url.contains("burstcloud") || url.contains("filemoon") || url.contains("f75s")
                    || url.contains("streamwish") || url.contains("latinoyt.com/new/play/");
        } catch (Exception ignored) {
            return false;
        }
    }

    public static boolean isCurrentServerAlphaLike(@Nullable Server s) {
        if (s == null) return false;
        try {
            String name = s.getNombre() == null ? "" : s.getNombre().toLowerCase();
            String url = s.getEmbedUrl() == null ? "" : s.getEmbedUrl().toLowerCase();
            return name.contains("alpha") || url.contains("latinoyt.com/new/play/") || url.contains("burstcloud");
        } catch (Exception ignored) {
            return false;
        }
    }

    public void enterFullscreenOnEpisodeOpen() {
        isFullscreenMode = true;
        applyFullscreenLayout();
        applyWebViewFullscreenStyles(true);
        updateFullscreenButtonIcon();
        callback.onFullscreenChanged(true);
    }

    public void toggleFullscreen() {
        if (activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            enterFullscreen();
        } else {
            exitFullscreen();
        }
    }

    public void enterFullscreen() {
        isFullscreenMode = true;
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        applyFullscreenLayout();
        applyWebViewFullscreenStyles(true);
        triggerWebVideoFullscreenIfPossible();
        if (callback.isWebPlayerVisible()) {
            callback.postWebAudioUnmute(450);
            callback.postWebAudioUnmute(1200);
        }
        updateFullscreenButtonIcon();
        callback.onFullscreenChanged(true);
    }

    public void exitFullscreen() {
        isFullscreenMode = false;
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        View tb = getToolbar();
        if (tb != null) tb.setVisibility(View.VISIBLE);
        setActionBarVisibility(true);
        setFullscreenVideoLayout(false);
        applyWebViewFullscreenStyles(false);
        if (btnPlayerBack != null && callback.isControlsVisible()) {
            btnPlayerBack.setVisibility(View.VISIBLE);
        }
        updateFullscreenButtonIcon();
        callback.onFullscreenChanged(false);
    }

    public void updateFullscreenButtonIcon() {
        if (btnFullscreen == null) return;
        btnFullscreen.setImageResource(isFullscreenMode ? R.drawable.ic_close_fullscreen : R.drawable.ic_full);
    }

    public void triggerWebVideoFullscreenIfPossible() {
        if (!isFullscreenMode || !callback.isWebPlayerVisible()) return;
        applyWebViewFullscreenStyles(true);
    }

    public void applyWebViewFullscreenStyles(boolean fullscreen) {
        if (webViewPlayer == null) return;
        if (fullscreen) {
            if (!isFullscreenMode || !callback.isWebPlayerVisible()) return;
            if (!callback.isProblematicWebFullscreenServer()) return;
            if (lastAppliedWebFullscreenState) return;
        } else if (!lastAppliedWebFullscreenState) {
            return;
        }

        final long jsToken = acquireWebJsSlot();

        if (jsToken == 0L) return;

        String js = fullscreen ? WebPlayerScriptProvider.SCRIPT_FULLSCREEN_ENTER : WebPlayerScriptProvider.SCRIPT_FULLSCREEN_EXIT;
        final boolean finalFullscreen = fullscreen;
        webViewPlayer.evaluateJavascript(js, value -> {
            lastAppliedWebFullscreenState = finalFullscreen;
            webJsExecutionGate.release(jsToken);
        });
    }

    public void applyFullscreenLayout() {
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        activity.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        View tb = getToolbar();
        if (tb != null) tb.setVisibility(View.GONE);
        setActionBarVisibility(false);
        setFullscreenVideoLayout(true);
        if (btnPlayerBack != null && callback.isControlsVisible()) {
            btnPlayerBack.setVisibility(View.VISIBLE);
        }
    }

    private void setFullscreenVideoLayout(boolean fullscreen) {
        if (episodeDetails != null) {
            boolean entering = fullscreen && episodeDetails.getVisibility() == View.VISIBLE;
            episodeDetails.setVisibility(fullscreen ? View.GONE : View.VISIBLE);
            if (entering && scrollContent != null) scrollContent.scrollTo(0, 0);
        }
        if (scrollContent != null) scrollContent.setVisibility(customView == null ? View.VISIBLE : View.GONE);
        int viewportHeight = scrollContent == null ? 0 : scrollContent.getHeight();
        setVideoHeight(fullscreen
                ? (viewportHeight > 0 ? viewportHeight : ViewGroup.LayoutParams.MATCH_PARENT)
                : dpToPx(220));
    }

    private void setVideoHeight(int height) {
        if (playerContainer == null) return;
        ViewGroup.LayoutParams params = playerContainer.getLayoutParams();
        if (params != null && params.height != height) {
            params.height = height;
            playerContainer.setLayoutParams(params);
        }
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    public void scheduleFullscreenReapply() {
        if (!isFullscreenMode) return;
        long now = System.currentTimeMillis();
        long debounce = callback.isUltraStableWebViewMode() ? FULLSCREEN_REAPPLY_DEBOUNCE_ULTRA_MS : FULLSCREEN_REAPPLY_DEBOUNCE_MS;
        if ((now - lastFullscreenReapplyScheduledAtMs) < debounce) return;
        lastFullscreenReapplyScheduledAtMs = now;
        mainHandler.post(() -> {
            if (!isFullscreenMode || callback.isActivityFinishingOrDestroyed()) return;
            applyFullscreenLayout();
            forcePlayerSurfacesToFullscreen();
            if (exoPlayerView != null && exoPlayerView.getVisibility() == View.VISIBLE) {
                exoPlayerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
                exoPlayerView.requestLayout();
            }
            if (webViewPlayer != null && callback.isWebPlayerVisible()) {
                applyWebViewFullscreenStyles(true);
                triggerWebVideoFullscreenIfPossible();
                if (callback.isCurrentServerAlphaLike()) {
                    applyAlphaFullscreenHack();
                }
            }
        });
    }

    public void forcePlayerSurfacesToFullscreen() {
        if (playerContainer == null) return;
        if (webViewPlayer != null) {
            ViewGroup.LayoutParams wlp = webViewPlayer.getLayoutParams();
            if (wlp != null) {
                wlp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                wlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                webViewPlayer.setLayoutParams(wlp);
            }
            webViewPlayer.requestLayout();
        }
        if (exoPlayerView != null) {
            ViewGroup.LayoutParams elp = exoPlayerView.getLayoutParams();
            if (elp != null) {
                elp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                elp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                exoPlayerView.setLayoutParams(elp);
            }
            exoPlayerView.requestLayout();
        }
    }

    public void applyAlphaFullscreenHack() {
        if (!isFullscreenMode || webViewPlayer == null || !callback.isWebPlayerVisible()) return;
        if (!callback.isCurrentServerAlphaLike()) return;
        final long jsToken = acquireWebJsSlot();
        if (jsToken == 0L) return;
        String js = WebPlayerScriptProvider.SCRIPT_ALPHA_FULLSCREEN_FIX;
        webViewPlayer.evaluateJavascript(js, value -> webJsExecutionGate.release(jsToken));
    }

    public void maybeAutoEnterFullscreen() {
        if (!autoEnterFullscreenPending) return;
        autoEnterFullscreenPending = false;
        if (isFullscreenMode || activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            isFullscreenMode = true;
            applyFullscreenLayout();
            applyWebViewFullscreenStyles(true);
            triggerWebVideoFullscreenIfPossible();
            updateFullscreenButtonIcon();
            callback.onFullscreenChanged(true);
            return;
        }
        mainHandler.post(() -> {
            if (callback.isActivityFinishingOrDestroyed()) return;
            toggleFullscreen();
        });
    }

    public boolean handleBackPressedCustomView() {
        if (customView != null) {
            if (customViewCallback != null) {
                try {
                    customViewCallback.onCustomViewHidden();
                } catch (Exception ignored) {}
            }
            ((FrameLayout) activity.getWindow().getDecorView()).removeView(customView);
            customView = null;
            customViewCallback = null;
            if (webViewPlayer != null) webViewPlayer.setVisibility(View.VISIBLE);
            restoreAfterCustomView();
            return true;
        }
        return false;
    }

    public void handleOnHideCustomView() {
        if (customViewCallback != null) {
            try {
                customViewCallback.onCustomViewHidden();
            } catch (Exception ignored) {}
            customViewCallback = null;
        }
    }

    public void enterWebViewFullscreen(View view, WebChromeClient.CustomViewCallback callback) {
        if (customView != null) {
            try {
                callback.onCustomViewHidden();
            } catch (Exception ignored) {}
            return;
        }
        this.customView = view;
        this.customViewCallback = callback;
        View tb = getToolbar();
        if (tb != null) tb.setVisibility(View.GONE);
        setActionBarVisibility(false);
        if (scrollContent != null) scrollContent.setVisibility(View.GONE);
        FrameLayout dv = (FrameLayout) activity.getWindow().getDecorView();
        dv.addView(customView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (webViewPlayer != null) webViewPlayer.setVisibility(View.GONE);
    }

    public void exitWebViewFullscreen() {
        if (customView == null) return;
        ((FrameLayout) activity.getWindow().getDecorView()).removeView(customView);
        customView = null;
        if (customViewCallback != null) {
            try {
                customViewCallback.onCustomViewHidden();
            } catch (Exception ignored) {}
            customViewCallback = null;
        }
        restoreAfterCustomView();
        if (webViewPlayer != null) webViewPlayer.setVisibility(View.VISIBLE);
    }

    private void restoreAfterCustomView() {
        View tb = getToolbar();
        if (tb != null) tb.setVisibility(isFullscreenMode ? View.GONE : View.VISIBLE);
        setActionBarVisibility(!isFullscreenMode);
        setFullscreenVideoLayout(isFullscreenMode);
    }

    public void handleConfigurationChanged(Configuration newConfig) {
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            isFullscreenMode = true;
            applyFullscreenLayout();
            applyWebViewFullscreenStyles(true);
            updateFullscreenButtonIcon();
            callback.onFullscreenChanged(true);
        } else if (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
            isFullscreenMode = false;
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            View tb = getToolbar();
            if (tb != null) tb.setVisibility(View.VISIBLE);
            setActionBarVisibility(true);
            setFullscreenVideoLayout(false);
            applyWebViewFullscreenStyles(false);
            if (btnPlayerBack != null && callback.isControlsVisible()) {
                btnPlayerBack.setVisibility(View.VISIBLE);
            }
            updateFullscreenButtonIcon();
            callback.onFullscreenChanged(false);
        }
    }

    private int dpToPx(int dp) {
        return (int) (dp * activity.getResources().getDisplayMetrics().density);
    }

    public void release() {
        if (scrollContent != null) scrollContent.removeOnLayoutChangeListener(scrollLayoutListener);
        mainHandler.removeCallbacksAndMessages(null);
        if (customView != null) {
            exitWebViewFullscreen();
        }
    }
}
