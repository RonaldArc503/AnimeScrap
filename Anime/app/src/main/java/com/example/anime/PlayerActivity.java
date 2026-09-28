package com.example.anime;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import com.example.anime.network.Mp4UploadVideoExtractor;
import com.google.android.material.appbar.MaterialToolbar;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Actividad de reproducción de video usando WebView + ExoPlayer.
 *
 * FIXES APLICADOS:
 * - FIX AUDIO STUTTER: ExoPlayer para HLS/DASH con buffering optimizado
 *   (2000-10000ms buffer vs WebView default 500-2000ms)
 * - FIX BUG 2: f75s.com movido de BLOCKED_AD_DOMAINS a ALLOWED_DOMAINS
 *   (es el CDN del JWPlayer que usa Filemoon para HLS, no es publicidad)
 * - FIX BUG 3: Bloqueo de Cloudflare challenge más específico para no romper
 *   scripts legítimos de Filemoon que contienen "cloudflare" en su nombre
 */
public class PlayerActivity extends AppCompatActivity {

    private static final String TAG = "PlayerActivity";

    // Player views
    private ExoPlayer exoPlayer;
    private PlayerView playerView;
    private WebView webView;
    private ProgressBar progressBar;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private View webviewControls;
    private ImageButton wvRew;
    private ImageButton wvPlayPause;
    private ImageButton wvFfwd;
    private ImageButton wvFullscreen;
    private boolean isWvPaused = false;

    // Server fallback support
    private String[] serverUrls;
    private String[] serverNames;
    private int currentIndex = 0;
    private boolean pageLoaded = false;
    private Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private Runnable timeoutRunnable;
    private static final long TIMEOUT_MS = 40000;

    /**
     * Whitelist de dominios permitidos para navegación y carga de recursos.
     *
     * FIX BUG 2: Se agregó f75s.com y variantes — es el CDN del JWPlayer
     * usado por Filemoon (provider.hlsjs.js, etc.). Sin él el HLS no reproduce.
     */
    private static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            // JKAnime
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",

            // AnimeAV1 & CDNs
            "animeav1.com", "uns.bio", "upnshare.com", "byselapuix.com", "n1mwq.org", "jamesbornmain.com",
            "zilla-networks.com", "player.zilla-networks.com", "pixeldrain.com",

            // Streamwish y CDNs
            "sfastwish.com", "streamwish.com", "wishembed.com", "strwish.com",
            "awish.pro", "dwish.pro", "flaswish.com", "hlswish.com",
            "wishfast.top", "embedwish.com",

            // VOE
            "voe.sx", "voe.to", "voe.la",

            // Vidhide
            "vidhide.com", "vidhidepro.com",

            // Filemoon
            "filemoon.sx", "filemoon.to", "filemoon.in", "moonplayer.com",
            "filemoon.link",

            // FIX BUG 2: f75s.com es el CDN del JWPlayer de Filemoon, NO es ad
            // Filemoon carga https://f75s.com/player/jw8_26/provider.hlsjs.js
            // sin este dominio el HLS player no puede inicializarse
            "f75s.com", "f75.xyz",

            // Mixdrop
            "mixdrop.co", "mixdrop.to", "mixdrop.sx", "mixdrop.club",
            "mixdroop.co", "mixdrp.co",

            // Mp4upload
            "mp4upload.com",

            // Streamtape
            "streamtape.com", "strtape.cloud", "stape.fun", "strtpe.link",
            "tapecontent.net", "tapewithadblock.org",

            // Doodstream
            "doodstream.com", "dood.watch", "dood.to", "dood.so",
            "dood.la", "dood.cx", "dood.sh", "dood.pm", "dood.wf",
            "ds2play.com", "doods.pro", "dooood.com",

            // Mega
            "mega.nz", "mega.co.nz", "mega.io",

            // OK.ru
            "ok.ru",

            // Otros servidores
            "vidguard.to", "vgfplay.com", "v6embed.xyz",
            "yourupload.com", "sendvid.com", "uqload.co", "uqload.to",
            "wolfstream.tv", "upstream.to", "burstcloud.co",
            "fembed.com", "femax20.com", "feurl.com",

            // LatinoYT
            "latinoyt.com",

            // Adscore (necesario para LatinoYT)
            "adsco.re", "c.adsco.re",

            // CDNs comunes
            "googleapis.com", "gstatic.com", "cloudflare.com",
            "cdn.jsdelivr.net", "unpkg.com",

