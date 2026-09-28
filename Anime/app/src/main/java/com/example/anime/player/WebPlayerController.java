package com.example.anime.player;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.R;
import com.example.anime.models.AnimeItem;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Manages all WebView-related functionality for video playback.
 * Handles: setupWebView, injectJavaScriptToKillMessages, playWithWebView, startWebViewProgressMonitor, startWebViewEndDetector
 */
public class WebPlayerController {
    private static final String TAG = "WebPlayerController";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    // Magic number replacements
    private static final int JS_CLEANUP_INTERVAL = 500;
    private static final int INITIAL_INJECTION_DELAY_1 = 300;
    private static final int INITIAL_INJECTION_DELAY_2 = 800;
    private static final int INITIAL_INJECTION_DELAY_3 = 1500;
    private static final int INITIAL_INJECTION_DELAY_4 = 3000;
    private static final int INITIAL_INJECTION_DELAY_5 = 6000;
    private static final int INITIAL_INJECTION_DELAY_6 = 10000;
    private static final int JS_CLEANUP_ITERATIONS = 40;
    private static final int PROGRESS_MONITOR_INTERVAL = 500;
    private static final int PROGRESS_MONITOR_INITIAL_DELAY = 1000;
    private static final int WEBVIEW_END_DETECTOR_DELAY = 10000;
    private static final int REINJECTION_DELAY = 2000;
    private static final int RETRY_DELAY = 3000;
    private static final int SAVED_TIME_LOAD_DELAY = 1500;
    private static final int ZINDEX_THRESHOLD_HIGH = 999;
    private static final int ZINDEX_THRESHOLD_MEDIUM = 10;

