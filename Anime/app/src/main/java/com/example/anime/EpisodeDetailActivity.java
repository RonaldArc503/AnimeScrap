package com.example.anime.activities;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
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
import com.example.anime.R;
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

/**
 * Pantalla de episodio con autoplay mejorado y reanudación automática
 */
public class EpisodeDetailActivity extends AppCompatActivity
        implements ServerAdapter.OnServerClickListener {

    private static final String TAG = "EpisodeDetail";
    private static final List<String> SERVER_PRIORITY = Arrays.asList(
            "Filemoon", "Desu", "Magi", "Streamwish", "VOE",
            "Vidhide", "Mp4upload", "Mixdrop", "Streamtape",
            "Doodstream", "Mega", "OK.ru"
    );
    private static final long SERVER_TIMEOUT_MS = 15000;
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    // Vistas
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

    // Controles personalizados
    private View customControlsContainer;
    private ImageButton btnPlayPause;
    private ImageButton btnRewind;
    private ImageButton btnForward;
    private TextView tvCurrentTime;
    private TextView tvTotalTime;
    private ProgressBar seekBar;
    private boolean controlsVisible = true;
    private Handler controlsHandler = new Handler();
    private Runnable hideControlsRunnable;

    // Datos
    private ServerAdapter serverAdapter;
    private List<Server> serverList;
    private AnimeItem animeItem;
    private int currentServerIndex = -1;
    private boolean isPlaying = false;
    private boolean pageLoadedSuccessfully = false;
    private Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private Runnable timeoutRunnable;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Variables para guardar posición
    private long exoPlayerPosition = 0;
    private boolean wasExoPlayerPlaying = false;

    // Gesture Detector para doble tap
    private GestureDetector gestureDetector;

    // Dominios permitidos
    private static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",
            "sfastwish.com", "streamwish.com", "wishembed.com", "strwish.com",
            "voe.sx", "voe.to", "voe.la",
            "vidhide.com", "vidhidepro.com",
            "filemoon.sx", "filemoon.to", "filemoon.in",
            "mixdrop.co", "mixdrop.to", "mixdrop.sx",
            "mp4upload.com", "streamtape.com", "strtape.cloud",
            "doodstream.com", "dood.watch", "dood.to",
            "mega.nz", "ok.ru"
    ));

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Restaurar estado si existe
        if (savedInstanceState != null) {
            exoPlayerPosition = savedInstanceState.getLong("exoPlayerPosition", 0);
            wasExoPlayerPlaying = savedInstanceState.getBoolean("wasExoPlayerPlaying", false);
            currentServerIndex = savedInstanceState.getInt("currentServerIndex", -1);
            animeItem = (AnimeItem) savedInstanceState.getSerializable("animeItem");
        }

        setContentView(R.layout.activity_episode_detail);
        initViews();
        setupToolbar();
        setupServerRecyclerView();
        setupWebView();
        setupCustomControls();
        setupGestureDetector();

        if (animeItem == null) {
            animeItem = (AnimeItem) getIntent().getSerializableExtra("anime_item");
        }

        if (animeItem != null) {
            displayAnimeInfo();
            loadEpisodeData();
        } else {
            Toast.makeText(this, "Error: No se recibieron datos del anime", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void initViews() {
        playerContainer = findViewById(R.id.playerContainer);
        exoPlayerView = findViewById(R.id.exoPlayerView);
        webViewPlayer = findViewById(R.id.webViewPlayer);
        loadingOverlay = findViewById(R.id.loadingOverlay);
        progressPlayer = findViewById(R.id.progressPlayer);
        tvLoadingStatus = findViewById(R.id.tvLoadingStatus);
        btnFullscreen = findViewById(R.id.btnFullscreen);
        scrollContent = findViewById(R.id.scrollContent);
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

        btnExpandPlayer.setOnClickListener(v -> toggleFullscreen());
        btnFullscreen.setOnClickListener(v -> toggleFullscreen());
        btnDownload.setOnClickListener(v -> openInBrowser());
    }

    private void setupCustomControls() {
        customControlsContainer = findViewById(R.id.customControlsContainer);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnRewind = findViewById(R.id.btnRewind);
        btnForward = findViewById(R.id.btnForward);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvTotalTime = findViewById(R.id.tvTotalTime);
        seekBar = findViewById(R.id.seekBar);

        btnPlayPause.setOnClickListener(v -> togglePlayPause());
        btnRewind.setOnClickListener(v -> seekBy(-10000)); // -10 segundos
        btnForward.setOnClickListener(v -> seekBy(10000));  // +10 segundos

        // Configurar seekBar
        seekBar.setOnTouchListener((v, event) -> true); // Por ahora solo mostrar, luego implementaremos

        hideControlsRunnable = () -> {
            if (customControlsContainer != null && isPlaying) {
                customControlsContainer.setVisibility(View.GONE);
                controlsVisible = false;
            }
        };
    }

    private void setupGestureDetector() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                float x = e.getX();
                int width = playerContainer.getWidth();

                if (x < width / 3f) {
                    // Doble tap en tercio izquierdo - retroceder 10s
                    seekBy(-10000);
                    showControlsTemporarily();
                    showToast("⏪ -10s");
                } else if (x > 2 * width / 3f) {
                    // Doble tap en tercio derecho - adelantar 10s
                    seekBy(10000);
                    showControlsTemporarily();
                    showToast("⏩ +10s");
                }
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                toggleControls();
                return true;
            }
        });

        playerContainer.setOnTouchListener((v, event) -> gestureDetector.onTouchEvent(event));
    }

    private void togglePlayPause() {
        if (exoPlayer != null) {
            if (exoPlayer.isPlaying()) {
                exoPlayer.pause();
                btnPlayPause.setImageResource(android.R.drawable.ic_media_play);
            } else {
                exoPlayer.play();
                btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
            }
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.evaluateJavascript(
                    "(function() {" +
                            "  var videos = document.querySelectorAll('video');" +
                            "  if (videos.length > 0) {" +
                            "    if (videos[0].paused) {" +
                            "      videos[0].play();" +
                            "      Android.onPlayStateChanged(true);" +
                            "    } else {" +
                            "      videos[0].pause();" +
                            "      Android.onPlayStateChanged(false);" +
                            "    }" +
                            "  }" +
                            "})();", null);
        }
    }

    private void seekBy(long millis) {
        if (exoPlayer != null) {
            long newPosition = exoPlayer.getCurrentPosition() + millis;
            long duration = exoPlayer.getDuration();
            if (newPosition < 0) newPosition = 0;
            if (newPosition > duration) newPosition = duration;
            exoPlayer.seekTo(newPosition);
            updateTimeDisplay();
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.evaluateJavascript(
                    "(function() {" +
                            "  var videos = document.querySelectorAll('video');" +
                            "  if (videos.length > 0) {" +
                            "    videos[0].currentTime += " + (millis / 1000.0) + ";" +
                            "  }" +
                            "})();", null);
        }
    }

    private void toggleControls() {
        if (controlsVisible) {
            customControlsContainer.setVisibility(View.GONE);
            controlsVisible = false;
        } else {
            customControlsContainer.setVisibility(View.VISIBLE);
            controlsVisible = true;
            updateTimeDisplay();
            startControlsTimer();
        }
    }

    private void showControlsTemporarily() {
        customControlsContainer.setVisibility(View.VISIBLE);
        controlsVisible = true;
        startControlsTimer();
    }

    private void startControlsTimer() {
        controlsHandler.removeCallbacks(hideControlsRunnable);
        controlsHandler.postDelayed(hideControlsRunnable, 3000);
    }

    private void updateTimeDisplay() {
        if (exoPlayer != null) {
            long current = exoPlayer.getCurrentPosition();
            long total = exoPlayer.getDuration();
            tvCurrentTime.setText(formatTime(current));
            tvTotalTime.setText(formatTime(total));
            seekBar.setProgress((int) (current * 100 / (total > 0 ? total : 1)));
        }
    }

    private String formatTime(long ms) {
        long seconds = ms / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        seconds %= 60;
        minutes %= 60;

        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        } else {
            return String.format("%02d:%02d", minutes, seconds);
        }
    }

    private void showToast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void setupToolbar() {
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
    }

    private void setupServerRecyclerView() {
        serverList = new ArrayList<>();
        serverAdapter = new ServerAdapter(this, serverList, this);
        rvServers.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        rvServers.setAdapter(serverAdapter);
    }

    // ================== WEBVIEW CON AUTOPLAY MEJORADO Y SIN MENSAJES ==================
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

        // Añadir interfaz JavaScript para comunicación
        webViewPlayer.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void onPlayStateChanged(boolean isPlaying) {
                runOnUiThread(() -> {
                    if (isPlaying) {
                        btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
                    } else {
                        btnPlayPause.setImageResource(android.R.drawable.ic_media_play);
                    }
                });
            }
        }, "Android");

        webViewPlayer.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;

                // Ocultar toolbar y contenido al entrar en fullscreen nativo
                toolbar.setVisibility(View.GONE);
                scrollContent.setVisibility(View.GONE);

                FrameLayout decorView = (FrameLayout) getWindow().getDecorView();
                decorView.addView(customView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                webViewPlayer.setVisibility(View.GONE);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;

                // Restaurar toolbar y contenido al salir de fullscreen nativo
                toolbar.setVisibility(View.VISIBLE);
                scrollContent.setVisibility(View.VISIBLE);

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
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                return false;
            }
        });

        webViewPlayer.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                pageLoadedSuccessfully = false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);

                injectJavaScriptToKillMessages(view);

                pageLoadedSuccessfully = true;
                cancelTimeout();
                onServerLoadSuccess();
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                    onServerLoadFailed();
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                if (host != null && isDomainAllowed(host)) {
                    return false;
                }
                return true;
            }

            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();

                if (url.contains("playermsj.js") || url.contains("sweetalert") ||
                        url.contains("swal") || url.contains("modal") ||
                        url.contains("popup") || url.contains("dialog")) {
                    Log.d(TAG, "Bloqueado script de mensajes: " + url);
                    return new WebResourceResponse("text/plain", "UTF-8",
                            new ByteArrayInputStream("".getBytes()));
                }

                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    private void injectJavaScriptToKillMessages(WebView view) {
        // Inyección múltiple con delays para asegurar que eliminamos todo
        String[] jsBlocks = {
                // Bloque 1: Eliminación inmediata de overlays conocidos
                "(function() {" +
                        "  function killEverything() {" +
                        "    var elementos = document.querySelectorAll('div, section, aside, span');" +
                        "    elementos.forEach(function(el) {" +
                        "      var style = window.getComputedStyle(el);" +
                        "      if (style.position === 'fixed' || style.position === 'absolute') {" +
                        "        if (style.zIndex > 100 || style.backgroundColor.includes('rgba(0,0,0')) {" +
                        "          el.remove();" +
                        "        }" +
                        "      }" +
                        "      if (el.id && (el.id.includes('msj') || el.id.includes('overlay') || el.id.includes('modal'))) {" +
                        "        el.remove();" +
                        "      }" +
                        "      if (el.className && (el.className.includes('msj') || el.className.includes('overlay'))) {" +
                        "        el.remove();" +
                        "      }" +
                        "    });" +
                        "    var videos = document.querySelectorAll('video');" +
                        "    videos.forEach(function(v) {" +
                        "      v.style.zIndex = '999999';" +
                        "      v.style.position = 'relative';" +
                        "      v.muted = false;" +
                        "      v.volume = 1.0;" +
                        "      v.play().catch(function(){});" +
                        "    });" +
                        "  }" +
                        "  killEverything();" +
                        "  setInterval(killEverything, 500);" +
                        "})();",

                // Bloque 2: CSS强制覆盖
                "(function() {" +
                        "  var style = document.createElement('style');" +
                        "  style.textContent = '" +
                        "    * {" +
                        "      background-color: transparent !important;" +
                        "    }" +
                        "    body { background: transparent !important; }" +
                        "    div[style*=\"fixed\"], div[style*=\"absolute\"] { display: none !important; }" +
                        "    video { display: block !important; opacity: 1 !important; }" +
                        "  ';" +
                        "  document.head.appendChild(style);" +
                        "})();",

                // Bloque 3: Forzar video al frente
                "(function() {" +
                        "  var videos = document.querySelectorAll('video');" +
                        "  videos.forEach(function(v) {" +
                        "    v.style.zIndex = '9999999';" +
                        "    v.style.position = 'relative';" +
                        "    v.style.opacity = '1';" +
                        "    v.style.visibility = 'visible';" +
                        "    v.muted = false;" +
                        "    v.volume = 1.0;" +
                        "    v.play();" +
                        "    var parent = v.parentNode;" +
                        "    while(parent) {" +
                        "      parent.style.background = 'transparent';" +
                        "      parent.style.backgroundColor = 'transparent';" +
                        "      parent.style.opacity = '1';" +
                        "      parent = parent.parentNode;" +
                        "    }" +
                        "  });" +
                        "})();",

                // Bloque 4: Matar funciones molestas
                "(function() {" +
                        "  window.alert = function(){};" +
                        "  window.confirm = function(){return true;};" +
                        "  window.prompt = function(){return null;};" +
                        "  window.Swal = function(){};" +
                        "  window.swal = function(){};" +
                        "  window.toast = function(){};" +
                        "  console.log = function(){};" +
                        "  console.warn = function(){};" +
                        "  console.error = function(){};" +
                        "})();",

                // Bloque 5: Forzar video a llenar ancho en WebView (NUEVO)
                "(function() {" +
                        "  var style = document.createElement('style');" +
                        "  style.textContent = '" +
                        "    video { " +
                        "      width: 100% !important; " +
                        "      height: 100% !important; " +
                        "      object-fit: cover !important; " +
                        "      position: absolute !important; " +
                        "      top: 0 !important; " +
                        "      left: 0 !important; " +
                        "    }" +
                        "    .jwplayer, .vjs-tech, .plyr__video-wrapper { " +
                        "      width: 100% !important; " +
                        "      height: 100% !important; " +
                        "    }" +
                        "  ';" +
                        "  document.head.appendChild(style);" +
                        "})();"
        };

        // Ejecutar todos los bloques
        for (String js : jsBlocks) {
            view.evaluateJavascript(js, null);
        }

        // Reintentar múltiples veces con delays
        for (int delay : new int[]{500, 1000, 1500, 2000, 3000}) {
            view.postDelayed(() -> {
                view.evaluateJavascript(
                        "(function() {" +
                                "  var overlays = document.querySelectorAll('div[style*=\"fixed\"], div[style*=\"absolute\"]');" +
                                "  overlays.forEach(function(o) { o.remove(); });" +
                                "  var videos = document.querySelectorAll('video');" +
                                "  videos.forEach(function(v) {" +
                                "    v.style.zIndex = '9999999';" +
                                "    v.muted = false;" +
                                "    v.volume = 1.0;" +
                                "    v.play();" +
                                "  });" +
                                "})();", null);
            }, delay);
        }
    }

    private boolean isDomainAllowed(String host) {
        if (host == null) return false;
        host = host.toLowerCase();
        if (ALLOWED_DOMAINS.contains(host)) return true;
        for (String allowed : ALLOWED_DOMAINS) {
            if (host.endsWith("." + allowed)) return true;
        }
        return false;
    }

    // ================== CARGA DE DATOS ==================
    private void displayAnimeInfo() {
        tvTitle.setText(animeItem.getTitulo());
        tvEpisode.setText(animeItem.getEpisodio());

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(animeItem.getTitulo());
        }

        if (animeItem.getImagenUrl() != null && !animeItem.getImagenUrl().isEmpty()) {
            Glide.with(this).load(animeItem.getImagenUrl())
                    .placeholder(R.drawable.ic_launcher_foreground)
                    .error(R.drawable.ic_launcher_foreground)
                    .into(ivThumbnail);
        }
    }

    private void loadEpisodeData() {
        progressBar.setVisibility(View.VISIBLE);
        tvServersLabel.setText(R.string.loading_servers);
        tvLoadingStatus.setText(R.string.loading_servers);

        executor.execute(() -> {
            try {
                JKAnimeScraper.EpisodeData data = JKAnimeScraper.getEpisodeData(animeItem.getDetailUrl());

                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);

                    if (data.sinopsis != null && !data.sinopsis.isEmpty()) {
                        tvSynopsis.setText(data.sinopsis);
                    } else {
                        tvSynopsis.setText(R.string.no_synopsis);
                    }

                    if (data.servers.isEmpty()) {
                        tvServersLabel.setText(R.string.no_servers);
                        tvLoadingStatus.setText(R.string.no_servers);
                    } else {
                        List<Server> sorted = sortServersByPriority(data.servers);
                        serverList.clear();
                        serverList.addAll(sorted);
                        serverAdapter.notifyDataSetChanged();
                        tvServersLabel.setText(getString(R.string.servers_available) + " (" + serverList.size() + ")");

                        if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
                            playServer(currentServerIndex);
                        } else {
                            autoPlayBestServer();
                        }
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    tvServersLabel.setText(R.string.no_servers);
                    tvLoadingStatus.setText(R.string.error_connection);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private List<Server> sortServersByPriority(List<Server> servers) {
        List<Server> sorted = new ArrayList<>();
        List<Server> remaining = new ArrayList<>(servers);

        for (String priority : SERVER_PRIORITY) {
            for (int i = remaining.size() - 1; i >= 0; i--) {
                Server s = remaining.get(i);
                if (s.getNombre() != null && s.getNombre().equalsIgnoreCase(priority)) {
                    sorted.add(s);
                    remaining.remove(i);
                }
            }
        }
        sorted.addAll(remaining);
        return sorted;
    }

    private void autoPlayBestServer() {
        if (serverList.isEmpty()) return;
        playServer(0);
    }

    private void playServer(int position) {
        if (position < 0 || position >= serverList.size()) {
            tvLoadingStatus.setText(R.string.all_servers_failed);
            tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(getColor(R.color.error));
            loadingOverlay.setVisibility(View.VISIBLE);
            progressPlayer.setVisibility(View.GONE);
            return;
        }

        Server server = serverList.get(position);
        currentServerIndex = position;
        isPlaying = false;
        pageLoadedSuccessfully = false;

        serverAdapter.setSelected(position);
        tvLoadingStatus.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        loadingOverlay.setVisibility(View.VISIBLE);
        progressPlayer.setVisibility(View.VISIBLE);
        btnFullscreen.setVisibility(View.GONE);
        tvCurrentServer.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.warning));
        tvCurrentServer.setVisibility(View.VISIBLE);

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
                    playWithExoPlayer(finalDirectUrl);
                } else {
                    playWithWebView(server.getEmbedUrl());
                }
            });
        });
    }

    private void playWithWebView(String embedUrl) {
        if (exoPlayerView != null) exoPlayerView.setVisibility(View.GONE);
        if (webViewPlayer == null) return;

        webViewPlayer.setVisibility(View.VISIBLE);

        webViewPlayer.evaluateJavascript(
                "(function() {" +
                        "  localStorage.removeItem('savedVideoTime');" +
                        "})();", null);

        String preparedUrl = prepareEmbedUrlForAutoplay(embedUrl);

        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Referer", "https://jkanime.net/");
        webViewPlayer.loadUrl(preparedUrl, headers);

        // Inyectar inmediatamente después de empezar a cargar
        webViewPlayer.postDelayed(() -> {
            webViewPlayer.evaluateJavascript(
                    "(function() {" +
                            "  var style = document.createElement('style');" +
                            "  style.textContent = 'body, html, div { background: transparent !important; }';" +
                            "  document.head.appendChild(style);" +
                            "})();", null);
        }, 100);

        startTimeout();
    }

    private String prepareEmbedUrlForAutoplay(String url) {
        try {
            Uri uri = Uri.parse(url);
            Uri.Builder builder = uri.buildUpon();

            builder.appendQueryParameter("autoplay", "1");
            builder.appendQueryParameter("muted", "0");
            builder.appendQueryParameter("playsinline", "1");
            builder.appendQueryParameter("autostart", "1");

            return builder.build().toString();
        } catch (Exception e) {
            return url;
        }
    }

    private void playWithExoPlayer(String videoUrl) {
        if (webViewPlayer != null) webViewPlayer.setVisibility(View.GONE);

        if (exoPlayer != null) {
            exoPlayer.release();
        }

        // Configurar ExoPlayer con ajustes de video
        exoPlayer = new androidx.media3.exoplayer.ExoPlayer.Builder(this)
                .build();

        // Configurar el PlayerView
        exoPlayerView.setPlayer(exoPlayer);
        exoPlayerView.setVisibility(View.VISIBLE);
        exoPlayerView.setUseController(false);
        exoPlayerView.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL); // Forzar fill

        // Crear media item
        androidx.media3.common.MediaItem mediaItem =
                new androidx.media3.common.MediaItem.Builder()
                        .setUri(Uri.parse(videoUrl))
                        .build();

        exoPlayer.setMediaItem(mediaItem);
        exoPlayer.prepare();

        if (exoPlayerPosition > 0) {
            exoPlayer.seekTo(exoPlayerPosition);
        }

        exoPlayer.setPlayWhenReady(wasExoPlayerPlaying || exoPlayerPosition == 0);

        // Actualizar UI de controles
        btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);

        // Mostrar controles temporalmente
        showControlsTemporarily();

        loadingOverlay.setVisibility(View.GONE);
        btnFullscreen.setVisibility(View.VISIBLE);
        serverAdapter.setActive(currentServerIndex);
        tvCurrentServer.setText(String.format(getString(R.string.playing_server),
                serverList.get(currentServerIndex).getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.success));
        tvCurrentServer.setVisibility(View.VISIBLE);
    }

    private void onServerLoadSuccess() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return;

        isPlaying = true;
        loadingOverlay.setVisibility(View.GONE);
        btnFullscreen.setVisibility(View.VISIBLE);
        serverAdapter.setActive(currentServerIndex);
        tvCurrentServer.setText(String.format(getString(R.string.playing_server), serverList.get(currentServerIndex).getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.success));
        tvCurrentServer.setVisibility(View.VISIBLE);

        // Actualizar icono de play/pause
        btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
    }

    private void onServerLoadFailed() {
        if (currentServerIndex < 0) return;
        cancelTimeout();

        serverAdapter.setError(currentServerIndex);
        Toast.makeText(this, String.format(getString(R.string.server_failed),
                serverList.get(currentServerIndex).getNombre()), Toast.LENGTH_SHORT).show();

        tryNextServer();
    }

    private void tryNextServer() {
        int next = currentServerIndex + 1;
        if (next < serverList.size()) {
            playServer(next);
        } else {
            tvLoadingStatus.setText(R.string.all_servers_failed);
            tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(getColor(R.color.error));
            loadingOverlay.setVisibility(View.VISIBLE);
            progressPlayer.setVisibility(View.GONE);
            Toast.makeText(this, R.string.all_servers_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void startTimeout() {
        cancelTimeout();
        timeoutRunnable = () -> {
            if (!pageLoadedSuccessfully && !isPlaying) {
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

    @Override
    public void onServerClick(Server server, int position) {
        cancelTimeout();
        serverAdapter.setSelected(position);
        exoPlayerPosition = 0;
        wasExoPlayerPlaying = false;
        playServer(position);
    }

    private void openInBrowser() {
        try {
            String url = animeItem.getDetailUrl();
            Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(browserIntent);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir el navegador", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleFullscreen() {
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            // Ir a landscape (fullscreen)
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);

            // Ocultar barras del sistema
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                            View.SYSTEM_UI_FLAG_FULLSCREEN |
                            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                            View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            );

            // Ocultar toolbar y contenido
            toolbar.setVisibility(View.GONE);
            scrollContent.setVisibility(View.GONE);

            // Expandir playerContainer a pantalla completa
            ViewGroup.LayoutParams params = playerContainer.getLayoutParams();
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.setLayoutParams(params);

        } else {
            // Volver a portrait
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);

            // Restaurar barras del sistema
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);

            // Restaurar toolbar y contenido
            toolbar.setVisibility(View.VISIBLE);
            scrollContent.setVisibility(View.VISIBLE);

            // Restaurar tamaño del player
            ViewGroup.LayoutParams params = playerContainer.getLayoutParams();
            params.height = dpToPx(220);
            playerContainer.setLayoutParams(params);
        }
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    // ================== GUARDAR Y RESTAURAR POSICIÓN ==================

    @Override
    protected void onPause() {
        super.onPause();

        if (exoPlayer != null) {
            exoPlayerPosition = exoPlayer.getCurrentPosition();
            wasExoPlayerPlaying = exoPlayer.isPlaying();
            exoPlayer.pause();
        }

        if (webViewPlayer != null) {
            webViewPlayer.evaluateJavascript(
                    "(function() {" +
                            "  var videos = document.querySelectorAll('video');" +
                            "  if (videos.length > 0 && videos[0].currentTime > 0) {" +
                            "    localStorage.setItem('savedVideoTime', videos[0].currentTime);" +
                            "  }" +
                            "})();", null);

            webViewPlayer.onPause();
            webViewPlayer.pauseTimers();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (exoPlayer != null && exoPlayerPosition > 0) {
            exoPlayer.seekTo(exoPlayerPosition);
            if (wasExoPlayerPlaying) {
                exoPlayer.play();
            }
        }

        if (webViewPlayer != null) {
            webViewPlayer.onResume();
            webViewPlayer.resumeTimers();

            webViewPlayer.evaluateJavascript(
                    "(function() {" +
                            "  var videos = document.querySelectorAll('video');" +
                            "  videos.forEach(function(video) {" +
                            "    var savedTime = localStorage.getItem('savedVideoTime');" +
                            "    if (savedTime) {" +
                            "      video.currentTime = parseFloat(savedTime);" +
                            "      localStorage.removeItem('savedVideoTime');" +
                            "    }" +
                            "    video.muted = false;" +
                            "    video.volume = 1.0;" +
                            "    var playPromise = video.play();" +
                            "    if (playPromise) {" +
                            "      playPromise.catch(function(e) {" +
                            "        video.muted = true;" +
                            "        video.play().then(function() {" +
                            "          setTimeout(function() { video.muted = false; }, 1000);" +
                            "        });" +
                            "      });" +
                            "    }" +
                            "  });" +
                            "})();", null);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putLong("exoPlayerPosition", exoPlayerPosition);
        outState.putBoolean("wasExoPlayerPlaying", wasExoPlayerPlaying);
        outState.putInt("currentServerIndex", currentServerIndex);

        if (animeItem != null) {
            outState.putSerializable("animeItem", animeItem);
        }
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);

        if (savedInstanceState != null) {
            exoPlayerPosition = savedInstanceState.getLong("exoPlayerPosition", 0);
            wasExoPlayerPlaying = savedInstanceState.getBoolean("wasExoPlayerPlaying", false);
            currentServerIndex = savedInstanceState.getInt("currentServerIndex", -1);

            AnimeItem savedItem = (AnimeItem) savedInstanceState.getSerializable("animeItem");
            if (savedItem != null && animeItem == null) {
                animeItem = savedItem;
            }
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
            webViewPlayer.setVisibility(View.VISIBLE);

            // Restaurar toolbar y contenido si estaban ocultos
            toolbar.setVisibility(View.VISIBLE);
            scrollContent.setVisibility(View.VISIBLE);
            return;
        }

        // Si estamos en landscape (fullscreen), volver a portrait
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            toggleFullscreen();
            return;
        }

        if (webViewPlayer != null && webViewPlayer.canGoBack()) {
            webViewPlayer.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // Actualizar UI cuando cambia la orientación
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            // Ya estamos en landscape, aseguramos que los controles se vean bien
            ViewGroup.LayoutParams params = playerContainer.getLayoutParams();
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.setLayoutParams(params);
        }
    }

    @Override
    protected void onDestroy() {
        cancelTimeout();
        if (webViewPlayer != null) {
            ViewGroup parent = (ViewGroup) webViewPlayer.getParent();
            if (parent != null) parent.removeView(webViewPlayer);
            webViewPlayer.stopLoading();
            webViewPlayer.destroy();
        }
        if (exoPlayer != null) {
            exoPlayer.release();
        }
        executor.shutdown();
        super.onDestroy();
    }
}