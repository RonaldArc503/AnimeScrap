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

import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import com.example.anime.network.TrustAllOkHttpClient;
import okhttp3.OkHttpClient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
    private static final String PREF_KEY_PROGRESS_MS_PREFIX = "progress_ms_";
    private static final String PREF_KEY_PROGRESS_SEC_PREFIX = "progress_sec_";
    private static final String PREF_KEY_SUCCESS_SERVER_URL_PREFIX = "success_server_url_";
    private static final String PREF_KEY_SUCCESS_SERVER_NAME_PREFIX = "success_server_name_";
    private static final String TAG = "EpisodeDetail";
    private static final long PLAYBACK_REVEAL_DELAY_MS = 550L;
    private static final long SERVER_PRELOAD_DELAY_MS = 500L;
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
    private static final List<String> LATINO_SERVER_FALLBACK_ORDER = Arrays.asList("alpha", "moon", "your", "descargar", "tera");
    private static final long EPISODE_CACHE_TTL_MS = 6 * 60 * 1000L;
    private static final int EPISODE_CACHE_MAX_ENTRIES = 40;
    private static final Map<String, CachedEpisodeData> EPISODE_DATA_CACHE = new LinkedHashMap<String, CachedEpisodeData>(
            EPISODE_CACHE_MAX_ENTRIES + 1, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CachedEpisodeData> eldest) {
            return size() > EPISODE_CACHE_MAX_ENTRIES;
        }
    };

    private static class CachedEpisodeData {
        final JKAnimeScraper.EpisodeData data;
        final long savedAtMs;

        CachedEpisodeData(JKAnimeScraper.EpisodeData data, long savedAtMs) {
            this.data = data;
            this.savedAtMs = savedAtMs;
        }
    }

    private static final long SERVER_TIMEOUT_BASE_MS = 5000;
    private static final long SERVER_TIMEOUT_SLOW_SERVERS_MS = 5000;
    private static final long SERVER_TIMEOUT_INCREMENT_MS = 500;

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
    private ImageButton btnPlayerPrevEpisode;
    private ImageButton btnPlayerNextEpisode;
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
            saveCurrentProgressSnapshot();
            progressSaveHandler.postDelayed(this, 1000);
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
    private final Runnable revealPlaybackRunnable = () -> {
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.GONE);
        if (btnFullscreen != null) btnFullscreen.setVisibility(View.VISIBLE);
    };

    private int serverRetryCount = 0;

    private long exoPlayerPosition = 0;
    private boolean wasExoPlayerPlaying = false;

    private GestureDetector gestureDetector;
    private boolean isFullscreenMode = false;
    private boolean autoEnterFullscreenPending = true;

    private boolean autoNextTriggered = false;
    private boolean nextEpisodeOverlayShown = false;
    private boolean autoplayGestureSent = false;
    private int autoplayKickCount = 0;
    private long lastAutoplayKickAtMs = 0L;
    private long lastWebPlaybackProgressAt = 0L;
    private float lastKnownWebCurrentTimeSec = 0f;
    private long currentServerStartedAtMs = 0L;
    private String currentPlaybackHost = "";
    private Handler webViewEndHandler = new Handler(Looper.getMainLooper());
    private Handler webViewProgressHandler = new Handler(Looper.getMainLooper());
    private Handler nextEpisodeCountdownHandler = new Handler(Looper.getMainLooper());
    private Handler webPlaybackProbeHandler = new Handler(Looper.getMainLooper());
    private Runnable webPlaybackProbeRunnable;

    // Netflix-style overlay views
    private LinearLayout layoutNextEpisodeOverlay;
    private TextView tvNextEpisodeLabel;
    private TextView tvNextEpisodeCountdown;

    // FIX BUG 1: dominios JKAnime ampliados para no bloquear sub-requests internos
    private static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",
            // Sub-dominios JKAnime que cargan scripts/recursos del player
            "cdn.jkanime.net", "static.jkanime.net", "img.jkanime.net",
            "playmudos.com",
            "latinoyt.com", "burstcloud.co", "burstcloud.net",
            "sfastwish.com", "streamwish.com", "wishembed.com", "strwish.com",
            "strwishs.com", "wishfast.top", "embedwish.com", "awish.pro",
            "dwish.pro", "flaswish.com", "hlswish.com",
            "voe.sx", "voe.to", "voe.la", "voe.pm", "voe.de",
            "vidhide.com", "vidhidepro.com", "vidhideplus.com",
            "filemoon.sx", "filemoon.to", "filemoon.in", "filemoon.link", "moonplayer.com",
            "f75s.com", "f75.xyz",
            "mixdrop.co", "mixdrop.to", "mixdrop.sx", "mixdrop.club", "mixdroop.co", "mixdrp.co",
            "mp4upload.com",
            "streamtape.com", "strtape.cloud", "stape.fun", "strtpe.link", "tapecontent.net", "tapewithadblock.org",
            "doodstream.com", "dood.watch", "dood.to", "dood.so", "dood.la", "dood.cx", "dood.sh", "dood.pm", "dood.wf", "ds2play.com", "doods.pro", "dooood.com",
            "mega.nz", "mega.co.nz", "mega.io", "ok.ru",
            "vidguard.to", "vgfplay.com", "v6embed.xyz",
            "yourupload.com", "sendvid.com", "uqload.co", "uqload.to", "wolfstream.tv", "upstream.to",
            "fembed.com", "femax20.com", "feurl.com",
            "jwpcdn.com", "jwplatform.com", "p.jwpcdn.com",
            "cdn.plyr.io",
            "googleapis.com", "gstatic.com", "cloudflare.com",
            "cdnjs.cloudflare.com",
            "cdn.jsdelivr.net",
            "unpkg.com"
    ));

    private static final Set<String> BLOCKED_AD_DOMAINS = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "adservice.google.com", "pagead2.googlesyndication.com",
            "popads.net", "popcash.net", "propellerads.com",
            "adsterra.com", "exoclick.com", "juicyads.com",
            "clickadu.com", "onclkds.com", "adcash.com",
            "shorte.st", "linkvertise.com", "adf.ly",
            "ddos-guard.io", "antibot.net", "fpjs.io",
            "datadome.co", "perimeterx.net"
    ));

    // FIX BUG 2: helper para detectar si la URL actual pertenece a un player JKAnime nativo
    // (Desu, Magi, JKLatino, JKAnime Player) — estos necesitan sus propios controles intactos
    private boolean isJKAnimeNativePlayer() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        try {
            Server s = serverList.get(currentServerIndex);
            String name = s.getNombre() == null ? "" : s.getNombre().toLowerCase();
            String url = s.getEmbedUrl() == null ? "" : s.getEmbedUrl().toLowerCase();
            return name.contains("desu") || name.contains("magi") || name.contains("jklatino")
                    || name.contains("jkanime player") || name.contains("jkplayer")
                    || url.contains("jkdesu.com") || url.contains("jkdesa.com")
                    || url.contains("jkplayers.com") || url.contains("playmudos.com");
        } catch (Exception e) {
            return false;
        }
    }

    // FIX BUG 2: helper para detectar si la URL actual es de jkanime.net directamente
    private boolean isJKAnimeDirectUrl(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return lower.contains("jkanime.net") || lower.contains("jkdesu.com")
                || lower.contains("jkdesa.com") || lower.contains("jkplayers.com")
                || lower.contains("playmudos.com");
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        isFullscreenMode = true;
        autoEnterFullscreenPending = false;
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);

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
            enterFullscreenOnEpisodeOpen();
            displayAnimeInfo();
            loadEpisodeData();
        } else {
            Toast.makeText(this, "Error: No se recibieron datos del anime", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void enterFullscreenOnEpisodeOpen() {
        isFullscreenMode = true;
        applyFullscreenLayout();
        applyWebViewFullscreenStyles(true);
        updateFullscreenButtonIcon();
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
        tvServersLabel = findViewById(R.id.tvServersLabel);
        tvLatinoBadgeEpisode = findViewById(R.id.tvLatinoBadgeEpisode);
        progressBar = findViewById(R.id.progressBar);
        rvServers = findViewById(R.id.rvServers);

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
        btnPlayerPrevEpisode = findViewById(R.id.btnPlayerPrevEpisode);
        btnPlayerNextEpisode = findViewById(R.id.btnPlayerNextEpisode);
        if (btnPlayerBack != null) btnPlayerBack.setOnClickListener(v -> persistProgressAndFinish());
        if (btnPlayerPrevEpisode != null) {
            btnPlayerPrevEpisode.setOnClickListener(v -> {
                if (currentEpisodeNumber > 1) navigateToEpisode(currentEpisodeNumber - 1);
            });
        }
        if (btnPlayerNextEpisode != null) {
            btnPlayerNextEpisode.setOnClickListener(v -> checkAndNavigateNext(false));
        }
        btnSkipOpening = findViewById(R.id.btnSkipOpening);
        btnRewind = findViewById(R.id.btnRewind);
        btnForward = findViewById(R.id.btnForward);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvTotalTime = findViewById(R.id.tvTotalTime);
        seekBar = findViewById(R.id.seekBar);

        loadingOverlay.setVisibility(View.GONE);

        updateFullscreenButtonIcon();

        if (btnExpandPlayer != null) btnExpandPlayer.setOnClickListener(v -> toggleFullscreen());
        if (btnFullscreen != null) btnFullscreen.setOnClickListener(v -> toggleFullscreen());
        if (btnDownload != null) btnDownload.setOnClickListener(v -> openInBrowser());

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
        intent.putExtra("animeItem", animeItem);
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
            if (btnPlayerPrevEpisode != null) { btnPlayerPrevEpisode.setEnabled(false); btnPlayerPrevEpisode.setAlpha(0.4f); }
            if (btnPlayerNextEpisode != null) { btnPlayerNextEpisode.setEnabled(false); btnPlayerNextEpisode.setAlpha(0.4f); }
            return;
        }
        if (btnPrevEpisode != null) {
            boolean hasPrev = currentEpisodeNumber > 1;
            btnPrevEpisode.setEnabled(hasPrev);
            btnPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
            btnPrevEpisode.setOnClickListener(v -> { if (hasPrev) navigateToEpisode(currentEpisodeNumber - 1); });
            if (btnPlayerPrevEpisode != null) {
                btnPlayerPrevEpisode.setEnabled(hasPrev);
                btnPlayerPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
            }
        }
        if (btnNextEpisode != null) {
            btnNextEpisode.setEnabled(true);
            btnNextEpisode.setAlpha(1.0f);
            btnNextEpisode.setText("Siguiente ▶");
            btnNextEpisode.setOnClickListener(v -> checkAndNavigateNext(false));
        }
        if (btnPlayerNextEpisode != null) {
            btnPlayerNextEpisode.setEnabled(true);
            btnPlayerNextEpisode.setAlpha(1.0f);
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
        if (!isAutomatic && btnPlayerNextEpisode != null) {
            btnPlayerNextEpisode.setEnabled(false);
            btnPlayerNextEpisode.setAlpha(0.4f);
        }
        executor.execute(() -> {
            boolean exists = episodeExists(nextUrl);
            mainHandler.post(() -> {
                if (exists) {
                    if (!isAutomatic && btnNextEpisode != null) {
                        btnNextEpisode.setEnabled(true);
                        btnNextEpisode.setText("Siguiente ▶");
                    }
                    if (!isAutomatic && btnPlayerNextEpisode != null) {
                        btnPlayerNextEpisode.setEnabled(true);
                        btnPlayerNextEpisode.setAlpha(1.0f);
                    }
                    navigateToEpisode(nextEp);
                } else {
                    if (btnNextEpisode != null) {
                        btnNextEpisode.setEnabled(false);
                        btnNextEpisode.setAlpha(0.4f);
                        btnNextEpisode.setText("Siguiente ▶");
                    }
                    if (btnPlayerNextEpisode != null) {
                        btnPlayerNextEpisode.setEnabled(false);
                        btnPlayerNextEpisode.setAlpha(0.4f);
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
                webViewProgressHandler.postDelayed(progressChecker[0], 1000);
                return;
            }
            try {
                if (webViewPlayer == null || webViewPlayer.getHandler() == null) {
                    webViewProgressHandler.removeCallbacksAndMessages(null);
                    return;
                }
                webViewPlayer.evaluateJavascript(
                        "(function(){var v=document.querySelector('video');" +
                                "if(!v)return '0,0,1';" +
                                "var d=(v.duration&&isFinite(v.duration))?v.duration:0;" +
                                "return v.currentTime+','+d+','+(v.paused?1:0);})();",
                        result -> {
                            if (webViewPlayer == null) return;
                            if (result != null && !result.equals("null") && !result.isEmpty()) {
                                try {
                                    String clean = result.replace("\"", "");
                                    String[] parts = clean.split(",");
                                    if (parts.length >= 2) {
                                        float current = Float.parseFloat(parts[0]);
                                        float duration = Float.parseFloat(parts[1]);
                                        boolean paused = parts.length >= 3 && "1".equals(parts[2]);
                                        runOnUiThread(() -> setPlayPauseIcon(!paused));
                                        if (duration > 0 && current >= 0) {
                                            if (current > lastKnownWebCurrentTimeSec + 0.1f) {
                                                lastKnownWebCurrentTimeSec = current;
                                                lastWebPlaybackProgressAt = System.currentTimeMillis();
                                            }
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
                            webViewProgressHandler.postDelayed(progressChecker[0], 1000);
                        });
            } catch (Throwable t) {
                Log.w(TAG, "WebView progress monitor stopped (destroyed WebView): " + t.getMessage());
                webViewProgressHandler.removeCallbacksAndMessages(null);
            }
        };
        webViewProgressHandler.postDelayed(progressChecker[0], 1200);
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
                runOnUiThread(() -> {
                    if (!isLatinoYTSource()) {
                        onServerLoadFailed();
                    } else {
                        fallbackToWebView();
                    }
                });
            }
            @Override
            public void onIsPlayingChanged(boolean isPlayingNow) {
                runOnUiThread(() -> {
                    setPlayPauseIcon(isPlayingNow);
                    updateTimeDisplay();
                });
            }
        });
    }

    private void setPlayPauseIcon(boolean isPlayingNow) {
        if (btnPlayPause == null) return;
        btnPlayPause.setImageResource(isPlayingNow
                ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play);
    }

    private void syncPlayPauseIconFromCurrentPlayer() {
        if (exoPlayer != null) {
            setPlayPauseIcon(exoPlayer.isPlaying());
            return;
        }
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.evaluateJavascript(
                    "(function(){try{var v=document.querySelector('video');if(!v)return '0';return v.paused?'0':'1';}catch(e){return '0';}})();",
                    value -> {
                        try {
                            boolean playing = value != null && value.replace("\"", "").trim().equals("1");
                            runOnUiThread(() -> setPlayPauseIcon(playing));
                        } catch (Exception ignored) {}
                    });
        }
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
        saveCurrentProgressSnapshot();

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
        autoEnterFullscreenPending = true;

        if (exoPlayer != null) { exoPlayer.release(); exoPlayer = null; }
        if (webViewPlayer != null) { webViewPlayer.loadUrl("about:blank"); webViewPlayer.setInitialScale(0); }
        serverList.clear();
        serverAdapter.notifyDataSetChanged();

        animeItem = newItem;
        HomeFragment.saveToHistory(this, animeItem);
        parseEpisodeUrl();
        displayAnimeInfo();
        loadEpisodeData();

        if (wasFullscreen) {
            isFullscreenMode = true;
            applyFullscreenLayout();
            applyWebViewFullscreenStyles(true);
            updateFullscreenButtonIcon();
            scheduleFullscreenReapply();
        }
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
                    if (btnPlayerPrevEpisode != null) btnPlayerPrevEpisode.setVisibility(View.GONE);
                    if (btnPlayerNextEpisode != null) btnPlayerNextEpisode.setVisibility(View.GONE);
                    controlsVisible = false;
                });
            };

            customControlsContainer.setVisibility(View.GONE);
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
            if (btnPlayerPrevEpisode != null) btnPlayerPrevEpisode.setVisibility(View.GONE);
            if (btnPlayerNextEpisode != null) btnPlayerNextEpisode.setVisibility(View.GONE);
            controlsVisible = false;
        }
    }

    private void setupGestureDetector() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                float x = e.getX(); int width = playerContainer.getWidth();
                if (x < width / 3f) { seekBy(-10000); showControlsTemporarily(); }
                else if (x > 2 * width / 3f) { seekBy(10000); showControlsTemporarily(); }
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
            if (exoPlayer.isPlaying()) { exoPlayer.pause(); setPlayPauseIcon(false); }
            else { exoPlayer.play(); setPlayPauseIcon(true); }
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
            if (btnPlayerPrevEpisode != null) btnPlayerPrevEpisode.setVisibility(View.GONE);
            if (btnPlayerNextEpisode != null) btnPlayerNextEpisode.setVisibility(View.GONE);
            controlsVisible = false;
        } else {
            customControlsContainer.setVisibility(View.VISIBLE);
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(isLandscape ? View.VISIBLE : View.GONE);
            if (btnPlayerPrevEpisode != null) btnPlayerPrevEpisode.setVisibility(isLandscape ? View.VISIBLE : View.GONE);
            if (btnPlayerNextEpisode != null) btnPlayerNextEpisode.setVisibility(isLandscape ? View.VISIBLE : View.GONE);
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
            if (btnPlayerPrevEpisode != null) btnPlayerPrevEpisode.setVisibility(isLandscape ? View.VISIBLE : View.GONE);
            if (btnPlayerNextEpisode != null) btnPlayerNextEpisode.setVisibility(isLandscape ? View.VISIBLE : View.GONE);
            controlsVisible = true; updateTimeDisplay();
            controlsHandler.removeCallbacks(hideControlsRunnable);
            controlsHandler.postDelayed(hideControlsRunnable, 3000);
        });
    }

    private void hidePlayerControlsImmediate() {
        if (customControlsContainer == null) return;
        runOnUiThread(() -> {
            controlsHandler.removeCallbacks(hideControlsRunnable);
            customControlsContainer.setVisibility(View.GONE);
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
            if (btnPlayerPrevEpisode != null) btnPlayerPrevEpisode.setVisibility(View.GONE);
            if (btnPlayerNextEpisode != null) btnPlayerNextEpisode.setVisibility(View.GONE);
            controlsVisible = false;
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
                runOnUiThread(() -> setPlayPauseIcon(playing));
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
                injectAggressiveAdBlock(view, url);
                super.onPageStarted(view, url, favicon);
            }
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                // FIX BUG 2: solo inyectar killMessages si NO es un player nativo de JKAnime
                if (!isJKAnimeDirectUrl(url)) {
                    injectJavaScriptToKillMessages(view);
                } else {
                    // Para JKAnime solo bloqueamos popups, no tocamos el player
                    injectJKAnimePopupBlockOnly(view);
                }
                injectAggressiveAdBlock(view, url);
                injectByseEmbedMode(view);
                view.evaluateJavascript(
                        "(function(){try{" +
                                "window.open=function(){return null;};" +
                                "document.addEventListener('click',function(e){" +
                                "  var a=e.target&&e.target.closest?e.target.closest('a'):null;" +
                                "  if(!a) return;" +
                                "  var h=(a.getAttribute('href')||'').toLowerCase();" +
                                "  if(!h) return;" +
                                "  if(h.startsWith('javascript:')||h.includes('ad')||h.includes('popup')||h.includes('click')||h.includes('track')||h.includes('redirect')){" +
                                "    e.preventDefault();e.stopPropagation();" +
                                "  }" +
                                "},true);" +
                                "}catch(e){}})();",
                        null);
                if (animeItem != null) {
                    long savedMs = getSavedProgressMs();
                    double savedTime = savedMs / 1000.0;
                    view.postDelayed(() -> {
                        if (savedMs > 0) {
                            view.evaluateJavascript("try{var v=document.querySelector('video');if(v){v.currentTime=" + savedTime + ";var p=v.play();if(p&&p.catch){p.catch(function(){});}}}catch(e){}", null);
                        } else {
                            view.evaluateJavascript("try{document.querySelectorAll('video').forEach(function(v){var p=v.play();if(p&&p.catch){p.catch(function(){});}});}catch(e){}", null);
                        }
                    }, 1500);
                }
                pageLoadedSuccessfully = true;
                forceWebAutoplayLoop(view);
                ensureWebPlaybackStarts(view);
                if (isFullscreenMode) {
                    scheduleFullscreenReapply();
                }
            }
            @Override public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                    if (isCurrentServerMoonLike()) {
                        Log.w(TAG, "Ignored onReceivedError for Moon/FileMoon main URL: code=" + errorCode + ", desc=" + description + ", url=" + failingUrl);
                        return;
                    }
                    onServerLoadFailed();
                }
            }

            // FIX BUG 1: shouldOverrideUrlLoading — nunca bloquear navegación en servidores no-Moon
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith("blob:") || url.startsWith("data:")) return false;
                if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts")) return false;
                String host = request.getUrl().getHost();
                if (host == null) return true;

                // FIX BUG 1: para servidores no-Moon (JKAnime, Desu, Magi, etc.)
                // NUNCA bloquear navegación — sus players hacen redirects internos necesarios
                if (!isCurrentServerMoonLike()) {
                    if (isAdDomain(host)) return true; // solo bloquear dominios de ads conocidos
                    return false; // permitir todo lo demás
                }

                // Lockdown para Moon/FileMoon — lógica original
                if (!currentPlaybackHost.isEmpty() && !host.equalsIgnoreCase(currentPlaybackHost)) {
                    String h = host.toLowerCase();
                    if (h.contains("filemoon") || h.contains("moonplayer") || h.contains("f75s.com")) {
                        return false;
                    }
                    Log.d(TAG, "Navigation blocked (Moon host mismatch): " + host + " != " + currentPlaybackHost + " -> " + url);
                    return true;
                }

                if (isAdDomain(host)) return true;
                return !isDomainAllowed(host);
            }

            @Nullable @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                String lower = url.toLowerCase();
                String host = request.getUrl().getHost();
                boolean fileMoonLike = isFileMoonLikeHost(host);

                if (lower.startsWith("blob:") || lower.startsWith("data:")) {
                    return super.shouldInterceptRequest(view, request);
                }
                if (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".ts") ||
                        lower.contains("/hls") || lower.contains("/video")) {
                    return super.shouldInterceptRequest(view, request);
                }
                if (lower.contains("f75s.com/player") || lower.contains("provider.hlsjs") || lower.contains("jw8_26")) {
                    return super.shouldInterceptRequest(view, request);
                }
                if (host != null && isAdDomain(host)) {
                    if (fileMoonLike) {
                        String h = host.toLowerCase();
                        if (h.contains("datadome") || h.contains("perimeterx") || h.contains("fpjs") || h.contains("fingerprint")) {
                            return super.shouldInterceptRequest(view, request);
                        }
                    }
                    return new WebResourceResponse("text/plain", "UTF-8",
                            new java.io.ByteArrayInputStream("".getBytes()));
                }

                // FIX BUG 1: para servidores no-Moon, no bloquear recursos por keywords genéricas
                if (!isCurrentServerMoonLike() && !fileMoonLike) {
                    // Solo bloquear dominios de ads explícitos, nada más
                    return super.shouldInterceptRequest(view, request);
                }

                if (lower.contains("popunder") || lower.contains("popup") || lower.contains("adservice") ||
                        lower.contains("doubleclick") || lower.contains("googlesyndication") ||
                        lower.contains("googleadservices") || lower.contains("adsterra") ||
                        lower.contains("clickadu") || lower.contains("popads") ||
                        lower.contains("popcash") ||
                        lower.contains("redirect") || lower.contains("banner") ||
                        lower.contains("prebid") || lower.contains("vast") ||
                        lower.contains("fingerprint") || lower.contains("datadome") || lower.contains("perimeterx")) {
                    if (fileMoonLike) {
                        boolean hardAd = lower.contains("popunder") || lower.contains("popup") ||
                                lower.contains("doubleclick") || lower.contains("googlesyndication") ||
                                lower.contains("googleadservices") || lower.contains("adsterra") ||
                                lower.contains("clickadu") || lower.contains("popads") ||
                                lower.contains("popcash") || lower.contains("prebid") || lower.contains("vast");
                        if (!hardAd) {
                            return super.shouldInterceptRequest(view, request);
                        }
                    }
                    return new WebResourceResponse("application/javascript", "UTF-8",
                            new java.io.ByteArrayInputStream("/* blocked */".getBytes()));
                }
                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    private boolean isFileMoonLikeHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase();
        return h.contains("filemoon") || h.contains("moonplayer") || h.contains("f75s.com");
    }

    // FIX BUG 2: inyección mínima y segura para páginas JKAnime nativas
    // Solo bloquea popups/ads sin tocar los controles del player
    private void injectJKAnimePopupBlockOnly(WebView view) {
        if (view == null) return;
        String js = "(function(){try{" +
                "window.open=function(){return null;};" +
                "window.confirm=function(){return true;};" +
                "window.alert=function(){};" +
                "window.prompt=function(){return '';};" +
                // Bloquear popups por click en ads
                "document.addEventListener('click',function(e){" +
                "  var t=e.target;" +
                "  if(!t) return;" +
                "  var a=t.closest?t.closest('a'):null;" +
                "  if(a){" +
                "    var h=(a.getAttribute('href')||'').toLowerCase();" +
                "    if(h.includes('casino')||h.includes('bet')||h.includes('click')||h.includes('track')||h.includes('popads')){" +
                "      e.preventDefault();e.stopPropagation();return;" +
                "    }" +
                "  }" +
                "},true);" +
                // Asegurar autoplay en videos del player nativo
                "setTimeout(function(){" +
                "  try{" +
                "    document.querySelectorAll('video').forEach(function(v){" +
                "      v.removeAttribute('controls');" + // quitar controles nativos del browser
                "      try{var p=v.play();if(p&&p.catch){p.catch(function(){});}}catch(e){}" +
                "    });" +
                "  }catch(e){}" +
                "},800);" +
                "setTimeout(function(){" +
                "  try{" +
                "    document.querySelectorAll('video').forEach(function(v){" +
                "      try{var p=v.play();if(p&&p.catch){p.catch(function(){});}}catch(e){}" +
                "    });" +
                "  }catch(e){}" +
                "},2000);" +
                "}catch(e){}})();";
        view.evaluateJavascript(js, null);
        view.postDelayed(() -> {
            if (webViewPlayer != null && webViewPlayer == view) {
                view.evaluateJavascript(js, null);
            }
        }, 1500);
    }

    private void injectAggressiveAdBlock(WebView view, String pageUrl) {
        if (view == null) return;
        String lowerUrl = pageUrl == null ? "" : pageUrl.toLowerCase();
        boolean fileMoonLike = lowerUrl.contains("filemoon") || lowerUrl.contains("moonplayer") || lowerUrl.contains("f75s.com");

        // FIX BUG 2: para JKAnime nativo no inyectar ad-block agresivo
        // que pudiera interferir con scripts del player
        boolean isJKNative = isJKAnimeDirectUrl(lowerUrl);
        if (isJKNative) return;

        String badKeywords = fileMoonLike
                ? "['doubleclick','googlesyndication','googleadservices','adservice','adsterra','popads','popcash','clickadu','onclk','popunder','casino','bet','slot']"
                : "['doubleclick','googlesyndication','googleadservices','adservice','adsterra','popads','popcash','clickadu','onclk','popunder','banner','redirect','track','casino','bet','slot']";

        String js = "(function(){try{" +
                "var bad=" + badKeywords + ";" +
                "function isBad(u){if(!u)return false;u=(u+'').toLowerCase();for(var i=0;i<bad.length;i++){if(u.indexOf(bad[i])>=0)return true;}return false;}" +
                "window.open=function(){return null;};" +
                "try{Object.defineProperty(window,'open',{value:function(){return null;},writable:false});}catch(e){}" +
                "document.querySelectorAll('a[target=\\\"_blank\\\"]').forEach(function(a){a.removeAttribute('target');});" +
                "function stopEvt(e){" +
                " var t=e.target;" +
                " var a=t&&t.closest?t.closest('a,button,[onclick],[data-href],[data-url]'):null;" +
                " var href='';var oc='';" +
                " if(a){href=(a.getAttribute('href')||a.getAttribute('data-href')||a.getAttribute('data-url')||'');oc=(a.getAttribute('onclick')||'');}" +
                " var cls=((a&&a.className)||'')+'';" +
                " if(isBad(href)||isBad(oc)||isBad(cls)){e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();return false;}" +
                "}" +
                "document.addEventListener('click',stopEvt,true);" +
                "document.addEventListener('touchstart',stopEvt,true);" +
                "document.addEventListener('mousedown',stopEvt,true);" +
                "var sel='iframe[src*=\\\"ad\\\"],iframe[src*=\\\"doubleclick\\\"],iframe[src*=\\\"googlesyndication\\\"],'+" +
                "'[class*=\\\"popup\\\"],[class*=\\\"overlay\\\"],[class*=\\\"banner\\\"],[class*=\\\"ads\\\"],'+" +
                "'[id*=\\\"popup\\\"],[id*=\\\"overlay\\\"],[id*=\\\"banner\\\"],[id*=\\\"ad\\\"]';" +
                "function kill(){" +
                "  try{document.querySelectorAll(sel).forEach(function(el){if(el&&(!el.querySelector||(!el.querySelector('video')&&!el.querySelector('iframe[src*=\\\"f75s\\\"]')))){el.remove();}});}catch(e){}" +
                "  try{document.querySelectorAll('a').forEach(function(a){var h=(a.getAttribute('href')||'');if(isBad(h)){a.removeAttribute('href');a.style.pointerEvents='none';}});}catch(e){}" +
                "}" +
                "kill();" +
                "if(!window.__adblkIv){var __adblkCnt=0;window.__adblkIv=setInterval(function(){kill();__adblkCnt++;if(__adblkCnt>=18){clearInterval(window.__adblkIv);window.__adblkIv=null;}},1200);}" +
                "if(!window.__adblkObs){window.__adblkObs=new MutationObserver(function(){kill();});window.__adblkObs.observe(document.documentElement,{subtree:true,childList:true,attributes:true,attributeFilter:['class','style','id','onclick','href']});}" +
                "}catch(e){}})();";

        view.evaluateJavascript(js, null);
        view.postDelayed(() -> {
            if (webViewPlayer != null && webViewPlayer == view) {
                view.evaluateJavascript(js, null);
            }
        }, 1200);
        view.postDelayed(() -> {
            if (webViewPlayer != null && webViewPlayer == view) {
                view.evaluateJavascript(js, null);
            }
        }, 3000);
    }

    private void injectJavaScriptToKillMessages(WebView view) {
        // Este método solo se llama para servidores NO nativos de JKAnime (Moon, Streamwish, etc.)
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
                "if(!window._ivKcs){var cnt=0;window._ivKcs=setInterval(function(){k();cnt++;if(cnt>=16){clearInterval(window._ivKcs);window._ivKcs=null;}},900);}" +
                "}catch(e){console.log('kcs err:',e);}})();";

        view.evaluateJavascript(js, null);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 300);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 1400);
        view.postDelayed(() -> { if (webViewPlayer != null) view.evaluateJavascript(js, null); }, 3200);
    }

    // FIX BUG 3: ensureWebPlaybackStarts corregido — no marcar éxito con "loading" prematuramente
    private void ensureWebPlaybackStarts(WebView view) {
        final int[] attempts = {0};
        final int maxAttempts = isLatinoYTSource() ? 4 : 14;
        final Runnable[] verifier = {null};
        verifier[0] = () -> {
            if (webViewPlayer == null || webViewPlayer != view || currentServerIndex < 0 || isPlaying) return;
            attempts[0]++;
            final Server activeServer = (currentServerIndex >= 0 && currentServerIndex < serverList.size())
                    ? serverList.get(currentServerIndex) : null;
            final String activeName = activeServer != null && activeServer.getNombre() != null
                    ? activeServer.getNombre().toLowerCase() : "";
            final String activeUrl = activeServer != null && activeServer.getEmbedUrl() != null
                    ? activeServer.getEmbedUrl().toLowerCase() : "";
            final boolean isMoonServer = activeName.contains("moon") || activeName.contains("descargar")
                    || activeUrl.contains("filemoon") || activeUrl.contains("moonplayer");
            // FIX BUG 2: detectar si es servidor JKAnime nativo
            final boolean isJKNative = isJKAnimeNativePlayer() ||
                    (activeUrl.contains("jkdesu") || activeUrl.contains("jkdesa") ||
                            activeUrl.contains("jkplayers") || activeUrl.contains("playmudos"));

            view.evaluateJavascript(
                    "(function(){" +
                            "var v=document.querySelector('video');" +
                            "if(!v){" +
                            "  var ifr=document.querySelector('iframe[src*=\"f75s\"],iframe[src*=\"filemoon\"],iframe[src*=\"jw\"],iframe');" +
                            "  if(ifr) return 'iframe-ready';" +
                            "  return 'no-video';" +
                            "}" +
                            "if(v.error) return 'error';" +
                            // FIX BUG 3: intentar play siempre
                            "try{v.autoplay=true;v.playsInline=true;v.setAttribute('playsinline','');var p=v.play();if(p&&p.catch){p.catch(function(){});} }catch(e){}" +
                            "if(v.readyState>=2){return (v.paused?'ready-paused':'playing');}" +
                            "if(v.currentSrc||v.src){return 'loading';}" +
                            "return 'no-src';" +
                            "})();",
                    result -> {
                        if (webViewPlayer == null || webViewPlayer != view || currentServerIndex < 0 || isPlaying) return;
                        String state = (result == null ? "" : result.replace("\"", "")).toLowerCase();

                        // FIX BUG 3: para JKAnime nativo, "ready-paused" con suficientes intentos = éxito
                        // Para Moon: igual que antes
                        // Para otros: NO marcar éxito con solo "loading"
                        boolean playable;
                        if (isJKNative) {
                            // Players JKAnime necesitan más tiempo para inicializarse
                            playable = state.equals("playing") ||
                                    (state.equals("ready-paused") && attempts[0] >= 2);
                        } else if (isMoonServer) {
                            playable = state.equals("playing");
                        } else {
                            // FIX BUG 3: ya no aceptar "loading" como éxito — esperar "playing" real
                            playable = state.equals("playing") ||
                                    (state.equals("ready-paused") && attempts[0] >= 3);
                        }

                        if (playable) {
                            cancelTimeout();
                            onServerLoadSuccess();
                            startWebViewProgressMonitor();
                            startWebViewEndDetector();
                            return;
                        }
                        if (isMoonServer && (state.equals("ready-paused") || state.equals("iframe-ready") || state.equals("loading"))) {
                            forceWebAutoplayLoop(view);
                        }
                        // FIX BUG 2 + 4: para JKAnime nativo, enviar gestos adicionales
                        if (isJKNative && attempts[0] <= 4) {
                            forceJKAnimeAutoplay(view);
                        }
                        if (attempts[0] < maxAttempts) {
                            mainHandler.postDelayed(verifier[0], 1000);
                        }
                    });
        };
        mainHandler.postDelayed(verifier[0], 600);
    }

    // FIX BUG 4: método dedicado para forzar autoplay en players JKAnime nativos
    private void forceJKAnimeAutoplay(WebView view) {
        if (view == null) return;
        // Intentar via jwplayer API (Desu/Magi usan JWPlayer)
        String js = "(function(){try{" +
                // Intentar JWPlayer API directamente
                "if(typeof jwplayer!=='undefined'){" +
                "  try{" +
                "    var p=jwplayer();" +
                "    if(p&&typeof p.play==='function'){p.play(true);return 'jwplayer-play';}" +
                "  }catch(e){}" +
                "  try{" +
                "    var instances=jwplayer.getInstances?jwplayer.getInstances():[];" +
                "    if(instances&&instances.length>0){instances[0].play(true);return 'jwplayer-instance-play';}" +
                "  }catch(e){}" +
                "}" +
                // Intentar VideoJS
                "if(typeof videojs!=='undefined'){" +
                "  try{" +
                "    var players=Object.keys(videojs.players||{});" +
                "    if(players.length>0){videojs.players[players[0]].play();return 'videojs-play';}" +
                "  }catch(e){}" +
                "}" +
                // Fallback: video element directo
                "var v=document.querySelector('video');" +
                "if(v){" +
                "  try{v.muted=false;v.volume=1.0;}catch(e){}" +
                "  try{var p2=v.play();if(p2&&p2.catch){p2.catch(function(){});}return 'video-play';}catch(e){}" +
                "}" +
                "return 'no-player';" +
                "}catch(e){return 'error';}})();";
            view.evaluateJavascript(js, result -> Log.d(TAG, "forceJKAnimeAutoplay result: " + result));
    }

    private void forceWebAutoplayLoop(WebView view) {
        if (view == null) return;
        long now = System.currentTimeMillis();
        if (now - lastAutoplayKickAtMs < 2500) return;
        lastAutoplayKickAtMs = now;

        final String js = "(function(){try{" +
                "function kick(){" +
                "  var v=document.querySelector('video');" +
                "  if(v){" +
                "    try{v.autoplay=true;v.setAttribute('playsinline','');}catch(e){}" +
                "    try{var p=v.play();if(p&&p.catch){p.catch(function(){});}}catch(e){}" +
                "  }" +
                "}" +
                "kick();" +
                "setTimeout(kick,500);setTimeout(kick,1400);setTimeout(kick,2800);" +
                "}catch(e){}})();";
        view.evaluateJavascript(js, null);

        if (autoplayKickCount < 2) {
            autoplayKickCount++;
            view.postDelayed(() -> {
                if (webViewPlayer == null || webViewPlayer != view || isPlaying) return;
                simulateUserTapOnWebViewCenter(false);
            }, 2200L * autoplayKickCount);
        }
    }

    private void injectByseEmbedMode(WebView view) {
        if (view == null) return;
        String js = "(function(){try{" +
                "var p=(location&&location.pathname)?location.pathname:'';" +
                "if(p.indexOf('/e/')!==0){return;}" +
                "if(document.documentElement&&!document.documentElement.classList.contains('video-embed-mode')){document.documentElement.classList.add('video-embed-mode');}" +
                "if(document.body&&!document.body.classList.contains('video-embed-mode')){document.body.classList.add('video-embed-mode');}" +
                "var st=document.getElementById('__byse_embed_fix');" +
                "if(!st){st=document.createElement('style');st.id='__byse_embed_fix';document.head.appendChild(st);}" +
                "st.textContent='html,body,#root{margin:0!important;padding:0!important;width:100%!important;height:100%!important;overflow:hidden!important;background:#000!important;}';" +
                "}catch(e){}})();";
        view.evaluateJavascript(js, null);
        view.postDelayed(() -> {
            if (webViewPlayer != null && webViewPlayer == view) {
                view.evaluateJavascript(js, null);
            }
        }, 700);
    }

    private void startWebPlaybackProbe() {
        webPlaybackProbeHandler.removeCallbacksAndMessages(null);
        lastWebPlaybackProgressAt = 0L;
        lastKnownWebCurrentTimeSec = 0f;

        webPlaybackProbeRunnable = new Runnable() {
            @Override
            public void run() {
                if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE || isPlaying) {
                    return;
                }
                if (webViewPlayer.getHandler() == null) {
                    return;
                }

                webViewPlayer.evaluateJavascript(
                        "(function(){" +
                                "var v=document.querySelector('video');" +
                                "if(v){" +
                                "  var playing=(!v.paused&&!v.ended&&v.readyState>=2);" +
                                "  return 'video,'+v.currentTime+','+v.readyState+','+(playing?1:0);" +
                                "}" +
                                "var ifr=document.querySelector('iframe[src*=\\\"f75s\\\"],iframe[src*=\\\"filemoon\\\"],iframe');" +
                                "if(ifr) return 'iframe,0,0,0';" +
                                "return 'none,0,0,0';" +
                                "})();",
                        result -> {
                            if (webViewPlayer == null || isPlaying) return;

                            String clean = result == null ? "" : result.replace("\"", "");
                            String[] p = clean.split(",");
                            String kind = p.length > 0 ? p[0] : "none";
                            float current = 0f;
                            int ready = 0;
                            boolean playing = false;

                            try {
                                if (p.length > 1) current = Float.parseFloat(p[1]);
                                if (p.length > 2) ready = Integer.parseInt(p[2]);
                                if (p.length > 3) playing = "1".equals(p[3]);
                            } catch (Exception ignored) { }

                            if (current > lastKnownWebCurrentTimeSec + 0.1f) {
                                lastKnownWebCurrentTimeSec = current;
                                lastWebPlaybackProgressAt = System.currentTimeMillis();
                            }

                            if (playing || current > 0.5f) {
                                cancelTimeout();
                                onServerLoadSuccess();
                                startWebViewProgressMonitor();
                                startWebViewEndDetector();
                                return;
                            }

                            if (isCurrentServerMoonLike()) {
                                long now = System.currentTimeMillis();
                                long elapsedSinceStart = now - currentServerStartedAtMs;
                                if (elapsedSinceStart > 18000 && lastWebPlaybackProgressAt == 0L) {
                                    Log.w(TAG, "Moon stall detectado: sin progreso inicial, pasando al siguiente servidor");
                                    onServerLoadFailed();
                                    return;
                                }
                                if (lastWebPlaybackProgressAt > 0L && (now - lastWebPlaybackProgressAt) > 12000) {
                                    Log.w(TAG, "Moon freeze detectado: progreso detenido, pasando al siguiente servidor");
                                    onServerLoadFailed();
                                    return;
                                }
                            }

                            if ("video".equals(kind) && ready >= 2) {
                                forceWebAutoplayLoop(webViewPlayer);
                            }

                            if ("iframe".equals(kind)) {
                                forceWebAutoplayLoop(webViewPlayer);
                            }

                            webPlaybackProbeHandler.postDelayed(webPlaybackProbeRunnable, 1200);
                        });
            }
        };

        webPlaybackProbeHandler.postDelayed(webPlaybackProbeRunnable, 1200);
    }

    private boolean isDomainAllowed(String host) {
        if (host == null) return false;
        host = host.toLowerCase();
        if (ALLOWED_DOMAINS.contains(host)) return true;
        for (String a : ALLOWED_DOMAINS) if (host.endsWith("." + a)) return true;
        return false;
    }

    private boolean isAdDomain(String host) {
        if (host == null || host.isEmpty()) return false;
        host = host.toLowerCase();
        if (BLOCKED_AD_DOMAINS.contains(host)) return true;
        for (String d : BLOCKED_AD_DOMAINS) {
            if (host.equals(d) || host.endsWith("." + d)) return true;
        }
        return false;
    }

    private boolean isCurrentServerMoonLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        try {
            Server s = serverList.get(currentServerIndex);
            String name = s.getNombre() == null ? "" : s.getNombre().toLowerCase();
            String url = s.getEmbedUrl() == null ? "" : s.getEmbedUrl().toLowerCase();
            return name.contains("moon") || name.contains("descargar") ||
                    url.contains("filemoon") || url.contains("moonplayer") || url.contains("f75s.com");
        } catch (Exception e) {
            return false;
        }
    }

    private void displayAnimeInfo() {
        tvTitle.setText(animeItem.getTitulo()); tvEpisode.setText(animeItem.getEpisodio());
        if (getSupportActionBar() != null) getSupportActionBar().setTitle(animeItem.getTitulo());
        if (animeItem.getImagenUrl() != null && !animeItem.getImagenUrl().isEmpty())
            Glide.with(this).load(animeItem.getImagenUrl()).placeholder(R.drawable.ic_launcher_foreground).error(R.drawable.ic_launcher_foreground).into(ivThumbnail);
        parseEpisodeUrl();
        setupEpisodeNavButtons();
    }

    private JKAnimeScraper.EpisodeData getCachedEpisodeData(String url) {
        if (url == null || url.isEmpty()) return null;
        synchronized (EPISODE_DATA_CACHE) {
            CachedEpisodeData cached = EPISODE_DATA_CACHE.get(url);
            if (cached == null) return null;
            if (System.currentTimeMillis() - cached.savedAtMs > EPISODE_CACHE_TTL_MS) {
                EPISODE_DATA_CACHE.remove(url);
                return null;
            }
            return cached.data;
        }
    }

    private void cacheEpisodeData(String url, JKAnimeScraper.EpisodeData data) {
        if (url == null || url.isEmpty() || data == null) return;
        synchronized (EPISODE_DATA_CACHE) {
            EPISODE_DATA_CACHE.put(url, new CachedEpisodeData(data, System.currentTimeMillis()));
        }
    }

    private void applyEpisodeData(JKAnimeScraper.EpisodeData data) {
        progressBar.setVisibility(View.GONE);
        if (tvSynopsis != null) {
            if (data.sinopsis != null && !data.sinopsis.isEmpty()) tvSynopsis.setText(data.sinopsis);
            else tvSynopsis.setText(R.string.no_synopsis);
        }

        if (data.isLatino && tvLatinoBadgeEpisode != null) {
            tvLatinoBadgeEpisode.setVisibility(View.VISIBLE);
            tvSubtitle.setText("Español Latino");
        } else if (tvLatinoBadgeEpisode != null) {
            tvLatinoBadgeEpisode.setVisibility(View.GONE);
        }

        if (data.servers.isEmpty()) {
            tvServersLabel.setText(R.string.no_servers);
            tvLoadingStatus.setText(R.string.no_servers);
            return;
        }

        List<Server> sorted = sortServersByPriority(data.servers);
        attemptedAutoServerIndexes.clear();
        serverList.clear();
        serverList.addAll(sorted);
        serverAdapter.notifyDataSetChanged();
        tvServersLabel.setText(getString(R.string.servers_available) + " (" + serverList.size() + ")");

        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) {
            currentServerIndex = getSavedSuccessfulServerIndex();
        }

        if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) playServer(currentServerIndex);
        else autoPlayBestServer();
        prefetchNextEpisode();
    }

    private void loadEpisodeData() {
        progressBar.setVisibility(View.VISIBLE);
        tvServersLabel.setText(R.string.loading_servers);
        tvLoadingStatus.setText(R.string.loading_servers);

        final String episodeUrl = animeItem != null ? animeItem.getDetailUrl() : null;
        JKAnimeScraper.EpisodeData cached = getCachedEpisodeData(episodeUrl);
        if (cached != null) {
            mainHandler.post(() -> applyEpisodeData(cached));
            return;
        }

        executor.execute(() -> {
            try {
                JKAnimeScraper.EpisodeData data = JKAnimeScraper.getEpisodeData(episodeUrl);
                cacheEpisodeData(episodeUrl, data);
                mainHandler.post(() -> applyEpisodeData(data));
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
        if (getCachedEpisodeData(nextUrl) != null) return;
        executor.execute(() -> {
            try {
                JKAnimeScraper.EpisodeData nextData = JKAnimeScraper.getEpisodeData(nextUrl);
                cacheEpisodeData(nextUrl, nextData);
            } catch (Exception ignored) {}
        });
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

        if (position == 0) serverRetryCount = 0;

        Server server = serverList.get(position);
        mainHandler.removeCallbacks(revealPlaybackRunnable);
        attemptedAutoServerIndexes.add(position);
        currentServerIndex = position; isPlaying = false; pageLoadedSuccessfully = false; autoNextTriggered = false; nextEpisodeOverlayShown = false;
        currentServerStartedAtMs = System.currentTimeMillis();
        autoplayGestureSent = false;
        autoplayKickCount = 0;
        lastKnownWebCurrentTimeSec = 0f;
        lastWebPlaybackProgressAt = 0L;
        webPlaybackProbeHandler.removeCallbacksAndMessages(null);
        currentPlaybackHost = "";
        hideNextEpisodeOverlay();
        hidePlayerControlsImmediate();
        serverAdapter.setSelected(position);
        tvLoadingStatus.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        loadingOverlay.setVisibility(View.VISIBLE); progressPlayer.setVisibility(View.VISIBLE);
        if (btnFullscreen != null) btnFullscreen.setVisibility(View.GONE);
        tvCurrentServer.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.warning)); tvCurrentServer.setVisibility(View.VISIBLE);
        exoPlayerView.setVisibility(View.GONE); webViewPlayer.setVisibility(View.GONE);

        executor.execute(() -> {
            String directUrl = null;
            String embed = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();
            boolean isLatinoTeraOnePhp = embed.contains("latinoyt.com/new/play/one.php");

            if (!isLatinoTeraOnePhp) {
                try { directUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl()); } catch (Exception ignored) {}
            }
            final String finalUrl = directUrl;
            mainHandler.postDelayed(() -> {
                String lowerName = server.getNombre() != null ? server.getNombre().toLowerCase() : "";
                String lowerEmbed = server.getEmbedUrl() != null ? server.getEmbedUrl().toLowerCase() : "";
                boolean isMoonServer = lowerName.contains("moon") || lowerName.contains("descargar")
                        || lowerEmbed.contains("filemoon") || lowerEmbed.contains("moonplayer");
                boolean preferWebViewForThisSource = !isLatinoYTSource();

                if (finalUrl != null && (finalUrl.contains(".m3u8") || finalUrl.contains(".mp4") || finalUrl.contains(".webm"))) {
                    Log.d(TAG, "[playServer] ExoPlayer: direct video URL found: " + finalUrl);
                } else {
                    Log.d(TAG, "[playServer] WebView: using embed URL (no direct video found): " + server.getEmbedUrl());
                }

                if (finalUrl != null && (finalUrl.contains(".m3u8") || finalUrl.contains(".mp4") || finalUrl.contains(".webm"))) {
                    playWithExoPlayer(finalUrl);
                } else {
                    playWithWebView(server.getEmbedUrl());
                    boolean canAutoSwitchToExo = !preferWebViewForThisSource && !isMoonServer &&
                            (server.getNombre().contains("Streamwish") || server.getNombre().contains("VOE"));
                    if (canAutoSwitchToExo) {
                        webViewPlayer.postDelayed(() -> {
                            if (!isPlaying && pageLoadedSuccessfully) {
                                executor.execute(() -> {
                                    String retryUrl = null;
                                    try { retryUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl()); } catch (Exception ignored) {}
                                    final String fru = retryUrl;
                                    mainHandler.post(() -> {
                                        if (fru != null && (fru.contains(".m3u8") || fru.contains(".mp4"))) {
                                            Log.d(TAG, "[playServer] ExoPlayer (delayed): direct video URL found: " + fru);
                                            playWithExoPlayer(fru);
                                        }
                                    });
                                });
                            }
                        }, 3000);
                    }
                }
            }, SERVER_PRELOAD_DELAY_MS);
        });
    }

    private void playWithWebView(String embedUrl) {
        if (exoPlayerView != null) exoPlayerView.setVisibility(View.GONE);
        if (exoPlayer != null) {
            try { exoPlayer.stop(); } catch (Exception ignored) {}
            exoPlayer.release();
            exoPlayer = null;
        }
        stopTimeUpdater();
        if (webViewPlayer == null) return;
        try {
            webViewPlayer.onResume();
            webViewPlayer.resumeTimers();
        } catch (Exception ignored) {}
        webViewPlayer.setInitialScale(0); webViewPlayer.setVisibility(View.VISIBLE);

        try {
            Uri u = Uri.parse(embedUrl);
            currentPlaybackHost = u.getHost() == null ? "" : u.getHost().toLowerCase();
        } catch (Exception e) {
            currentPlaybackHost = "";
        }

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

        // Simular gesto para desbloquear autoplay
        webViewPlayer.postDelayed(() -> simulateUserTapOnWebViewCenter(true), 1200);

        // FIX BUG 4: para servidores JKAnime nativos, permitir segundo intento de gesto
        boolean isJKNativeEmbed = isJKAnimeDirectUrl(embedUrl);
        if (isJKNativeEmbed) {
            webViewPlayer.postDelayed(() -> {
                if (!isPlaying) {
                    autoplayGestureSent = false; // resetear para permitir segundo gesto
                    simulateUserTapOnWebViewCenter(true);
                    // Intentar también via API del player
                    if (webViewPlayer != null) forceJKAnimeAutoplay(webViewPlayer);
                }
            }, 3000);
            webViewPlayer.postDelayed(() -> {
                if (!isPlaying) {
                    autoplayGestureSent = false;
                    simulateUserTapOnWebViewCenter(true);
                    if (webViewPlayer != null) forceJKAnimeAutoplay(webViewPlayer);
                }
            }, 5500);
        }

        webViewPlayer.postDelayed(() -> webViewPlayer.evaluateJavascript(
                "try{document.querySelectorAll('video').forEach(v=>{v.style.setProperty('width','100%','important');v.style.setProperty('height','100%','important');v.style.setProperty('object-fit','contain','important');v.style.setProperty('transform','none','important');});document.querySelectorAll('.jw-video').forEach(v=>{v.style.setProperty('width','100%','important');v.style.setProperty('height','100%','important');v.style.setProperty('object-fit','contain','important');});}catch(e){}", null), 2000);

        startTimeout();
        startWebPlaybackProbe();
        startProgressAutoSave();
    }

    private void simulateUserTapOnWebViewCenter(boolean oneShot) {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        if (oneShot && autoplayGestureSent) return;
        try {
            long downTime = android.os.SystemClock.uptimeMillis();
            long eventTime = downTime;
            float x = webViewPlayer.getWidth() / 2f;
            float y = webViewPlayer.getHeight() / 2f;
            MotionEvent down = MotionEvent.obtain(downTime, eventTime, MotionEvent.ACTION_DOWN, x, y, 0);
            MotionEvent up = MotionEvent.obtain(downTime, eventTime + 60, MotionEvent.ACTION_UP, x, y, 0);
            webViewPlayer.dispatchTouchEvent(down);
            webViewPlayer.dispatchTouchEvent(up);
            down.recycle();
            up.recycle();
            if (oneShot) autoplayGestureSent = true;
        } catch (Throwable t) {
            Log.w(TAG, "simulateUserTapOnWebViewCenter failed: " + t.getMessage());
        }
    }

    private String prepareEmbedUrlForAutoplay(String url) {
        try {
            String lower = url == null ? "" : url.toLowerCase();
            if (lower.contains("latinoyt.com/new/play/one.php")) {
                return url;
            }

            boolean moonLike = lower.contains("filemoon") || lower.contains("moonplayer") || lower.contains("f75s");

            Uri uri = Uri.parse(url);
            Uri.Builder b = uri.buildUpon()
                    .appendQueryParameter("autoplay", "1")
                    .appendQueryParameter("playsinline", "1")
                    .appendQueryParameter("autostart", "1");
            if (!moonLike) {
                b.appendQueryParameter("muted", "1");
            }
            return b.build().toString();
        } catch (Exception e) { return url; }
    }

    private void forceWebAudioUnmuteOnce() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        String js = "(function(){try{" +
                "document.querySelectorAll('video,audio').forEach(function(v){" +
                "  try{v.muted=false;v.defaultMuted=false;v.volume=1.0;v.removeAttribute('muted');}catch(e){}" +
                "});" +
                "}catch(e){}})();";
        webViewPlayer.evaluateJavascript(js, null);
        webViewPlayer.postDelayed(() -> {
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                webViewPlayer.evaluateJavascript(js, null);
            }
        }, 1200);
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
        if (webViewPlayer != null) {
            webViewPlayer.setVisibility(View.GONE);
            try {
                webViewPlayer.onPause();
                webViewPlayer.pauseTimers();
            } catch (Exception ignored) {}
        }
        if (exoPlayer != null) exoPlayer.release();

        androidx.media3.exoplayer.DefaultLoadControl loadControl =
                new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                        .setBufferDurationsMs(15000, 50000, 2500, 5000)
                        .build();

        androidx.media3.exoplayer.trackselection.DefaultTrackSelector trackSelector =
                new androidx.media3.exoplayer.trackselection.DefaultTrackSelector(this);
        trackSelector.setParameters(
                trackSelector.buildUponParameters()
                        .setPreferredAudioLanguage("spa")
                        .setPreferredAudioLanguage("es"));

        exoPlayer = new androidx.media3.exoplayer.ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
                .setTrackSelector(trackSelector)
                .build();

        OkHttpClient httpClient = TrustAllOkHttpClient.build();

        Map<String, String> exoHeaders = buildExoPlayerHeaders(videoUrl);

        OkHttpDataSource.Factory okHttpDataSourceFactory =
                new OkHttpDataSource.Factory(httpClient)
                        .setDefaultRequestProperties(exoHeaders);

        String lowerUrl = videoUrl == null ? "" : videoUrl.toLowerCase();
        boolean isHls = lowerUrl.contains(".m3u8") || lowerUrl.contains("/hls")
                || lowerUrl.contains("master.m3u8") || lowerUrl.contains("index.m3u8");

        androidx.media3.common.MediaItem mediaItem =
                new androidx.media3.common.MediaItem.Builder()
                        .setUri(Uri.parse(videoUrl))
                        .build();

        androidx.media3.exoplayer.source.MediaSource mediaSource;
        if (isHls) {
            mediaSource = new HlsMediaSource.Factory(okHttpDataSourceFactory)
                    .createMediaSource(mediaItem);
            Log.d(TAG, "ExoPlayer: usando HlsMediaSource para " + videoUrl);
        } else {
            mediaSource = new ProgressiveMediaSource.Factory(okHttpDataSourceFactory)
                    .createMediaSource(mediaItem);
            Log.d(TAG, "ExoPlayer: usando ProgressiveMediaSource para " + videoUrl);
        }

        exoPlayerView.setPlayer(exoPlayer);
        exoPlayerView.setVisibility(View.VISIBLE);
        exoPlayerView.setUseController(false);
        exoPlayerView.setResizeMode(
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
        exoPlayerView.setKeepContentOnPlayerReset(true);

        setupExoPlayerAutoNext(exoPlayer);
        exoPlayer.setMediaSource(mediaSource);
        exoPlayer.prepare();

        long savedMs = getSavedProgressMs();
        long targetPositionMs = Math.max(exoPlayerPosition, savedMs);
        if (targetPositionMs > 0) exoPlayer.seekTo(targetPositionMs);
        exoPlayer.setPlayWhenReady(true);

        if (animeItem != null) WatchedManager.markWatched(this, animeItem.getDetailUrl());
        if (btnPlayPause != null)
            btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);

        hidePlayerControlsImmediate();
        startTimeUpdater();
        loadingOverlay.setVisibility(View.VISIBLE);
        mainHandler.removeCallbacks(revealPlaybackRunnable);
        mainHandler.postDelayed(revealPlaybackRunnable, PLAYBACK_REVEAL_DELAY_MS);
        saveSuccessfulServerPreference();
        serverAdapter.setActive(currentServerIndex);

        String serverName = serverList.get(currentServerIndex).getNombre();
        tvCurrentServer.setText(String.format(getString(R.string.playing_server), serverName));
        tvCurrentServer.setTextColor(getColor(R.color.success));
        tvCurrentServer.setVisibility(View.VISIBLE);

        maybeAutoEnterFullscreen();
        if (isFullscreenMode) scheduleFullscreenReapply();

        syncPlayPauseIconFromCurrentPlayer();
        mainHandler.postDelayed(this::syncPlayPauseIconFromCurrentPlayer, 350);
        startProgressAutoSave();
    }

    private Map<String, String> buildExoPlayerHeaders(String videoUrl) {
        Map<String, String> headers = new HashMap<>();
        headers.put("User-Agent",
                "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 "
                        + "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36");
        headers.put("Accept", "*/*");
        headers.put("Accept-Language", "es-419,es;q=0.9,en;q=0.8");

        String referer = "https://jkanime.net/";
        String origin  = "https://jkanime.net";

        try {
            if (videoUrl != null) {
                String lower = videoUrl.toLowerCase();
                if (lower.contains("latinoyt.com") || lower.contains("burstcloud")) {
                    referer = "https://latinoyt.com/";
                    origin  = "https://latinoyt.com";
                } else if (lower.contains("filemoon") || lower.contains("f75s.com")) {
                    referer = "https://filemoon.sx/";
                    origin  = "https://filemoon.sx";
                } else if (lower.contains("streamwish") || lower.contains("sfastwish")) {
                    referer = "https://streamwish.com/";
                    origin  = "https://streamwish.com";
                } else if (lower.contains("voe.")) {
                    referer = "https://voe.sx/";
                    origin  = "https://voe.sx";
                } else if (lower.contains("jkdesu") || lower.contains("jkmagi")
                        || lower.contains("jkplayer")) {
                    referer = "https://jkanime.net/";
                    origin  = "https://jkanime.net";
                }
            }
        } catch (Exception ignored) {}

        headers.put("Referer", referer);
        headers.put("Origin",  origin);
        return headers;
    }

    private void maybeAutoEnterFullscreen() {
        if (!autoEnterFullscreenPending) return;
        autoEnterFullscreenPending = false;

        if (isFullscreenMode || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            isFullscreenMode = true;
            applyFullscreenLayout();
            applyWebViewFullscreenStyles(true);
            triggerWebVideoFullscreenIfPossible();
            updateFullscreenButtonIcon();
            return;
        }

        mainHandler.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            toggleFullscreen();
        });
    }

    private void tryNextServer() {
        serverRetryCount++;
        webPlaybackProbeHandler.removeCallbacksAndMessages(null);
        int next = resolveNextServerIndex();
        if (next >= 0) { playServer(next); }
        else {
            tvLoadingStatus.setText(R.string.all_servers_failed); tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(getColor(R.color.error)); loadingOverlay.setVisibility(View.VISIBLE); progressPlayer.setVisibility(View.GONE);
            Toast.makeText(this, R.string.all_servers_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void startTimeout() {
        cancelTimeout();

        final boolean latinoSource = isLatinoYTSource();
        long baseTimeout = latinoSource ? 5000L : 18000L;
        String tempServerName = "";

        try {
            if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
                tempServerName = serverList.get(currentServerIndex).getNombre().toLowerCase();

                if (tempServerName.contains("filemoon") || tempServerName.contains("streamwish") ||
                        tempServerName.contains("voe") || tempServerName.contains("moon")) {
                    baseTimeout = latinoSource ? 5000L : 25000L;
                    Log.d(TAG, "ADAPTIVE TIMEOUT: " + tempServerName + " timeout=" + baseTimeout + "ms");
                }

                if (!latinoSource && (tempServerName.contains("moon") || tempServerName.contains("descargar"))) {
                    baseTimeout = Math.max(baseTimeout, 45000L);
                    Log.d(TAG, "MOON SERVER DETECTED: " + tempServerName + " timeout=" + baseTimeout + "ms");
                }

                // FIX BUG 4: timeout más generoso para players JKAnime nativos
                if (tempServerName.contains("desu") || tempServerName.contains("magi") ||
                        tempServerName.contains("jklatino") || tempServerName.contains("jkanime player") ||
                        tempServerName.contains("jkplayer")) {
                    baseTimeout = Math.max(baseTimeout, 30000L);
                    Log.d(TAG, "JKANIME NATIVE PLAYER: " + tempServerName + " timeout=" + baseTimeout + "ms");
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error determining server timeout: " + e.getMessage());
        }

        long timeoutCap = latinoSource ? 5500L : 65000L;
        long timeoutIncrement = latinoSource ? 500L : 4000L;
        long adaptiveTimeout = Math.min(timeoutCap, baseTimeout + (serverRetryCount * timeoutIncrement));
        final String serverName = tempServerName;
        final long finalAdaptiveTimeout = adaptiveTimeout;

        Log.d(TAG, "Starting timeout: " + finalAdaptiveTimeout + "ms for retry #" + serverRetryCount +
                " (server: " + serverName + ")");

        timeoutRunnable = () -> {
            if (!isPlaying) {
                Log.w(TAG, "Timeout triggered after " + finalAdaptiveTimeout + "ms for server: " + serverName);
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
            applyWebViewFullscreenStyles(true);
            triggerWebVideoFullscreenIfPossible();
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                webViewPlayer.postDelayed(this::forceWebAudioUnmuteOnce, 450);
                webViewPlayer.postDelayed(this::forceWebAudioUnmuteOnce, 1200);
            }
            updateFullscreenButtonIcon();
        } else {
            isFullscreenMode = false;
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            toolbar.setVisibility(View.VISIBLE); scrollContent.setVisibility(View.VISIBLE);
            playerContainer.getLayoutParams().height = dpToPx(220); playerContainer.requestLayout();
            applyWebViewFullscreenStyles(false);
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
            updateFullscreenButtonIcon();
        }
    }

    private void updateFullscreenButtonIcon() {
        if (btnFullscreen == null) return;
        btnFullscreen.setImageResource(isFullscreenMode ? R.drawable.ic_close_fullscreen : R.drawable.ic_full);
    }

    private void triggerWebVideoFullscreenIfPossible() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        webViewPlayer.postDelayed(() -> {
            if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
            webViewPlayer.evaluateJavascript(
                    "(function(){try{" +
                            "if(location&&location.pathname&&location.pathname.indexOf('/e/')===0){" +
                            "  if(document.documentElement&&!document.documentElement.classList.contains('video-embed-mode')){document.documentElement.classList.add('video-embed-mode');}" +
                            "  if(document.body&&!document.body.classList.contains('video-embed-mode')){document.body.classList.add('video-embed-mode');}" +
                            "}" +
                            "var exp=document.querySelector('.iconx .expand,.expand');" +
                            "if(exp){try{exp.click();}catch(e){}}" +
                            "var byseFsBtn=document.querySelector('button[aria-label*=\"full\" i],button[title*=\"full\" i],[class*=\"fullscreen\" i]');" +
                            "if(byseFsBtn){try{byseFsBtn.click();}catch(e){}}" +
                            "var v=document.querySelector('video');" +
                            "if(v){" +
                            "  try{if(v.muted){v.muted=false;v.defaultMuted=false;v.removeAttribute('muted');}var p=v.play();if(p&&p.catch){p.catch(function(){});}}catch(e){}" +
                            "  var fs=v.requestFullscreen||v.webkitRequestFullscreen||v.mozRequestFullScreen||v.msRequestFullscreen;" +
                            "  if(fs){try{fs.call(v);}catch(e){}}" +
                            "  return 'video';" +
                            "}" +
                            "var ifr=document.querySelector('iframe[src*=\\\"f75s\\\"],iframe[src*=\\\"filemoon\\\"],iframe');" +
                            "if(ifr){" +
                            "  var fsi=ifr.requestFullscreen||ifr.webkitRequestFullscreen||ifr.mozRequestFullScreen||ifr.msRequestFullscreen;" +
                            "  if(fsi){try{fsi.call(ifr);}catch(e){}}" +
                            "  return 'iframe';" +
                            "}" +
                            "var root=document.querySelector('#pembed,.player-embed,#embed_holder,.video-content,#content,body');" +
                            "if(root){" +
                            "  var fsr=root.requestFullscreen||root.webkitRequestFullscreen||root.mozRequestFullScreen||root.msRequestFullscreen;" +
                            "  if(fsr){try{fsr.call(root);}catch(e){}}" +
                            "  return 'root';" +
                            "}" +
                            "return 'none';" +
                            "}catch(e){return 'err';}})();",
                    null);
            simulateUserTapOnWebViewCenter(false);
        }, 350);

        webViewPlayer.postDelayed(() -> {
            if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
            webViewPlayer.evaluateJavascript(
                    "(function(){try{" +
                            "var exp=document.querySelector('.iconx .expand,.expand');" +
                            "if(exp){try{exp.click();}catch(e){}}" +
                            "var ifr=document.querySelector('#pembed iframe,#embed_holder iframe,iframe');" +
                            "if(ifr){ifr.style.setProperty('width','100vw','important');ifr.style.setProperty('height','100vh','important');}" +
                            "}catch(e){}})();",
                    null);
        }, 1200);
    }

    private void applyWebViewFullscreenStyles(boolean fullscreen) {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        String js;
        if (fullscreen) {
            js = "(function(){try{" +
                    "var st=document.getElementById('__app_fs_style');" +
                    "if(!st){st=document.createElement('style');st.id='__app_fs_style';document.head.appendChild(st);}" +
                    "st.textContent='html,body{margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;}' +" +
                    "'#root{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;z-index:2147483647!important;background:#000!important;}' +" +
                    "'#content,.wrapper,.postbody,.megavid,.video-content,#embed_holder,.player-embed,#pembed{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;margin:0!important;padding:0!important;background:#000!important;z-index:2147483647!important;}' +" +
                    "'#pembed iframe,#embed_holder iframe,iframe,video{width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;object-fit:contain!important;background:#000!important;}' +" +
                    "'.th,#main-menu,#sidebar,#footer,.entry-content,.bixbox,.item.meta,.ts-breadcrumb,.naveps,.video-nav,.sosmed{display:none!important;}';" +
                    "}catch(e){}})();";
        } else {
            js = "(function(){try{" +
                    "var st=document.getElementById('__app_fs_style');if(st&&st.parentNode){st.parentNode.removeChild(st);}" +
                    "document.documentElement.style.removeProperty('overflow');" +
                    "document.body.style.removeProperty('overflow');" +
                    "}catch(e){}})();";
        }
        webViewPlayer.evaluateJavascript(js, null);
    }

    private void applyFullscreenLayout() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN |
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        toolbar.setVisibility(View.GONE); scrollContent.setVisibility(View.GONE);
        ViewGroup.LayoutParams lp = playerContainer.getLayoutParams();
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        playerContainer.setLayoutParams(lp);
        playerContainer.requestLayout();
        if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.GONE);
    }

    private void scheduleFullscreenReapply() {
        if (!isFullscreenMode) return;

        Runnable pass = () -> {
            if (!isFullscreenMode || isFinishing() || isDestroyed()) return;
            applyFullscreenLayout();
            forcePlayerSurfacesToFullscreen();
            if (exoPlayerView != null && exoPlayerView.getVisibility() == View.VISIBLE) {
                exoPlayerView.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
                exoPlayerView.requestLayout();
            }
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                applyWebViewFullscreenStyles(true);
                triggerWebVideoFullscreenIfPossible();
                if (isCurrentServerAlphaLike()) {
                    applyAlphaFullscreenHack();
                }
            }
        };

        mainHandler.post(pass);
        mainHandler.postDelayed(pass, 250);
        mainHandler.postDelayed(pass, 900);
        mainHandler.postDelayed(pass, 1500);
    }

    private void forcePlayerSurfacesToFullscreen() {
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

    private boolean isCurrentServerAlphaLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        try {
            Server s = serverList.get(currentServerIndex);
            String name = s.getNombre() == null ? "" : s.getNombre().toLowerCase();
            String url = s.getEmbedUrl() == null ? "" : s.getEmbedUrl().toLowerCase();
            return name.contains("alpha") || url.contains("latinoyt.com/new/play/") || url.contains("burstcloud");
        } catch (Exception ignored) {
            return false;
        }
    }

    private void applyAlphaFullscreenHack() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        String js = "(function(){try{" +
                "var css='html,body,#root,#content,#pembed,#embed_holder,.player-embed,.video-content,.wrapper{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;}'+" +
                "'#pembed iframe,#embed_holder iframe,iframe,video{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;transform:none!important;object-fit:contain!important;background:#000!important;}';" +
                "var st=document.getElementById('__alpha_fs_fix');if(!st){st=document.createElement('style');st.id='__alpha_fs_fix';document.head.appendChild(st);}st.textContent=css;" +
                "var v=document.querySelector('video');if(v){try{v.style.setProperty('width','100vw','important');v.style.setProperty('height','100vh','important');v.style.setProperty('max-width','100vw','important');v.style.setProperty('max-height','100vh','important');}catch(e){}}" +
                "var ifr=document.querySelector('#pembed iframe,#embed_holder iframe,iframe');if(ifr){try{ifr.style.setProperty('width','100vw','important');ifr.style.setProperty('height','100vh','important');ifr.style.setProperty('max-width','100vw','important');ifr.style.setProperty('max-height','100vh','important');}catch(e){}}" +
                "}catch(e){}})();";

        webViewPlayer.evaluateJavascript(js, null);
        webViewPlayer.postDelayed(() -> {
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                webViewPlayer.evaluateJavascript(js, null);
            }
        }, 600);
    }

    private int dpToPx(int dp) { return (int)(dp * getResources().getDisplayMetrics().density); }

    private String getProgressMsKey() {
        String episodeIdentity = getNormalizedEpisodeIdentity();
        if (episodeIdentity == null) return null;
        return PREF_KEY_PROGRESS_MS_PREFIX + episodeIdentity;
    }

    private String getProgressMsKey(String detailUrl) {
        String episodeIdentity = getNormalizedEpisodeIdentity(detailUrl);
        if (episodeIdentity == null) return null;
        return PREF_KEY_PROGRESS_MS_PREFIX + episodeIdentity;
    }

    private String getProgressSecKey() {
        String episodeIdentity = getNormalizedEpisodeIdentity();
        if (episodeIdentity == null) return null;
        return PREF_KEY_PROGRESS_SEC_PREFIX + episodeIdentity;
    }

    private String getProgressSecKey(String detailUrl) {
        String episodeIdentity = getNormalizedEpisodeIdentity(detailUrl);
        if (episodeIdentity == null) return null;
        return PREF_KEY_PROGRESS_SEC_PREFIX + episodeIdentity;
    }

    private String getNormalizedEpisodeIdentity() {
        if (animeItem == null || animeItem.getDetailUrl() == null) return null;
        return getNormalizedEpisodeIdentity(animeItem.getDetailUrl());
    }

    private String getNormalizedEpisodeIdentity(String detailUrl) {
        if (detailUrl == null) return null;
        String clean = detailUrl.trim();
        int qIndex = clean.indexOf('?');
        if (qIndex >= 0) clean = clean.substring(0, qIndex);
        int hIndex = clean.indexOf('#');
        if (hIndex >= 0) clean = clean.substring(0, hIndex);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        return clean;
    }

    private void saveCurrentProgressSnapshot() {
        if (animeItem == null) return;
        final String episodeUrl = animeItem.getDetailUrl();

        if (exoPlayer != null) {
            try {
                long current = exoPlayer.getCurrentPosition();
                if (current > 0) saveProgressMsForUrl(current, episodeUrl);
            } catch (Exception ignored) {}
            return;
        }

        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            if (lastKnownWebCurrentTimeSec > 0f) {
                saveProgressMsForUrl((long) (lastKnownWebCurrentTimeSec * 1000f), episodeUrl);
            }
            saveWebViewProgress(episodeUrl);
        }
    }

    private void startProgressAutoSave() {
        progressSaveHandler.removeCallbacks(progressSaver);
        progressSaveHandler.postDelayed(progressSaver, 1000);
    }

    private String getSuccessfulServerUrlKey() {
        if (animeItem == null || animeItem.getDetailUrl() == null) return null;
        return PREF_KEY_SUCCESS_SERVER_URL_PREFIX + animeItem.getDetailUrl();
    }

    private String getSuccessfulServerNameKey() {
        if (animeItem == null || animeItem.getDetailUrl() == null) return null;
        return PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + animeItem.getDetailUrl();
    }

    private String normalizeServerUrl(String url) {
        if (url == null) return "";
        String clean = url.trim().toLowerCase();
        int q = clean.indexOf('?');
        if (q >= 0) clean = clean.substring(0, q);
        int h = clean.indexOf('#');
        if (h >= 0) clean = clean.substring(0, h);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        return clean;
    }

    private void saveSuccessfulServerPreference() {
        if (animeItem == null || currentServerIndex < 0 || currentServerIndex >= serverList.size()) return;
        String urlKey = getSuccessfulServerUrlKey();
        String nameKey = getSuccessfulServerNameKey();
        if (urlKey == null || nameKey == null) return;

        Server server = serverList.get(currentServerIndex);
        String embedUrl = server.getEmbedUrl() == null ? "" : server.getEmbedUrl();
        String name = server.getNombre() == null ? "" : server.getNombre();

        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(urlKey, embedUrl)
                .putString(nameKey, name)
                .apply();
    }

    private int getSavedSuccessfulServerIndex() {
        if (animeItem == null || serverList.isEmpty()) return -1;
        String urlKey = getSuccessfulServerUrlKey();
        String nameKey = getSuccessfulServerNameKey();
        if (urlKey == null || nameKey == null) return -1;

        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String savedUrl = prefs.getString(urlKey, "");
        String savedName = prefs.getString(nameKey, "");
        String normalizedSavedUrl = normalizeServerUrl(savedUrl);

        if (!normalizedSavedUrl.isEmpty()) {
            for (int i = 0; i < serverList.size(); i++) {
                String embed = serverList.get(i).getEmbedUrl();
                if (normalizedSavedUrl.equals(normalizeServerUrl(embed))) {
                    return i;
                }
            }
        }

        if (savedName != null && !savedName.trim().isEmpty()) {
            for (int i = 0; i < serverList.size(); i++) {
                String name = serverList.get(i).getNombre();
                if (name != null && name.equalsIgnoreCase(savedName)) {
                    return i;
                }
            }
        }

        return -1;
    }

    private void saveProgressMs(long progressMs) {
        String detailUrl = (animeItem != null) ? animeItem.getDetailUrl() : null;
        saveProgressMsForUrl(progressMs, detailUrl);
    }

    private void saveProgressMsForUrl(long progressMs, String detailUrl) {
        if (progressMs <= 0) return;
        String msKey = getProgressMsKey(detailUrl);
        String secKey = getProgressSecKey(detailUrl);
        if (msKey == null || secKey == null || detailUrl == null || detailUrl.trim().isEmpty()) return;

        float seconds = progressMs / 1000f;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putLong(msKey, progressMs)
                .putFloat(secKey, seconds)
                .putFloat(detailUrl, seconds)
                .apply();
    }

    private long getSavedProgressMs() {
        if (animeItem == null || animeItem.getDetailUrl() == null) return 0L;
        String detailUrl = animeItem.getDetailUrl();
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String msKey = getProgressMsKey(detailUrl);
        if (msKey != null) {
            long ms = prefs.getLong(msKey, 0L);
            if (ms > 0) return ms;
        }

        String legacyMsKey = PREF_KEY_PROGRESS_MS_PREFIX + detailUrl;
        long legacyMs = prefs.getLong(legacyMsKey, 0L);
        if (legacyMs > 0) return legacyMs;

        String secKey = getProgressSecKey(detailUrl);
        float seconds = 0f;
        if (secKey != null) seconds = prefs.getFloat(secKey, 0f);
        if (seconds <= 0f) {
            String legacySecKey = PREF_KEY_PROGRESS_SEC_PREFIX + detailUrl;
            seconds = prefs.getFloat(legacySecKey, 0f);
        }
        if (seconds <= 0f) seconds = prefs.getFloat(detailUrl, 0f);
        return seconds > 0f ? (long) (seconds * 1000f) : 0L;
    }

    private void persistProgressAndFinish() {
        if (exoPlayer != null) {
            try {
                exoPlayerPosition = exoPlayer.getCurrentPosition();
                saveProgressMs(exoPlayerPosition);
            } catch (Exception ignored) {}
        }

        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            final String episodeUrl = (animeItem != null) ? animeItem.getDetailUrl() : null;
            webViewPlayer.evaluateJavascript(
                    "(function(){try{var v=document.querySelector('video');if(v&&isFinite(v.currentTime)){return Math.floor(v.currentTime*1000);}return 0;}catch(e){return 0;}})();",
                    value -> {
                        try {
                            if (value != null && !"null".equals(value)) {
                                long ms = Long.parseLong(value.replace("\"", ""));
                                if (ms > 0) saveProgressMsForUrl(ms, episodeUrl);
                            }
                        } catch (Exception ignored) {}
                        finish();
                    }
            );
            return;
        }

        finish();
    }

    private void saveWebViewProgress() {
        String episodeUrl = (animeItem != null) ? animeItem.getDetailUrl() : null;
        saveWebViewProgress(episodeUrl);
    }

    private void saveWebViewProgress(String episodeUrl) {
        if (webViewPlayer == null || episodeUrl == null || episodeUrl.trim().isEmpty()) return;
        webViewPlayer.evaluateJavascript(
                "(function(){try{var v=document.querySelector('video');if(v&&isFinite(v.currentTime)){return Math.floor(v.currentTime*1000);}return 0;}catch(e){return 0;}})();",
                value -> {
                    try {
                        if (value != null && !"null".equals(value)) {
                            long ms = Long.parseLong(value.replace("\"", ""));
                            if (ms > 0) saveProgressMsForUrl(ms, episodeUrl);
                        }
                    } catch (Exception ignored) {}
                }
        );
    }

    @Override protected void onPause() {
        stopTimeUpdater(); progressSaveHandler.removeCallbacks(progressSaver); super.onPause();
        if (exoPlayer != null) { exoPlayerPosition = exoPlayer.getCurrentPosition(); wasExoPlayerPlaying = exoPlayer.isPlaying(); exoPlayer.pause(); }
        saveCurrentProgressSnapshot();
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
                    long tMs = getSavedProgressMs();
                    double t = tMs / 1000.0;
                    if (tMs > 0) webViewPlayer.evaluateJavascript("try{var v=document.querySelector('video');if(v){v.currentTime=" + t + ";v.play();}}catch(e){}", null);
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
        persistProgressAndFinish();
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            isFullscreenMode = true;
            playerContainer.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.requestLayout();
            applyWebViewFullscreenStyles(true);
            updateFullscreenButtonIcon();
        }
        if (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
            isFullscreenMode = false;
            applyWebViewFullscreenStyles(false);
            updateFullscreenButtonIcon();
        }
    }

    @Override protected void onDestroy() {
        stopTimeUpdater(); progressSaveHandler.removeCallbacks(progressSaver);
        webViewEndHandler.removeCallbacksAndMessages(null); nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
        webPlaybackProbeHandler.removeCallbacksAndMessages(null);
        mainHandler.removeCallbacks(revealPlaybackRunnable);
        cancelTimeout();
        if (webViewPlayer != null) { ViewGroup p = (ViewGroup) webViewPlayer.getParent(); if (p != null) p.removeView(webViewPlayer); webViewPlayer.stopLoading(); webViewPlayer.destroy(); }
        if (exoPlayer != null) exoPlayer.release();
        executor.shutdown();
        super.onDestroy();
    }

    // ==================== MÉTODOS PÚBLICOS ====================

    public MaterialButton getBtnNextEpisode() { return btnNextEpisode; }
    public ImageButton getBtnPlayPause() { return btnPlayPause; }
    public void startTimeoutTimer() { startTimeout(); }
    public void restoreVideoProgress() { /* manejado en onResume y onPageFinished */ }

    public void reloadForNewEpisode(AnimeItem newItem) {
        animeItem = newItem;
        parseEpisodeUrl();
        navigateToEpisode(currentEpisodeNumber);
    }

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

    public void exitWebViewFullscreen() {
        if (customView == null) return;
        toolbar.setVisibility(View.VISIBLE); scrollContent.setVisibility(View.VISIBLE);
        ((FrameLayout) getWindow().getDecorView()).removeView(customView);
        customView = null;
        if (customViewCallback != null) { customViewCallback.onCustomViewHidden(); customViewCallback = null; }
        webViewPlayer.setVisibility(View.VISIBLE);
    }

    public void onServerLoadSuccess() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return;
        isPlaying = true;
        if (isCurrentServerMoonLike()) {
            forceWebAudioUnmuteOnce();
        }
        saveSuccessfulServerPreference();
        if (animeItem != null) WatchedManager.markWatched(this, animeItem.getDetailUrl());
        loadingOverlay.setVisibility(View.VISIBLE);
        mainHandler.removeCallbacks(revealPlaybackRunnable);
        mainHandler.postDelayed(revealPlaybackRunnable, PLAYBACK_REVEAL_DELAY_MS);
        serverAdapter.setActive(currentServerIndex);
        tvCurrentServer.setText(String.format(getString(R.string.playing_server), serverList.get(currentServerIndex).getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.success)); tvCurrentServer.setVisibility(View.VISIBLE);
        if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
        if (isFullscreenMode && webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            applyWebViewFullscreenStyles(true);
            triggerWebVideoFullscreenIfPossible();
        }
        hidePlayerControlsImmediate();
        maybeAutoEnterFullscreen();
        if (isFullscreenMode) {
            scheduleFullscreenReapply();
        }
        syncPlayPauseIconFromCurrentPlayer();
        mainHandler.postDelayed(this::syncPlayPauseIconFromCurrentPlayer, 350);
    }

    public void onServerLoadFailed() {
        if (currentServerIndex < 0 || isPlaying) return;

        cancelTimeout(); serverAdapter.setError(currentServerIndex);
        Toast.makeText(this, String.format(getString(R.string.server_failed), serverList.get(currentServerIndex).getNombre()), Toast.LENGTH_SHORT).show();
        tryNextServer();
    }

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