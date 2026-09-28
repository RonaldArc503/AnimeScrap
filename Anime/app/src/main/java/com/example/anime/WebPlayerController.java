package com.example.anime;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.Nullable;

import com.example.anime.activities.EpisodeDetailActivity;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class WebPlayerController {

    private static final String TAG = "WebPlayerController";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    private static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",
            "animeav1.com", "uns.bio", "upnshare.com", "byselapuix.com", "n1mwq.org", "jamesbornmain.com",
            "zilla-networks.com", "player.zilla-networks.com", "pixeldrain.com",
            "sfastwish.com", "streamwish.com", "wishembed.com", "strwish.com",
            "strwishs.com", "wishfast.top", "embedwish.com", "awish.pro",
            "voe.sx", "voe.to", "voe.la", "voe.pm", "voe.de",
            "vidhide.com", "vidhidepro.com", "vidhideplus.com",
            "filemoon.sx", "filemoon.to", "filemoon.in", "filemoon.link",
            "mixdrop.co", "mixdrop.to", "mixdrop.sx", "mixdrop.club",
            "mp4upload.com",
            "streamtape.com", "strtape.cloud", "strtpe.link", "tapecontent.net",
            "doodstream.com", "dood.watch", "dood.to", "dood.so", "ds2play.com",
            "mega.nz", "ok.ru",
            "jwpcdn.com", "jwplatform.com", "p.jwpcdn.com",
            "cdn.plyr.io", "cdnjs.cloudflare.com", "cdn.jsdelivr.net", "unpkg.com"
    ));

    private final WebView webViewPlayer;
    private final EpisodeDetailActivity activity;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private boolean pageLoadedSuccessfully = false;

    public WebPlayerController(EpisodeDetailActivity activity, WebView webView) {
        this.activity = activity;
        this.webViewPlayer = webView;
        setupWebView();
    }

    public boolean isPageLoadedSuccessfully() {
        return pageLoadedSuccessfully;
    }

    public void setPageLoadedSuccessfully(boolean loaded) {
        this.pageLoadedSuccessfully = loaded;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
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
        settings.setUserAgentString(USER_AGENT);
        webViewPlayer.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webViewPlayer.setScrollContainer(false);
        webViewPlayer.setHorizontalScrollBarEnabled(false);
        webViewPlayer.setVerticalScrollBarEnabled(false);

        webViewPlayer.addJavascriptInterface(new WebAppInterface(), "Android");
        webViewPlayer.setWebChromeClient(new CustomWebChromeClient());
        webViewPlayer.setWebViewClient(new CustomWebViewClient());
    }

    public void loadUrl(String embedUrl) {
        pageLoadedSuccessfully = false;
        webViewPlayer.setVisibility(View.VISIBLE);
        webViewPlayer.setInitialScale(0);
        webViewPlayer.loadUrl(embedUrl);
        activity.startTimeoutTimer();
    }

    public void injectJavaScriptToKillMessages() {
        String css =
                "video{object-fit:contain!important;max-width:100vw!important;max-height:100vh!important;transform:none!important;}" +
                        "html,body{overflow:hidden!important;}";

        String js = "(function(){" +
                "try{" +
                "window.confirm=function(){return true;};" +
                "window.alert=function(){};" +
                "window.prompt=function(){return '';};" +
                "window.open=function(){return null;};" +
                "var s=document.getElementById('kcs_v2');" +
                "if(!s){s=document.createElement('style');s.id='kcs_v2';" +
                "s.textContent='" + css.replace("'", "\\'") + "';" +
                "document.head.appendChild(s);}" +
                "}catch(e){console.log('kcs err:',e);}" +
                "})();";

        webViewPlayer.evaluateJavascript(js, null);
        mainHandler.postDelayed(() -> webViewPlayer.evaluateJavascript(js, null), 300);
        mainHandler.postDelayed(() -> webViewPlayer.evaluateJavascript(js, null), 800);
        mainHandler.postDelayed(() -> webViewPlayer.evaluateJavascript(js, null), 1500);
        mainHandler.postDelayed(() -> webViewPlayer.evaluateJavascript(js, null), 3000);
        mainHandler.postDelayed(() -> webViewPlayer.evaluateJavascript(js, null), 6000);
        mainHandler.postDelayed(() -> webViewPlayer.evaluateJavascript(js, null), 10000);
    }

    private boolean isDomainAllowed(String host) {
        if (host == null) return false;
        host = host.toLowerCase();
        if (ALLOWED_DOMAINS.contains(host)) return true;
        for (String a : ALLOWED_DOMAINS) if (host.endsWith("." + a)) return true;
        return false;
    }

    public void release() {
        webViewPlayer.loadUrl("about:blank");
        webViewPlayer.onPause();
        webViewPlayer.removeAllViews();
    }

    private class WebAppInterface {
        @JavascriptInterface
        public void onPlayStateChanged(boolean playing) {
            activity.runOnUiThread(() -> {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                if (activity.getBtnPlayPause() != null)
                    activity.getBtnPlayPause().setImageResource(playing ?
                            com.example.anime.R.drawable.ic_pause :
                            com.example.anime.R.drawable.ic_play_arrow);
            });
        }
    }

    private class CustomWebChromeClient extends WebChromeClient {
        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            activity.enterWebViewFullscreen(view, callback);
        }

        @Override
        public void onHideCustomView() {
            activity.exitWebViewFullscreen();
        }

        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog,
                                      boolean isUserGesture, android.os.Message resultMsg) {
            return false;
        }

        @Override
        public boolean onJsAlert(WebView view, String url, String message,
                                 android.webkit.JsResult result) {
            result.confirm();
            return true;
        }

        @Override
        public boolean onJsConfirm(WebView view, String url, String message,
                                   android.webkit.JsResult result) {
            result.confirm();
            return true;
        }

        @Override
        public boolean onJsPrompt(WebView view, String url, String message,
                                  String defaultValue, android.webkit.JsPromptResult result) {
            result.confirm();
            return true;
        }
    }

    private class CustomWebViewClient extends WebViewClient {
        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            view.evaluateJavascript(
                    "window.confirm=function(){return true;};" +
                            "window.alert=function(){};" +
                            "window.prompt=function(){return '';};" +
                            "window.open=function(){return null;};", null);
            super.onPageStarted(view, url, favicon);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            injectJavaScriptToKillMessages();
            pageLoadedSuccessfully = true;
            activity.cancelTimeout();
            activity.onServerLoadSuccess();
            activity.startWebViewEndDetector();
            activity.restoreVideoProgress();
        }

        @Override
        public void onReceivedError(WebView view, int errorCode,
                                    String description, String failingUrl) {
            super.onReceivedError(view, errorCode, description, failingUrl);
            if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                activity.onServerLoadFailed();
            }
        }

        // FIX: nunca bloquear blob:, data:, ni segmentos de video/HLS
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            String url = request.getUrl().toString();
            if (url.startsWith("blob:") || url.startsWith("data:")) return false;
            if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts")) return false;
            String host = request.getUrl().getHost();
            return host == null || !isDomainAllowed(host);
        }

        @Nullable
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            return super.shouldInterceptRequest(view, request);
        }
    }
}