    private WebView webViewPlayer;
    private Context context;
    private AppCompatActivity activity;
    private WebPlayerListener listener;
    private Handler webViewEndHandler;
    private Handler webViewProgressHandler;
    private ImageButton btnPlayPause;
    private LinearLayout toolbarView;
    private ScrollView scrollContent;
    private AnimeItem animeItem;
    private String prefsName;

    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    private static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",
            "animeav1.com", "uns.bio", "upnshare.com", "byselapuix.com", "n1mwq.org", "jamesbornmain.com",
            "zilla-networks.com", "player.zilla-networks.com", "pixeldrain.com",
            "sfastwish.com", "streamwish.com", "wishembed.com", "strwish.com",
            "voe.sx", "voe.to", "voe.la",
            "vidhide.com", "vidhidepro.com",
            "filemoon.sx", "filemoon.to", "filemoon.in",
            "mixdrop.co", "mixdrop.to", "mixdrop.sx",
            "mp4upload.com", "streamtape.com", "strtape.cloud",
            "doodstream.com", "dood.watch", "dood.to",
            "mega.nz", "ok.ru"
    ));

    public interface WebPlayerListener {
        void onPageLoadSuccess();
        void onPageLoadFailure();
        void onPlayStateChanged(boolean isPlaying);
        void startWebViewEndDetector();
        void startWebViewProgressMonitor();
        void onWebViewReady();
    }

    public WebPlayerController(Context context, AppCompatActivity activity, WebPlayerListener listener) {
        this.context = context;
        this.activity = activity;
        this.listener = listener;
        this.webViewEndHandler = new Handler();
        this.webViewProgressHandler = new Handler();
    }

    public void setWebView(WebView webView) {
        this.webViewPlayer = webView;
    }

    public void setUIComponents(ImageButton btnPlayPause, LinearLayout toolbar, ScrollView scrollContent) {
        this.btnPlayPause = btnPlayPause;
        this.toolbarView = toolbar;
        this.scrollContent = scrollContent;
    }

    public void setAnimeItem(AnimeItem animeItem) {
        this.animeItem = animeItem;
    }

    public void setPrefsName(String prefsName) {
        this.prefsName = prefsName;
    }

    /**
     * Configure WebView settings and attach clients
     */
    @SuppressLint("SetJavaScriptEnabled")
    public void setupWebView() {
        if (webViewPlayer == null) return;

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

        // Add JavaScript interface for play state callbacks
        webViewPlayer.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void onPlayStateChanged(boolean playing) {
                if (activity != null) {
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (btnPlayPause != null) {
                            btnPlayPause.setImageResource(playing ?
                                    android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
                        }
                        if (listener != null) {
                            listener.onPlayStateChanged(playing);
                        }
                    });
                }
            }
        }, "Android");

        // Configure WebChromeClient for fullscreen
        webViewPlayer.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                if (toolbarView != null) toolbarView.setVisibility(View.GONE);
                if (scrollContent != null) scrollContent.setVisibility(View.GONE);
                FrameLayout dv = (FrameLayout) activity.getWindow().getDecorView();
                dv.addView(customView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                webViewPlayer.setVisibility(View.GONE);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                if (toolbarView != null) toolbarView.setVisibility(View.VISIBLE);
                if (scrollContent != null) scrollContent.setVisibility(View.VISIBLE);
                ((FrameLayout) activity.getWindow().getDecorView()).removeView(customView);
                customView = null;
                if (customViewCallback != null) {
                    customViewCallback.onCustomViewHidden();
                    customViewCallback = null;
                }
                webViewPlayer.setVisibility(View.VISIBLE);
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
        });

        // Configure WebViewClient for page loading
        webViewPlayer.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                view.evaluateJavascript("window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};window.open=function(){return null;};", null);
                super.onPageStarted(view, url, favicon);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                injectJavaScriptToKillMessages(view);

                if (animeItem != null && prefsName != null) {
                    float savedTime = activity.getSharedPreferences(prefsName, android.content.Context.MODE_PRIVATE)
                            .getFloat(animeItem.getDetailUrl(), 0);
                    view.postDelayed(() -> {
                        if (savedTime > 0) {
                            view.evaluateJavascript("try{var v=document.querySelector('video');if(v){v.currentTime=" + savedTime + ";v.play();}}catch(e){}", null);
                        } else {
                            view.evaluateJavascript("try{document.querySelectorAll('video').forEach(function(v){v.play();});}catch(e){}", null);
                        }
                    }, SAVED_TIME_LOAD_DELAY);
                }

                if (listener != null) {
                    listener.onPageLoadSuccess();
                    listener.startWebViewEndDetector();
                }
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                    if (listener != null) {
                        listener.onPageLoadFailure();
                    }
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                return host == null || !isDomainAllowed(host);
            }

            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return super.shouldInterceptRequest(view, request);
            }
        });

        if (listener != null) {
            listener.onWebViewReady();
        }
    }

    /**
     * Inject JavaScript to remove player controls and overlays
     */
    public void injectJavaScriptToKillMessages(WebView view) {
        String css = buildCSSInjection();
        String js = buildJavaScriptInjection(css);

        view.evaluateJavascript(js, null);

        // Re-inject at critical loading intervals
        view.postDelayed(() -> {
            if (webViewPlayer != null) view.evaluateJavascript(js, null);
        }, INITIAL_INJECTION_DELAY_1);

        view.postDelayed(() -> {
            if (webViewPlayer != null) view.evaluateJavascript(js, null);
        }, INITIAL_INJECTION_DELAY_2);

        view.postDelayed(() -> {
            if (webViewPlayer != null) view.evaluateJavascript(js, null);
        }, INITIAL_INJECTION_DELAY_3);

        view.postDelayed(() -> {
            if (webViewPlayer != null) view.evaluateJavascript(js, null);
        }, INITIAL_INJECTION_DELAY_4);

        view.postDelayed(() -> {
            if (webViewPlayer != null) view.evaluateJavascript(js, null);
        }, INITIAL_INJECTION_DELAY_5);

        view.postDelayed(() -> {
            if (webViewPlayer != null) view.evaluateJavascript(js, null);
        }, INITIAL_INJECTION_DELAY_6);
    }

    /**
     * Build CSS injection string
     */
    private String buildCSSInjection() {
        return
                // JW Player
                ".jw-controls,.jw-controlbar,.jw-button-container,.jw-display-icon-container," +
                ".jw-nextup-container,.jw-logo,.jw-title,.jw-captions,.jw-overlays,.jw-flag-user-inactive .jw-controls," +
                ".jw-state-playing .jw-controls,.jw-state-paused .jw-controls,.jwplayer .jw-controls," +
                // Video.js
                ".vjs-control-bar,.vjs-big-play-button,.vjs-loading-spinner,.vjs-error-display," +
                ".vjs-modal-dialog,.vjs-menu,.vjs-text-track-display,.vjs-poster," +
                // Plyr
                ".plyr__controls,.plyr__control,.plyr__menu,.plyr__progress,.plyr__volume," +
                ".plyr--full-ui .plyr__controls,.plyr__captions,.plyr__tooltip," +
                // Flowplayer
                ".fp-controls,.fp-ui,.fp-bar,.fp-fullscreen,.fp-play,.fp-progress," +
                // Generic
                ".controlBar,.control-bar,.player-controls,.video-controls,.media-controls," +
                ".controls-wrapper,.player-overlay,.video-overlay,.overlay-controls," +
                // Streamwish / Filemoon / VOE specific
                ".play-btn,.play-button,.pause-button,.volume-control,.fullscreen-btn," +
                ".bottom-controls,.top-controls,.center-controls,.control-panel," +
                // Native video controls override
                "video::-webkit-media-controls,video::-webkit-media-controls-panel," +
                "video::-webkit-media-controls-play-button,video::-webkit-media-controls-timeline," +
                "video::-webkit-media-controls-current-time-display," +
                "video::-webkit-media-controls-time-remaining-display," +
                "video::-webkit-media-controls-mute-button,video::-webkit-media-controls-volume-slider," +
                "video::-webkit-media-controls-fullscreen-button" +
                "{display:none!important;visibility:hidden!important;opacity:0!important;" +
                "pointer-events:none!important;height:0!important;max-height:0!important;" +
                "overflow:hidden!important;transform:translateY(100%)!important;}" +
                // Ensure all videos never zoom/crop — subtitles must stay visible
                "video{object-fit:contain!important;max-width:100vw!important;max-height:100vh!important;transform:none!important;}" +
                "html,body{overflow:hidden!important;}";
    }

    /**
     * Build JavaScript injection string
     */
    private String buildJavaScriptInjection(String css) {
        return "(function(){" +
                "try{" +
                // Block dialogs
                "window.confirm=function(){return true;};" +
                "window.alert=function(){};" +
                "window.prompt=function(){return '';};" +
                "window.open=function(){return null;};" +

                // Inject global CSS
                "var s=document.getElementById('kcs_v2');" +
                "if(!s){s=document.createElement('style');s.id='kcs_v2';" +
                "s.textContent='" + css.replace("'", "\\'") + "';" +
                "document.head.appendChild(s);}" +

                // Main cleanup function
                "function k(){" +
                // Remove controls attribute from all videos
                "document.querySelectorAll('video').forEach(function(v){" +
                "v.removeAttribute('controls');v.controls=false;" +
                "v.style.cssText=v.style.cssText;" +
                "});" +

                // Hide dark overlays that are not video/iframe
                "document.querySelectorAll('body>*').forEach(function(el){" +
                "if(['SCRIPT','STYLE','VIDEO','IFRAME'].indexOf(el.tagName)>=0)return;" +
                "if(el.querySelector('video')||el.querySelector('iframe'))return;" +
                "var c=window.getComputedStyle(el),b=c.backgroundColor||'';" +
                "if((c.position==='fixed'||c.position==='absolute')&&parseInt(c.zIndex||0)>" + ZINDEX_THRESHOLD_MEDIUM +
                "&&(b==='rgb(0, 0, 0)'||b.startsWith('rgba(0, 0, 0')||b.startsWith('rgba(0,0,0'))){" +
                "el.style.display='none!important';el.style.visibility='hidden';}" +
                "});" +

                // Hide fixed/absolute elements with high zIndex that don't contain video
                "document.querySelectorAll('*').forEach(function(el){" +
                "if(el.tagName==='VIDEO'||el.tagName==='IFRAME')return;" +
                "if(el.querySelector('video')||el.querySelector('iframe'))return;" +
                "var c=window.getComputedStyle(el);" +
                "if((c.position==='fixed'||c.position==='absolute')&&parseInt(c.zIndex||0)>" + ZINDEX_THRESHOLD_HIGH + "){" +
                "el.style.display='none';el.style.visibility='hidden';}" +
                "});" +

                // Hide generic overlay/control only if they don't contain video/iframe
                "document.querySelectorAll('[class*=overlay],[class*=control],[class*=Control],[class*=toolbar],[class*=Toolbar]').forEach(function(el){" +
                "if(el.tagName==='VIDEO'||el.tagName==='IFRAME')return;" +
                "if(el.querySelector('video')||el.querySelector('iframe'))return;" +
                "var c=window.getComputedStyle(el);" +
                "if(c.position==='fixed'||c.position==='absolute'){" +
                "el.style.display='none';el.style.visibility='hidden';}" +
                "});" +

                // RESCUE: ensure video/iframe ancestors are visible
                "document.querySelectorAll('video,iframe').forEach(function(v){" +
                "var p=v.parentElement;" +
                "while(p&&p!==document.body&&p!==document.documentElement){" +
                "var cs=window.getComputedStyle(p);" +
                "if(cs.display==='none'||cs.visibility==='hidden'||cs.opacity==='0'||parseInt(cs.height)===0){" +
                "p.style.setProperty('display','block','important');" +
                "p.style.setProperty('visibility','visible','important');" +
                "p.style.setProperty('opacity','1','important');" +
                "p.style.setProperty('height','auto','important');" +
                "p.style.setProperty('max-height','none','important');" +
                "p.style.setProperty('overflow','visible','important');" +
                "p.style.setProperty('transform','none','important');" +
                "}" +
                "p=p.parentElement;" +
                "}" +
                "});" +

                // Re-inject style if removed
                "if(!document.getElementById('kcs_v2')){" +
                "var s2=document.createElement('style');s2.id='kcs_v2';" +
                "s2.textContent='" + css.replace("'", "\\'") + "';" +
                "document.head.appendChild(s2);}" +
                "}" +

                "k();" +

                // MutationObserver for dynamic changes
                "if(!window._obsKcs){" +
                "window._obsKcs=new MutationObserver(function(muts){" +
                "muts.forEach(function(m){" +
                "if(m.addedNodes.length>0)k();" +
                "if(m.type==='attributes'&&m.attributeName==='controls'){" +
                "if(m.target.tagName==='VIDEO'){m.target.removeAttribute('controls');m.target.controls=false;}" +
                "}" +
                "});" +
                "});" +
                "window._obsKcs.observe(document.documentElement,{" +
                "childList:true,subtree:true,attributes:true," +
                "attributeFilter:['controls','class','style','hidden']});" +
                "}" +

                // Interval for first 20 seconds (covers lazy-loading of controls)
                "if(!window._ivKcs){" +
                "var cnt=0;" +
                "window._ivKcs=setInterval(function(){k();cnt++;if(cnt>=" + JS_CLEANUP_ITERATIONS + "){clearInterval(window._ivKcs);window._ivKcs=null;}}," + JS_CLEANUP_INTERVAL + ");" +
                "}" +

                "}catch(e){console.log('kcs err:',e);}" +
                "})();";
    }

    /**
     * Play video via WebView
     */
    public void playWithWebView(String embedUrl) {
        if (webViewPlayer == null) return;

        // Reset WebView zoom to prevent zoom issues when loading in fullscreen
        webViewPlayer.setInitialScale(0);
        webViewPlayer.setVisibility(View.VISIBLE);

        // Server-specific JavaScript injection
        String serverSpecificJs = buildServerSpecificJs(embedUrl);

        // General JavaScript injection
        String generalJs = "window.confirm=function(){return true;};" +
                "window.alert=function(){};" +
                "window.prompt=function(){return '';};" +
                "window.open=function(){return null;};";

        webViewPlayer.evaluateJavascript(generalJs, null);
        if (!serverSpecificJs.isEmpty()) {
            webViewPlayer.evaluateJavascript(serverSpecificJs, null);
        }

        // Prepare URL with headers
        String prepared = prepareEmbedUrlForAutoplay(embedUrl);
        Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Referer", "https://jkanime.net/");
        headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        headers.put("Origin", "https://jkanime.net");

        webViewPlayer.loadUrl(prepared, headers);

        // Start progress monitor for WebView
        if (listener != null) {
            listener.startWebViewProgressMonitor();
        }

        // Re-inject after loading to maintain object-fit:contain for subtitles
        webViewPlayer.postDelayed(() -> {
            if (webViewPlayer != null) {
                webViewPlayer.evaluateJavascript(
                        "try { " +
                        "  document.querySelectorAll('video').forEach(v => {" +
                        "    v.style.setProperty('width','100%','important');" +
                        "    v.style.setProperty('height','100%','important');" +
                        "    v.style.setProperty('object-fit','contain','important');" +
                        "    v.style.setProperty('transform','none','important');" +
                        "  });" +
                        "  document.querySelectorAll('.jw-video').forEach(v => {" +
                        "    v.style.setProperty('width','100%','important');" +
                        "    v.style.setProperty('height','100%','important');" +
                        "    v.style.setProperty('object-fit','contain','important');" +
                        "  });" +
                        "} catch(e){}", null);
            }
        }, REINJECTION_DELAY);
    }

    /**
     * Build server-specific JavaScript injection
     */
    private String buildServerSpecificJs(String embedUrl) {
        if (embedUrl.contains("filemoon") || embedUrl.contains("moonplayer")) {
            return "try { " +
                    "  var style = document.createElement('style');" +
                    "  style.textContent = '" +
                    "    body { background: black !important; }" +
                    "    video { width: 100% !important; height: 100% !important; object-fit: contain !important; }" +
                    "    .jw-video, .jwplayer video { width: 100% !important; height: 100% !important; }" +
                    "    .jw-controls, .jw-controlbar { opacity: 0 !important; }" +
                    "  ';" +
                    "  document.head.appendChild(style);" +
                    "  setTimeout(function() {" +
                    "    document.querySelectorAll('video').forEach(v => { v.style.width='100%'; v.style.height='100%'; });" +
                    "  }, 1000);" +
                    "} catch(e){}";
        } else if (embedUrl.contains("streamwish") || embedUrl.contains("sfastwish")) {
            return "try { " +
                    "  var style = document.createElement('style');" +
                    "  style.textContent = '" +
                    "    #player, .player, .video-player { background: black !important; }" +
                    "    video { width: 100% !important; height: 100% !important; object-fit: contain !important; }" +
                    "  ';" +
                    "  document.head.appendChild(style);" +
                    "} catch(e){}";
        } else if (embedUrl.contains("voe")) {
            return "try { " +
                    "  document.querySelectorAll('video').forEach(v => { v.style.width='100%'; v.style.height='100%'; });" +
                    "  var style = document.createElement('style');" +
                    "  style.textContent = 'video { object-fit: contain !important; }';" +
                    "  document.head.appendChild(style);" +
                    "} catch(e){}";
        } else if (embedUrl.contains("mp4upload")) {
            return "try { " +
                    "  var ad = document.getElementById('overlayads'); if (ad) ad.remove();" +
                    "  var style = document.createElement('style');" +
                    "  style.textContent = '#overlayads { display: none !important; pointer-events: none !important; } video { width: 100% !important; height: 100% !important; object-fit: contain !important; }';" +
                    "  document.head.appendChild(style);" +
                    "} catch(e){}";
        }
        return "";
    }

    /**
     * Prepare embed URL for autoplay
     */
    public String prepareEmbedUrlForAutoplay(String url) {
        try {
            Uri uri = Uri.parse(url);
            return uri.buildUpon()
                    .appendQueryParameter("autoplay", "1")
                    .appendQueryParameter("muted", "0")
                    .appendQueryParameter("playsinline", "1")
                    .appendQueryParameter("autostart", "1")
                    .build().toString();
        } catch (Exception e) {
            return url;
        }
    }

    /**
     * Check if domain is allowed
     */
    public boolean isDomainAllowed(String host) {
        if (host == null) return false;
        host = host.toLowerCase();
        if (ALLOWED_DOMAINS.contains(host)) return true;
        for (String a : ALLOWED_DOMAINS) {
            if (host.endsWith("." + a)) return true;
        }
        return false;
    }

    /**
     * Start monitoring WebView progress via JavaScript
     */
    public void startWebViewProgressMonitor() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;

        webViewProgressHandler.removeCallbacksAndMessages(null);
        final Runnable[] progressChecker = {null};

        progressChecker[0] = () -> {
            if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) {
                webViewProgressHandler.postDelayed(progressChecker[0], PROGRESS_MONITOR_INTERVAL);
                return;
            }

            webViewPlayer.evaluateJavascript(
                    "(function(){" +
                    "  var v=document.querySelector('video');" +
                    "  if(!v||!v.duration||isNaN(v.duration)) return '0,0';" +
                    "  return v.currentTime + ',' + v.duration;" +
                    "})();",
                    result -> {
                        if (result != null && !result.equals("null") && !result.isEmpty()) {
                            try {
                                String clean = result.replace("\"", "");
                                String[] parts = clean.split(",");
                                if (parts.length == 2) {
                                    // Process progress here if needed
                                    Log.d(TAG, "WebView Progress: " + clean);
                                }
                            } catch (Exception e) {
                                Log.e(TAG, "Error parsing progress", e);
                            }
                        }
                        webViewProgressHandler.postDelayed(progressChecker[0], PROGRESS_MONITOR_INTERVAL);
                    });
        };

        webViewProgressHandler.postDelayed(progressChecker[0], PROGRESS_MONITOR_INITIAL_DELAY);
    }

    /**
     * Start detecting end of WebView video
     */
    public void startWebViewEndDetector() {
        final Runnable[] checker = {null};
        checker[0] = () -> {
            if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;

            webViewPlayer.evaluateJavascript(
                    "(function(){" +
                    "  var v=document.querySelector('video');" +
                    "  if(!v) return 'none,0';" +
                    "  if(v.ended) return 'ended,0';" +
                    "  if(!v.duration || isNaN(v.duration)) return 'playing,0';" +
                    "  var remain = v.duration - v.currentTime;" +
                    "  if(remain <= 2) return 'ending,' + Math.floor(remain);" +
                    "  if(remain <= 100) return 'near,' + Math.floor(remain);" +
                    "  return 'playing,' + Math.floor(remain);" +
                    "})();",
                    result -> {
                        if (result == null) {
                            webViewEndHandler.postDelayed(checker[0], 1000);
                            return;
                        }
                        String clean = result.replace("\"", "");
                        String[] parts = clean.split(",");
                        String state = parts[0];
                        int remaining = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;

                        Log.d(TAG, "WebView state: " + state + " remaining: " + remaining);

                        webViewEndHandler.postDelayed(checker[0], 1000);
                    });
        };

        webViewEndHandler.postDelayed(checker[0], WEBVIEW_END_DETECTOR_DELAY);
    }

    public void cleanup() {
        webViewEndHandler.removeCallbacksAndMessages(null);
        webViewProgressHandler.removeCallbacksAndMessages(null);
        if (webViewPlayer != null) {
            webViewPlayer.loadUrl("about:blank");
            webViewPlayer.setInitialScale(0);
        }
    }
}
