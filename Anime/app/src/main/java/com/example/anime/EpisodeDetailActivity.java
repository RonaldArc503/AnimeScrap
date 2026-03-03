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
import com.example.anime.AnimeDetailActivity;
import com.example.anime.HomeFragment;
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

    private MaterialButton btnPrevEpisode;
    private MaterialButton btnNextEpisode;
    private int currentEpisodeNumber = -1;
    private String animeBaseUrl = "";

    private static final String PREFS_NAME = "video_progress";
    private static final String TAG = "EpisodeDetail";
    private static final List<String> SERVER_PRIORITY = Arrays.asList(
            // LATINO (prioridad máxima) - Basado en tu lista
            "ZOPlayer (Latino)",
            "STREAMWISH (Latino)",
            "EARNVIDS (Latino)",
            "Savefiles (Latino)",
            "STREAMTAPE (Latino)",
            "HEXUPLOAD (Latino)",
            "FILEMOON (Latino)",

            // OTROS SERVIDORES CON POSIBLE LATINO (los que ya tenías)
            "JKLatino (Latino)",
            "Desu (Latino)",
            "Magi (Latino)",
            "JKAnime Player (Latino)",
            "Fembed (Latino/Sub)",

            // SUBS (japonés con subtítulos)
            "Streamwish (Sub)",
            "Filemoon (Sub)",
            "VOE (Sub)",
            "Vidhide (Sub)",
            "Mp4upload (Sub)",
            "Mixdrop (Sub)",
            "Streamtape (Sub)",
            "Doodstream (Sub)",
            "Mega (Sub)",
            "OK.ru (Sub)"
    );
    private static final long SERVER_TIMEOUT_MS = 20000;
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

    private Handler timeHandler = new Handler();
    private Runnable timeUpdater = new Runnable() {
        @Override
        public void run() {
            updateTimeDisplay();
            timeHandler.postDelayed(this, 500);
        }
    };

    private Handler progressSaveHandler = new Handler();
    private Runnable progressSaver = new Runnable() {
        @Override
        public void run() {
            saveWebViewProgress();
            progressSaveHandler.postDelayed(this, 5000);
        }
    };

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

    private long exoPlayerPosition = 0;
    private boolean wasExoPlayerPlaying = false;

    private GestureDetector gestureDetector;

    // PUNTO 1: flag para evitar múltiples triggers de auto-next
    private boolean autoNextTriggered = false;
    private Handler webViewEndHandler = new Handler(Looper.getMainLooper());
    private Handler webViewProgressHandler = new Handler(Looper.getMainLooper());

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
            HomeFragment.saveToHistory(this, animeItem);
            displayAnimeInfo();
            loadEpisodeData();
        } else {
            Toast.makeText(this, "Error: No se recibieron datos del anime", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void initViews() {
        btnPrevEpisode = findViewById(R.id.btnPrevEpisode);
        btnNextEpisode = findViewById(R.id.btnNextEpisode);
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

        // PUNTO 2: click en imagen o título → AnimeDetailActivity
        View.OnClickListener openDetail = v -> openAnimeDetail();
        if (ivThumbnail != null) {
            ivThumbnail.setOnClickListener(openDetail);
            ivThumbnail.setClickable(true);
        }
        if (tvTitle != null) {
            tvTitle.setOnClickListener(openDetail);
            tvTitle.setClickable(true);
        }
    }

    // ==================== PUNTO 2 ====================

    private void openAnimeDetail() {
        if (animeItem == null) return;
        // animeBaseUrl = "https://jkanime.net/nombre-anime/" (sin el número de episodio)
        String url = animeBaseUrl.isEmpty() ? animeItem.getDetailUrl() : animeBaseUrl;
        Intent intent = new Intent(this, AnimeDetailActivity.class);
        intent.putExtra("detailUrl", url);
        startActivity(intent);
    }

    // ==================== PUNTO 1: NAVEGACIÓN Y AUTO-NEXT ====================

    private void setupEpisodeNavButtons() {
        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) {
            if (btnPrevEpisode != null) { btnPrevEpisode.setEnabled(false); btnPrevEpisode.setAlpha(0.4f); }
            if (btnNextEpisode != null) { btnNextEpisode.setEnabled(false); btnNextEpisode.setAlpha(0.4f); }
            return;
        }

        if (btnPrevEpisode != null) {
            boolean hasPrev = currentEpisodeNumber > 1;
            btnPrevEpisode.setEnabled(hasPrev);
            btnPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
            btnPrevEpisode.setOnClickListener(v -> { if (hasPrev) navigateToEpisode(currentEpisodeNumber - 1); });
        }

        if (btnNextEpisode != null) {
            btnNextEpisode.setEnabled(true);
            btnNextEpisode.setAlpha(1.0f);
            btnNextEpisode.setText("Siguiente ▶");
            btnNextEpisode.setOnClickListener(v -> checkAndNavigateNext(false));
        }
    }

    /**
     * Verifica si el episodio siguiente existe y navega si es así.
     * @param isAutomatic true si es llamado automáticamente al terminar el video
     */
    private void checkAndNavigateNext(boolean isAutomatic) {
        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) return;
        int nextEp = currentEpisodeNumber + 1;
        String nextUrl = animeBaseUrl + nextEp + "/";

        if (!isAutomatic && btnNextEpisode != null) {
            btnNextEpisode.setEnabled(false);
            btnNextEpisode.setText("...");
        }

        executor.execute(() -> {
            boolean exists = episodeExists(nextUrl);
            mainHandler.post(() -> {
                if (exists) {
                    if (!isAutomatic && btnNextEpisode != null) {
                        btnNextEpisode.setEnabled(true);
                        btnNextEpisode.setText("Siguiente ▶");
                    }
                    navigateToEpisode(nextEp);
                } else {
                    // No hay más episodios → deshabilitar botón
                    if (btnNextEpisode != null) {
                        btnNextEpisode.setEnabled(false);
                        btnNextEpisode.setAlpha(0.4f);
                        btnNextEpisode.setText("Siguiente ▶");
                    }
                    if (isAutomatic) {
                        Toast.makeText(this, "No hay más episodios disponibles", Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, "No hay episodio siguiente disponible", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        });
    }


    private void startWebViewProgressMonitor() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;

        // FIX: usar handler PROPIO, no webViewEndHandler
        webViewProgressHandler.removeCallbacksAndMessages(null);
        final Runnable[] progressChecker = {null};

        progressChecker[0] = () -> {
            if (webViewPlayer == null ||
                    webViewPlayer.getVisibility() != View.VISIBLE ||
                    !isPlaying) return;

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
                                    float current = Float.parseFloat(parts[0]);
                                    float duration = Float.parseFloat(parts[1]);
                                    if (duration > 0 && current >= 0) {
                                        long currentMs = (long)(current * 1000);
                                        long durationMs = (long)(duration * 1000);
                                        runOnUiThread(() -> {
                                            if (tvCurrentTime != null) tvCurrentTime.setText(formatTime(currentMs));
                                            if (tvTotalTime != null) tvTotalTime.setText(formatTime(durationMs));
                                            if (seekBar != null) seekBar.setProgress((int)(current * 100 / duration));
                                        });
                                    }
                                }
                            } catch (Exception e) {
                                Log.e(TAG, "Error parsing WebView progress", e);
                            }
                        }
                        // Seguir comprobando cada 500ms en su propio handler
                        webViewProgressHandler.postDelayed(progressChecker[0], 500);
                    });
        };

        webViewProgressHandler.postDelayed(progressChecker[0], 1000); // inicio con delay
    }

    /** Comprueba si una URL de episodio existe en el servidor */
    private boolean episodeExists(String url) {
        try {
            org.jsoup.nodes.Document doc = org.jsoup.Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .timeout(8000)
                    .followRedirects(true)
                    .get();
            String html = doc.html();
            // Verifica que sea una página de episodio válida
            return html.contains("video[") || html.contains("iframe") || doc.select("script").size() > 3;
        } catch (Exception e) {
            Log.w(TAG, "episodeExists false para: " + url);
            return false;
        }
    }

    /** PUNTO 1: Listener de ExoPlayer para detectar fin de video */
    private void setupExoPlayerAutoNext(androidx.media3.exoplayer.ExoPlayer player) {
        player.addListener(new androidx.media3.common.Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == androidx.media3.common.Player.STATE_READY) {
                    // Duración disponible — actualizar display inmediatamente
                    runOnUiThread(() -> {
                        updateTimeDisplay();
                        startTimeUpdater(); // Reiniciar el updater cuando el video esté listo
                    });
                }
                if (state == androidx.media3.common.Player.STATE_ENDED && !autoNextTriggered) {
                    autoNextTriggered = true;
                    Log.d(TAG, "ExoPlayer terminó → auto-next");
                    checkAndNavigateNext(true);
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlayingNow) {
                // Actualizar ícono play/pause en tiempo real
                runOnUiThread(() -> {
                    if (btnPlayPause != null) {
                        btnPlayPause.setImageResource(isPlayingNow ?
                                android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
                    }
                    updateTimeDisplay();
                });
            }
        });
    }

    /** PUNTO 1: Polling JS para detectar fin de video en WebView */
    private void startWebViewEndDetector() {
        // FIX: Solo cancela sus propios callbacks, no afecta al progress monitor
        // Usamos un tag único para identificar estos callbacks
        final Runnable[] checker = {null};
        checker[0] = () -> {
            if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE
                    || autoNextTriggered || !isPlaying) return;

            webViewPlayer.evaluateJavascript(
                    "(function(){" +
                            "  var v=document.querySelector('video');" +
                            "  if(!v) return 'none';" +
                            "  if(v.ended) return 'ended';" +
                            "  if(v.duration>0 && !isNaN(v.duration) && (v.duration-v.currentTime)<3) return 'ending';" +
                            "  return 'playing';" +
                            "})();",
                    result -> {
                        if (result != null && (result.contains("ended") || result.contains("ending"))
                                && !autoNextTriggered) {
                            autoNextTriggered = true;
                            Log.d(TAG, "WebView video terminó → auto-next");
                            mainHandler.post(() -> checkAndNavigateNext(true));
                        } else {
                            webViewEndHandler.postDelayed(checker[0], 3000);
                        }
                    });
        };
        webViewEndHandler.postDelayed(checker[0], 15000);
    }

    private void parseEpisodeUrl() {
        if (animeItem == null) return;
        String url = animeItem.getDetailUrl();
        try {
            String trimmed = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
            int lastSlash = trimmed.lastIndexOf('/');
            String epStr = trimmed.substring(lastSlash + 1);
            currentEpisodeNumber = Integer.parseInt(epStr);
            animeBaseUrl = trimmed.substring(0, lastSlash + 1);
        } catch (Exception e) {
            currentEpisodeNumber = -1;
            animeBaseUrl = "";
            Log.e(TAG, "No se pudo parsear URL: " + url);
        }
    }

    private void navigateToEpisode(int episodeNumber) {
        String newUrl = animeBaseUrl + episodeNumber + "/";
        AnimeItem newItem = new AnimeItem(
                animeItem.getTitulo(),
                "Episodio " + episodeNumber,
                animeItem.getImagenUrl(),
                newUrl,
                animeItem.getDayOfWeek()
        );

        cancelTimeout();
        webViewEndHandler.removeCallbacksAndMessages(null);
        exoPlayerPosition = 0;
        wasExoPlayerPlaying = false;
        currentServerIndex = -1;
        isPlaying = false;
        pageLoadedSuccessfully = false;
        autoNextTriggered = false;

        if (exoPlayer != null) { exoPlayer.release(); exoPlayer = null; }
        if (webViewPlayer != null) webViewPlayer.loadUrl("about:blank");
        serverList.clear();
        serverAdapter.notifyDataSetChanged();

        animeItem = newItem;
        HomeFragment.saveToHistory(this, animeItem);
        parseEpisodeUrl();
        displayAnimeInfo();
        loadEpisodeData();

        if (scrollContent != null) scrollContent.smoothScrollTo(0, 0);
    }

    // ==================== CONTROLES ====================

    private void setupCustomControls() {
        if (customControlsContainer == null)
            customControlsContainer = findViewById(R.id.customControlsContainer);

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
            if (event.getAction() == MotionEvent.ACTION_UP) v.performClick();
            return true;
        };

        playerContainer.setOnTouchListener(touchListener);
        playerContainer.setClickable(true);
        playerContainer.setFocusable(true);

        if (exoPlayerView != null) exoPlayerView.setOnTouchListener(touchListener);
        if (webViewPlayer != null) {
            webViewPlayer.setOnTouchListener((v, event) -> {
                gestureDetector.onTouchEvent(event);
                if (event.getAction() == MotionEvent.ACTION_UP) v.performClick();
                return true;
            });
        }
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
                    "(function(){var v=document.querySelectorAll('video');" +
                            "if(v.length>0){if(v[0].paused){v[0].play();" +
                            "if(window.Android)Android.onPlayStateChanged(true);}else{v[0].pause();" +
                            "if(window.Android)Android.onPlayStateChanged(false);}}})()", null);
        }
    }

    private void seekBy(long millis) {
        if (exoPlayer != null) {
            long current = exoPlayer.getCurrentPosition();
            long duration = exoPlayer.getDuration();
            long newPos = Math.max(0, Math.min(current + millis, duration));
            exoPlayer.seekTo(newPos);
            updateTimeDisplay();
            showControlsTemporarily();
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            float seconds = millis / 1000.0f;
            webViewPlayer.evaluateJavascript(
                    "(function(){var v=document.querySelectorAll('video');" +
                            "if(v.length>0){v[0].currentTime=Math.max(0,Math.min(v[0].duration,v[0].currentTime+" + seconds + "));}})()", null);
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

            // Verificar valores válidos
            if (total <= 0 || total == Long.MIN_VALUE) {
                tvCurrentTime.setText("00:00");
                tvTotalTime.setText("--:--");
                seekBar.setProgress(0);
                return;
            }

            tvCurrentTime.setText(formatTime(current));
            tvTotalTime.setText(formatTime(total));

            // Calcular progreso correctamente
            int progress = (int) (current * 100 / total);
            seekBar.setProgress(progress);

            Log.d(TAG, "Progress: " + progress + "% - " + current + "/" + total);
        }
    }

    private void startTimeUpdater() {
        timeHandler.removeCallbacks(timeUpdater);
        // Llamar inmediatamente para mostrar el tiempo actual
        updateTimeDisplay();
        // Programar actualizaciones cada 500ms
        timeHandler.postDelayed(timeUpdater, 500);
        Log.d(TAG, "Time updater started");
    }
    private void stopTimeUpdater() { timeHandler.removeCallbacks(timeUpdater); }

    private String formatTime(long ms) {
        long s = ms / 1000, m = s / 60, h = m / 60;
        s %= 60; m %= 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%02d:%02d", m, s);
    }

    // ==================== SETUP ====================

    private void setupToolbar() {
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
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
                    if (btnPlayPause != null)
                        btnPlayPause.setImageResource(playing ?
                                android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
                });
            }
        }, "Android");

        webViewPlayer.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) { callback.onCustomViewHidden(); return; }
                customView = view; customViewCallback = callback;
                toolbar.setVisibility(View.GONE); scrollContent.setVisibility(View.GONE);
                FrameLayout dv = (FrameLayout) getWindow().getDecorView();
                dv.addView(customView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                webViewPlayer.setVisibility(View.GONE);
            }
            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                toolbar.setVisibility(View.VISIBLE); scrollContent.setVisibility(View.VISIBLE);
                ((FrameLayout) getWindow().getDecorView()).removeView(customView);
                customView = null;
                if (customViewCallback != null) { customViewCallback.onCustomViewHidden(); customViewCallback = null; }
                webViewPlayer.setVisibility(View.VISIBLE);
            }
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) { return false; }
            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) { result.confirm(); return true; }
            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) { result.confirm(); return true; }
            @Override
            public boolean onJsPrompt(WebView view, String url, String message, String defaultValue, android.webkit.JsPromptResult result) { result.confirm(); return true; }
            @Override
            public boolean onJsBeforeUnload(WebView view, String url, String message, JsResult result) { result.confirm(); return true; }
        });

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
                if (animeItem != null) {
                    float savedTime = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getFloat(animeItem.getDetailUrl(), 0);
                    view.postDelayed(() -> {
                        if (savedTime > 0) {
                            view.evaluateJavascript("try{var v=document.querySelector('video');if(v){v.currentTime=" + savedTime + ";v.play();}}catch(e){}", null);
                        } else {
                            view.evaluateJavascript("try{document.querySelectorAll('video').forEach(function(v){v.play();});}catch(e){}", null);
                        }
                    }, 1500);
                }
                pageLoadedSuccessfully = true;
                cancelTimeout();
                onServerLoadSuccess();
                // PUNTO 1: iniciar detector para WebView
                startWebViewEndDetector();
            }
            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (failingUrl != null && failingUrl.equals(view.getUrl())) onServerLoadFailed();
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
    }

    private void injectJavaScriptToKillMessages(WebView view) {
        // CSS que cubre TODOS los selectores conocidos de controles de player
        String css =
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
                        "[class*='control'],[class*='Control'],[class*='toolbar'],[class*='Toolbar']," +
                        "[class*='overlay']:not(video):not(iframe)," +
                        // Native video controls override
                        "video::-webkit-media-controls,video::-webkit-media-controls-panel," +
                        "video::-webkit-media-controls-play-button,video::-webkit-media-controls-timeline," +
                        "video::-webkit-media-controls-current-time-display," +
                        "video::-webkit-media-controls-time-remaining-display," +
                        "video::-webkit-media-controls-mute-button,video::-webkit-media-controls-volume-slider," +
                        "video::-webkit-media-controls-fullscreen-button" +
                        "{display:none!important;visibility:hidden!important;opacity:0!important;" +
                        "pointer-events:none!important;height:0!important;max-height:0!important;" +
                        "overflow:hidden!important;transform:translateY(100%)!important;}";

        String js = "(function(){" +
                "try{" +
                // Bloquear diálogos
                "window.confirm=function(){return true;};" +
                "window.alert=function(){};" +
                "window.prompt=function(){return '';};" +
                "window.open=function(){return null;};" +

                // Inyectar CSS global
                "var s=document.getElementById('kcs_v2');" +
                "if(!s){s=document.createElement('style');s.id='kcs_v2';" +
                "s.textContent='" + css.replace("'", "\\'") + "';" +
                "document.head.appendChild(s);}" +

                // Función principal de limpieza
                "function k(){" +
                // Quitar atributo controls de todos los videos
                "document.querySelectorAll('video').forEach(function(v){" +
                "v.removeAttribute('controls');v.controls=false;" +
                "v.style.cssText=v.style.cssText;" + // forzar reflow
                "});" +

                // Ocultar overlays oscuros que no sean video/iframe
                "document.querySelectorAll('body>*').forEach(function(el){" +
                "if(['SCRIPT','STYLE','VIDEO','IFRAME'].indexOf(el.tagName)>=0)return;" +
                "if(el.querySelector('video')||el.querySelector('iframe'))return;" +
                "var c=window.getComputedStyle(el),b=c.backgroundColor||'';" +
                "if((c.position==='fixed'||c.position==='absolute')&&parseInt(c.zIndex||0)>10" +
                "&&(b==='rgb(0, 0, 0)'||b.startsWith('rgba(0, 0, 0')||b.startsWith('rgba(0,0,0'))){" +
                "el.style.display='none!important';el.style.visibility='hidden';}" +
                "});" +

                // Ocultar elementos fixed/absolute con zIndex alto que no contengan video
                "document.querySelectorAll('*').forEach(function(el){" +
                "if(el.tagName==='VIDEO'||el.tagName==='IFRAME')return;" +
                "if(el.querySelector('video')||el.querySelector('iframe'))return;" +
                "var c=window.getComputedStyle(el);" +
                "if((c.position==='fixed'||c.position==='absolute')&&parseInt(c.zIndex||0)>999){" +
                "el.style.display='none';el.style.visibility='hidden';}" +
                "});" +

                // Re-inyectar el style por si fue removido
                "if(!document.getElementById('kcs_v2')){" +
                "var s2=document.createElement('style');s2.id='kcs_v2';" +
                "s2.textContent='" + css.replace("'", "\\'") + "';" +
                "document.head.appendChild(s2);}" +
                "}" +

                "k();" +

                // MutationObserver para cambios dinámicos
                "if(!window._obsKcs){" +
                "window._obsKcs=new MutationObserver(function(muts){" +
                "muts.forEach(function(m){" +
                // Si añadieron un nodo, limpiar inmediatamente
                "if(m.addedNodes.length>0)k();" +
                // Si cambió el atributo controls, quitarlo
                "if(m.type==='attributes'&&m.attributeName==='controls'){" +
                "if(m.target.tagName==='VIDEO'){m.target.removeAttribute('controls');m.target.controls=false;}" +
                "}" +
                "});" +
                "});" +
                "window._obsKcs.observe(document.documentElement,{" +
                "childList:true,subtree:true,attributes:true," +
                "attributeFilter:['controls','class','style','hidden']});" +
                "}" +

                // Intervalo para los primeros 20 segundos (cubre lazy-loading de controles)
                "if(!window._ivKcs){" +
                "var cnt=0;" +
                "window._ivKcs=setInterval(function(){k();cnt++;if(cnt>=40){clearInterval(window._ivKcs);window._ivKcs=null;}},500);" +
                "}" +

                "}catch(e){console.log('kcs err:',e);}" +
                "})();";

        view.evaluateJavascript(js, null);
        // Re-inyectar en intervalos críticos de carga
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 300);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 800);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 1500);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 3000);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 6000);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 10000);
    }

    private boolean isDomainAllowed(String host) {
        if (host == null) return false;
        host = host.toLowerCase();
        if (ALLOWED_DOMAINS.contains(host)) return true;
        for (String a : ALLOWED_DOMAINS) if (host.endsWith("." + a)) return true;
        return false;
    }

    private void displayAnimeInfo() {
        tvTitle.setText(animeItem.getTitulo());
        tvEpisode.setText(animeItem.getEpisodio());
        if (getSupportActionBar() != null) getSupportActionBar().setTitle(animeItem.getTitulo());
        if (animeItem.getImagenUrl() != null && !animeItem.getImagenUrl().isEmpty()) {
            Glide.with(this).load(animeItem.getImagenUrl())
                    .placeholder(R.drawable.ic_launcher_foreground)
                    .error(R.drawable.ic_launcher_foreground)
                    .into(ivThumbnail);
        }
        parseEpisodeUrl();
        setupEpisodeNavButtons();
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
                    if (data.sinopsis != null && !data.sinopsis.isEmpty()) tvSynopsis.setText(data.sinopsis);
                    else tvSynopsis.setText(R.string.no_synopsis);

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
                    sorted.add(s); remaining.remove(i);
                }
            }
        }
        sorted.addAll(remaining);
        return sorted;
    }

    private void autoPlayBestServer() {
        if (serverList.isEmpty()) return;
        if (serverList.size() >= 2) {
            Server tmp = serverList.get(0);
            serverList.set(0, serverList.get(1));
            serverList.set(1, tmp);
            serverAdapter.notifyDataSetChanged();
        }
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
        autoNextTriggered = false;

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

            final String finalUrl = directUrl;
            mainHandler.post(() -> {
                if (finalUrl != null && (finalUrl.endsWith(".m3u8") || finalUrl.endsWith(".mp4"))) {
                    playWithExoPlayer(finalUrl);
                } else {
                    playWithWebView(server.getEmbedUrl());

                    // Para servidores problemáticos, reintentar extractDirectVideoUrl después de un tiempo
                    if (server.getNombre().contains("Filemoon") ||
                            server.getNombre().contains("Streamwish") ||
                            server.getNombre().contains("VOE")) {

                        webViewPlayer.postDelayed(() -> {
                            if (!isPlaying && pageLoadedSuccessfully) {
                                executor.execute(() -> {
                                    String retryUrl = null;
                                    try {
                                        retryUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl());
                                    } catch (Exception ignored) {}
                                    final String finalRetryUrl = retryUrl;
                                    mainHandler.post(() -> {
                                        if (finalRetryUrl != null) {
                                            playWithExoPlayer(finalRetryUrl);
                                        }
                                    });
                                });
                            }
                        }, 3000);
                    }
                }
            });
        });
    }

    private void playWithWebView(String embedUrl) {
        if (exoPlayerView != null) exoPlayerView.setVisibility(View.GONE);
        if (webViewPlayer == null) return;

        webViewPlayer.setVisibility(View.VISIBLE);

        // Inyección específica para cada servidor
        String serverSpecificJs = "";

        if (embedUrl.contains("filemoon") || embedUrl.contains("moonplayer")) {
            serverSpecificJs =
                    "try { " +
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
            serverSpecificJs =
                    "try { " +
                            "  var style = document.createElement('style');" +
                            "  style.textContent = '" +
                            "    #player, .player, .video-player { background: black !important; }" +
                            "    video { width: 100% !important; height: 100% !important; }" +
                            "  ';" +
                            "  document.head.appendChild(style);" +
                            "} catch(e){}";
        } else if (embedUrl.contains("voe")) {
            serverSpecificJs =
                    "try { " +
                            "  document.querySelectorAll('video').forEach(v => { v.style.width='100%'; v.style.height='100%'; });" +
                            "  var style = document.createElement('style');" +
                            "  style.textContent = 'video { object-fit: contain !important; }';" +
                            "  document.head.appendChild(style);" +
                            "} catch(e){}";
        }

        // Inyección general
        String generalJs =
                "window.confirm=function(){return true;};" +
                        "window.alert=function(){};" +
                        "window.prompt=function(){return '';};" +
                        "window.open=function(){return null;};";

        webViewPlayer.evaluateJavascript(generalJs, null);
        if (!serverSpecificJs.isEmpty()) {
            webViewPlayer.evaluateJavascript(serverSpecificJs, null);
        }

        // PREPARAR URL Y HEADERS - ESTO ES LO QUE FALTABA
        String prepared = prepareEmbedUrlForAutoplay(embedUrl);
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Referer", "https://jkanime.net/");
        headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        headers.put("Origin", "https://jkanime.net");

        webViewPlayer.loadUrl(prepared, headers);

        // Iniciar monitor de progreso para WebView
        startWebViewProgressMonitor();

        // Reintentar inyección después de carga
        webViewPlayer.postDelayed(() -> {
            webViewPlayer.evaluateJavascript(
                    "try { " +
                            "  document.querySelectorAll('video').forEach(v => { v.style.width='100%'; v.style.height='100%'; });" +
                            "  document.querySelectorAll('.jw-video').forEach(v => { v.style.width='100%'; v.style.height='100%'; });" +
                            "} catch(e){}", null);
        }, 2000);

        startTimeout();
    }

    private String prepareEmbedUrlForAutoplay(String url) {
        try {
            Uri uri = Uri.parse(url);
            return uri.buildUpon()
                    .appendQueryParameter("autoplay", "1")
                    .appendQueryParameter("muted", "0")
                    .appendQueryParameter("playsinline", "1")
                    .appendQueryParameter("autostart", "1")
                    .build().toString();
        } catch (Exception e) { return url; }
    }

    private void playWithExoPlayer(String videoUrl) {
        if (webViewPlayer != null) webViewPlayer.setVisibility(View.GONE);
        if (exoPlayer != null) exoPlayer.release();

        // Configurar ExoPlayer con preferencia de audio español
        androidx.media3.exoplayer.ExoPlayer.Builder builder = new androidx.media3.exoplayer.ExoPlayer.Builder(this);

        // Añadir selector de pistas para priorizar audio en español
        androidx.media3.exoplayer.trackselection.DefaultTrackSelector trackSelector =
                new androidx.media3.exoplayer.trackselection.DefaultTrackSelector(this);

        // Configurar selector para preferir audio en español
        trackSelector.setParameters(
                trackSelector.buildUponParameters()
                        .setPreferredAudioLanguage("spa")
                        .setPreferredAudioLanguage("es")
        );

        builder.setTrackSelector(trackSelector);
        exoPlayer = builder.build();

        exoPlayerView.setPlayer(exoPlayer);
        exoPlayerView.setVisibility(View.VISIBLE);
        exoPlayerView.setUseController(false);
        exoPlayerView.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
        exoPlayerView.setKeepContentOnPlayerReset(true);

        setupExoPlayerAutoNext(exoPlayer);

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

        // Mostrar qué servidor está reproduciendo
        String serverName = serverList.get(currentServerIndex).getNombre();
        tvCurrentServer.setText(String.format(getString(R.string.playing_server), serverName));
        tvCurrentServer.setTextColor(getColor(R.color.success));
        tvCurrentServer.setVisibility(View.VISIBLE);

        // Si el servidor tiene audio latino, mostrarlo
        if (serverName.contains("Latino")) {
            Toast.makeText(this, "▶ Reproduciendo en español latino", Toast.LENGTH_SHORT).show();
        }
    }

    private void onServerLoadSuccess() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return;
        isPlaying = true;
        loadingOverlay.setVisibility(View.GONE);
        btnFullscreen.setVisibility(View.VISIBLE);
        serverAdapter.setActive(currentServerIndex);
        tvCurrentServer.setText(String.format(getString(R.string.playing_server),
                serverList.get(currentServerIndex).getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.success));
        tvCurrentServer.setVisibility(View.VISIBLE);
        if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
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
        timeoutRunnable = () -> { if (!pageLoadedSuccessfully && !isPlaying) onServerLoadFailed(); };
        timeoutHandler.postDelayed(timeoutRunnable, SERVER_TIMEOUT_MS);
    }

    private void cancelTimeout() {
        if (timeoutRunnable != null) { timeoutHandler.removeCallbacks(timeoutRunnable); timeoutRunnable = null; }
    }

    @Override
    public void onServerClick(Server server, int position) {
        cancelTimeout();
        serverAdapter.setSelected(position);
        exoPlayerPosition = 0;
        wasExoPlayerPlaying = false;
        if (webViewPlayer != null)
            webViewPlayer.evaluateJavascript("try{window.confirm=function(){return true;};}catch(e){}", null);
        playServer(position);
    }

    private void openInBrowser() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(animeItem.getDetailUrl())));
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir el navegador", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleFullscreen() {
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN |
                            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            toolbar.setVisibility(View.GONE);
            scrollContent.setVisibility(View.GONE);
            playerContainer.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.requestLayout();
        } else {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            toolbar.setVisibility(View.VISIBLE);
            scrollContent.setVisibility(View.VISIBLE);
            playerContainer.getLayoutParams().height = dpToPx(220);
            playerContainer.requestLayout();
        }
    }

    private int dpToPx(int dp) { return (int) (dp * getResources().getDisplayMetrics().density); }

    private void saveWebViewProgress() {
        if (webViewPlayer == null || animeItem == null) return;
        webViewPlayer.evaluateJavascript("(function(){var v=document.querySelector('video');return v?v.currentTime:0;})();",
                value -> {
                    try {
                        if (value == null || value.equals("null")) return;
                        float time = Float.parseFloat(value.replace("\"", ""));
                        if (time > 0) getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putFloat(animeItem.getDetailUrl(), time).apply();
                    } catch (Exception e) { Log.e(TAG, "Error guardando progreso", e); }
                });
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
        if (webViewPlayer != null) { webViewPlayer.onPause(); webViewPlayer.pauseTimers(); }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (exoPlayer != null) {
            if (exoPlayerPosition > 0) exoPlayer.seekTo(exoPlayerPosition);
            exoPlayer.play();
            startTimeUpdater();
        }
        if (webViewPlayer != null) {
            webViewPlayer.onResume();
            webViewPlayer.resumeTimers();
            webViewPlayer.postDelayed(() -> {
                webViewPlayer.evaluateJavascript("try{document.querySelectorAll('div').forEach(function(el){if(!el.querySelector('video')){var c=window.getComputedStyle(el);if((c.position==='fixed'||c.position==='absolute')&&(c.backgroundColor.includes('rgba(0,0,0,')||c.backgroundColor.includes('rgb(0,0,0)'))&&parseInt(c.zIndex)>100){el.remove();}}});}catch(e){}", null);
                webViewPlayer.evaluateJavascript("try{document.querySelectorAll('video').forEach(function(v){v.removeAttribute('controls');v.controls=false;});}catch(e){}", null);
                if (animeItem != null) {
                    float t = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getFloat(animeItem.getDetailUrl(), 0);
                    if (t > 0) webViewPlayer.evaluateJavascript("try{var v=document.querySelector('video');if(v){v.currentTime=" + t + ";v.play();}}catch(e){}", null);
                    else webViewPlayer.evaluateJavascript("try{document.querySelectorAll('video').forEach(function(v){v.play();});}catch(e){}", null);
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
            AnimeItem saved = (AnimeItem) savedInstanceState.getSerializable("animeItem");
            if (saved != null && animeItem == null) animeItem = saved;
        }
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            if (customViewCallback != null) customViewCallback.onCustomViewHidden();
            ((FrameLayout) getWindow().getDecorView()).removeView(customView);
            customView = null; customViewCallback = null;
            webViewPlayer.setVisibility(View.VISIBLE);
            toolbar.setVisibility(View.VISIBLE);
            scrollContent.setVisibility(View.VISIBLE);
            return;
        }
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) { toggleFullscreen(); return; }
        if (webViewPlayer != null && webViewPlayer.canGoBack()) { webViewPlayer.goBack(); return; }
        super.onBackPressed();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            playerContainer.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.requestLayout();
        }
    }

    @Override
    protected void onDestroy() {
        stopTimeUpdater();
        progressSaveHandler.removeCallbacks(progressSaver);
        webViewEndHandler.removeCallbacksAndMessages(null);
        cancelTimeout();
        if (webViewPlayer != null) {
            ViewGroup p = (ViewGroup) webViewPlayer.getParent();
            if (p != null) p.removeView(webViewPlayer);
            webViewPlayer.stopLoading();
            webViewPlayer.destroy();
        }
        if (exoPlayer != null) exoPlayer.release();
        executor.shutdown();
        super.onDestroy();
    }
}