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
import android.widget.SeekBar;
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
import com.example.anime.WatchedManager;
import com.example.anime.adapters.ServerAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.network.JKAnimeScraper;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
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
    private String animeEpisodeUrlSuffix = "/";

    private static final String PREFS_NAME = "video_progress";
    private static final String TAG = "EpisodeDetail";
    private static final List<String> SERVER_PRIORITY = Arrays.asList(
            "ZOPlayer (Latino)",
            "STREAMWISH (Latino)",
            "EARNVIDS (Latino)",
            "Savefiles (Latino)",
            "STREAMTAPE (Latino)",
            "HEXUPLOAD (Latino)",
            "FILEMOON (Latino)",
            "JKLatino (Latino)",
            "Desu (Latino)",
            "Magi (Latino)",
            "JKAnime Player (Latino)",
            "Fembed (Latino/Sub)",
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
            private static final List<String> LATINO_SERVER_FALLBACK_ORDER = Arrays.asList("alpha", "your", "moon");
    
    // TIMEOUT MEJORADO: adaptativo y más generoso con servidores lentos
    // FileMoon, Streamwish, VOE tienden a ser lentos, necesitan más tiempo
    private static final long SERVER_TIMEOUT_BASE_MS = 18000;  // 18 segundos base (aumentado para FileMoon)
    private static final long SERVER_TIMEOUT_SLOW_SERVERS_MS = 25000;  // 25s para FileMoon/Streamwish/VOE
    private static final long SERVER_TIMEOUT_INCREMENT_MS = 4000;  // +4s por reintento (aumentado)
    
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
    private TextView tvLatinoBadgeEpisode;
    private ProgressBar progressBar;
    private RecyclerView rvServers;
    private MaterialButton btnExpandPlayer;
    private MaterialButton btnDownload;

    // Controles personalizados
    private View customControlsContainer;
    private ImageButton btnPlayerBack;
    private ImageButton btnPlayPause;
    private ImageButton btnSkipOpening;
    private ImageButton btnRewind;
    private ImageButton btnForward;
    private TextView tvCurrentTime;
    private TextView tvTotalTime;
    private SeekBar seekBar;
    private boolean isSeeking = false;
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
    private final Set<Integer> attemptedAutoServerIndexes = new LinkedHashSet<>();
    private Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private Runnable timeoutRunnable;
    private View customView;
    private android.webkit.WebChromeClient.CustomViewCallback customViewCallback;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    
    // FIX ERROR 4: Contador de reintentos para timeout adaptativo
    private int serverRetryCount = 0;

    private long exoPlayerPosition = 0;
    private boolean wasExoPlayerPlaying = false;

    private GestureDetector gestureDetector;
    private boolean isFullscreenMode = false;

    private boolean autoNextTriggered = false;
    private boolean nextEpisodeOverlayShown = false;
    private Handler webViewEndHandler = new Handler(Looper.getMainLooper());
    private Handler webViewProgressHandler = new Handler(Looper.getMainLooper());
    private Handler nextEpisodeCountdownHandler = new Handler(Looper.getMainLooper());

    // Netflix-style overlay views
    private LinearLayout layoutNextEpisodeOverlay;
    private TextView tvNextEpisodeLabel;
    private TextView tvNextEpisodeCountdown;

    // FIX ERROR 1: Dominios ampliados — CDNs de players y nuevos dominios de servidores
    private static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",
            "latinoyt.com", "burstcloud.co", "burstcloud.net",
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
            "cdn.plyr.io",
            "cdnjs.cloudflare.com",
            "cdn.jsdelivr.net",
            "unpkg.com"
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
        tvLatinoBadgeEpisode = findViewById(R.id.tvLatinoBadgeEpisode);
        progressBar = findViewById(R.id.progressBar);
        rvServers = findViewById(R.id.rvServers);
        btnExpandPlayer = findViewById(R.id.btnExpandPlayer);
        btnDownload = findViewById(R.id.btnDownload);

        layoutNextEpisodeOverlay = findViewById(R.id.layoutNextEpisodeOverlay);
        tvNextEpisodeLabel = findViewById(R.id.tvNextEpisodeLabel);
        tvNextEpisodeCountdown = findViewById(R.id.tvNextEpisodeCountdown);
        if (layoutNextEpisodeOverlay != null) {
            layoutNextEpisodeOverlay.setOnClickListener(v -> {
                hideNextEpisodeOverlay();
                checkAndNavigateNext(false);
            });
        }

        customControlsContainer = findViewById(R.id.customControlsContainer);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnPlayerBack = findViewById(R.id.btnPlayerBack);
        if (btnPlayerBack != null) btnPlayerBack.setOnClickListener(v -> {
            if (getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
                toggleFullscreen();
            }
        });
        btnSkipOpening = findViewById(R.id.btnSkipOpening);
        btnRewind = findViewById(R.id.btnRewind);
        btnForward = findViewById(R.id.btnForward);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvTotalTime = findViewById(R.id.tvTotalTime);
        seekBar = findViewById(R.id.seekBar);

        loadingOverlay.setVisibility(View.GONE);

        btnExpandPlayer.setOnClickListener(v -> toggleFullscreen());
        btnFullscreen.setOnClickListener(v -> toggleFullscreen());
        btnDownload.setOnClickListener(v -> openInBrowser());

        if (ivThumbnail != null) {
            ivThumbnail.setClickable(true);
            ivThumbnail.setOnClickListener(v -> openAnimeDetail());
        }
        if (tvTitle != null) {
            tvTitle.setClickable(true);
            tvTitle.setOnClickListener(v -> openAnimeDetail());
        }
    }

    private void openAnimeDetail() {
        if (animeItem == null) return;
        String rawUrl = animeItem.getDetailUrl();
        String url = normalizeAnimeDetailUrl(rawUrl, animeBaseUrl);
        if (url == null || url.isEmpty()) {
            Toast.makeText(this, "No se pudo abrir el detalle del anime", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(this, AnimeDetailActivity.class);
        intent.putExtra("detailUrl", url);
        intent.putExtra("animeItem", animeItem);  // Pasar el item completo con seasonUrls
        startActivity(intent);
    }

    private String normalizeAnimeDetailUrl(String episodeUrl, String parsedBaseUrl) {
        if (parsedBaseUrl != null && !parsedBaseUrl.isEmpty()) {
            return parsedBaseUrl;
        }
        if (episodeUrl == null || episodeUrl.isEmpty()) {
            return "";
        }

        String normalized = episodeUrl.trim();
        if (!normalized.endsWith("/")) normalized += "/";

        // LatinoYT: /anime/slug-capitulo-1/  -> /anime/slug/
        if (normalized.contains("latinoyt.com/anime/")) {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile("(https?://[^/]+/anime/)([^/]+)/?", java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher m = p.matcher(normalized);
            if (m.find()) {
                String slug = m.group(2);
                slug = slug.replaceAll("-capitulo-[0-9]+$", "")
                           .replaceAll("-episodio-[0-9]+$", "");
                return m.group(1) + slug + "/";
            }
        }

        // JKAnime: /slug/12/ -> /slug/
        try {
            String trimmed = normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
            int lastSlash = trimmed.lastIndexOf('/');
            if (lastSlash > 0) {
                String tail = trimmed.substring(lastSlash + 1);
                if (tail.matches("\\d+")) {
                    return trimmed.substring(0, lastSlash + 1);
                }
            }
        } catch (Exception ignored) { }

        return normalized;
    }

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

    private void checkAndNavigateNext(boolean isAutomatic) {
        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) return;
        int nextEp = currentEpisodeNumber + 1;
        String nextUrl = buildEpisodeUrl(nextEp);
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
                    if (btnNextEpisode != null) {
                        btnNextEpisode.setEnabled(false);
                        btnNextEpisode.setAlpha(0.4f);
                        btnNextEpisode.setText("Siguiente ▶");
                    }
                    Toast.makeText(this,
                            isAutomatic ? "No hay más episodios disponibles"
                                        : "No hay episodio siguiente disponible",
                            isAutomatic ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void startWebViewProgressMonitor() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        webViewProgressHandler.removeCallbacksAndMessages(null);
        final Runnable[] progressChecker = {null};
        progressChecker[0] = () -> {
            if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE
                    || !isPlaying || isSeeking) {
                webViewProgressHandler.postDelayed(progressChecker[0], 500);
                return;
            }
            webViewPlayer.evaluateJavascript(
                    "(function(){var v=document.querySelector('video');" +
                    "if(!v||!v.duration||isNaN(v.duration))return '0,0';" +
                    "return v.currentTime+','+v.duration;})();",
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
                                            if (seekBar != null) seekBar.setProgress((int)(current * 1000 / duration));
                                        });
                                    }
                                }
                            } catch (Exception ignored) {}
                        }
                        webViewProgressHandler.postDelayed(progressChecker[0], 500);
                    });
        };
        webViewProgressHandler.postDelayed(progressChecker[0], 1000);
    }

    private boolean episodeExists(String url) {
        try {
            org.jsoup.nodes.Document doc = org.jsoup.Jsoup.connect(url)
                    .userAgent(USER_AGENT).timeout(8000).followRedirects(true).get();
            String html = doc.html();
            return html.contains("video[") || html.contains("iframe") || doc.select("script").size() > 3;
        } catch (Exception e) {
            Log.w(TAG, "episodeExists false: " + url);
            return false;
        }
    }

    private void setupExoPlayerAutoNext(androidx.media3.exoplayer.ExoPlayer player) {
        player.addListener(new androidx.media3.common.Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == androidx.media3.common.Player.STATE_READY) {
                    runOnUiThread(() -> { updateTimeDisplay(); startTimeUpdater(); startExoPlayerEndChecker(); });
                    mainHandler.postDelayed(() -> {
                        if (exoPlayer != null && exoPlayer.isPlaying()) {
                            androidx.media3.common.VideoSize vs = exoPlayer.getVideoSize();
                            if (vs.width == 0 || vs.height == 0) {
                                Log.w(TAG, "ExoPlayer: video en blanco, cambiando a WebView");
                                runOnUiThread(() -> fallbackToWebView());
                            }
                        }
                    }, 4000);
                }
                if (state == androidx.media3.common.Player.STATE_ENDED && !autoNextTriggered) {
                    autoNextTriggered = true;
                    hideNextEpisodeOverlay();
                    checkAndNavigateNext(true);
                }
            }
            @Override
            public void onPlayerError(androidx.media3.common.PlaybackException error) {
                Log.e(TAG, "ExoPlayer error: " + error.getMessage());
                runOnUiThread(() -> fallbackToWebView());
            }
            @Override
            public void onIsPlayingChanged(boolean isPlayingNow) {
                runOnUiThread(() -> {
                    if (btnPlayPause != null)
                        btnPlayPause.setImageResource(isPlayingNow ?
                                android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
                    updateTimeDisplay();
                });
            }
        });
    }

    private void fallbackToWebView() {
        if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
            String embedUrl = serverList.get(currentServerIndex).getEmbedUrl();
            Toast.makeText(this, "Cambiando modo de reproducción...", Toast.LENGTH_SHORT).show();
            if (exoPlayer != null) { exoPlayer.stop(); exoPlayer.release(); exoPlayer = null; }
            playWithWebView(embedUrl);
        }
    }

    private void startExoPlayerEndChecker() {
        nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
        final Runnable[] checker = {null};
        checker[0] = () -> {
            if (exoPlayer == null || autoNextTriggered) return;
            long current = exoPlayer.getCurrentPosition();
            long duration = exoPlayer.getDuration();
            if (duration > 0 && duration != Long.MIN_VALUE) {
                long remaining = (duration - current) / 1000;
                if (remaining <= 100 && remaining > 0 && !nextEpisodeOverlayShown) showNextEpisodeOverlay((int) remaining);
                else if (remaining <= 100 && remaining > 0 && nextEpisodeOverlayShown) updateNextEpisodeCountdown((int) remaining);
                else if (remaining > 100 && nextEpisodeOverlayShown) hideNextEpisodeOverlay();
                if (remaining <= 2 && !autoNextTriggered) {
                    autoNextTriggered = true;
                    hideNextEpisodeOverlay();
                    checkAndNavigateNext(true);
                    return;
                }
            }
            nextEpisodeCountdownHandler.postDelayed(checker[0], 1000);
        };
        nextEpisodeCountdownHandler.postDelayed(checker[0], 2000);
    }

    private void parseEpisodeUrl() {
        if (animeItem == null) return;
        String url = animeItem.getDetailUrl();
        if (url == null) {
            currentEpisodeNumber = -1;
            animeBaseUrl = "";
            animeEpisodeUrlSuffix = "/";
            return;
        }
        try {
            String cleanUrl = url.trim();
            int qIndex = cleanUrl.indexOf('?');
            if (qIndex >= 0) cleanUrl = cleanUrl.substring(0, qIndex);
            int hIndex = cleanUrl.indexOf('#');
            if (hIndex >= 0) cleanUrl = cleanUrl.substring(0, hIndex);
            if (!cleanUrl.endsWith("/")) cleanUrl += "/";

            // Formato LatinoYT: https://latinoyt.com/anime/slug-capitulo-2/
            java.util.regex.Matcher latinoMatcher = java.util.regex.Pattern
                    .compile("^(https?://[^/]+/anime/.+?-(?:capitulo|episodio)-)(\\d+)(/?)$", java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(cleanUrl);
            if (latinoMatcher.find()) {
                animeBaseUrl = latinoMatcher.group(1);
                currentEpisodeNumber = Integer.parseInt(latinoMatcher.group(2));
                animeEpisodeUrlSuffix = latinoMatcher.group(3).isEmpty() ? "/" : latinoMatcher.group(3);
                Log.d(TAG, "Parse LatinoYT OK. base=" + animeBaseUrl + ", ep=" + currentEpisodeNumber);
                return;
            }

            // Formato JKAnime: https://jkanime.net/slug/12/
            String trimmed = cleanUrl.endsWith("/") ? cleanUrl.substring(0, cleanUrl.length() - 1) : cleanUrl;
            int lastSlash = trimmed.lastIndexOf('/');
            String epStr = trimmed.substring(lastSlash + 1);
            currentEpisodeNumber = Integer.parseInt(epStr);
            animeBaseUrl = trimmed.substring(0, lastSlash + 1);
            animeEpisodeUrlSuffix = "/";
            Log.d(TAG, "Parse JKAnime OK. base=" + animeBaseUrl + ", ep=" + currentEpisodeNumber);
        } catch (Exception e) {
            currentEpisodeNumber = -1;
            animeBaseUrl = "";
            animeEpisodeUrlSuffix = "/";
            Log.e(TAG, "No se pudo parsear URL: " + url);
        }
    }

    private String buildEpisodeUrl(int episodeNumber) {
        return animeBaseUrl + episodeNumber + animeEpisodeUrlSuffix;
    }

    private void navigateToEpisode(int episodeNumber) {
        String newUrl = buildEpisodeUrl(episodeNumber);
        AnimeItem newItem = new AnimeItem(
                animeItem.getTitulo(), "Episodio " + episodeNumber,
                animeItem.getImagenUrl(), newUrl, animeItem.getDayOfWeek());

        boolean wasFullscreen = isFullscreenMode;

        cancelTimeout();
        webViewEndHandler.removeCallbacksAndMessages(null);
        webViewProgressHandler.removeCallbacksAndMessages(null);
        nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
        hideNextEpisodeOverlay();
        exoPlayerPosition = 0; wasExoPlayerPlaying = false;
        currentServerIndex = -1; isPlaying = false;
        pageLoadedSuccessfully = false; autoNextTriggered = false; nextEpisodeOverlayShown = false;

        if (exoPlayer != null) { exoPlayer.release(); exoPlayer = null; }
        if (webViewPlayer != null) { webViewPlayer.loadUrl("about:blank"); webViewPlayer.setInitialScale(0); }
        serverList.clear();
        serverAdapter.notifyDataSetChanged();

        animeItem = newItem;
        HomeFragment.saveToHistory(this, animeItem);
        parseEpisodeUrl();
        displayAnimeInfo();
        loadEpisodeData();

        if (wasFullscreen) applyFullscreenLayout();
        if (scrollContent != null) scrollContent.smoothScrollTo(0, 0);
    }

    // ==================== CONTROLES ====================

    private void setupCustomControls() {
        if (customControlsContainer == null)
            customControlsContainer = findViewById(R.id.customControlsContainer);
        if (customControlsContainer != null) {
            btnPlayPause = findViewById(R.id.btnPlayPause);
            btnSkipOpening = findViewById(R.id.btnSkipOpening);
            btnRewind = findViewById(R.id.btnRewind);
            btnForward = findViewById(R.id.btnForward);
            tvCurrentTime = findViewById(R.id.tvCurrentTime);
            tvTotalTime = findViewById(R.id.tvTotalTime);
            seekBar = findViewById(R.id.seekBar);

            btnPlayPause.setOnClickListener(v -> togglePlayPause());
            if (btnSkipOpening != null) btnSkipOpening.setOnClickListener(v -> {
                seekBy(87000);
                Toast.makeText(this, "Opening saltado OP", Toast.LENGTH_SHORT).show();
            });
            btnRewind.setOnClickListener(v -> seekBy(-10000));
            btnForward.setOnClickListener(v -> seekBy(10000));

            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (fromUser) {
                        long totalMs = getVideoDurationMs();
                        if (totalMs > 0 && tvCurrentTime != null)
                            tvCurrentTime.setText(formatTime(progress * totalMs / 1000));
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {
                    isSeeking = true; controlsHandler.removeCallbacks(hideControlsRunnable);
                }
                @Override public void onStopTrackingTouch(SeekBar sb) {
                    isSeeking = false;
                    long totalMs = getVideoDurationMs();
                    if (totalMs > 0) seekToPosition(sb.getProgress() * totalMs / 1000);
                    startControlsTimer();
                }
            });

            hideControlsRunnable = () -> {
                if (customControlsContainer != null) runOnUiThread(() -> {
                    customControlsContainer.setVisibility(View.GONE);
                    if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
                    controlsVisible = false;
                });
            };

            customControlsContainer.setVisibility(View.GONE);
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
            controlsVisible = false;
        }
    }

    private void setupGestureDetector() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                float x = e.getX(); int width = playerContainer.getWidth();
                if (x < width / 3f) { seekBy(-10000); showControlsTemporarily(); Toast.makeText(EpisodeDetailActivity.this, "⏪ -10s", Toast.LENGTH_SHORT).show(); }
                else if (x > 2 * width / 3f) { seekBy(10000); showControlsTemporarily(); Toast.makeText(EpisodeDetailActivity.this, "⏩ +10s", Toast.LENGTH_SHORT).show(); }
                else togglePlayPause();
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { toggleControls(); return true; }
        });
        gestureDetector.setIsLongpressEnabled(false);

        View.OnTouchListener touchListener = (v, event) -> {
            gestureDetector.onTouchEvent(event);
            if (event.getAction() == MotionEvent.ACTION_UP) v.performClick();
            return true;
        };
        playerContainer.setOnTouchListener(touchListener);
        playerContainer.setClickable(true); playerContainer.setFocusable(true);
        if (exoPlayerView != null) exoPlayerView.setOnTouchListener(touchListener);
        if (webViewPlayer != null) webViewPlayer.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            if (event.getAction() == MotionEvent.ACTION_UP) v.performClick();
            return true;
        });
    }

    private void togglePlayPause() {
        if (exoPlayer != null) {
            if (exoPlayer.isPlaying()) { exoPlayer.pause(); if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_play); }
            else { exoPlayer.play(); if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause); }
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.evaluateJavascript(
                    "(function(){var v=document.querySelectorAll('video');" +
                    "if(v.length>0){if(v[0].paused){v[0].play();if(window.Android)Android.onPlayStateChanged(true);}else{v[0].pause();if(window.Android)Android.onPlayStateChanged(false);}}})()", null);
        }
    }

    private void seekBy(long millis) {
        if (exoPlayer != null) {
            long newPos = Math.max(0, Math.min(exoPlayer.getCurrentPosition() + millis, exoPlayer.getDuration()));
            exoPlayer.seekTo(newPos); updateTimeDisplay(); showControlsTemporarily();
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            float s = millis / 1000.0f;
            webViewPlayer.evaluateJavascript("(function(){var v=document.querySelectorAll('video');if(v.length>0){v[0].currentTime=Math.max(0,Math.min(v[0].duration,v[0].currentTime+" + s + "));}})()", null);
            showControlsTemporarily();
        }
    }

    private void toggleControls() {
        if (customControlsContainer == null) return;
        boolean isLandscape = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        if (controlsVisible) {
            customControlsContainer.setVisibility(View.GONE);
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
            controlsVisible = false;
        } else {
            customControlsContainer.setVisibility(View.VISIBLE);
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(isLandscape ? View.VISIBLE : View.GONE);
            controlsVisible = true; updateTimeDisplay();
            controlsHandler.removeCallbacks(hideControlsRunnable);
            controlsHandler.postDelayed(hideControlsRunnable, 3000);
        }
    }

    private void showControlsTemporarily() {
        if (customControlsContainer == null) return;
        boolean isLandscape = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        runOnUiThread(() -> {
            customControlsContainer.setVisibility(View.VISIBLE);
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(isLandscape ? View.VISIBLE : View.GONE);
            controlsVisible = true; updateTimeDisplay();
            controlsHandler.removeCallbacks(hideControlsRunnable);
            controlsHandler.postDelayed(hideControlsRunnable, 3000);
        });
    }

    private void startControlsTimer() {
        controlsHandler.removeCallbacks(hideControlsRunnable);
        controlsHandler.postDelayed(hideControlsRunnable, 3000);
    }

    // ==================== OVERLAY ====================

    private void showNextEpisodeOverlay(int secondsRemaining) {
        if (nextEpisodeOverlayShown || currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) return;
        nextEpisodeOverlayShown = true;
        runOnUiThread(() -> {
            if (layoutNextEpisodeOverlay != null) {
                layoutNextEpisodeOverlay.setVisibility(View.VISIBLE);
                tvNextEpisodeLabel.setText("Siguiente episodio ▶");
                tvNextEpisodeCountdown.setText(secondsRemaining + "s");
            }
        });
    }

    private void updateNextEpisodeCountdown(int secondsRemaining) {
        runOnUiThread(() -> {
            if (tvNextEpisodeCountdown != null && layoutNextEpisodeOverlay != null
                    && layoutNextEpisodeOverlay.getVisibility() == View.VISIBLE)
                tvNextEpisodeCountdown.setText(secondsRemaining + "s");
        });
    }

    private void hideNextEpisodeOverlay() {
        nextEpisodeOverlayShown = false;
        nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
        runOnUiThread(() -> { if (layoutNextEpisodeOverlay != null) layoutNextEpisodeOverlay.setVisibility(View.GONE); });
    }

    // ==================== SEEK HELPERS ====================

    private long getVideoDurationMs() {
        if (exoPlayer != null) { long d = exoPlayer.getDuration(); return (d > 0 && d != Long.MIN_VALUE) ? d : 0; }
        if (tvTotalTime != null) return parseTimeToMs(tvTotalTime.getText().toString());
        return 0;
    }

    private long parseTimeToMs(String time) {
        if (time == null || time.contains("--")) return 0;
        try {
            String[] parts = time.split(":");
            if (parts.length == 2) return (Long.parseLong(parts[0]) * 60 + Long.parseLong(parts[1])) * 1000;
            if (parts.length == 3) return (Long.parseLong(parts[0]) * 3600 + Long.parseLong(parts[1]) * 60 + Long.parseLong(parts[2])) * 1000;
        } catch (Exception ignored) {}
        return 0;
    }

    private void seekToPosition(long positionMs) {
        if (exoPlayer != null) { exoPlayer.seekTo(positionMs); updateTimeDisplay(); }
        else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            float s = positionMs / 1000.0f;
            webViewPlayer.evaluateJavascript("(function(){var v=document.querySelector('video');if(v&&v.duration){v.currentTime=Math.min(" + s + ",v.duration);}})()", null);
        }
        showControlsTemporarily();
    }

    private void updateTimeDisplay() {
        if (isSeeking) return;
        if (exoPlayer != null && tvCurrentTime != null && tvTotalTime != null && seekBar != null) {
            long current = exoPlayer.getCurrentPosition();
            long total = exoPlayer.getDuration();
            if (total <= 0 || total == Long.MIN_VALUE) { tvCurrentTime.setText("00:00"); tvTotalTime.setText("--:--"); seekBar.setProgress(0); return; }
            tvCurrentTime.setText(formatTime(current));
            tvTotalTime.setText(formatTime(total));
            seekBar.setProgress((int)(current * 1000 / total));
        }
    }

    private void startTimeUpdater() { timeHandler.removeCallbacks(timeUpdater); updateTimeDisplay(); timeHandler.postDelayed(timeUpdater, 500); }
    private void stopTimeUpdater() { timeHandler.removeCallbacks(timeUpdater); }
    private String formatTime(long ms) { long s=ms/1000,m=s/60,h=m/60; s%=60;m%=60; return h>0?String.format("%d:%02d:%02d",h,m,s):String.format("%02d:%02d",m,s); }

    // ==================== SETUP ====================

    private void setupToolbar() {
        toolbar = findViewById(R.id.toolbar); setSupportActionBar(toolbar);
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
        settings.setJavaScriptEnabled(true); settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true); settings.setUseWideViewPort(true);
        settings.setMediaPlaybackRequiresUserGesture(false); settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString(USER_AGENT);
        webViewPlayer.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webViewPlayer.setScrollContainer(false);
        webViewPlayer.setHorizontalScrollBarEnabled(false); webViewPlayer.setVerticalScrollBarEnabled(false);

        webViewPlayer.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void onPlayStateChanged(boolean playing) {
                runOnUiThread(() -> { if (btnPlayPause != null) btnPlayPause.setImageResource(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play); });
            }
        }, "Android");

        webViewPlayer.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) { callback.onCustomViewHidden(); return; }
                customView = view; customViewCallback = callback;
                toolbar.setVisibility(View.GONE); scrollContent.setVisibility(View.GONE);
                FrameLayout dv = (FrameLayout) getWindow().getDecorView();
                dv.addView(customView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                webViewPlayer.setVisibility(View.GONE);
            }
            @Override public void onHideCustomView() {
                if (customView == null) return;
                toolbar.setVisibility(View.VISIBLE); scrollContent.setVisibility(View.VISIBLE);
                ((FrameLayout) getWindow().getDecorView()).removeView(customView);
                customView = null;
                if (customViewCallback != null) { customViewCallback.onCustomViewHidden(); customViewCallback = null; }
                webViewPlayer.setVisibility(View.VISIBLE);
            }
            @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) { return false; }
            @Override public boolean onJsConfirm(WebView view, String url, String message, JsResult result) { result.confirm(); return true; }
            @Override public boolean onJsAlert(WebView view, String url, String message, JsResult result) { result.confirm(); return true; }
            @Override public boolean onJsPrompt(WebView view, String url, String message, String defaultValue, android.webkit.JsPromptResult result) { result.confirm(); return true; }
            @Override public boolean onJsBeforeUnload(WebView view, String url, String message, JsResult result) { result.confirm(); return true; }
        });

        webViewPlayer.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                view.evaluateJavascript("window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};window.open=function(){return null;};", null);
                super.onPageStarted(view, url, favicon);
            }
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                injectJavaScriptToKillMessages(view);
                if (animeItem != null) {
                    float savedTime = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getFloat(animeItem.getDetailUrl(), 0);
                    view.postDelayed(() -> {
                        if (savedTime > 0) view.evaluateJavascript("try{var v=document.querySelector('video');if(v){v.currentTime=" + savedTime + ";v.play();}}catch(e){}", null);
                        else view.evaluateJavascript("try{document.querySelectorAll('video').forEach(function(v){v.play();});}catch(e){}", null);
                    }, 1500);
                }
                pageLoadedSuccessfully = true;
                ensureWebPlaybackStarts(view);
            }
            @Override public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (failingUrl != null && failingUrl.equals(view.getUrl())) onServerLoadFailed();
            }
            // FIX ERROR 1: nunca bloquear blob:, data:, ni URLs de video/HLS
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith("blob:") || url.startsWith("data:")) return false;
                if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts")) return false;
                // Para episodios de LatinoYT no bloquear navegación interna del embed.
                if (isLatinoYTSource()) return false;
                String host = request.getUrl().getHost();
                return host == null || !isDomainAllowed(host);
            }
            @Nullable @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    private void injectJavaScriptToKillMessages(WebView view) {
        String css =
                ".jw-controls,.jw-controlbar,.jw-button-container,.jw-display-icon-container," +
                ".jw-nextup-container,.jw-logo,.jw-title,.jw-captions,.jw-overlays," +
                ".jw-state-playing .jw-controls,.jw-state-paused .jw-controls,.jwplayer .jw-controls," +
                ".vjs-control-bar,.vjs-big-play-button,.vjs-loading-spinner,.vjs-error-display," +
                ".vjs-modal-dialog,.vjs-menu,.vjs-text-track-display,.vjs-poster," +
                ".plyr__controls,.plyr__control,.plyr__menu,.plyr__progress,.plyr__volume," +
                ".plyr--full-ui .plyr__controls,.plyr__captions,.plyr__tooltip," +
                ".fp-controls,.fp-ui,.fp-bar,.controlBar,.control-bar,.player-controls," +
                ".video-controls,.media-controls,.controls-wrapper,.player-overlay,.video-overlay," +
                ".play-btn,.play-button,.pause-button,.volume-control,.fullscreen-btn," +
                ".bottom-controls,.top-controls,.center-controls,.control-panel," +
                "video::-webkit-media-controls,video::-webkit-media-controls-panel," +
                "video::-webkit-media-controls-play-button,video::-webkit-media-controls-timeline," +
                "video::-webkit-media-controls-current-time-display," +
                "video::-webkit-media-controls-time-remaining-display," +
                "video::-webkit-media-controls-mute-button,video::-webkit-media-controls-volume-slider," +
                "video::-webkit-media-controls-fullscreen-button" +
                "{display:none!important;visibility:hidden!important;opacity:0!important;" +
                "pointer-events:none!important;height:0!important;max-height:0!important;" +
                "overflow:hidden!important;transform:translateY(100%)!important;}" +
                "video{object-fit:contain!important;max-width:100vw!important;max-height:100vh!important;transform:none!important;}" +
                "html,body{overflow:hidden!important;}";

        String js = "(function(){try{" +
                "window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};window.open=function(){return null;};" +
                "var s=document.getElementById('kcs_v2');if(!s){s=document.createElement('style');s.id='kcs_v2';s.textContent='" + css.replace("'", "\\'") + "';document.head.appendChild(s);}" +
                "function k(){" +
                "document.querySelectorAll('video').forEach(function(v){v.removeAttribute('controls');v.controls=false;v.style.cssText=v.style.cssText;});" +
                "document.querySelectorAll('body>*').forEach(function(el){if(['SCRIPT','STYLE','VIDEO','IFRAME'].indexOf(el.tagName)>=0)return;if(el.querySelector('video')||el.querySelector('iframe'))return;var c=window.getComputedStyle(el),b=c.backgroundColor||'';if((c.position==='fixed'||c.position==='absolute')&&parseInt(c.zIndex||0)>10&&(b==='rgb(0, 0, 0)'||b.startsWith('rgba(0, 0, 0')||b.startsWith('rgba(0,0,0'))){el.style.display='none!important';el.style.visibility='hidden';}});" +
                "document.querySelectorAll('*').forEach(function(el){if(el.tagName==='VIDEO'||el.tagName==='IFRAME')return;if(el.querySelector('video')||el.querySelector('iframe'))return;var c=window.getComputedStyle(el);if((c.position==='fixed'||c.position==='absolute')&&parseInt(c.zIndex||0)>999){el.style.display='none';el.style.visibility='hidden';}});" +
                "document.querySelectorAll('[class*=overlay],[class*=control],[class*=Control],[class*=toolbar],[class*=Toolbar]').forEach(function(el){if(el.tagName==='VIDEO'||el.tagName==='IFRAME')return;if(el.querySelector('video')||el.querySelector('iframe'))return;var c=window.getComputedStyle(el);if(c.position==='fixed'||c.position==='absolute'){el.style.display='none';el.style.visibility='hidden';}});" +
                "document.querySelectorAll('video,iframe').forEach(function(v){var p=v.parentElement;while(p&&p!==document.body&&p!==document.documentElement){var cs=window.getComputedStyle(p);if(cs.display==='none'||cs.visibility==='hidden'||cs.opacity==='0'||parseInt(cs.height)===0){p.style.setProperty('display','block','important');p.style.setProperty('visibility','visible','important');p.style.setProperty('opacity','1','important');p.style.setProperty('height','auto','important');p.style.setProperty('max-height','none','important');p.style.setProperty('overflow','visible','important');p.style.setProperty('transform','none','important');}p=p.parentElement;}});" +
                "if(!document.getElementById('kcs_v2')){var s2=document.createElement('style');s2.id='kcs_v2';s2.textContent='" + css.replace("'", "\\'") + "';document.head.appendChild(s2);}}" +
                "k();" +
                "if(!window._obsKcs){window._obsKcs=new MutationObserver(function(muts){muts.forEach(function(m){if(m.addedNodes.length>0)k();if(m.type==='attributes'&&m.attributeName==='controls'){if(m.target.tagName==='VIDEO'){m.target.removeAttribute('controls');m.target.controls=false;}}});});window._obsKcs.observe(document.documentElement,{childList:true,subtree:true,attributes:true,attributeFilter:['controls','class','style','hidden']});}" +
                "if(!window._ivKcs){var cnt=0;window._ivKcs=setInterval(function(){k();cnt++;if(cnt>=40){clearInterval(window._ivKcs);window._ivKcs=null;}},500);}" +
                "}catch(e){console.log('kcs err:',e);}})();";

        view.evaluateJavascript(js, null);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 300);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 800);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 1500);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 3000);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 6000);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 10000);
    }

    private void ensureWebPlaybackStarts(WebView view) {
        final int[] attempts = {0};
        final Runnable[] verifier = {null};
        verifier[0] = () -> {
            if (webViewPlayer == null || webViewPlayer != view || currentServerIndex < 0 || isPlaying) return;
            attempts[0]++;
            view.evaluateJavascript(
                    "(function(){" +
                    "var v=document.querySelector('video');" +
                    "if(!v) return 'no-video';" +
                    "if(v.error) return 'error';" +
                    "try{v.muted=false;v.autoplay=true;v.playsInline=true;var p=v.play();if(p&&p.catch){p.catch(function(){});} }catch(e){}" +
                    "if(v.readyState>=2){return (v.paused?'ready-paused':'playing');}" +
                    "if(v.currentSrc||v.src){return 'loading';}" +
                    "return 'no-src';" +
                    "})();",
                    result -> {
                        if (webViewPlayer == null || webViewPlayer != view || currentServerIndex < 0 || isPlaying) return;
                        String state = (result == null ? "" : result.replace("\"", "")).toLowerCase();
                        boolean playable = state.equals("playing") || state.equals("ready-paused") || state.equals("loading");
                        if (playable) {
                            cancelTimeout();
                            onServerLoadSuccess();
                            startWebViewProgressMonitor();
                            startWebViewEndDetector();
                            return;
                        }
                        if (attempts[0] < 8) {
                            mainHandler.postDelayed(verifier[0], 1200);
                        }
                    });
        };
        mainHandler.postDelayed(verifier[0], 1000);
    }

    private boolean isDomainAllowed(String host) {
        if (host == null) return false;
        host = host.toLowerCase();
        if (ALLOWED_DOMAINS.contains(host)) return true;
        for (String a : ALLOWED_DOMAINS) if (host.endsWith("." + a)) return true;
        return false;
    }

    private void displayAnimeInfo() {
        tvTitle.setText(animeItem.getTitulo()); tvEpisode.setText(animeItem.getEpisodio());
        if (getSupportActionBar() != null) getSupportActionBar().setTitle(animeItem.getTitulo());
        if (animeItem.getImagenUrl() != null && !animeItem.getImagenUrl().isEmpty())
            Glide.with(this).load(animeItem.getImagenUrl()).placeholder(R.drawable.ic_launcher_foreground).error(R.drawable.ic_launcher_foreground).into(ivThumbnail);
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

                    if (data.isLatino && tvLatinoBadgeEpisode != null) {
                        tvLatinoBadgeEpisode.setVisibility(View.VISIBLE); tvSubtitle.setText("Español Latino");
                    } else if (tvLatinoBadgeEpisode != null) tvLatinoBadgeEpisode.setVisibility(View.GONE);

                    if (data.servers.isEmpty()) {
                        tvServersLabel.setText(R.string.no_servers); tvLoadingStatus.setText(R.string.no_servers);
                    } else {
                        List<Server> sorted = sortServersByPriority(data.servers);
                        attemptedAutoServerIndexes.clear();
                        serverList.clear(); serverList.addAll(sorted); serverAdapter.notifyDataSetChanged();
                        tvServersLabel.setText(getString(R.string.servers_available) + " (" + serverList.size() + ")");
                        if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) playServer(currentServerIndex);
                        else autoPlayBestServer();
                        prefetchNextEpisode();
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    tvServersLabel.setText(R.string.no_servers); tvLoadingStatus.setText(R.string.error_connection);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void prefetchNextEpisode() {
        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) return;
        String nextUrl = buildEpisodeUrl(currentEpisodeNumber + 1);
        executor.execute(() -> { try { JKAnimeScraper.getEpisodeData(nextUrl); } catch (Exception ignored) {} });
    }

    private List<Server> sortServersByPriority(List<Server> servers) {
        List<Server> sorted = new ArrayList<>(), remaining = new ArrayList<>(servers);
        for (String priority : SERVER_PRIORITY) {
            for (int i = remaining.size() - 1; i >= 0; i--) {
                Server s = remaining.get(i);
                if (s.getNombre() != null && s.getNombre().equalsIgnoreCase(priority)) { sorted.add(s); remaining.remove(i); }
            }
        }
        sorted.addAll(remaining);
        return sorted;
    }

    private void autoPlayBestServer() {
        if (serverList.isEmpty()) return;
        if (isLatinoYTSource()) {
            int preferredIndex = findPreferredLatinoServerIndex(null);
            playServer(preferredIndex >= 0 ? preferredIndex : 0);
            return;
        }
        playServer(0);
    }

    private int findPreferredLatinoServerIndex(Set<Integer> excludedIndexes) {
        if (serverList.isEmpty()) return -1;
        for (String keyword : LATINO_SERVER_FALLBACK_ORDER) {
            for (int i = 0; i < serverList.size(); i++) {
                if (excludedIndexes != null && excludedIndexes.contains(i)) continue;
                String name = serverList.get(i).getNombre();
                if (name != null && name.toLowerCase().contains(keyword)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private int resolveNextServerIndex() {
        if (serverList.isEmpty()) return -1;

        if (isLatinoYTSource()) {
            int preferred = findPreferredLatinoServerIndex(attemptedAutoServerIndexes);
            if (preferred >= 0) return preferred;
        }

        for (int i = 0; i < serverList.size(); i++) {
            if (!attemptedAutoServerIndexes.contains(i)) return i;
        }
        return -1;
    }

    private void playServer(int position) {
        if (position < 0 || position >= serverList.size()) {
            tvLoadingStatus.setText(R.string.all_servers_failed); tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(getColor(R.color.error)); loadingOverlay.setVisibility(View.VISIBLE); progressPlayer.setVisibility(View.GONE); return;
        }
        
        // FIX ERROR 4: Resetear contador de reintentos cuando se carga un nuevo episodio
        if (position == 0) serverRetryCount = 0;
        
        Server server = serverList.get(position);
        attemptedAutoServerIndexes.add(position);
        currentServerIndex = position; isPlaying = false; pageLoadedSuccessfully = false; autoNextTriggered = false; nextEpisodeOverlayShown = false;
        hideNextEpisodeOverlay();
        serverAdapter.setSelected(position);
        tvLoadingStatus.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        loadingOverlay.setVisibility(View.VISIBLE); progressPlayer.setVisibility(View.VISIBLE); btnFullscreen.setVisibility(View.GONE);
        tvCurrentServer.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.warning)); tvCurrentServer.setVisibility(View.VISIBLE);
        exoPlayerView.setVisibility(View.GONE); webViewPlayer.setVisibility(View.GONE);

        executor.execute(() -> {
            String directUrl = null;
            try { directUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl()); } catch (Exception ignored) {}
            final String finalUrl = directUrl;
            mainHandler.post(() -> {
                // FIX: contains() en lugar de endsWith() para URLs con query params
                if (finalUrl != null && (finalUrl.contains(".m3u8") || finalUrl.contains(".mp4"))) {
                    playWithExoPlayer(finalUrl);
                } else {
                    playWithWebView(server.getEmbedUrl());
                    if (server.getNombre().contains("Filemoon") || server.getNombre().contains("Streamwish") || server.getNombre().contains("VOE")) {
                        webViewPlayer.postDelayed(() -> {
                            if (!isPlaying && pageLoadedSuccessfully) {
                                executor.execute(() -> {
                                    String retryUrl = null;
                                    try { retryUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl()); } catch (Exception ignored) {}
                                    final String fru = retryUrl;
                                    mainHandler.post(() -> { if (fru != null) playWithExoPlayer(fru); });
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
        webViewPlayer.setInitialScale(0); webViewPlayer.setVisibility(View.VISIBLE);

        String serverSpecificJs = "";
        if (embedUrl.contains("filemoon") || embedUrl.contains("moonplayer")) {
            serverSpecificJs = "try{var style=document.createElement('style');style.textContent='body{background:black!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}.jw-controls,.jw-controlbar{opacity:0!important;}';document.head.appendChild(style);setTimeout(function(){document.querySelectorAll('video').forEach(v=>{v.style.width='100%';v.style.height='100%';})},1000);}catch(e){}";
        } else if (embedUrl.contains("streamwish") || embedUrl.contains("sfastwish")) {
            serverSpecificJs = "try{var style=document.createElement('style');style.textContent='#player,.player,.video-player{background:black!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}';document.head.appendChild(style);}catch(e){}";
        } else if (embedUrl.contains("voe")) {
            serverSpecificJs = "try{document.querySelectorAll('video').forEach(v=>{v.style.width='100%';v.style.height='100%';});var style=document.createElement('style');style.textContent='video{object-fit:contain!important;}';document.head.appendChild(style);}catch(e){}";
        }

        webViewPlayer.evaluateJavascript("window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};window.open=function(){return null;};", null);
        if (!serverSpecificJs.isEmpty()) webViewPlayer.evaluateJavascript(serverSpecificJs, null);

        java.util.Map<String, String> headers = buildPlaybackHeaders(embedUrl);

        webViewPlayer.loadUrl(prepareEmbedUrlForAutoplay(embedUrl), headers);

        webViewPlayer.postDelayed(() -> webViewPlayer.evaluateJavascript(
                "try{document.querySelectorAll('video').forEach(v=>{v.style.setProperty('width','100%','important');v.style.setProperty('height','100%','important');v.style.setProperty('object-fit','contain','important');v.style.setProperty('transform','none','important');});document.querySelectorAll('.jw-video').forEach(v=>{v.style.setProperty('width','100%','important');v.style.setProperty('height','100%','important');v.style.setProperty('object-fit','contain','important');});}catch(e){}", null), 2000);

        startTimeout();
    }

    private String prepareEmbedUrlForAutoplay(String url) {
        try {
            Uri uri = Uri.parse(url);
            return uri.buildUpon().appendQueryParameter("autoplay","1").appendQueryParameter("muted","0").appendQueryParameter("playsinline","1").appendQueryParameter("autostart","1").build().toString();
        } catch (Exception e) { return url; }
    }

    private boolean isLatinoYTSource() {
        if (animeItem == null || animeItem.getDetailUrl() == null) return false;
        return animeItem.getDetailUrl().toLowerCase().contains("latinoyt.com");
    }

    private java.util.Map<String, String> buildPlaybackHeaders(String embedUrl) {
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        headers.put("Accept-Language", "es-419,es;q=0.9,en;q=0.8");

        String referer = "https://jkanime.net/";
        String origin = "https://jkanime.net";

        try {
            if (animeItem != null && animeItem.getDetailUrl() != null && !animeItem.getDetailUrl().isEmpty()) {
                Uri detailUri = Uri.parse(animeItem.getDetailUrl());
                String host = detailUri.getHost();
                String scheme = detailUri.getScheme() == null ? "https" : detailUri.getScheme();
                if (host != null && !host.isEmpty()) {
                    origin = scheme + "://" + host;
                    referer = origin + "/";
                }
            }
        } catch (Exception ignored) { }

        // Si el embed está en LatinoYT/burstcloud, forzar referer compatible.
        if (embedUrl != null) {
            String lower = embedUrl.toLowerCase();
            if (lower.contains("latinoyt.com") || lower.contains("burstcloud")) {
                referer = "https://latinoyt.com/";
                origin = "https://latinoyt.com";
            }
        }

        headers.put("Referer", referer);
        headers.put("Origin", origin);
        return headers;
    }

    private void playWithExoPlayer(String videoUrl) {
        if (webViewPlayer != null) webViewPlayer.setVisibility(View.GONE);
        if (exoPlayer != null) exoPlayer.release();

        androidx.media3.exoplayer.ExoPlayer.Builder builder = new androidx.media3.exoplayer.ExoPlayer.Builder(this);
        androidx.media3.exoplayer.trackselection.DefaultTrackSelector trackSelector = new androidx.media3.exoplayer.trackselection.DefaultTrackSelector(this);
        trackSelector.setParameters(trackSelector.buildUponParameters().setPreferredAudioLanguage("spa").setPreferredAudioLanguage("es"));
        builder.setTrackSelector(trackSelector);
        exoPlayer = builder.build();

        exoPlayerView.setPlayer(exoPlayer); exoPlayerView.setVisibility(View.VISIBLE); exoPlayerView.setUseController(false);
        exoPlayerView.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT); exoPlayerView.setKeepContentOnPlayerReset(true);

        setupExoPlayerAutoNext(exoPlayer);
        exoPlayer.setMediaItem(new androidx.media3.common.MediaItem.Builder().setUri(Uri.parse(videoUrl)).build());
        exoPlayer.prepare();
        if (exoPlayerPosition > 0) exoPlayer.seekTo(exoPlayerPosition);
        exoPlayer.setPlayWhenReady(true);
        if (animeItem != null) WatchedManager.markWatched(this, animeItem.getDetailUrl());
        if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);

        showControlsTemporarily(); startTimeUpdater();
        loadingOverlay.setVisibility(View.GONE); btnFullscreen.setVisibility(View.VISIBLE);
        serverAdapter.setActive(currentServerIndex);
        String serverName = serverList.get(currentServerIndex).getNombre();
        tvCurrentServer.setText(String.format(getString(R.string.playing_server), serverName));
        tvCurrentServer.setTextColor(getColor(R.color.success)); tvCurrentServer.setVisibility(View.VISIBLE);
        if (serverName.contains("Latino")) Toast.makeText(this, "▶ Reproduciendo en español latino", Toast.LENGTH_SHORT).show();
    }

    private void tryNextServer() {
        serverRetryCount++;  // FIX ERROR 4: Incrementar contador de reintentos
        int next = resolveNextServerIndex();
        if (next >= 0) { playServer(next); }
        else {
            tvLoadingStatus.setText(R.string.all_servers_failed); tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(getColor(R.color.error)); loadingOverlay.setVisibility(View.VISIBLE); progressPlayer.setVisibility(View.GONE);
            Toast.makeText(this, R.string.all_servers_failed, Toast.LENGTH_LONG).show();
        }
    }

    // TIMEOUT ADAPTATIVO mejorado - detecta servidores lentos
    private void startTimeout() {
        cancelTimeout();
        
        // Determinar timeout según el servidor
        long baseTimeout = SERVER_TIMEOUT_BASE_MS;
        String tempServerName = "";
        
        try {
            if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
                tempServerName = serverList.get(currentServerIndex).getNombre().toLowerCase();
                
                // Servidores lentos necesitan más tiempo
                if (tempServerName.contains("filemoon") || tempServerName.contains("streamwish") || 
                    tempServerName.contains("voe") || tempServerName.contains("moon")) {
                    baseTimeout = SERVER_TIMEOUT_SLOW_SERVERS_MS;
                    Log.d(TAG, "SLOW SERVER DETECTED: " + tempServerName + " - usando timeout de 25s");
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error determining server timeout: " + e.getMessage());
        }
        
        // Variables final para usar en la lambda
        long adaptiveTimeout = baseTimeout + (serverRetryCount * SERVER_TIMEOUT_INCREMENT_MS);
        final String serverName = tempServerName;
        final long finalAdaptiveTimeout = adaptiveTimeout;
        
        Log.d(TAG, "Starting timeout: " + (adaptiveTimeout / 1000) + "s for retry #" + serverRetryCount + 
                  " (server: " + serverName + ")");
        
        timeoutRunnable = () -> {
            if (!isPlaying) {
                Log.w(TAG, "Timeout triggered after " + (finalAdaptiveTimeout / 1000) + "s for server: " + serverName);
                onServerLoadFailed();
            }
        };
        timeoutHandler.postDelayed(timeoutRunnable, adaptiveTimeout);
    }
    public void cancelTimeout() { if (timeoutRunnable != null) { timeoutHandler.removeCallbacks(timeoutRunnable); timeoutRunnable = null; } }

    @Override public void onServerClick(Server server, int position) {
        cancelTimeout(); serverAdapter.setSelected(position); exoPlayerPosition = 0; wasExoPlayerPlaying = false;
        attemptedAutoServerIndexes.clear();
        if (webViewPlayer != null) webViewPlayer.evaluateJavascript("try{window.confirm=function(){return true;};}catch(e){}", null);
        playServer(position);
    }

    private void openInBrowser() {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(animeItem.getDetailUrl()))); }
        catch (Exception e) { Toast.makeText(this, "No se pudo abrir el navegador", Toast.LENGTH_SHORT).show(); }
    }

    private void toggleFullscreen() {
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            isFullscreenMode = true;
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            applyFullscreenLayout();
        } else {
            isFullscreenMode = false;
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            toolbar.setVisibility(View.VISIBLE); scrollContent.setVisibility(View.VISIBLE);
            playerContainer.getLayoutParams().height = dpToPx(220); playerContainer.requestLayout();
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
        }
    }

    private void applyFullscreenLayout() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        toolbar.setVisibility(View.GONE); scrollContent.setVisibility(View.GONE);
        playerContainer.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT; playerContainer.requestLayout();
        if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
    }

    private int dpToPx(int dp) { return (int)(dp * getResources().getDisplayMetrics().density); }

    private void saveWebViewProgress() {
        if (webViewPlayer == null || animeItem == null) return;
        webViewPlayer.evaluateJavascript("(function(){var v=document.querySelector('video');return v?v.currentTime:0;})();",
                value -> { try { if (value != null && !value.equals("null")) { float t = Float.parseFloat(value.replace("\"","")); if (t > 0) getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putFloat(animeItem.getDetailUrl(), t).apply(); } } catch (Exception ignored) {} });
    }

    @Override protected void onPause() {
        stopTimeUpdater(); progressSaveHandler.removeCallbacks(progressSaver); super.onPause();
        if (exoPlayer != null) { exoPlayerPosition = exoPlayer.getCurrentPosition(); wasExoPlayerPlaying = exoPlayer.isPlaying(); exoPlayer.pause(); }
        saveWebViewProgress();
        if (webViewPlayer != null) { webViewPlayer.onPause(); webViewPlayer.pauseTimers(); }
    }

    @Override protected void onResume() {
        super.onResume();
        if (exoPlayer != null) { if (exoPlayerPosition > 0) exoPlayer.seekTo(exoPlayerPosition); exoPlayer.play(); startTimeUpdater(); }
        if (webViewPlayer != null) {
            webViewPlayer.onResume(); webViewPlayer.resumeTimers();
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

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong("exoPlayerPosition", exoPlayerPosition); outState.putBoolean("wasExoPlayerPlaying", wasExoPlayerPlaying);
        outState.putInt("currentServerIndex", currentServerIndex); if (animeItem != null) outState.putSerializable("animeItem", animeItem);
    }

    @Override protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        if (savedInstanceState != null) {
            exoPlayerPosition = savedInstanceState.getLong("exoPlayerPosition", 0);
            wasExoPlayerPlaying = savedInstanceState.getBoolean("wasExoPlayerPlaying", false);
            currentServerIndex = savedInstanceState.getInt("currentServerIndex", -1);
            AnimeItem saved = (AnimeItem) savedInstanceState.getSerializable("animeItem");
            if (saved != null && animeItem == null) animeItem = saved;
        }
    }

    @Override public void onBackPressed() {
        if (customView != null) {
            if (customViewCallback != null) customViewCallback.onCustomViewHidden();
            ((FrameLayout) getWindow().getDecorView()).removeView(customView);
            customView = null; customViewCallback = null;
            webViewPlayer.setVisibility(View.VISIBLE); toolbar.setVisibility(View.VISIBLE); scrollContent.setVisibility(View.VISIBLE);
            return;
        }
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) { toggleFullscreen(); return; }
        if (webViewPlayer != null && webViewPlayer.canGoBack()) { webViewPlayer.goBack(); return; }
        super.onBackPressed();
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) { playerContainer.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT; playerContainer.requestLayout(); }
        if (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) isFullscreenMode = false;
    }

    @Override protected void onDestroy() {
        stopTimeUpdater(); progressSaveHandler.removeCallbacks(progressSaver);
        webViewEndHandler.removeCallbacksAndMessages(null); nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
        cancelTimeout();
        if (webViewPlayer != null) { ViewGroup p = (ViewGroup) webViewPlayer.getParent(); if (p != null) p.removeView(webViewPlayer); webViewPlayer.stopLoading(); webViewPlayer.destroy(); }
        if (exoPlayer != null) exoPlayer.release();
        executor.shutdown();
        super.onDestroy();
    }

    // ==================== MÉTODOS PÚBLICOS PARA EpisodeNavigator Y WebPlayerController ====================

    /** Para EpisodeNavigator — acceso al botón siguiente */
    public MaterialButton getBtnNextEpisode() { return btnNextEpisode; }

    /** Para WebPlayerController — acceso al botón play/pause */
    public ImageButton getBtnPlayPause() { return btnPlayPause; }

    /** Para WebPlayerController — inicia el timeout de servidor */
    public void startTimeoutTimer() { startTimeout(); }

    /** Para WebPlayerController — restauración de progreso (manejada en onResume/onPageFinished) */
    public void restoreVideoProgress() { /* manejado en onResume y onPageFinished */ }

    /** Para EpisodeNavigator — recarga la actividad con un nuevo episodio */
    public void reloadForNewEpisode(AnimeItem newItem) {
        animeItem = newItem;
        parseEpisodeUrl();
        navigateToEpisode(currentEpisodeNumber);
    }

    /** Para WebPlayerController — entra en fullscreen de WebView */
    public void enterWebViewFullscreen(View view,
            android.webkit.WebChromeClient.CustomViewCallback callback) {
        if (customView != null) { callback.onCustomViewHidden(); return; }
        customView = view; customViewCallback = callback;
        toolbar.setVisibility(View.GONE); scrollContent.setVisibility(View.GONE);
        FrameLayout dv = (FrameLayout) getWindow().getDecorView();
        dv.addView(customView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        webViewPlayer.setVisibility(View.GONE);
    }

    /** Para WebPlayerController — sale del fullscreen de WebView */
    public void exitWebViewFullscreen() {
        if (customView == null) return;
        toolbar.setVisibility(View.VISIBLE); scrollContent.setVisibility(View.VISIBLE);
        ((FrameLayout) getWindow().getDecorView()).removeView(customView);
        customView = null;
        if (customViewCallback != null) { customViewCallback.onCustomViewHidden(); customViewCallback = null; }
        webViewPlayer.setVisibility(View.VISIBLE);
    }

    /** Para WebPlayerController — notifica éxito al cargar servidor (public) */
    public void onServerLoadSuccess() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return;
        isPlaying = true;
        if (animeItem != null) WatchedManager.markWatched(this, animeItem.getDetailUrl());
        loadingOverlay.setVisibility(View.GONE); btnFullscreen.setVisibility(View.VISIBLE);
        serverAdapter.setActive(currentServerIndex);
        tvCurrentServer.setText(String.format(getString(R.string.playing_server), serverList.get(currentServerIndex).getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.success)); tvCurrentServer.setVisibility(View.VISIBLE);
        if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
        showControlsTemporarily();
    }

    /** Para WebPlayerController — notifica fallo al cargar servidor (public) */
    public void onServerLoadFailed() {
        if (currentServerIndex < 0 || isPlaying) return;
        cancelTimeout(); serverAdapter.setError(currentServerIndex);
        Toast.makeText(this, String.format(getString(R.string.server_failed), serverList.get(currentServerIndex).getNombre()), Toast.LENGTH_SHORT).show();
        tryNextServer();
    }

    /** Para WebPlayerController — inicia el detector de fin de video en WebView (public) */
    public void startWebViewEndDetector() {
        final Runnable[] checker = {null};
        checker[0] = () -> {
            if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE
                    || autoNextTriggered || !isPlaying) return;
            webViewPlayer.evaluateJavascript(
                    "(function(){var v=document.querySelector('video');" +
                    "if(!v)return 'none,0';if(v.ended)return 'ended,0';" +
                    "if(!v.duration||isNaN(v.duration))return 'playing,0';" +
                    "var r=v.duration-v.currentTime;" +
                    "if(r<=2)return 'ending,'+Math.floor(r);" +
                    "if(r<=100)return 'near,'+Math.floor(r);" +
                    "return 'playing,'+Math.floor(r);})();",
                    result -> {
                        if (result == null || autoNextTriggered) return;
                        String clean = result.replace("\"", "");
                        String[] parts = clean.split(",");
                        String state = parts[0];
                        int remaining = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
                        if ((state.equals("ended") || state.equals("ending")) && !autoNextTriggered) {
                            autoNextTriggered = true;
                            mainHandler.post(() -> { hideNextEpisodeOverlay(); checkAndNavigateNext(true); });
                        } else if (state.equals("near") && !nextEpisodeOverlayShown) {
                            mainHandler.post(() -> showNextEpisodeOverlay(remaining));
                        } else if (state.equals("near") && nextEpisodeOverlayShown) {
                            mainHandler.post(() -> updateNextEpisodeCountdown(remaining));
                        } else if (state.equals("playing") && nextEpisodeOverlayShown) {
                            mainHandler.post(() -> hideNextEpisodeOverlay());
                        }
                        if (!autoNextTriggered) webViewEndHandler.postDelayed(checker[0], 1000);
                    });
        };
        webViewEndHandler.postDelayed(checker[0], 10000);
    }
}