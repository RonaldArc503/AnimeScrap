package com.example.anime.activities;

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
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.adapters.ServerAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.network.JKAnimeScraper;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.content.res.Configuration;
import android.view.GestureDetector;
import android.view.MotionEvent;
import com.example.anime.PlayerActivity;
import com.example.anime.R;

/**
 * Pantalla de episodio estilo Crunchyroll.
 *
 * Flujo:
 * 1. Muestra reproductor arriba + info debajo
 * 2. Carga servidores en background
 * 3. AUTO-PLAY: inicia reproducción con el mejor servidor automáticamente
 * 4. Si falla, prueba el siguiente servidor automáticamente
 * 5. El usuario puede tocar chips para cambiar servidor manualmente
 */
public class EpisodeDetailActivity extends AppCompatActivity
        implements ServerAdapter.OnServerClickListener {

    private static final String TAG = "EpisodeDetail";

    // Orden de prioridad de servidores (los mejores primero)
        private static final List<String> SERVER_PRIORITY = Arrays.asList(
            "Filemoon", "Desu", "Magi", "Streamwish", "VOE",
            "Vidhide", "Mp4upload", "Mixdrop", "Streamtape",
            "Doodstream", "Mega", "OK.ru"
        );

    // Timeout para considerar un servidor como fallido (ms)
    private static final long SERVER_TIMEOUT_MS = 15000;

    // ================== Vistas ==================

    private androidx.media3.ui.PlayerView exoPlayerView;
    private androidx.media3.exoplayer.ExoPlayer exoPlayer;
    private WebView webViewPlayer;
    private FrameLayout playerContainer;
    private android.widget.ScrollView scrollContent;
    private LinearLayout loadingOverlay;
    private ProgressBar progressPlayer;
    private TextView tvLoadingStatus;
    private ImageView btnFullscreen;
    private MaterialToolbar toolbar;

    private ImageView ivThumbnail;
    private TextView tvTitle;
    private TextView tvEpisode;
    private TextView tvSubtitle;
    private TextView tvCurrentServer;
    private TextView tvSynopsis;
    private TextView tvServersLabel;
    private ProgressBar progressBar;
    private RecyclerView rvServers;
    private MaterialButton btnExpandPlayer;
    private MaterialButton btnDownload;

    // ================== Datos ==================
    private ServerAdapter serverAdapter;
    private List<Server> serverList;
    private AnimeItem animeItem;

    // ================== Auto-play ==================
    private int currentServerIndex = -1;
    private boolean isPlaying = false;
    private boolean pageLoadedSuccessfully = false;
    private Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private Runnable timeoutRunnable;
    private boolean isWvPaused = false;
    private GestureDetector exoGestureDetector;
    

    // ================== Fullscreen ==================
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    // Background execution
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // ================== Whitelist de dominios ==================
    private static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",
            "sfastwish.com", "streamwish.com", "wishembed.com", "strwish.com",
            "awish.pro", "dwish.pro", "flaswish.com", "hlswish.com",
            "wishfast.top", "embedwish.com",
            "voe.sx", "voe.to", "voe.la",
            "vidhide.com", "vidhidepro.com",
            "filemoon.sx", "filemoon.to", "filemoon.in", "moonplayer.com",
            "filemoon.link",
            "mixdrop.co", "mixdrop.to", "mixdrop.sx", "mixdrop.club",
            "mixdroop.co", "mixdrp.co",
            "mp4upload.com",
            "streamtape.com", "strtape.cloud", "stape.fun", "strtpe.link",
            "tapecontent.net", "tapewithadblock.org",
            "doodstream.com", "dood.watch", "dood.to", "dood.so",
            "dood.la", "dood.cx", "dood.sh", "dood.pm", "dood.wf",
            "ds2play.com", "doods.pro", "dooood.com",
            "mega.nz", "mega.co.nz", "mega.io",
            "ok.ru",
            "vidguard.to", "vgfplay.com", "v6embed.xyz",
            "yourupload.com", "sendvid.com", "uqload.co", "uqload.to",
            "wolfstream.tv", "upstream.to", "burstcloud.co",
            "fembed.com", "femax20.com", "feurl.com",
            "googleapis.com", "gstatic.com", "cloudflare.com",
            "cdn.jsdelivr.net", "unpkg.com"
    ));

    private static boolean isDomainAllowed(String host) {
        if (host == null || host.isEmpty()) return false;
        host = host.toLowerCase();
        if (ALLOWED_DOMAINS.contains(host)) return true;
        for (String allowed : ALLOWED_DOMAINS) {
            if (host.endsWith("." + allowed)) return true;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_episode_detail);

        initViews();
        setupToolbar();
        setupServerRecyclerView();
        setupWebView();

        animeItem = (AnimeItem) getIntent().getSerializableExtra("anime_item");
        if (animeItem != null) {
            displayAnimeInfo();
            loadEpisodeData();
        } else {
            Toast.makeText(this, "Error: No se recibieron datos del anime",
                    Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    // ================== Inicialización ==================

    private void initViews() {

    // Player
    playerContainer = findViewById(R.id.playerContainer);
    exoPlayerView = findViewById(R.id.exoPlayerView);
    webViewPlayer = findViewById(R.id.webViewPlayer);
    loadingOverlay = findViewById(R.id.loadingOverlay);
    progressPlayer = findViewById(R.id.progressPlayer);
    tvLoadingStatus = findViewById(R.id.tvLoadingStatus);
    btnFullscreen = findViewById(R.id.btnFullscreen);
    scrollContent = findViewById(R.id.scrollContent);

        // Info
        ivThumbnail = findViewById(R.id.ivThumbnail);
        tvTitle = findViewById(R.id.tvTitle);
        tvEpisode = findViewById(R.id.tvEpisode);
        tvSubtitle = findViewById(R.id.tvSubtitle);
        tvCurrentServer = findViewById(R.id.tvCurrentServer);
        tvSynopsis = findViewById(R.id.tvSynopsis);
        tvServersLabel = findViewById(R.id.tvServersLabel);
        progressBar = findViewById(R.id.progressBar);
        rvServers = findViewById(R.id.rvServers);
        btnExpandPlayer = findViewById(R.id.btnExpandPlayer);
        btnDownload = findViewById(R.id.btnDownload);

        // Botón pantalla completa → abre PlayerActivity
        btnExpandPlayer.setOnClickListener(v -> toggleOrientation());
        btnFullscreen.setOnClickListener(v -> toggleOrientation());
        View exoFs = exoPlayerView.findViewById(R.id.exo_fullscreen);
        if (exoFs != null) {
            exoFs.setOnClickListener(v -> toggleOrientation());
        }

        // Botón descargar
        btnDownload.setOnClickListener(v -> openInBrowser());
    }

    private void setupToolbar() {
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
    }

    private void setupServerRecyclerView() {
        serverList = new ArrayList<>();
        serverAdapter = new ServerAdapter(this, serverList, this);
        rvServers.setLayoutManager(
                new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        rvServers.setAdapter(serverAdapter);
    }

    // ================== WebView del reproductor inline ==================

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
        settings.setSupportMultipleWindows(false);
        settings.setDatabaseEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString(
                "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36");

        // Chrome client con soporte fullscreen
        webViewPlayer.setWebChromeClient(new WebChromeClient() {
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
                webViewPlayer.setVisibility(View.GONE);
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
                webViewPlayer.setVisibility(View.VISIBLE);
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog,
                                          boolean isUserGesture, android.os.Message resultMsg) {
                return false; // Bloquear popups
            }
        });

        // Web client con whitelist estricta + detección de éxito/fallo
        webViewPlayer.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                pageLoadedSuccessfully = false;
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
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);

                // Inyectar CSS anti-ads
                view.evaluateJavascript(
                    "(function() {" +
                    "  var s = document.createElement('style');" +
                    "  s.textContent = '" +
                    "    div[id*=\"ad\"], div[class*=\"ad-\"], div[class*=\"ads-\"]," +
                    "    div[class*=\"popup\"], div[class*=\"overlay\"]:not(video):not([class*=\"player\"])," +
                    "    div[class*=\"banner\"], iframe[src*=\"ad\"]," +
                    "    a[href*=\"bet\"], a[href*=\"casino\"], a[target=\"_blank\"][href*=\"http\"]" +
                    "    { display:none!important;visibility:hidden!important;" +
                    "      width:0!important;height:0!important; }" +
                    "  ';" +
                    "  document.head.appendChild(s);" +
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
                    "  if(document.body)obs.observe(document.body,{childList:true,subtree:true});" +
                    "  var n=0;var iv=setInterval(function(){forcePlay();n++;if(n>60)clearInterval(iv);},500);" +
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

                // Marcar como cargado exitosamente
                pageLoadedSuccessfully = true;
                cancelTimeout();
                onServerLoadSuccess();
            }

            @Override
            public void onReceivedError(WebView view, int errorCode,
                                        String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                Log.w(TAG, "Error cargando: " + failingUrl + " → " + description);
                // Solo tratar como fallo si es la página principal (no un recurso)
                if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                    onServerLoadFailed();
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                String host = request.getUrl().getHost();
                if (url.startsWith("blob:")) return false;
                if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts"))
                    return false;
                if (isDomainAllowed(host)) return false;
                Log.d(TAG, "BLOQUEADO navegación: " + url);
                return true;
            }

            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                String url = request.getUrl().toString();
                if (url.startsWith("blob:") || url.startsWith("data:"))
                    return super.shouldInterceptRequest(view, request);
                if (isDomainAllowed(host))
                    return super.shouldInterceptRequest(view, request);
                if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts") ||
                    url.contains(".wasm") || url.contains("/hls") || url.contains("/video") ||
                    url.contains("master.txt") || url.contains("index.txt"))
                    return super.shouldInterceptRequest(view, request);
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
                    return new WebResourceResponse("text/plain", "UTF-8",
                            new ByteArrayInputStream("".getBytes()));
                }
                // Permitir dominios desconocidos (CDNs de video usan dominios aleatorios)
                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    // ================== Info del anime ==================

    private void displayAnimeInfo() {
        tvTitle.setText(animeItem.getTitulo());
        tvEpisode.setText(animeItem.getEpisodio());

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(animeItem.getTitulo());
        }

        if (animeItem.getImagenUrl() != null && !animeItem.getImagenUrl().isEmpty()) {
            Glide.with(this)
                    .load(animeItem.getImagenUrl())
                    .placeholder(R.drawable.ic_launcher_foreground)
                    .error(R.drawable.ic_launcher_foreground)
                    .into(ivThumbnail);
        }
    }

    // ================== Carga de datos + Auto-play ==================

    private void loadEpisodeData() {
        progressBar.setVisibility(View.VISIBLE);
        tvServersLabel.setText(R.string.loading_servers);
        tvLoadingStatus.setText(R.string.loading_servers);

        executor.execute(() -> {
            try {
                JKAnimeScraper.EpisodeData data =
                        JKAnimeScraper.getEpisodeData(animeItem.getDetailUrl());

                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);

                    // Sinopsis
                    if (data.sinopsis != null && !data.sinopsis.isEmpty()) {
                        tvSynopsis.setText(data.sinopsis);
                    } else {
                        tvSynopsis.setText(R.string.no_synopsis);
                    }

                    // Servidores
                    if (data.servers.isEmpty()) {
                        tvServersLabel.setText(R.string.no_servers);
                        tvLoadingStatus.setText(R.string.no_servers);
                    } else {
                        // Ordenar servidores por prioridad
                        List<Server> sorted = sortServersByPriority(data.servers);
                        serverList.clear();
                        serverList.addAll(sorted);
                        serverAdapter.notifyDataSetChanged();

                        tvServersLabel.setText(getString(R.string.servers_available)
                                + " (" + serverList.size() + ")");

                        // ★ AUTO-PLAY: iniciar con el mejor servidor
                        autoPlayBestServer();
                    }
                });

            } catch (Exception e) {
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    tvServersLabel.setText(R.string.no_servers);
                    tvLoadingStatus.setText(R.string.error_connection);

                    String msg = e.getMessage();
                    if (msg != null && msg.contains("403")) {
                        Toast.makeText(this, R.string.error_cloudflare,
                                Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this,
                                getString(R.string.error_parsing) + "\n" + msg,
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    /**
     * Ordena los servidores según la lista de prioridad.
     * Los servidores que están en SERVER_PRIORITY van primero, en ese orden.
     * Los que no están en la lista van al final.
     */
    private List<Server> sortServersByPriority(List<Server> servers) {
        List<Server> sorted = new ArrayList<>();
        List<Server> remaining = new ArrayList<>(servers);

        for (String priority : SERVER_PRIORITY) {
            for (int i = remaining.size() - 1; i >= 0; i--) {
                Server s = remaining.get(i);
                if (s.getNombre() != null &&
                    s.getNombre().equalsIgnoreCase(priority)) {
                    sorted.add(s);
                    remaining.remove(i);
                }
            }
        }
        // Agregar los que no están en la lista de prioridad
        sorted.addAll(remaining);
        return sorted;
    }

    // ================== Auto-play lógica ==================

    /**
     * Inicia reproducción automática con el primer servidor (mejor prioridad).
     */
    private void autoPlayBestServer() {
        if (serverList.isEmpty()) return;
        playServer(0);
    }

    /**
     * Reproduce un servidor específico por su posición.
     */

    private void playServer(int position) {
        if (position < 0 || position >= serverList.size()) {
            // Todos los servidores fallaron
            tvLoadingStatus.setText(R.string.all_servers_failed);
            tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(getColor(R.color.error));
            tvCurrentServer.setVisibility(View.VISIBLE);
            loadingOverlay.setVisibility(View.VISIBLE);
            progressPlayer.setVisibility(View.GONE);
            return;
        }

        Server server = serverList.get(position);
        currentServerIndex = position;
        isPlaying = false;
        pageLoadedSuccessfully = false;

        // Actualizar UI
        serverAdapter.setSelected(position);
        tvLoadingStatus.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        loadingOverlay.setVisibility(View.VISIBLE);
        progressPlayer.setVisibility(View.VISIBLE);
        btnFullscreen.setVisibility(View.GONE);
        tvCurrentServer.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.warning));
        tvCurrentServer.setVisibility(View.VISIBLE);

        // Primero, intentar extraer enlace directo para ExoPlayer
        exoPlayerView.setVisibility(View.GONE);
        webViewPlayer.setVisibility(View.GONE);

        executor.execute(() -> {
            String directUrl = null;
            try {
                directUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl());
            } catch (Exception ignored) {}
            final String finalDirectUrl = directUrl;
            mainHandler.post(() -> {
                if (finalDirectUrl != null && (finalDirectUrl.endsWith(".m3u8") || finalDirectUrl.endsWith(".mp4"))) {
                    // Reproducir con ExoPlayer
                    playWithExoPlayer(finalDirectUrl);
                } else {
                    // Fallback: WebView
                    playWithWebView(server.getEmbedUrl());
                }
            });
        });
    }

    private void playWithExoPlayer(String videoUrl) {
        // Limpiar WebView
        webViewPlayer.setVisibility(View.GONE);
        if (exoPlayer != null) {
            exoPlayer.release();
        }
        exoPlayer = new androidx.media3.exoplayer.ExoPlayer.Builder(this).build();
        exoPlayerView.setPlayer(exoPlayer);
        exoPlayerView.setVisibility(View.VISIBLE);
        // Disable built-in controller — we'll use gesture double-taps
        exoPlayerView.setUseController(false);

        // Gesture detector for double-tap seek (left/right 10s)
        exoGestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                try {
                    float x = e.getX();
                    int w = exoPlayerView.getWidth();
                    long pos = exoPlayer.getCurrentPosition();
                    if (x < w / 2f) {
                        // left double-tap -> rewind 10s
                        long seekTo = Math.max(0, pos - 10000);
                        exoPlayer.seekTo(seekTo);
                    } else {
                        // right double-tap -> forward 10s
                        long duration = exoPlayer.getDuration();
                        long seekTo = pos + 10000;
                        if (duration > 0 && seekTo > duration) seekTo = duration;
                        exoPlayer.seekTo(seekTo);
                    }
                } catch (Exception ignored) {}
                return true; // consume the double-tap
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                // Single tap toggles play/pause
                try {
                    if (exoPlayer.isPlaying()) exoPlayer.pause();
                    else exoPlayer.play();
                } catch (Exception ignored) {}
                return true;
            }
        });

        // Attach touch listener that lets gesture detector consume double-taps
        exoPlayerView.setOnTouchListener((v, event) -> {
            if (exoGestureDetector != null) {
                boolean handled = exoGestureDetector.onTouchEvent(event);
                if (handled) return true; // consume when gesture detected
            }
            // Consume all touch events on the PlayerView to prevent default expansion
            return true;
        });
        androidx.media3.common.MediaItem mediaItem = androidx.media3.common.MediaItem.fromUri(videoUrl);
        exoPlayer.setMediaItem(mediaItem);
        exoPlayer.prepare();
        exoPlayer.play();

        // Wire up custom controller buttons (seek +/-10s, play/pause)
        ImageButton btnRew = exoPlayerView.findViewById(R.id.exo_rew);
        ImageButton btnPlay = exoPlayerView.findViewById(R.id.exo_play);
        ImageButton btnFfwd = exoPlayerView.findViewById(R.id.exo_ffwd);

        if (btnPlay != null) {
            // initialize icon
            btnPlay.setImageResource(android.R.drawable.ic_media_pause);
            btnPlay.setOnClickListener(v -> {
                if (exoPlayer.isPlaying()) {
                    exoPlayer.pause();
                    btnPlay.setImageResource(android.R.drawable.ic_media_play);
                } else {
                    exoPlayer.play();
                    btnPlay.setImageResource(android.R.drawable.ic_media_pause);
                }
            });
        }

        if (btnRew != null) {
            btnRew.setOnClickListener(v -> {
                try {
                    long pos = exoPlayer.getCurrentPosition();
                    long seekTo = Math.max(0, pos - 10000);
                    exoPlayer.seekTo(seekTo);
                } catch (Exception ignored) {}
            });
        }

        if (btnFfwd != null) {
            btnFfwd.setOnClickListener(v -> {
                try {
                    long pos = exoPlayer.getCurrentPosition();
                    long duration = exoPlayer.getDuration();
                    long seekTo = pos + 10000;
                    if (duration > 0 && seekTo > duration) seekTo = duration;
                    exoPlayer.seekTo(seekTo);
                } catch (Exception ignored) {}
            });
        }

        loadingOverlay.setVisibility(View.GONE);
        btnFullscreen.setVisibility(View.VISIBLE);
        // Actualizar chip como activo
        serverAdapter.setActive(currentServerIndex);
        tvCurrentServer.setText(String.format(getString(R.string.playing_server), serverList.get(currentServerIndex).getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.success));
        tvCurrentServer.setVisibility(View.VISIBLE);
        Log.d(TAG, "✓ Reproduciendo nativo: " + serverList.get(currentServerIndex).getNombre());
    }

    private void playWithWebView(String embedUrl) {
        exoPlayerView.setVisibility(View.GONE);
        // Cargar URL en WebView
        webViewPlayer.setVisibility(View.VISIBLE);
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Referer", "https://jkanime.net/");
        webViewPlayer.loadUrl(prepareEmbedUrl(embedUrl), headers);
        // Configurar timeout: si no carga en X segundos, probar siguiente
        startTimeout();
    }

    /**
     * Servidor cargó exitosamente → marcar como activo
     */
    private void onServerLoadSuccess() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return;

        isPlaying = true;
        Server server = serverList.get(currentServerIndex);

        // Ocultar overlay, mostrar video
        loadingOverlay.setVisibility(View.GONE);
        btnFullscreen.setVisibility(View.VISIBLE);

        // Actualizar chip como activo
        serverAdapter.setActive(currentServerIndex);

        // Mostrar qué servidor está reproduciendo
        tvCurrentServer.setText(String.format(getString(R.string.playing_server),
                server.getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.success));
        tvCurrentServer.setVisibility(View.VISIBLE);

        Log.d(TAG, "✓ Reproduciendo: " + server.getNombre());
    }

    /**
     * Servidor falló → marcar como error y probar el siguiente
     */
    private void onServerLoadFailed() {
        if (currentServerIndex < 0) return;
        cancelTimeout();

        String failedName = serverList.get(currentServerIndex).getNombre();
        Log.w(TAG, "✗ Falló: " + failedName);

        // Marcar como error en el adapter
        serverAdapter.setError(currentServerIndex);

        Toast.makeText(this,
                String.format(getString(R.string.server_failed), failedName),
                Toast.LENGTH_SHORT).show();

        // Probar siguiente servidor
        tryNextServer();
    }

    /**
     * Intenta el siguiente servidor disponible (que no haya fallado).
     */
    private void tryNextServer() {
        int next = currentServerIndex + 1;
        if (next < serverList.size()) {
            playServer(next);
        } else {
            // Todos fallaron
            tvLoadingStatus.setText(R.string.all_servers_failed);
            tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(getColor(R.color.error));
            loadingOverlay.setVisibility(View.VISIBLE);
            progressPlayer.setVisibility(View.GONE);
            Toast.makeText(this, R.string.all_servers_failed,
                    Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Inicia timeout: si la página no carga en SERVER_TIMEOUT_MS, se considera fallo.
     */
    private void startTimeout() {
        cancelTimeout();
        timeoutRunnable = () -> {
            if (!pageLoadedSuccessfully && !isPlaying) {
                Log.w(TAG, "Timeout para servidor: " +
                        serverList.get(currentServerIndex).getNombre());
                onServerLoadFailed();
            }
        };
        timeoutHandler.postDelayed(timeoutRunnable, SERVER_TIMEOUT_MS);
    }

    private void cancelTimeout() {
        if (timeoutRunnable != null) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
            timeoutRunnable = null;
        }
    }

    // ================== Acciones del usuario ==================

    /**
     * Click en un chip de servidor → cambiar servidor manualmente.
     */
    @Override
    public void onServerClick(Server server, int position) {
        cancelTimeout();
        // Resetear estados excepto errores anteriores
        serverAdapter.setSelected(position);
        playServer(position);
    }

    /**
     * Abre el servidor actual en PlayerActivity (pantalla completa).
     */
    private void openFullscreenPlayer() {
        if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
            Server server = serverList.get(currentServerIndex);
            String title = animeItem.getTitulo() + " - " + animeItem.getEpisodio();

            Intent intent = new Intent(this, PlayerActivity.class);
            intent.putExtra("embed_url", server.getEmbedUrl());
            intent.putExtra("video_title", title);
            // Pasar toda la lista de servidores para fallback en pantalla completa
            intent.putExtra("server_urls", getServerUrls());
            intent.putExtra("server_names", getServerNames());
            intent.putExtra("current_index", currentServerIndex);
            startActivity(intent);
        } else {
            Toast.makeText(this, R.string.no_servers, Toast.LENGTH_SHORT).show();
        }
    }

    private String[] getServerUrls() {
        String[] urls = new String[serverList.size()];
        for (int i = 0; i < serverList.size(); i++) {
            urls[i] = serverList.get(i).getEmbedUrl();
        }
        return urls;
    }

    private String[] getServerNames() {
        String[] names = new String[serverList.size()];
        for (int i = 0; i < serverList.size(); i++) {
            names[i] = serverList.get(i).getNombre();
        }
        return names;
    }

    /**
     * Abre la URL del episodio en el navegador para descargar.
     */
    private void openInBrowser() {
        try {
            String url = animeItem.getDetailUrl();
            Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(browserIntent);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir el navegador",
                    Toast.LENGTH_SHORT).show();
        }
    }

    // ================== Lifecycle ==================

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
            webViewPlayer.setVisibility(View.VISIBLE);
            return;
        }
        if (webViewPlayer != null && webViewPlayer.canGoBack()) {
            webViewPlayer.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (webViewPlayer != null) webViewPlayer.onPause();
        if (exoPlayer != null) exoPlayer.pause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webViewPlayer != null) webViewPlayer.onResume();
        if (exoPlayer != null) exoPlayer.play();
    }

    @Override
    protected void onDestroy() {
        cancelTimeout();
        if (webViewPlayer != null) {
            ViewGroup parent = (ViewGroup) webViewPlayer.getParent();
            if (parent != null) parent.removeView(webViewPlayer);
            webViewPlayer.stopLoading();
            webViewPlayer.clearHistory();
            webViewPlayer.clearCache(true);
            webViewPlayer.destroy();
            webViewPlayer = null;
        }
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
        executor.shutdown();
        super.onDestroy();
    }

    private void evalJS(String js) {
        if (webViewPlayer != null) {
            webViewPlayer.evaluateJavascript(js, null);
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
            if (btnFullscreen != null) btnFullscreen.setImageResource(android.R.drawable.ic_menu_view);
            enterImmersive();
        } else {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            if (btnFullscreen != null) btnFullscreen.setImageResource(android.R.drawable.ic_menu_view);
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
        if (scrollContent != null) scrollContent.setVisibility(View.GONE);
        if (playerContainer != null) {
            ViewGroup.LayoutParams lp = playerContainer.getLayoutParams();
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.setLayoutParams(lp);
        }
    }

    private void exitImmersive() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        if (toolbar != null) toolbar.setVisibility(View.VISIBLE);
        if (scrollContent != null) scrollContent.setVisibility(View.VISIBLE);
        if (playerContainer != null) {
            ViewGroup.LayoutParams lp = playerContainer.getLayoutParams();
            lp.height = dpToPx(220);
            playerContainer.setLayoutParams(lp);
        }
        // ...existing code...
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            // Enter fullscreen immersive mode when landscape
            enterImmersive();
        } else if (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
            // Exit fullscreen when back to portrait
            exitImmersive();
        }
    }
}
