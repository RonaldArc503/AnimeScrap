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
import android.webkit.JsResult;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class EpisodeDetailActivity extends AppCompatActivity
        implements ServerAdapter.OnServerClickListener {

    private static final String PREFS_NAME = "video_progress";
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

    // Handler para actualización de tiempo
    private Handler timeHandler = new Handler();
    private Runnable timeUpdater = new Runnable() {
        @Override
        public void run() {
            updateTimeDisplay();
            timeHandler.postDelayed(this, 500);
        }
    };

    // Handler para guardar progreso periódicamente
    private Handler progressSaveHandler = new Handler();
    private Runnable progressSaver = new Runnable() {
        @Override
        public void run() {
            saveWebViewProgress();
            progressSaveHandler.postDelayed(this, 5000);
        }
    };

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
    private android.webkit.WebChromeClient.CustomViewCallback customViewCallback;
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

        customControlsContainer = findViewById(R.id.customControlsContainer);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnRewind = findViewById(R.id.btnRewind);
        btnForward = findViewById(R.id.btnForward);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvTotalTime = findViewById(R.id.tvTotalTime);
        seekBar = findViewById(R.id.seekBar);

        loadingOverlay.setVisibility(View.GONE);

        btnExpandPlayer.setOnClickListener(v -> toggleFullscreen());
        btnFullscreen.setOnClickListener(v -> toggleFullscreen());
        btnDownload.setOnClickListener(v -> openInBrowser());
    }

    private void setupCustomControls() {
        if (customControlsContainer == null) {
            customControlsContainer = findViewById(R.id.customControlsContainer);
        }

        if (customControlsContainer != null) {
            btnPlayPause = findViewById(R.id.btnPlayPause);
            btnRewind = findViewById(R.id.btnRewind);
            btnForward = findViewById(R.id.btnForward);
            tvCurrentTime = findViewById(R.id.tvCurrentTime);
            tvTotalTime = findViewById(R.id.tvTotalTime);
            seekBar = findViewById(R.id.seekBar);

            btnPlayPause.setOnClickListener(v -> togglePlayPause());
            btnRewind.setOnClickListener(v -> seekBy(-10000));
            btnForward.setOnClickListener(v -> seekBy(10000));

            seekBar.setOnTouchListener((v, event) -> true);

            hideControlsRunnable = () -> {
                if (customControlsContainer != null) {
                    runOnUiThread(() -> {
                        customControlsContainer.setVisibility(View.GONE);
                        controlsVisible = false;
                        Log.d(TAG, "Controls auto-hidden after timeout");
                    });
                }
            };

            customControlsContainer.setVisibility(View.VISIBLE);
            controlsVisible = true;
            startControlsTimer();
        }
    }

    private void setupGestureDetector() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                float x = e.getX();
                int width = playerContainer.getWidth();

                if (x < width / 3f) {
                    seekBy(-10000);
                    showControlsTemporarily();
                    Toast.makeText(EpisodeDetailActivity.this, "⏪ -10 segundos", Toast.LENGTH_SHORT).show();
                } else if (x > 2 * width / 3f) {
                    seekBy(10000);
                    showControlsTemporarily();
                    Toast.makeText(EpisodeDetailActivity.this, "⏩ +10 segundos", Toast.LENGTH_SHORT).show();
                } else {
                    togglePlayPause();
                }
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                toggleControls();
                return true;
            }
        });

        gestureDetector.setIsLongpressEnabled(false);

        View.OnTouchListener touchListener = (v, event) -> {
            gestureDetector.onTouchEvent(event);
            if (event.getAction() == MotionEvent.ACTION_UP) {
                v.performClick();
            }
            return true;
        };

        playerContainer.setOnTouchListener(touchListener);
        if (webViewPlayer != null) webViewPlayer.setOnTouchListener(touchListener);
        if (exoPlayerView != null) exoPlayerView.setOnTouchListener(touchListener);

        playerContainer.setClickable(true);
        playerContainer.setFocusable(true);
    }

    private void togglePlayPause() {
        if (exoPlayer != null) {
            if (exoPlayer.isPlaying()) {
                exoPlayer.pause();
                if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_play);
            } else {
                exoPlayer.play();
                if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
            }
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.evaluateJavascript(
                    "(function() {" +
                            "  var videos = document.querySelectorAll('video');" +
                            "  if (videos.length > 0) {" +
                            "    if (videos[0].paused) {" +
                            "      videos[0].play();" +
                            "      if (window.Android) Android.onPlayStateChanged(true);" +
                            "    } else {" +
                            "      videos[0].pause();" +
                            "      if (window.Android) Android.onPlayStateChanged(false);" +
                            "    }" +
                            "  }" +
                            "})();", null);
        }
    }

    private void seekBy(long millis) {
        if (exoPlayer != null) {
            long currentPosition = exoPlayer.getCurrentPosition();
            long duration = exoPlayer.getDuration();
            long newPosition = currentPosition + millis;
            if (newPosition < 0) newPosition = 0;
            if (newPosition > duration) newPosition = duration;
            exoPlayer.seekTo(newPosition);
            updateTimeDisplay();
            showControlsTemporarily();
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            float seconds = millis / 1000.0f;
            webViewPlayer.evaluateJavascript(
                    "(function() {" +
                            "  var videos = document.querySelectorAll('video');" +
                            "  if (videos.length > 0) {" +
                            "    videos[0].currentTime = Math.max(0, Math.min(videos[0].duration, videos[0].currentTime + " + seconds + "));" +
                            "  }" +
                            "})();", null);
            showControlsTemporarily();
        }
    }

    private void toggleControls() {
        if (customControlsContainer == null) return;
        if (controlsVisible) {
            customControlsContainer.setVisibility(View.GONE);
            controlsVisible = false;
        } else {
            customControlsContainer.setVisibility(View.VISIBLE);
            controlsVisible = true;
            updateTimeDisplay();
            controlsHandler.removeCallbacks(hideControlsRunnable);
            controlsHandler.postDelayed(hideControlsRunnable, 3000);
        }
    }

    private void saveWebViewProgress() {
        if (webViewPlayer == null || animeItem == null) return;
        webViewPlayer.evaluateJavascript(
                "(function() {" +
                        "  var v = document.querySelector('video');" +
                        "  return v ? v.currentTime : 0;" +
                        "})();",
                value -> {
                    try {
                        if (value == null || value.equals("null")) return;
                        float time = Float.parseFloat(value.replace("\"", ""));
                        if (time > 0) {
                            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                                    .edit()
                                    .putFloat(animeItem.getDetailUrl(), time)
                                    .apply();
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error guardando progreso", e);
                    }
                }
        );
    }

    private void showControlsTemporarily() {
        if (customControlsContainer == null) return;
        runOnUiThread(() -> {
            customControlsContainer.setVisibility(View.VISIBLE);
            controlsVisible = true;
            updateTimeDisplay();
            controlsHandler.removeCallbacks(hideControlsRunnable);
            controlsHandler.postDelayed(hideControlsRunnable, 3000);
        });
    }

    private void startControlsTimer() {
        controlsHandler.removeCallbacks(hideControlsRunnable);
        controlsHandler.postDelayed(hideControlsRunnable, 3000);
    }

    private void updateTimeDisplay() {
        if (exoPlayer != null && tvCurrentTime != null && tvTotalTime != null && seekBar != null) {
            long current = exoPlayer.getCurrentPosition();
            long total = exoPlayer.getDuration();
            tvCurrentTime.setText(formatTime(current));
            tvTotalTime.setText(formatTime(total));
            seekBar.setProgress((int) (current * 100 / (total > 0 ? total : 1)));
        }
    }

    private void startTimeUpdater() {
        timeHandler.removeCallbacks(timeUpdater);
        timeHandler.post(timeUpdater);
    }

    private void stopTimeUpdater() {
        timeHandler.removeCallbacks(timeUpdater);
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
        settings.setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
        settings.setUserAgentString(USER_AGENT);

        webViewPlayer.setScrollContainer(false);
        webViewPlayer.setHorizontalScrollBarEnabled(false);
        webViewPlayer.setVerticalScrollBarEnabled(false);

        webViewPlayer.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void onPlayStateChanged(boolean playing) {
                runOnUiThread(() -> {
                    if (btnPlayPause != null) {
                        btnPlayPause.setImageResource(playing ?
                                android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
                    }
                });
            }
        }, "Android");

        webViewPlayer.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) { callback.onCustomViewHidden(); return; }
                customView = view;
                customViewCallback = callback;
                toolbar.setVisibility(View.GONE);
                scrollContent.setVisibility(View.GONE);
                FrameLayout decorView = (FrameLayout) getWindow().getDecorView();
                decorView.addView(customView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                webViewPlayer.setVisibility(View.GONE);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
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

        webViewPlayer.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                view.evaluateJavascript(
                        "window.confirm = function(){ return true; };" +
                                "window.alert = function(){};" +
                                "window.prompt = function(){ return ''; };" +
                                "window.open = function(){ return null; };",
                        null
                );
                super.onPageStarted(view, url, favicon);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                injectJavaScriptToKillMessages(view);

                if (animeItem != null) {
                    float savedTime = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                            .getFloat(animeItem.getDetailUrl(), 0);

                    view.postDelayed(() -> {
                        if (savedTime > 0) {
                            view.evaluateJavascript(
                                    "try {" +
                                            "  var v = document.querySelector('video');" +
                                            "  if(v) { v.currentTime = " + savedTime + "; v.play(); }" +
                                            "} catch(e){}",
                                    null);
                        } else {
                            view.evaluateJavascript(
                                    "try {" +
                                            "  document.querySelectorAll('video').forEach(function(v){ v.play(); });" +
                                            "} catch(e){}",
                                    null);
                        }
                    }, 1500);
                }

                pageLoadedSuccessfully = true;
                cancelTimeout();
                onServerLoadSuccess();
                Log.d(TAG, "WebView finished: " + url);
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                Log.e(TAG, "WebView error: " + errorCode + " - " + description);
                if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                    onServerLoadFailed();
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                if (host != null && isDomainAllowed(host)) return false;
                return true;
            }

            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    private void injectJavaScriptToKillMessages(WebView view) {
        String js =
                "(function() {" +
                        "  try {" +
                        "    window.confirm = function(){ return true; };" +
                        "    window.alert = function(){};" +
                        "    window.prompt = function(){ return ''; };" +
                        "    window.open = function(){ return null; };" +

                        // CSS agresivo
                        "    var style = document.createElement('style');" +
                        "    style.id = 'kill-controls-style';" +
                        "    style.textContent = '" +
                        "      .jw-controls, .jw-controlbar, .jw-button-container," +
                        "      .jw-display-icon-container, .jw-nextup-container," +
                        "      .jw-logo, .jw-title, .jw-captions," +
                        "      .plyr__controls, .plyr__control," +
                        "      .vjs-control-bar, .vjs-big-play-button, .vjs-loading-spinner," +
                        "      .fp-controls, .fp-ui, .fp-bar," +
                        "      .controlBar, .control-bar, .player-controls," +
                        "      .video-controls, .media-controls, .controls-wrapper," +
                        "      [class*=\"controlbar\"], [class*=\"ControlBar\"]," +
                        "      [class*=\"control-bar\"], [class*=\"controls\"]," +
                        "      [id*=\"controlbar\"], [id*=\"controls\"] {" +
                        "        display: none !important;" +
                        "        visibility: hidden !important;" +
                        "        opacity: 0 !important;" +
                        "        pointer-events: none !important;" +
                        "        height: 0 !important;" +
                        "      }" +
                        "      [style*=\"position: fixed\"], [style*=\"position:fixed\"] {" +
                        "        background: transparent !important;" +
                        "        background-color: transparent !important;" +
                        "        pointer-events: none !important;" +
                        "      }" +
                        "    ';" +
                        "    if (!document.getElementById('kill-controls-style')) {" +
                        "      document.head.appendChild(style);" +
                        "    }" +

                        // Función principal
                        "    function killAll() {" +
                        // Quitar controles del video HTML5
                        "      document.querySelectorAll('video').forEach(function(v) {" +
                        "        v.removeAttribute('controls');" +
                        "        v.controls = false;" +
                        "      });" +
                        // Quitar overlays oscuros
                        "      document.querySelectorAll('body > *').forEach(function(el) {" +
                        "        if (['SCRIPT','STYLE','VIDEO','IFRAME'].indexOf(el.tagName) >= 0) return;" +
                        "        if (el.querySelector('video') || el.querySelector('iframe')) return;" +
                        "        var cs = window.getComputedStyle(el);" +
                        "        var bg = cs.backgroundColor || '';" +
                        "        if ((cs.position === 'fixed' || cs.position === 'absolute') &&" +
                        "            parseInt(cs.zIndex) > 10 &&" +
                        "            (bg === 'rgb(0, 0, 0)' || bg.startsWith('rgba(0, 0, 0') || bg.startsWith('rgba(0,0,0'))) {" +
                        "          el.remove();" +
                        "        }" +
                        "      });" +
                        // Ocultar cualquier elemento con zIndex > 999 que no tenga video/iframe
                        "      document.querySelectorAll('*').forEach(function(el) {" +
                        "        if (el.querySelector('video') || el.querySelector('iframe') ||" +
                        "            el.tagName === 'VIDEO' || el.tagName === 'IFRAME') return;" +
                        "        var cs = window.getComputedStyle(el);" +
                        "        if ((cs.position === 'fixed' || cs.position === 'absolute') &&" +
                        "            parseInt(cs.zIndex) > 999) {" +
                        "          el.style.display = 'none';" +
                        "          el.style.visibility = 'hidden';" +
                        "        }" +
                        "      });" +
                        "    }" +

                        "    killAll();" +

                        // Observer para re-aplicar cuando el player modifique el DOM
                        "    var observer = new MutationObserver(function(mutations) {" +
                        "      killAll();" +
                        "    });" +
                        "    observer.observe(document.documentElement, {" +
                        "      childList: true," +
                        "      subtree: true," +
                        "      attributes: true," +
                        "      attributeFilter: ['controls', 'class', 'style']" +
                        "    });" +

                        // Intervalo agresivo los primeros 15 segundos
                        "    var count = 0;" +
                        "    var interval = setInterval(function() {" +
                        "      killAll();" +
                        "      count++;" +
                        "      if (count >= 30) clearInterval(interval);" +
                        "    }, 500);" +

                        "  } catch(e) { console.log('killAll error:', e); }" +
                        "})();";

        view.evaluateJavascript(js, null);
        view.postDelayed(() -> view.evaluateJavascript(js, null), 500);
        view.postDelayed(() -> view.evaluateJavascript(js, null), 1500);
        view.postDelayed(() -> view.evaluateJavascript(js, null), 3000);
        view.postDelayed(() -> view.evaluateJavascript(js, null), 6000);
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
                "window.confirm=function(){return true;};" +
                        "window.alert=function(){};" +
                        "window.prompt=function(){return '';};" +
                        "window.open=function(){return null;};",
                null);

        String preparedUrl = prepareEmbedUrlForAutoplay(embedUrl);
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Referer", "https://jkanime.net/");
        headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        webViewPlayer.loadUrl(preparedUrl, headers);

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

        if (exoPlayer != null) exoPlayer.release();

        exoPlayer = new androidx.media3.exoplayer.ExoPlayer.Builder(this).build();
        exoPlayerView.setPlayer(exoPlayer);
        exoPlayerView.setVisibility(View.VISIBLE);
        exoPlayerView.setUseController(false);
        exoPlayerView.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
        exoPlayerView.setKeepContentOnPlayerReset(true);

        androidx.media3.common.MediaItem mediaItem =
                new androidx.media3.common.MediaItem.Builder()
                        .setUri(Uri.parse(videoUrl))
                        .build();

        exoPlayer.setMediaItem(mediaItem);
        exoPlayer.prepare();

        if (exoPlayerPosition > 0) exoPlayer.seekTo(exoPlayerPosition);

        exoPlayer.setPlayWhenReady(true);
        if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);

        showControlsTemporarily();
        startTimeUpdater();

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

        if (btnPlayPause != null) {
            btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
        }

        // Mostrar controles brevemente y luego ocultarlos
        showControlsTemporarily();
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
                Log.w(TAG, "Timeout - server load failed");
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
        if (webViewPlayer != null) {
            webViewPlayer.evaluateJavascript(
                    "try { window.confirm = function(){return true;}; } catch(e){}", null);
        }
        playServer(position);
    }

    private void openInBrowser() {
        try {
            Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(animeItem.getDetailUrl()));
            startActivity(browserIntent);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir el navegador", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleFullscreen() {
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                            View.SYSTEM_UI_FLAG_FULLSCREEN |
                            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                            View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            );
            toolbar.setVisibility(View.GONE);
            scrollContent.setVisibility(View.GONE);
            ViewGroup.LayoutParams params = playerContainer.getLayoutParams();
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.setLayoutParams(params);
        } else {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            toolbar.setVisibility(View.VISIBLE);
            scrollContent.setVisibility(View.VISIBLE);
            ViewGroup.LayoutParams params = playerContainer.getLayoutParams();
            params.height = dpToPx(220);
            playerContainer.setLayoutParams(params);
        }
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onPause() {
        stopTimeUpdater();
        progressSaveHandler.removeCallbacks(progressSaver);
        super.onPause();

        if (exoPlayer != null) {
            exoPlayerPosition = exoPlayer.getCurrentPosition();
            wasExoPlayerPlaying = exoPlayer.isPlaying();
            exoPlayer.pause();
        }

        saveWebViewProgress();

        if (webViewPlayer != null) {
            webViewPlayer.onPause();
            webViewPlayer.pauseTimers();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Restaurar ExoPlayer
        if (exoPlayer != null) {
            if (exoPlayerPosition > 0) exoPlayer.seekTo(exoPlayerPosition);
            exoPlayer.play();
            startTimeUpdater();
        }

        // Restaurar WebView
        if (webViewPlayer != null) {
            webViewPlayer.onResume();
            webViewPlayer.resumeTimers();

            webViewPlayer.postDelayed(() -> {
                // Eliminar overlay oscuro
                webViewPlayer.evaluateJavascript(
                        "try {" +
                                "  document.querySelectorAll('div').forEach(function(el) {" +
                                "    if (!el.querySelector('video')) {" +
                                "      var cs = window.getComputedStyle(el);" +
                                "      if ((cs.position === 'fixed' || cs.position === 'absolute') &&" +
                                "          (cs.backgroundColor.includes('rgba(0,0,0,') ||" +
                                "           cs.backgroundColor.includes('rgb(0,0,0)')) &&" +
                                "          parseInt(cs.zIndex) > 100) { el.remove(); }" +
                                "    }" +
                                "  });" +
                                "} catch(e){}", null);

                // Quitar controls del video
                webViewPlayer.evaluateJavascript(
                        "try {" +
                                "  document.querySelectorAll('video').forEach(function(v){" +
                                "    v.removeAttribute('controls'); v.controls = false;" +
                                "  });" +
                                "} catch(e){}", null);

                // Restaurar posición y hacer play
                if (animeItem != null) {
                    float savedTime = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                            .getFloat(animeItem.getDetailUrl(), 0);
                    if (savedTime > 0) {
                        webViewPlayer.evaluateJavascript(
                                "try { var v = document.querySelector('video'); if(v){ v.currentTime=" + savedTime + "; v.play(); } } catch(e){}",
                                null);
                    } else {
                        webViewPlayer.evaluateJavascript(
                                "try { document.querySelectorAll('video').forEach(function(v){ v.play(); }); } catch(e){}",
                                null);
                    }
                }
            }, 800);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong("exoPlayerPosition", exoPlayerPosition);
        outState.putBoolean("wasExoPlayerPlaying", wasExoPlayerPlaying);
        outState.putInt("currentServerIndex", currentServerIndex);
        if (animeItem != null) outState.putSerializable("animeItem", animeItem);
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        if (savedInstanceState != null) {
            exoPlayerPosition = savedInstanceState.getLong("exoPlayerPosition", 0);
            wasExoPlayerPlaying = savedInstanceState.getBoolean("wasExoPlayerPlaying", false);
            currentServerIndex = savedInstanceState.getInt("currentServerIndex", -1);
            AnimeItem savedItem = (AnimeItem) savedInstanceState.getSerializable("animeItem");
            if (savedItem != null && animeItem == null) animeItem = savedItem;
        }
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            if (customViewCallback != null) customViewCallback.onCustomViewHidden();
            FrameLayout decorView = (FrameLayout) getWindow().getDecorView();
            decorView.removeView(customView);
            customView = null;
            customViewCallback = null;
            webViewPlayer.setVisibility(View.VISIBLE);
            toolbar.setVisibility(View.VISIBLE);
            scrollContent.setVisibility(View.VISIBLE);
            return;
        }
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
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            ViewGroup.LayoutParams params = playerContainer.getLayoutParams();
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.setLayoutParams(params);
        }
    }

    @Override
    protected void onDestroy() {
        stopTimeUpdater();
        progressSaveHandler.removeCallbacks(progressSaver);
        cancelTimeout();
        if (webViewPlayer != null) {
            ViewGroup parent = (ViewGroup) webViewPlayer.getParent();
            if (parent != null) parent.removeView(webViewPlayer);
            webViewPlayer.stopLoading();
            webViewPlayer.destroy();
        }
        if (exoPlayer != null) exoPlayer.release();
        executor.shutdown();
        super.onDestroy();
    }
}