            "blob"
    ));

    private static boolean isDomainAllowed(String host) {
        if (host == null || host.isEmpty()) return false;
        host = host.toLowerCase();
        if (ALLOWED_DOMAINS.contains(host)) return true;
        for (String allowed : ALLOWED_DOMAINS) {
            if (host.equals(allowed) || host.endsWith("." + allowed)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Dominios de publicidad/tracking conocidos.
     *
     * FIX BUG 2: Se eliminaron f75s.com y variantes de esta lista.
     * Eran un falso positivo — f75s.com es el CDN del JWPlayer de Filemoon.
     */
    private static final Set<String> BLOCKED_AD_DOMAINS = new HashSet<>(Arrays.asList(
            // Google ads
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "adservice.google.com", "google-analytics.com", "pagead.googlesyndication.com",
            "pagead2.googlesyndication.com", "securepubads.g.doubleclick.net",

            // Publicidad general
            "blahlivedsnowdrop.com", "constructpreachystopper.com", "backspinreentryupright.com",
            "popads.net", "popcash.net", "propellerads.com",
            "adsterra.com", "exoclick.com", "juicyads.com",
            "trafficjunky.com", "pushame.com", "onclkds.com",
            "rtmark.net", "clickadu.com", "clickaine.com",
            "betteradsopt.com", "pubmatic.com", "openx.net",
            "plausible.io", "acint.net", "adtng.com",
            "revcontent.com", "taboola.com", "outbrain.com",
            "native.sharethrough.com", "cdn.advertising.com",

            // Anti-adblock / fingerprinting (no confundir con f75s.com)
            "adcash.com", "adf.ly", "linkvertise.com", "shorte.st",
            "v2o.io", "linkz.info", "shortlinks.co",

            // NOTA: bit.ly y tinyurl.com eliminados — pueden usarse en URLs legítimas
            // de video en algunos servidores

            // Mp4upload specific ads
            "slavirappels.com", "visageagar.com", "milkdelirious.com",
            "milkdelirious.com/aa",

            // Anti-adblock y anti-bot
            "fingerprint.cloudflare.com",
            // FIX BUG 3: "challenges.cloudflare.com" se maneja en shouldInterceptRequest
            // con un check más específico para no romper scripts legítimos
            "ddos-guard.io", "ddos-guard.net",
            "antibot.net", "antibot.pro",
            "fpjs.io", "fingerprintcdn.com", "fpjs-cdn.com",
            "captcha-api.com", "captcha-service.com",
            "recaptcha.net",

            // Google ads adicionales
            "ads.google.com", "ads2.googlesyndication.com",
            "mads.amazon-adsystem.com", "amazon-adsystem.com",
            "criteo.net", "criteo.com",
            "ade.googlesyndication.com",

            // Trackers generales
            "analytics.google.com",
            "segment.com", "mixpanel.com",
            "hotjar.com", "trustpilot.com",
            "sentry.io", "cdn.sentry-cdn.com",

            // Dominios de casino/spam reportados
            "trymattresspro.com", "jnbhi.com",
            "aire25.es", "globalshopperu.com", "haciendavillasara.com",
            "sommerimquartier.de", "costaaraucania.cl",
            "ldmusical.com.mx", "tonatiuh.es", "wordle.cl",
            "s8ey.com", "srvqck27.com",

            // Bot detection services
            "datadome.co", "datadome.net", "datadome.io",
            "perimeterx.com", "challengecdn.io"
    ));

    private static boolean isAdDomain(String host) {
        if (host == null || host.isEmpty()) return false;
        host = host.toLowerCase();
        if (BLOCKED_AD_DOMAINS.contains(host)) return true;
        for (String blocked : BLOCKED_AD_DOMAINS) {
            if (host.endsWith("." + blocked)) return true;
        }
        return false;
    }

    private MaterialToolbar toolbar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);

        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        String title = getIntent().getStringExtra("video_title");
        if (title != null && getSupportActionBar() != null) {
            getSupportActionBar().setTitle(title);
        }

        webView = findViewById(R.id.webView);
        progressBar = findViewById(R.id.progressBar);
        webviewControls = findViewById(R.id.webviewControls);
        wvRew = findViewById(R.id.wv_rew);
        wvPlayPause = findViewById(R.id.wv_play_pause);
        wvFfwd = findViewById(R.id.wv_ffwd);
        wvFullscreen = findViewById(R.id.wv_fullscreen);

        View playerView = findViewById(R.id.playerView);
        if (playerView != null) {
            playerView.setVisibility(View.GONE);
        }

        String embedUrl = getIntent().getStringExtra("embed_url");
        serverUrls = getIntent().getStringArrayExtra("server_urls");
        serverNames = getIntent().getStringArrayExtra("server_names");
        currentIndex = getIntent().getIntExtra("current_index", 0);

        if (embedUrl != null && !embedUrl.isEmpty()) {
            setupWebView(embedUrl);
        } else if (serverUrls != null && serverUrls.length > 0) {
            setupWebView(serverUrls[currentIndex]);
        } else {
            Toast.makeText(this, "No se proporcionó URL de video", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView(String embedUrl) {
        // Guard: no continuar si la URL es nula o vacía
        if (embedUrl == null || embedUrl.trim().isEmpty()) {
            Log.w(TAG, "setupWebView: URL vacía, saltando al siguiente servidor");
            tryNextServer();
            return;
        }

        // Si venimos de un stream ExoPlayer, liberar antes de cambiar servidor.
        // Evita mantener codecs/surfaces previas al alternar entre URLs.
        releaseExoPlayer();

        Log.d(TAG, "=== Cargando URL: [" + embedUrl + "]");
        
        // FIX: Detectar HLS/DASH y usar ExoPlayer para mejor buffering
        if (ExoPlayerHelper.isHLSorDASH(embedUrl)) {
            Log.d(TAG, "Detectado stream HLS/DASH, usando ExoPlayer");
            setupExoPlayer(embedUrl);
            return;
        }

        // Mp4upload: extraer URL directa para evitar anuncios y marca de agua
        if (embedUrl.toLowerCase().contains("mp4upload")) {
            try {
                String directUrl = Mp4UploadVideoExtractor.extractVideoUrl(embedUrl);
                if (directUrl != null && !directUrl.isEmpty()) {
                    Log.d(TAG, "Mp4Upload URL directa extraída, usando ExoPlayer: " + directUrl);
                    setupExoPlayer(directUrl);
                    return;
                }
            } catch (Exception e) {
                Log.w(TAG, "No se pudo extraer URL directa de mp4upload, usando WebView: " + e.getMessage());
            }
        }

        webView.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);
        if (webviewControls != null) {
            webviewControls.setVisibility(View.VISIBLE);
            isWvPaused = false;
            if (wvPlayPause != null) {
                wvPlayPause.setImageResource(android.R.drawable.ic_media_pause);
            }
        }

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setDatabaseEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        settings.setUserAgentString(
                "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/124.0.6367.179 Mobile Safari/537.36"
        );

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                FrameLayout decorView = (FrameLayout) getWindow().getDecorView();
                decorView.addView(customView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                webView.setVisibility(View.GONE);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                FrameLayout decorView = (FrameLayout) getWindow().getDecorView();
                decorView.removeView(customView);
                customView = null;
                if (customViewCallback != null) {
                    customViewCallback.onCustomViewHidden();
                    customViewCallback = null;
                }
                webView.setVisibility(View.VISIBLE);
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog,
                                          boolean isUserGesture, android.os.Message resultMsg) {
                Log.d(TAG, "Popup bloqueado (isDialog=" + isDialog + ", isUserGesture=" + isUserGesture + ")");
                return false;
            }

            @androidx.annotation.Nullable
            @Override
            public Bitmap getDefaultVideoPoster() {
                try {
                    return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
                } catch (Throwable t) {
                    return super.getDefaultVideoPoster();
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                progressBar.setVisibility(View.VISIBLE);

                view.evaluateJavascript(
                        "(function(){" +
                                "  'use strict';" +
                                "  window.plmsg=true;window.adblock=true;window.blockAdblockDetection=true;" +
                                "  window.noAds=true;window.isAdBlockEnabled=false;" +
                                "  try{localStorage.setItem('plmsg',JSON.stringify({value:true,expiry:Date.now()+864e5}));}catch(e){}" +
                                "  navigator.serviceWorker={controller:null,ready:Promise.resolve({active:null,controller:null}),register:function(){return Promise.reject()},getRegistrations:function(){return Promise.resolve([])}}" +
                                "  var blockedDomains=['trymattresspro.com','jnbhi.com','aire25.es','globalshopperu.com','haciendavillasara.com','sommerimquartier.de','costaaraucania.cl','ldmusical.com.mx','tonatiuh.es','wordle.cl','s8ey.com','srvqck27.com','xml-eu-v4.srvqck27.com','datadome.co','perimeterx.com','slavirappels.com','visageagar.com','milkdelirious.com'];" +
                                "  var origFetch=window.fetch;" +
                                "  window.fetch=function(url){" +
                                "    if(typeof url==='string'){" +
                                "      var u=url.toLowerCase();" +
                                "      if(u.includes('fpjs')||u.includes('antibot')||u.includes('ddos-guard')||u.includes('casino')||u.includes('betting')||blockedDomains.some(d=>u.includes(d))){" +
                                "        return Promise.reject(new Error('blocked'));" +
                                "      }" +
                                // FIX BUG 3: ya no bloquear fetch con 'fingerprint' ni 'challenge'
                                // genéricamente porque f75s.com usa esas palabras en rutas legítimas
                                "    }" +
                                "    return origFetch.apply(this,arguments);" +
                                "  };" +
                                "  var origXHR=XMLHttpRequest.prototype.open;" +
                                "  XMLHttpRequest.prototype.open=function(method,url){" +
                                "    if(typeof url==='string'){" +
                                "      var u=url.toLowerCase();" +
                                "      if(u.includes('fpjs')||u.includes('antibot')||u.includes('ddos-guard')||u.includes('casino')||u.includes('betting')||blockedDomains.some(d=>u.includes(d))){" +
                                "        this._blocked=true;return;" +
                                "      }" +
                                "    }" +
                                "    return origXHR.apply(this,arguments);" +
                                "  };" +
                                // FIX: window.open retorna objeto falso en lugar de null
                                // para no romper players que esperan un objeto de la ventana popup
                                "  window.open=function(url,target,features){" +
                                "    console.log('window.open bloqueado: '+(url||''));" +
                                "    var isSuspicious=(url&&(url.includes('casino')||url.includes('bet')||url.includes('kasyno')||blockedDomains.some(d=>url.includes(d))));" +
                                "    if(isSuspicious||!url){" +
                                "      return {closed:true,close:function(){},focus:function(){},blur:function(){},location:{href:url||''}};" +
                                "    }" +
                                "    return {closed:false,close:function(){},focus:function(){},blur:function(){},location:{href:url||''}};" +
                                "  };" +
                                "  document.addEventListener('click',function(e){" +
                                "    var elem=e.target;" +
                                "    if(elem.tagName==='A'||elem.tagName==='a'||elem.classList.contains('link')){" +
                                "      var href=(elem.href||'').toLowerCase();" +
                                "      if(href.includes('casino')||href.includes('betting')||href.includes('kasyno')||blockedDomains.some(d=>href.includes(d))){" +
                                "        e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();return false;" +
                                "      }" +
                                "    }" +
                                "  },true);" +
                                "  " +
                                "  var origPostMessage=window.postMessage;" +
                                "  window.postMessage=function(message,targetOrigin,transfer){" +
                                "    try{" +
                                "      if(targetOrigin==='https://f75s.com'||targetOrigin==='*'){" +
                                "        return origPostMessage.call(this,message,'*',transfer);" +
                                "      }" +
                                "    }catch(e){}" +
                                "    return origPostMessage.apply(this,arguments);" +
                                "  };" +
                                "  " +
                                "  var s=document.createElement('style');" +
                                "  s.innerHTML='html,body{overflow:auto!important;display:block!important;visibility:visible!important;height:auto!important;}[style*=\"position: fixed\"],[style*=\"position: absolute\"],.swal2-container,.modal-backdrop,iframe[src*=\"ad\"],a[href*=\"casino\"],a[href*=\"betting\"],div[id*=\"popup\"],div[id*=\"modal\"],div[id*=\"overlay\"]{display:none!important;}';" +
                                "  document.head.appendChild(s);" +
                                "  " +
                                "  var origSetTimeout=window.setTimeout;" +
                                "  window.setTimeout=function(fn,delay){" +
                                "    if(typeof fn==='string' && (fn.includes('popup')||fn.includes('modal')||fn.includes('overlay'))){return;}"+
                                "    return origSetTimeout.apply(this,arguments);" +
                                "  };" +
                                "  " +
                                "  var origSetInterval=window.setInterval;" +
                                "  window.setInterval=function(fn,delay){" +
                                "    if(typeof fn==='string' && (fn.includes('popup')||fn.includes('modal')||fn.includes('overlay'))){return;}"+
                                "    return origSetInterval.apply(this,arguments);" +
                                "  };" +
                                "})();", null);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                progressBar.setVisibility(View.GONE);
                pageLoaded = true;
                cancelServerTimeout();

                view.evaluateJavascript(
                        "(function(){" +
                                "  try{navigator.serviceWorker.controller=null;}catch(e){}" +
                                "  if(navigator.serviceWorker){" +
                                "    navigator.serviceWorker.register=function(){return Promise.reject(new Error('SW blocked'));};" +
                                "  }" +
                                // FIX BUG 3: Worker blocking solo para dominios de fingerprinting reales,
                                // NO para f75s.com que es el CDN del JWPlayer de Filemoon
                                "  var oldWorker=window.Worker;" +
                                "  if(oldWorker){" +
                                "    window.Worker=function(url){" +
                                "      if(typeof url==='string'&&(url.includes('fpjs')||url.includes('antibot')||url.includes('ddos-guard'))){" +
                                "        throw new Error('Worker blocked');" +
                                "      }" +
                                "      return new oldWorker(url);" +
                                "    };" +
                                "  }" +
                                "})();", null);

                view.evaluateJavascript(
                        "(function() {" +
                                "  var style = document.createElement('style');" +
                                "  style.textContent = '" +
                                "    div[id*=\"ad\"],div[class*=\"ad-\"],div[class*=\"ads-\"]," +
                                "    div[class*=\"advertisement\"],div[class*=\"advert\"]," +
                                "    div[class*=\"popup\"],div[class*=\"modal\"],div[class*=\"overlay\"]," +
                                "    div[class*=\"banner\"],div[class*=\"promotion\"]," +
                                "    div[class*=\"block\"],div[class*=\"notice\"],div[class*=\"announcement\"]," +
                                "    iframe[src*=\"ad\"],iframe[src*=\"popup\"]," +
                                "    a[href*=\"bet\"],a[href*=\"casino\"],a[href*=\"crypto\"],a[href*=\"forex\"]," +
                                "    a[target=\"_blank\"][href*=\"http\"]," +
                                "    [id*=\"adzone\"],[id*=\"popup\"],[id*=\"overlay\"],[id*=\"modal\"]," +
                                "    [id*=\"msg\"],[id*=\"message\"],[id*=\"announcement\"]," +
                                "    [class*=\"adv-\"],[class*=\"promo-\"],[class*=\"sponsor-\"]," +
                                "    [class*=\"countdown\"],[class*=\"timer\"],[class*=\"wait\"]," +
                                "    [class*=\"blockdiv\"],[class*=\"block_\"],.swal2-container,.swal2-backdrop," +
                                "    .modal-backdrop,.modal-dialog,.modal--visible,.popup-overlay,.popup--visible" +
                                "    {display:none!important;visibility:hidden!important;width:0!important;height:0!important;" +
                                "     position:absolute!important;left:-9999px!important;opacity:0!important;pointer-events:none!important;}" +
                                "    html,body,#wrapper,#main{display:block!important;overflow:auto!important;visibility:visible!important;height:auto!important;}" +
                                "  ';" +
                                "  document.head.appendChild(style);" +
                                "  document.body.style.overflow='auto';" +
                                "  document.body.style.display='block';" +
                                "  document.documentElement.style.overflow='auto';" +
                                "})();", null);

                // INYECTAR VIEWPORT META TAG
                view.evaluateJavascript(
                        "(function(){" +
                                "  var viewport=document.querySelector('meta[name=\"viewport\"]');"+
                                "  if(!viewport){viewport=document.createElement('meta');viewport.name='viewport';document.head.appendChild(viewport);}"+
                                "  viewport.content='width=device-width,initial-scale=1.0,maximum-scale=1.0,user-scalable=no,viewport-fit=cover';"+
                                "})();", null);
                
                // SCROLL A (0,0) PARA ASEGURAR POSICIÓN CORRECTA
                view.evaluateJavascript(
                        "(function(){" +
                                "  function scrollTop(){"+
                                "    window.scrollX=0;window.scrollY=0;"+
                                "    document.documentElement.scrollTop=0;document.documentElement.scrollLeft=0;"+
                                "    document.body.scrollTop=0;document.body.scrollLeft=0;"+
                                "    if(window.visualViewport){window.visualViewport.pageTop=0;window.visualViewport.pageLeft=0;}"+
                                "  }"+
                                "  scrollTop();"+
                                "  setTimeout(scrollTop,50);"+
                                "  setTimeout(scrollTop,100);"+
                                "})();", null);
                
                // CSS INTELIGENTE para FileMoon fullscreen - NO DESTRUYE ESTRUCTURA
                view.evaluateJavascript(
                        "(function(){" +
                                "  var style=document.createElement('style');"+
                                "  style.innerHTML='"+
                                // Viewport y layout base
                                "    html{width:100%!important;height:100%!important;margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;}"+
                                "    body{width:100%!important;height:100%!important;margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;position:relative!important;}"+
                                // Remover scroll
                                "    html,body{overflow:hidden!important;-webkit-overflow-scrolling:touch!important;}"+
                                // Contenedores principales fullscreen
                                "    #root,#app,#__next,#player,.player-container,.video-container,.embed-container{"+
                                "      width:100%!important;height:100%!important;margin:0!important;padding:0!important;"+
                                "      position:absolute!important;top:0!important;left:0!important;z-index:10!important;"+
                                "      display:flex!important;align-items:center!important;justify-content:center!important;"+
                                "    }"+
                                // iframes y videos FULLSCREEN - SIN ESTRUCTURA MODIFICADA
                                "    iframe{width:100%!important;height:100%!important;margin:0!important;padding:0!important;"+
                                "           position:absolute!important;top:0!important;left:0!important;"+
                                "           z-index:9999!important;max-width:100%!important;max-height:100%!important;border:none!important;}"+
                                "    video{width:100%!important;height:100%!important;margin:0!important;padding:0!important;"+
                                "          position:absolute!important;top:0!important;left:0!important;z-index:9998!important;"+
                                "          max-width:100%!important;max-height:100%!important;}"+
                                // Esconder elementos UI innecesarios SOLO
                                "    header,footer,.header,.footer,.controls,.topbar,.navbar,nav,[id*=\"menu\"],[id*=\"nav\"]{"+
                                "      display:none!important;visibility:hidden!important;position:absolute!important;left:-9999px!important;"+
                                "    }"+
                                "    .ad,.ads,.advertisement,[id*=\"ad-\"],[id*=\"popup\"],[id*=\"overlay\"],[id*=\"modal\"]{"+
                                "      display:none!important;visibility:hidden!important;width:0!important;height:0!important;"+
                                "    }"+
                                "  ';"+
                                "  var head=document.head || document.getElementsByTagName('head')[0];"+
                                "  head.appendChild(style);"+
                                // Preparar root container
                                "  setTimeout(function(){"+
                                "    var root=document.querySelector('#root') || document.querySelector('#app') || document.querySelector('#__next') || document.body;"+
                                "    if(root){"+
                                "      root.style.cssText='width:100%!important;height:100%!important;margin:0!important;padding:0!important;position:fixed!important;top:0!important;left:0!important;overflow:hidden!important;z-index:10;';"+
                                "    }"+
                                "    var iframes=document.querySelectorAll('iframe');"+
                                "    for(var i=0;i<iframes.length;i++){"+
                                "      iframes[i].style.cssText='width:100%!important;height:100%!important;position:fixed!important;top:0!important;left:0!important;margin:0!important;padding:0!important;z-index:9999!important;border:none!important;';"+
                                "    }"+
                                "  },100);"+
                                "})();", null);
                
                // LIMPIEZA: Eliminar elementos que no sean video/iframe cada 200ms
                view.evaluateJavascript(
                        "(function(){"+
                                "  function cleanupDOM(){"+
                                "    try{"+
                                "      var body=document.body;"+
                                "      var kids=body.querySelectorAll('*');"+
                                "      kids.forEach(function(el){"+
                                "        var tag=el.tagName.toLowerCase();"+
                                "        if(tag!=='iframe'&&tag!=='video'&&tag!=='script'&&tag!=='style'&&tag!=='canvas'){"+
                                "          if(!el.querySelector('video')&&!el.querySelector('iframe')){"+
                                "            if(el.classList&&(el.classList.contains('modal')||el.classList.contains('popup')||el.classList.contains('menu')||el.classList.contains('nav')||el.classList.contains('ad')||el.id.toLowerCase().includes('ad'))){"+
                                "              el.style.display='none!important';"+
                                "              el.style.visibility='hidden!important';"+
                                "            }"+
                                "          }"+
                                "        }"+
                                "      });"+
                                "    }catch(e){}"+
                                "  }"+
                                "  if(window.__cleanupIv){clearInterval(window.__cleanupIv);}"+
                                "  var cleanupRuns=0;"+
                                "  window.__cleanupIv=setInterval(function(){"+
                                "    cleanupDOM();"+
                                "    cleanupRuns++;"+
                                "    if(cleanupRuns>=120){clearInterval(window.__cleanupIv);window.__cleanupIv=null;}"+
                                "  },400);"+
                                "  cleanupDOM();"+
                                "})();", null);



                
                // ANTI-SCROLL: Prevenir scroll y mantener posición en (0,0)
                view.evaluateJavascript(
                        "(function(){" +
                                "  function preventScroll(e){e.preventDefault();}"+
                                "  function resetScroll(){"+
                                "    window.scrollX=0;window.scrollY=0;"+
                                "    document.documentElement.scrollTop=0;document.documentElement.scrollLeft=0;"+
                                "    document.body.scrollTop=0;document.body.scrollLeft=0;"+
                                "  }"+
                                "  document.addEventListener('touchmove',preventScroll,{passive:false});"+
                                "  document.addEventListener('scroll',function(e){resetScroll();},true);"+
                                "  window.addEventListener('scroll',resetScroll);"+
                                "  document.documentElement.style.overflowY='hidden';"+
                                "  document.body.style.overflowY='hidden';"+
                                "  if(window.__resetIv){clearInterval(window.__resetIv);}"+
                                "  var resetRuns=0;"+
                                "  window.__resetIv=setInterval(function(){"+
                                "    resetScroll();"+
                                "    resetRuns++;"+
                                "    if(resetRuns>=120){clearInterval(window.__resetIv);window.__resetIv=null;}"+
                                "  },250);"+
                                "})();", null);
                view.evaluateJavascript(
                        "(function(){" +
                                "  var blocked=['ddos-guard.io','antibot.net','fpjs.io','doubleclick.net'];" +
                                "  var origFetch=window.fetch;" +
                                "  window.fetch=function(){" +
                                "    var url=arguments[0];if(typeof url==='string'){" +
                                "      for(var b of blocked){if(url.includes(b)){return Promise.reject('blocked');}}" +
                                "    }return origFetch.apply(this,arguments);" +
                                "  };" +
                                "  var origXHR=XMLHttpRequest.prototype.open;" +
                                "  XMLHttpRequest.prototype.open=function(m,u){" +
                                "    for(var b of blocked){if(u&&u.includes(b)){return;}}" +
                                "    return origXHR.apply(this,arguments);" +
                                "  };" +
                                "  if(navigator.serviceWorker){navigator.serviceWorker.getRegistrations().then(function(r){" +
                                "    r.forEach(function(reg){reg.unregister();});});};" +
                                "  window.Notification=undefined;" +
                                "  window.SharedWorker=function(){};" +
                                "})();", null);

                view.evaluateJavascript(
                        "(function(){" +
                                "  try{localStorage.setItem('plmsg',JSON.stringify({value:true,expiry:Date.now()+864e5}));}catch(e){}" +
                                "  " +
                                "  function killAllPopups(){" +
                                "    var selectors=[" +
                                "      'div[style*=\"position: fixed\"],div[style*=\"position: absolute\"]," +
                                "      div[style*=\"z-index\"],'," +
                                "      '.swal2-container,.swal2-backdrop,.swal-overlay,.swal-modal," +
                                "      .noty_container,.nt-notif,.toastr,'," +
                                "      '[class*=\"blockdiv\"],[class*=\"block_\"],[class*=\"modal-backdrop\"]," +
                                "      [class*=\"modal-dialog\"],[class*=\"close-btn\"],[class*=\"close-button\"],'," +
                                "      '[id*=\"adzone\"],[id*=\"popup\"],[id*=\"overlay\"],[id*=\"modal\"]," +
                                "      [id*=\"fullscreen-popup\"],[id*=\"layer\"],[id*=\"mask\"],'," +
                                "      '[id*=\"msg\"],[id*=\"message\"],[id*=\"announcement\"],[id*=\"notification\"],'," +
                                "      '[class*=\"countdown\"],[class*=\"timer\"],[class*=\"wait\"]," +
                                "      [class*=\"advertisement\"],[class*=\"advert-\"],[class*=\"sponsor-\"],'," +
                                "      '[class*=\"promo-\"],[class*=\"notice\"],[class*=\"banner\"]:not([class*=\"player\"]),'," +
                                "      '[class*=\"ad-\"]:not([class*=\"video\"])'," +
                                "      '.popup,.popup-overlay,.popup-container,.popup-wrapper,'," +
                                "      '.modal,.modal-overlay,.modal-container,.modal-bg,'," +
                                "      'div[onclick*=\"close\"],div[onclick*=\"skip\"],iframe[src*=\"ad\"],iframe[src*=\"doubleclick\"]'," +
                                "      ].join(',');" +
                                "    try{" +
                                "      document.querySelectorAll(selectors).forEach(function(e){" +
                                "        if(e && !e.contains(document.querySelector('video')))" +
                                "          && !e.contains(document.querySelector('[class*=\"player\"]'))){" +
                                "          e.style.cssText='display:none!important;visibility:hidden!important;width:0!important;height:0!important;" +
                                "            position:absolute!important;left:-9999px!important;opacity:0!important;pointer-events:none!important;z-index:-999!important;';" +
                                "          try{e.remove();}catch(r){}" +
                                "        }" +
                                "      });" +
                                "    }catch(e){}" +
                                "    document.body.style.cssText='overflow:auto!important;display:block!important;visibility:visible!important;height:auto!important;width:auto!important;';" +
                                "    document.documentElement.style.cssText='overflow:auto!important;height:auto!important;';" +
                                "    document.querySelectorAll('body > *').forEach(function(el){" +
                                "      if(el.style.position==='fixed'||el.style.position==='absolute'){" +
                                "        var zindex=parseInt(window.getComputedStyle(el).zIndex)||0;" +
                                "        if(zindex>100 && !el.contains(document.querySelector('video'))){" +
                                "          el.style.display='none!important';" +
                                "        }" +
                                "      }" +
                                "    });" +
                                "  }" +
                                "  " +
                                "  function aggressiveCloseButtons(){" +
                                "    var closeSelectors=[" +
                                "      '.close,.close-btn,.close-button,.close-icon,.close-modal,.close-popup," +
                                "      button[onclick*=\"close\"],button[onclick*=\"skip\"],button[onclick*=\"hide\"]," +
                                "      button.close,.swal2-close,.swal2-confirm,.swal-button,a[onclick*=\"close\"]," +
                                "      [class*=\"close\"],.btn-close,input[value*=\"close\"],input[value*=\"skip\"]" +
                                "      ];" +
                                "    try{" +
                                "      document.querySelectorAll(closeSelectors.join(',')).forEach(function(btn){" +
                                "        try{" +
                                "          if(btn.offsetParent!==null || btn.offsetHeight > 0){" +
                                "            btn.click();" +
                                "            btn.dispatchEvent(new Event('click',{bubbles:true}));" +
                                "          }" +
                                "        }catch(e){}" +
                                "      });" +
                                "    }catch(e){}" +
                                "  }" +
                                "  " +
                                "  function forceAutoplay(){" +
                                "    try{" +
                                "      if(typeof jwplayer==='function'){" +
                                "        try{var p=jwplayer();if(p&&typeof p.play==='function'){p.play();return;}}catch(e){}" +
                                "        try{var instances=jwplayer.getInstances();if(instances.length>0){instances[0].play();return;}}catch(e){}" +
                                "      }" +
                                "    }catch(e){}" +
                                "    try{" +
                                "      var videos=document.querySelectorAll('video');" +
                                "      if(videos.length>0){" +
                                "        var v=videos[0];" +
                                "        if(v.paused){" +
                                "          v.muted=true;" +
                                "          var playPromise=v.play();" +
                                "          if(playPromise!==undefined){playPromise.catch(function(error){});}" +
                                "        }" +
                                "      }" +
                                "    }catch(e){}" +
                                "  }" +
                                "  " +
                                "  function removeBlockingElements(){" +
                                "    try{" +
                                "      var problematicCSS=['pointer-events:none','display:none','visibility:hidden','height:0','width:0'];" +
                                "      document.querySelectorAll('*').forEach(function(el){" +
                                "        var style=window.getComputedStyle(el);" +
                                "        if((style.pointerEvents==='none'||style.display==='none'||style.visibility==='hidden')" +
                                "          && !el.closest('video') && !el.closest('[class*=\"player\"]')){" +
                                "          if(!el.textContent.includes('video')){" +
                                "            el.style.display='block!important';" +
                                "            el.style.visibility='visible!important';" +
                                "            el.style.pointerEvents='auto!important';" +
                                "          }" +
                                "        }" +
                                "      });" +
                                "    }catch(e){}" +
                                "  }" +
                                "  " +
                                "  var mutationObserver=new MutationObserver(function(mutations){" +
                                "    killAllPopups();" +
                                "    aggressiveCloseButtons();" +
                                "    removeBlockingElements();" +
                                "    forceAutoplay();" +
                                "  });" +
                                "  " +
                                "  if(document.body){" +
                                "    mutationObserver.observe(document.documentElement,{" +
                                "      childList:true," +
                                "      subtree:true," +
                                "      attributes:true," +
                                "      attributeFilter:['style','class','id','onclick','data-action']" +
                                "    });" +
                                "  }" +
                                "  " +
                                "  var iterationCount=0;" +
                                "  var maxIterations=140;" +
                                "  var blockingInterval=setInterval(function(){" +
                                "    killAllPopups();" +
                                "    aggressiveCloseButtons();" +
                                "    removeBlockingElements();" +
                                "    forceAutoplay();" +
                                "    " +
                                "    document.querySelectorAll('header,footer,nav,aside,.navbar,.header,.footer,.menu,.sidebar,[class*=\"nav\"],[class*=\"menu\"]').forEach(function(el){"+
                                "      el.style.display='none!important';"+
                                "    });"+
                                "    " +
                                "    document.querySelectorAll('video,iframe,[class*=\"player\"],[class*=\"video\"]').forEach(function(el){"+
                                "      el.style.position='fixed!important';"+
                                "      el.style.top='0!important';"+
                                "      el.style.left='0!important';"+
                                "      el.style.width='100vw!important';"+
                                "      el.style.height='100vh!important';"+
                                "      el.style.zIndex='9999!important';"+
                                "      el.style.margin='0!important';"+
                                "      el.style.padding='0!important';"+
                                "    });"+
                                "    " +
                                "    iterationCount++;" +
                                "    if(iterationCount>=maxIterations){clearInterval(blockingInterval);}" +
                                "  },160);" +
                                "  " +
                                "  setTimeout(function(){mutationObserver.disconnect();clearInterval(blockingInterval);},45000);" +
                                "})();", null);

                view.evaluateJavascript(
                        "(function(){"+
                                "  try{"+
                                "    var sn=(window.servername||new URLSearchParams(location.search).get('s')||'');"+
                                "    if(sn){"+
                                "      var key='msj_'+sn;"+
                                "      localStorage.setItem(key, JSON.stringify({value:true,expiry:Date.now()+1440*60000}));"+
                                "    }"+
                                "    if(typeof hideMsj==='function'){ hideMsj(1440); }"+
                                "    var msj=document.getElementById('msjad');"+
                                "    if(msj){ msj.style.display='none'; }"+
                                "  }catch(e){}"+
                                "})();", null);

                view.evaluateJavascript(
                        "(function(){"+
                                "  try{"+
                                "    window._adscore_disabled=true;"+
                                "    window.COMSCORE_DISABLED=true;"+
                                "    window.adblock=true;"+
                                "  }catch(e){}"+
                                "  try{"+
                                "    var origXHRSend=XMLHttpRequest.prototype.send;"+
                                "    XMLHttpRequest.prototype.send=function(data){"+
                                "      if(this.__proto__.constructor.name==='XMLHttpRequest'){"+
                                "        var url=(this._url||'').toLowerCase();"+
                                "        if(url.includes('adscore')||url.includes('datadome')||url.includes('perimeterx')){"+
                                "          this.onload=null;this.onerror=null;"+
                                "          return;"+
                                "        }"+
                                "      }"+
                                "      return origXHRSend.apply(this,arguments);"+
                                "    };"+
                                 "  }catch(e){}"+
                                "})();", null);

                // MP4UPLOAD-SPECIFIC: Eliminar overlay ads y logo watermark del DOM
                view.evaluateJavascript(
                        "(function(){" +
                                "  function killMp4(){" +
                                "    var el=document.getElementById('overlayads');" +
                                "    if(el){el.parentNode.removeChild(el);}" +
                                "    var aa=document.getElementById('aa1fa');" +
                                "    if(aa){aa.parentNode.removeChild(aa);}" +
                                "    var imgs=document.querySelectorAll('img[src*=\"mp4upload.com/images\"],img[src*=\"fhd.png\"],.vjs-logo,.nuevo-logo,[class*=\"logo\"],[id*=\"logo\"],[class*=\"watermark\"]');" +
                                "    imgs.forEach(function(i){i.parentNode.removeChild(i);});" +
                                "    var ovs=document.querySelectorAll('div[id*=\"overlay\"],div[class*=\"overlay\"],div[id*=\"popup\"]');" +
                                "    ovs.forEach(function(o){if(!o.contains(document.querySelector('video'))){o.parentNode.removeChild(o);}});" +
                                "  }" +
                                "  killMp4();" +
                                "  if(typeof player!=='undefined'&&player.off){player.off('ready');player.off('play');player.off('pause');}" +
                                "  if(!window.__mp4Obs){" +
                                "    window.__mp4Obs=new MutationObserver(function(muts){" +
                                "      for(var i=0;i<muts.length;i++){" +
                                "        var m=muts[i];" +
                                "        if(m.addedNodes.length>0||(m.type==='attributes'&&m.attributeName==='style')){killMp4();}" +
                                "      }" +
                                "    });" +
                                "    window.__mp4Obs.observe(document.body,{childList:true,subtree:true,attributes:true,attributeFilter:['style','class','id']});" +
                                "  }" +
                                "  var count=0;" +
                                "  var iv=setInterval(function(){killMp4();count++;if(count>600){clearInterval(iv);}} ,100);" +
                                "  setTimeout(function(){clearInterval(iv);if(window.__mp4Obs){window.__mp4Obs.disconnect();window.__mp4Obs=null;}},60000);" +
                                "})();", null);
            }

            @Override
            public void onReceivedError(WebView view, int errorCode,
                                        String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                    tryNextServer();
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                String host = request.getUrl().getHost();

                if (url.startsWith("blob:")) return false;

                if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts")) {
                    return false;
                }

                if (isDomainAllowed(host)) {
                    Log.d(TAG, "Navegación PERMITIDA: " + url);
                    return false;
                }

                Log.d(TAG, "Navegación BLOQUEADA: " + url);
                return true;
            }

            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                String url = request.getUrl().toString();
                String lowerUrl = url.toLowerCase();

                if (lowerUrl.startsWith("blob:") || lowerUrl.startsWith("data:")) {
                    return super.shouldInterceptRequest(view, request);
                }

                if (isDomainAllowed(host)) {
                    return super.shouldInterceptRequest(view, request);
                }

                if (lowerUrl.contains(".m3u8") || lowerUrl.contains(".mp4") || lowerUrl.contains(".ts") ||
                        lowerUrl.contains(".wasm") || lowerUrl.contains("/hls") || lowerUrl.contains("/video") ||
                        lowerUrl.contains("master.txt") || lowerUrl.contains("index.txt")) {
                    return super.shouldInterceptRequest(view, request);
                }

                // FIX BUG 3: Bloqueo de Cloudflare challenge más específico.
                // Antes bloqueaba cualquier URL con "cloudflare" + "challenge" lo cual
                // rompía scripts legítimos. Ahora solo bloquea el endpoint real de challenge.
                boolean isCloudflareChallengeEndpoint =
                        lowerUrl.contains("challenges.cloudflare.com") ||
                                lowerUrl.contains("challenge-platform/h/") ||
                                lowerUrl.contains("/cdn-cgi/challenge-platform");

                if (lowerUrl.contains("playermsj.js") || lowerUrl.contains("popunder") ||
                        lowerUrl.contains("adblock") || lowerUrl.contains("antiblock") || lowerUrl.contains("anti-ad") ||
                        lowerUrl.contains("swal") || lowerUrl.contains("sweetalert") ||
                        lowerUrl.contains("recaptcha") ||
                        isCloudflareChallengeEndpoint ||          // FIX BUG 3
                        lowerUrl.contains("fpjs.io") || lowerUrl.contains("bot-check") ||
                        lowerUrl.contains("/js/ad") || lowerUrl.contains("/js/pop") ||
                        lowerUrl.contains("analytics") && !isDomainAllowed(host) ||
                        lowerUrl.contains("pixel") && lowerUrl.contains("track") ||
                        lowerUrl.contains("popup") || lowerUrl.contains("banner.js") ||
                        // Mp4upload specific ad scripts
                        lowerUrl.contains("slavirappels") || lowerUrl.contains("visageagar") ||
                        lowerUrl.contains("milkdelirious")) {
                    Log.d(TAG, "BLOQUEADO script: " + url);
                    return new WebResourceResponse("application/javascript", "UTF-8",
                            new ByteArrayInputStream("console.log('blocked');".getBytes()));
                }

                if (isAdDomain(host)) {
                    Log.d(TAG, "BLOQUEADO dominio ad: " + url);
                    return new WebResourceResponse("text/plain", "UTF-8",
                            new ByteArrayInputStream("".getBytes()));
                }

                if (request.getUrl().getPath() != null &&
                        request.getUrl().getPath().contains("iframe")) {
                    if (lowerUrl.contains("/ad") || lowerUrl.contains("banner") ||
                            lowerUrl.contains("popads")) {
                        Log.d(TAG, "BLOQUEADO iframe ad: " + url);
                        return new WebResourceResponse("text/html", "UTF-8",
                                new ByteArrayInputStream("<html></html>".getBytes()));
                    }
                }

                return super.shouldInterceptRequest(view, request);
            }
        });

        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Referer", "https://jkanime.net/");
        webView.loadUrl(prepareEmbedUrl(embedUrl), headers);

        startServerTimeout();

        if (wvFullscreen != null) {
            wvFullscreen.setOnClickListener(v -> toggleOrientation());
        }
        if (wvRew != null) {
            wvRew.setOnClickListener(v -> evalJS(
                    "(function(){try{if(typeof jwplayer!=='undefined'){var p=jwplayer();if(p&&p.seek){p.seek(Math.max(0,(p.getPosition()||0)-10));return;}}}catch(e){}" +
                            "var v=document.querySelector('video');if(v){v.currentTime=Math.max(0,v.currentTime-10);} })();"
            ));
        }
        if (wvFfwd != null) {
            wvFfwd.setOnClickListener(v -> evalJS(
                    "(function(){try{if(typeof jwplayer!=='undefined'){var p=jwplayer();if(p&&p.seek){p.seek((p.getPosition()||0)+10);return;}}}catch(e){}" +
                            "var v=document.querySelector('video');if(v){v.currentTime=v.currentTime+10;} })();"
            ));
        }
        if (wvPlayPause != null) {
            wvPlayPause.setOnClickListener(v -> {
                if (isWvPaused) {
                    evalJS("(function(){try{if(typeof jwplayer!=='undefined'){var p=jwplayer();if(p&&p.play){p.play();return;}}}catch(e){}var v=document.querySelector('video');if(v){try{v.play();}catch(e){}}})();");
                    isWvPaused = false;
                    wvPlayPause.setImageResource(android.R.drawable.ic_media_pause);
                } else {
                    evalJS("(function(){try{if(typeof jwplayer!=='undefined'){var p=jwplayer();if(p&&p.pause){p.pause();return;}}}catch(e){}var v=document.querySelector('video');if(v){try{v.pause();}catch(e){}}})();");
                    isWvPaused = true;
                    wvPlayPause.setImageResource(android.R.drawable.ic_media_play);
                }
            });
        }
    }

    private void tryNextServer() {
        cancelServerTimeout();
        if (serverUrls == null || serverUrls.length == 0) return;

        currentIndex++;
        if (currentIndex < serverUrls.length) {
            String name = (serverNames != null && currentIndex < serverNames.length)
                    ? serverNames[currentIndex] : "Servidor " + (currentIndex + 1);

            Log.d(TAG, "Fallback → probando: " + name);
            Toast.makeText(this,
                    String.format(getString(R.string.server_failed), name),
                    Toast.LENGTH_SHORT).show();

            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle(name);
            }

            pageLoaded = false;
            progressBar.setVisibility(View.VISIBLE);

            String nextUrl = serverUrls[currentIndex];
            if (nextUrl == null || nextUrl.trim().isEmpty()) {
                Log.w(TAG, "URL vacía para servidor " + name + ", saltando");
                tryNextServer();
                return;
            }

            java.util.Map<String, String> headers = new java.util.HashMap<>();
            headers.put("Referer", "https://jkanime.net/");
            webView.loadUrl(prepareEmbedUrl(nextUrl), headers);
            startServerTimeout();
        } else {
            Toast.makeText(this, R.string.all_servers_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void startServerTimeout() {
        cancelServerTimeout();
        timeoutRunnable = () -> {
            if (!pageLoaded) {
                Log.w(TAG, "Timeout en servidor " + currentIndex);
                tryNextServer();
            }
        };
        timeoutHandler.postDelayed(timeoutRunnable, TIMEOUT_MS);
    }

    private void cancelServerTimeout() {
        if (timeoutRunnable != null) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
            timeoutRunnable = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            if (customViewCallback != null) {
                customViewCallback.onCustomViewHidden();
            }
            FrameLayout decorView = (FrameLayout) getWindow().getDecorView();
            decorView.removeView(customView);
            customView = null;
            customViewCallback = null;
            webView.setVisibility(View.VISIBLE);
            return;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (webView != null) webView.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override
    protected void onDestroy() {
        cancelServerTimeout();
        releaseExoPlayer();
        if (webView != null) {
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) parent.removeView(webView);
            webView.stopLoading();
            webView.clearHistory();
            webView.clearCache(true);
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private void evalJS(String js) {
        if (webView != null) webView.evaluateJavascript(js, null);
    }

    private String prepareEmbedUrl(String url) {
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost() != null ? u.getHost().toLowerCase() : "";
            
            // FIX: Convertir URLs de descarga /d/ a embed /e/ en filemoon para evitar ads
            if (host.contains("filemoon")) {
                String path = u.getPath() != null ? u.getPath() : "";
                if (path.startsWith("/d/")) {
                    // Convertir a ruta canónica /e/{id} para evitar abrir la app web completa
                    String rawId = path.substring(3);
                    int slashIdx = rawId.indexOf('/');
                    String fileId = slashIdx > 0 ? rawId.substring(0, slashIdx) : rawId;
                    String embedPath = "/e/" + fileId;
                    Uri.Builder builder = new Uri.Builder()
                            .scheme(u.getScheme())
                            .authority(u.getAuthority())
                            .path(embedPath);
                    for (String param : u.getQueryParameterNames()) {
                        builder.appendQueryParameter(param, u.getQueryParameter(param));
                    }
                    url = builder.build().toString();
                    Log.d(TAG, "Filemoon /d/ → /e/: " + url);
                }
            }
            
            u = Uri.parse(url);
            host = u.getHost() != null ? u.getHost().toLowerCase() : "";
            boolean likelySupportsAutoplay =
                    host.contains("wish") || host.contains("voe") ||
                            host.contains("filemoon") || host.contains("mixdrop") ||
                            host.contains("mp4upload") || host.contains("streamtape") ||
                            host.contains("dood") || host.contains("ok.ru") ||
                            host.contains("burstcloud") || host.contains("latinoyt");
            if (!likelySupportsAutoplay) return url;
            Uri.Builder b = u.buildUpon();
            if (u.getQueryParameter("autoplay") == null) b.appendQueryParameter("autoplay", "1");
            if (u.getQueryParameter("muted") == null) b.appendQueryParameter("muted", "1");
            if (u.getQueryParameter("autostart") == null) b.appendQueryParameter("autostart", "true");
            return b.build().toString();
        } catch (Exception e) {
            return url;
        }
    }

    private boolean isLandscape = false;
    private void toggleOrientation() {
        isLandscape = !isLandscape;
        if (isLandscape) {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            if (wvFullscreen != null) wvFullscreen.setImageResource(android.R.drawable.ic_menu_view);
            enterImmersive();
        } else {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            if (wvFullscreen != null) wvFullscreen.setImageResource(android.R.drawable.ic_menu_view);
            exitImmersive();
        }
    }

    private void enterImmersive() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        );
        if (toolbar != null) toolbar.setVisibility(View.GONE);
        if (webviewControls != null) webviewControls.setVisibility(View.VISIBLE);
    }

    private void exitImmersive() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        if (toolbar != null) toolbar.setVisibility(View.VISIBLE);
    }

    /**
     * Configura ExoPlayer para reproducción de HLS/DASH
     * con buffering optimizado para evitar stuttering
     */
    private void setupExoPlayer(String hlsUrl) {
        Log.d(TAG, "Inicializando ExoPlayer para: " + hlsUrl);

        // Seguridad: limpiar cualquier instancia previa al reintentar con otro servidor.
        releaseExoPlayer();
        
        // Crear PlayerView si no existe
        if (playerView == null) {
            playerView = findViewById(R.id.playerView);
        }
        
        // Crear ExoPlayer con configuración de buffer optimizada
        exoPlayer = ExoPlayerHelper.createOptimizedPlayer(this);
        playerView.setPlayer(exoPlayer);
        playerView.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);
        
        // Configurar listeners
        ExoPlayerHelper.setupPlayerListener(exoPlayer, new ExoPlayerHelper.PlayerEventListener() {
            @Override
            public void onBuffering() {
                Log.d(TAG, "ExoPlayer: Buffering...");
                progressBar.setVisibility(View.VISIBLE);
            }
            
            @Override
            public void onReady() {
                Log.d(TAG, "ExoPlayer: Listo para reproducir");
                progressBar.setVisibility(View.GONE);
                pageLoaded = true;
                cancelServerTimeout();
            }
            
            @Override
            public void onEnded() {
                Log.d(TAG, "ExoPlayer: Reproducción finalizada");
            }
            
            @Override
            public void onError(String errorMessage) {
                Log.e(TAG, "ExoPlayer error: " + errorMessage);
                Toast.makeText(PlayerActivity.this, 
                    "Error en reproducción: " + errorMessage, 
                    Toast.LENGTH_SHORT).show();
                progressBar.setVisibility(View.GONE);
                
                // Intentar siguiente servidor si falla
                tryNextServer();
            }
            
            @Override
            public void onPlayingChanged(boolean isPlaying) {
                Log.d(TAG, "ExoPlayer playing: " + isPlaying);
                if (isPlaying) {
                    progressBar.setVisibility(View.GONE);
                }
            }
        });
        
        // Cargar URL con ExoPlayer
        ExoPlayerHelper.loadUrl(exoPlayer, hlsUrl, "https://jkanime.net/");
        startServerTimeout();
    }
    
    /**
     * Libera recursos de ExoPlayer
     */
    private void releaseExoPlayer() {
        if (exoPlayer != null) {
            Log.d(TAG, "Liberando ExoPlayer");
            exoPlayer.release();
            exoPlayer = null;
        }
        if (playerView != null) {
            playerView.setPlayer(null);
        }
    }
}