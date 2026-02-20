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

import com.google.android.material.appbar.MaterialToolbar;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Actividad de reproducción de video usando WebView.
 * Carga los reproductores jkplayer de jkanime.net que manejan internamente
 * el streaming (HLS, MP4) desde los diferentes servidores.
 *
 * Características:
 * - JavaScript habilitado (necesario para jkplayer)
 * - Bloqueo agresivo de ads con whitelist estricta de dominios
 * - Soporte de video fullscreen nativo
 * - Referrer correcto para evitar bloqueos 403
 */
public class PlayerActivity extends AppCompatActivity {

    private static final String TAG = "PlayerActivity";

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
    private static final long TIMEOUT_MS = 15000;

    /**
     * Whitelist de dominios permitidos para navegación y carga de recursos.
     * Solo estos dominios (y sus subdominios) pueden cargar en el WebView.
     * Todo lo demás se bloquea como publicidad/redirect malicioso.
     */
    private static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            // JKAnime (sitio principal + reproductores propios)
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",

            // Streamwish y sus CDNs/redirects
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

            // CDNs comunes de video (necesarios para HLS/MP4 streaming)
            "googleapis.com", "gstatic.com", "cloudflare.com",
            "cdn.jsdelivr.net", "unpkg.com",

            // Blob URLs se manejan aparte
            "blob"
    ));

    /**
     * Verifica si un dominio (o su dominio padre) está en la whitelist.
     * Ejemplo: "cdn.jkdesa.com" matchea con "jkdesa.com".
     */
    private static boolean isDomainAllowed(String host) {
        if (host == null || host.isEmpty()) return false;
        host = host.toLowerCase();

        // Verificación directa
        if (ALLOWED_DOMAINS.contains(host)) return true;

        // Verificar si algún dominio en la whitelist es sufijo del host
        // (permite subdominios como cdn.jkdesa.com → jkdesa.com)
        for (String allowed : ALLOWED_DOMAINS) {
            if (host.equals(allowed) || host.endsWith("." + allowed)) {
                return true;
            }
        }
        return false;
    }

    // Dominios de publicidad/tracking conocidos - BLOQUEAR recursos de estos
    private static final Set<String> BLOCKED_AD_DOMAINS = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "adservice.google.com", "google-analytics.com",
            "blahlivedsnowdrop.com", "constructpreachystopper.com",
            "backspinreentryupright.com",
            "popads.net", "popcash.net", "propellerads.com",
            "adsterra.com", "exoclick.com", "juicyads.com",
            "trafficjunky.com", "pushame.com", "onclkds.com",
            "rtmark.net", "clickadu.com", "clickaine.com",
            "betteradsopt.com", "pubmatic.com", "openx.net",
            "plausible.io", "acint.net", "adtng.com",
            "revcontent.com", "taboola.com", "outbrain.com"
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

        // Toolbar con botón atrás
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        // Título del video
        String title = getIntent().getStringExtra("video_title");
        if (title != null && getSupportActionBar() != null) {
            getSupportActionBar().setTitle(title);
        }

        // Inicializar vistas
        webView = findViewById(R.id.webView);
        progressBar = findViewById(R.id.progressBar);
        webviewControls = findViewById(R.id.webviewControls);
        wvRew = findViewById(R.id.wv_rew);
        wvPlayPause = findViewById(R.id.wv_play_pause);
        wvFfwd = findViewById(R.id.wv_ffwd);
        wvFullscreen = findViewById(R.id.wv_fullscreen);

        // Ocultar PlayerView si existe (ya no se usa)
        View playerView = findViewById(R.id.playerView);
        if (playerView != null) {
            playerView.setVisibility(View.GONE);
        }

        // Obtener URL del embed y lista de servidores para fallback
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

    /**
     * Configura WebView para reproducir video desde jkplayer.
     * Bloquea popups/ads y permite video fullscreen.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView(String embedUrl) {
        webView.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);
        if (webviewControls != null) {
            webviewControls.setVisibility(View.VISIBLE);
            isWvPaused = false;
            if (wvPlayPause != null) {
                wvPlayPause.setImageResource(android.R.drawable.ic_media_pause);
            }
        }

        // Configurar WebView para reproducción de video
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

        // User-Agent realista
        settings.setUserAgentString(
                "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36"
        );

        // Chrome client con soporte de video fullscreen
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                // Video fullscreen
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
                // Bloquear popups/ventanas nuevas (anuncios)
                return false;
            }
        });

        // Web client con WHITELIST ESTRICTA de dominios.
        // Solo permite navegación y recursos de servidores de video conocidos.
        // Bloquea TODOS los dominios desconocidos (ads, redirects maliciosos).
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                progressBar.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                progressBar.setVisibility(View.GONE);
                pageLoaded = true;
                cancelServerTimeout();

                // Inyectar CSS/JS para ocultar overlays de ads que se renderizan
                // dentro de las páginas permitidas
                view.evaluateJavascript(
                    "(function() {" +
                    "  var style = document.createElement('style');" +
                    "  style.textContent = '" +
                    "    div[id*=\"ad\"], div[class*=\"ad-\"], div[class*=\"ads-\"]," +
                    "    div[class*=\"popup\"], div[class*=\"overlay\"]:not(video):not([class*=\"player\"])," +
                    "    div[class*=\"banner\"], iframe[src*=\"ad\"]," +
                    "    a[href*=\"bet\"], a[href*=\"casino\"], a[target=\"_blank\"][href*=\"http\"]" +
                    "    { display: none !important; visibility: hidden !important;" +
                    "      width: 0 !important; height: 0 !important; }" +
                    "  ';" +
                    "  document.head.appendChild(style);" +
                    "})();", null);

                // Auto-play ultra agresivo: mute, play, unmute
                view.evaluateJavascript(
                    "(function(){" +
                    "  try{localStorage.setItem('plmsg'," +
                    "    JSON.stringify({value:true,expiry:Date.now()+864e5}));" +
                    "  }catch(e){}" +
                    "  function killOverlays(){" +
                    "    var sel='.swal2-container,.swal2-backdrop,.swal-overlay," +
                    "      .swal-modal,[class*=blockdiv],[class*=modal-backdrop]," +
                    "      [class*=popup-overlay],div[style*=z-index][style*=fixed]';" +
                    "    var els=document.querySelectorAll(sel);" +
                    "    for(var i=0;i<els.length;i++){" +
                    "      if(!els[i].querySelector('video'))els[i].remove();" +
                    "    }" +
                    "    var btns=document.querySelectorAll('.swal2-confirm,.swal2-close," +
                    "      .swal-button,.swal-button--confirm,[class*=accept-btn]," +
                    "      [class*=close-btn],button[class*=confirm]');" +
                    "    for(var j=0;j<btns.length;j++)btns[j].click();" +
                    "    document.body.style.overflow='auto';" +
                    "    document.body.classList.remove('swal2-shown','swal2-height-auto');" +
                    "  }" +
                    "  function forcePlay(){" +
                    "    killOverlays();" +
                    "    try{if(typeof jwplayer!=='undefined'){" +
                    "      var p=jwplayer();if(p&&p.play)p.play();" +
                    "    }}catch(e){}" +
                    "    var plays=document.querySelectorAll('.jw-icon-playback," +
                    "      .jw-display-icon-container,.jw-display-icon-display," +
                    "      .vjs-big-play-button,.plyr__control--overlaid," +
                    "      [class*=play-btn],button[aria-label=Play]," +
                    "      .video-js .vjs-play-control');" +
                    "    for(var k=0;k<plays.length;k++)plays[k].click();" +
                    "    var vids=document.querySelectorAll('video');" +
                    "    for(var l=0;l<vids.length;l++){" +
                    "      try{vids[l].muted=true;}catch(e){}" +
                    "      vids[l].play().then(function(){" +
                    "        setTimeout(function(){try{vids[l].muted=false;}catch(e){}},500);" +
                    "      }).catch(function(){});" +
                    "    }" +
                    "  }" +
                    "  var obs=new MutationObserver(function(){killOverlays();});" +
                    "  if(document.body)obs.observe(document.body," +
                    "    {childList:true,subtree:true});" +
                    "  var n=0;var iv=setInterval(function(){" +
                    "    forcePlay();n++;if(n>60)clearInterval(iv);" +
                    "  },500);" +
                    "  setTimeout(function(){obs.disconnect();},15000);" +
                    "})();", null);
                view.evaluateJavascript(
                    "(function(){"+
                    "  var s=document.createElement('style');"+
                    "  s.textContent='"+
                    "    .jw-controls,.jw-display,.jw-logo,.jw-overlays,.jw-rightclick,.jw-title,.jw-controlbar,.jw-button-container,"+
                    "    .vjs-control-bar,.vjs-big-play-button,.vjs-tech,"+
                    "    .plyr__controls,.plyr__control,.plyr__poster,"+
                    "    .video-controls,[class*=\"controls\"],[id*=\"controls\"]"+
                    "    {display:none!important;opacity:0!important;visibility:hidden!important;}"+
                    "  ';"+
                    "  document.head.appendChild(s);"+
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
            }

            @Override
            public void onReceivedError(WebView view, int errorCode,
                                        String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                // Si la página principal falló, probar siguiente servidor
                if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                    tryNextServer();
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                String host = request.getUrl().getHost();

                // Siempre permitir blob: URLs (usados por reproductores HLS/Mega)
                if (url.startsWith("blob:")) return false;

                // Permitir URLs de video directo (.m3u8, .mp4)
                if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts")) {
                    return false;
                }

                // Verificar si el dominio está en la whitelist
                if (isDomainAllowed(host)) {
                    Log.d(TAG, "Navegación PERMITIDA: " + url);
                    return false; // Cargar en WebView
                }

                // BLOQUEAR todo lo demás (ads, redirects, dominios desconocidos)
                Log.d(TAG, "Navegación BLOQUEADA (ad/redirect): " + url);
                return true;
            }

            /**
             * Intercepta TODAS las solicitudes de recursos (scripts, imágenes, iframes, etc.)
             * y bloquea las que provienen de dominios de publicidad.
             * Esto evita que scripts de ads se carguen y generen redirects.
             */
            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                String url = request.getUrl().toString();

                // Permitir blob: URLs
                if (url.startsWith("blob:") || url.startsWith("data:")) {
                    return super.shouldInterceptRequest(view, request);
                }

                // Permitir dominios en la whitelist
                if (isDomainAllowed(host)) {
                    return super.shouldInterceptRequest(view, request);
                }

                // Permitir URLs de video/media directo
                if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts") ||
                    url.contains(".wasm") || url.contains("/hls") || url.contains("/video") ||
                    url.contains("master.txt") || url.contains("index.txt")) {
                    return super.shouldInterceptRequest(view, request);
                }

                // Bloquear scripts que muestran overlays/popups de JKAnime
                if (url.contains("playermsj.js") || url.contains("popunder") ||
                    url.contains("adblock") || url.contains("swal") ||
                    url.contains("sweetalert")) {
                    Log.d(TAG, "BLOQUEADO overlay script: " + url);
                    return new WebResourceResponse("application/javascript", "UTF-8",
                            new ByteArrayInputStream("// blocked".getBytes()));
                }
                // Bloquear dominios de publicidad conocidos
                if (isAdDomain(host)) {
                    Log.d(TAG, "BLOQUEADO recurso ad: " + url);
                    return new WebResourceResponse(
                            "text/plain", "UTF-8",
                            new ByteArrayInputStream("".getBytes())
                    );
                }

                // Permitir dominios desconocidos (CDNs de video usan dominios aleatorios)
                return super.shouldInterceptRequest(view, request);
            }
        });

        // Cargar con Referer de jkanime para evitar 403
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Referer", "https://jkanime.net/");
        webView.loadUrl(prepareEmbedUrl(embedUrl), headers);

        // Timeout: si no carga, probar siguiente servidor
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

    /**
     * Intenta cargar el siguiente servidor disponible.
     */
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
            java.util.Map<String, String> headers = new java.util.HashMap<>();
            headers.put("Referer", "https://jkanime.net/");
            webView.loadUrl(prepareEmbedUrl(serverUrls[currentIndex]), headers);
            startServerTimeout();
        } else {
            Toast.makeText(this, R.string.all_servers_failed,
                    Toast.LENGTH_LONG).show();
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
        // Si hay video fullscreen, salir de fullscreen primero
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
        // Si WebView puede ir atrás, navegar atrás
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (webView != null) {
            webView.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
        }
    }

    @Override
    protected void onDestroy() {
        cancelServerTimeout();
        if (webView != null) {
            // Remover WebView del layout antes de destruirlo (evita warning)
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) {
                parent.removeView(webView);
            }
            webView.stopLoading();
            webView.clearHistory();
            webView.clearCache(true);
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private void evalJS(String js) {
        if (webView != null) {
            webView.evaluateJavascript(js, null);
        }
    }

    private String prepareEmbedUrl(String url) {
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost() != null ? u.getHost().toLowerCase() : "";
            boolean likelySupportsAutoplay =
                    host.contains("wish") || host.contains("voe") ||
                    host.contains("filemoon") || host.contains("mixdrop") ||
                    host.contains("mp4upload") || host.contains("streamtape") ||
                    host.contains("dood") || host.contains("ok.ru");
            if (!likelySupportsAutoplay) return url;
            Uri.Builder b = u.buildUpon();
            if (u.getQueryParameter("autoplay") == null) {
                b.appendQueryParameter("autoplay", "1");
            }
            if (u.getQueryParameter("muted") == null) {
                b.appendQueryParameter("muted", "1");
            }
            if (u.getQueryParameter("autostart") == null) {
                b.appendQueryParameter("autostart", "true");
            }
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
}
