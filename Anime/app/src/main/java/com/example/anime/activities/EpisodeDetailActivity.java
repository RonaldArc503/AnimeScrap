package com.example.anime.activities;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.ValueCallback;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.content.SharedPreferences;
import android.widget.ImageButton;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.ActionBar;
import androidx.media3.common.util.UnstableApi;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.AnimeDetailActivity;
import com.example.anime.ContinueWatchingTracker;
import com.example.anime.ContinueWatchingManager;
import com.example.anime.HomeFragment;
import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.WatchedHistoryManager;
import com.example.anime.WatchedManager;
import com.example.anime.adapters.ServerAdapter;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.player.EpisodeFullscreenController;
import com.example.anime.player.EpisodeExoPlaybackController;
import com.example.anime.player.EpisodePlaybackOrchestrator;
import com.example.anime.player.EpisodeWebViewSetupHelper;
import com.example.anime.player.EpisodeWatchedStateCoordinator;
import com.example.anime.player.EpisodePlaybackActionCoordinator;
import com.example.anime.player.EpisodePlaybackTimeCoordinator;
import com.example.anime.player.EpisodeServerUiCoordinator;
import com.example.anime.player.EpisodePlaybackEngineCoordinator;
import com.example.anime.player.EpisodePlaybackLifecycleCoordinator;
import com.example.anime.player.EpisodeDataPresenter;
import com.example.anime.player.EpisodeSessionTransitionCoordinator;
import com.example.anime.player.EpisodeUiInitializer;
import com.example.anime.player.EpisodeProgressSyncCoordinator;
import com.example.anime.data.sync.SyncManager;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.player.EpisodeCacheManager;
import com.example.anime.player.EpisodeCacheManager.CachedEpisodeData;
import com.example.anime.player.EpisodeServerResolver;
import com.example.anime.player.WebPlayerScriptProvider;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.HumanRequestExecutor;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import com.example.anime.models.AudioLanguage;
import com.example.anime.player.AudioTrackHelper;
import com.example.anime.player.EpisodeControlsBinder;
import com.example.anime.player.EpisodeCrossSourceResolver;
import com.example.anime.player.EpisodeDataLoader;
import com.example.anime.player.EpisodeLanguageDialogHelper;
import com.example.anime.player.EpisodeMediaSourceHelper;
import com.example.anime.player.EpisodeNextOverlayController;
import com.example.anime.player.EpisodeNavigationCoordinator;
import com.example.anime.player.EpisodePlaybackStorageHelper;
import com.example.anime.player.EpisodePlayerGestureController;
import com.example.anime.player.EpisodeServerPriorityManager;
import com.example.anime.player.EpisodeServerTimeoutController;
import com.example.anime.player.EpisodeUrlHelper;
import com.example.anime.player.EpisodeVisualLoadingHelper;
import com.example.anime.player.ExoPlayerStallMonitor;
import com.example.anime.player.LanguageSelectorDialog;
import com.example.anime.player.PlayerLanguageManager;
import com.example.anime.player.WebPlaybackProbeController;
import com.example.anime.player.EpisodeWebPolicyManager;
import com.example.anime.player.EpisodeWebTimingCoordinator;
import com.example.anime.utils.AudioOptimizer;
import com.example.anime.utils.BufferOptimizer;
import com.example.anime.utils.NextEpisodeValidator;
import com.example.anime.video.VideoQualityManager;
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

@UnstableApi
public class EpisodeDetailActivity extends AppCompatActivity
        implements ServerAdapter.OnServerClickListener {

    private MaterialButton btnPrevEpisode;
    private MaterialButton btnNextEpisode;
    private int currentEpisodeNumber = -1;
    private String animeBaseUrl = "";
    private String animeEpisodeUrlSuffix = "/";

    private static final String PREFS_NAME = EpisodePlaybackStorageHelper.PREFS_NAME;




    private static final String TAG = "EpisodeDetail";
    private static final long PLAYBACK_REVEAL_DELAY_MS = 300L;
    private static final long SERVER_PRELOAD_DELAY_MS = 200L;
    private static final String PREF_ULTRA_STABLE_WEBVIEW = "pref_ultra_stable_webview";
    public static final String EPISODE_DISK_CACHE_PREFS = EpisodeCacheManager.EPISODE_DISK_CACHE_PREFS;
    public static final long EPISODE_DISK_CACHE_TTL_MS = EpisodeCacheManager.EPISODE_DISK_CACHE_TTL_MS;
    public static final int EPISODE_DISK_CACHE_VERSION = EpisodeCacheManager.EPISODE_DISK_CACHE_VERSION;

    // Increased from 2200 to 5000 for better quality on stable connections.
    // Previously caused aggressive downscaling to <=720p on mobile data.
    private static final int EXO_AUTO_MAX_BITRATE_KBPS = EpisodeMediaSourceHelper.EXO_AUTO_MAX_BITRATE_KBPS;
    private static final long WEB_JS_EVAL_STALE_MS = 2500L;

    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    // Vistas
    private androidx.media3.ui.PlayerView exoPlayerView;
    private androidx.media3.exoplayer.ExoPlayer exoPlayer;
    private androidx.media3.exoplayer.trackselection.DefaultTrackSelector exoTrackSelector;
    private AudioOptimizer audioOptimizer;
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
    private View playerTouchOverlay;
    private ImageButton btnPlayerBack;
    private ImageButton btnPlayerPrevEpisode;
    private ImageButton btnPlayerNextEpisode;
    // Gestor de idioma de audio
    private PlayerLanguageManager languageManager;
    private AudioTrackHelper audioTrackHelper;
    private ImageButton btnPlayPause;
    private ImageButton btnSkipOpening;
    private ImageButton btnRewind;
    private ImageButton btnForward;
    private TextView tvCurrentTime;
    private TextView tvTotalTime;
    private SeekBar seekBar;
    private boolean isSeeking = false;

    private EpisodePlaybackTimeCoordinator playbackTimeCoordinator;
    private EpisodeServerUiCoordinator serverUiCoordinator;
    private EpisodePlaybackEngineCoordinator playbackEngineCoordinator;
    private EpisodePlaybackLifecycleCoordinator lifecycleCoordinator;
    private EpisodeDataPresenter episodeDataPresenter;
    private EpisodeSessionTransitionCoordinator sessionTransitionCoordinator;

    private ServerAdapter serverAdapter;
    private List<Server> serverList;
    // Keep the original unfiltered episode data so dialogs and heuristics can inspect all servers
    private JKAnimeScraper.EpisodeData currentEpisodeData;
    private AnimeItem animeItem;
    private int currentServerIndex = -1;
    private boolean isPlaying = false;
    private boolean isUserPaused = false;
    private String currentExoVideoUrl = null;
    private int exoErrorRetryCount = 0;
    private static final int MAX_EXO_ERROR_RETRIES = 2;
    private boolean pageLoadedSuccessfully = false;
    private final Set<Integer> attemptedAutoServerIndexes = new LinkedHashSet<>();
    private EpisodeServerTimeoutController timeoutController;
    private EpisodeProgressSyncCoordinator progressCoordinator;
    private EpisodeFullscreenController fullscreenController;
    private EpisodeExoPlaybackController exoPlaybackController;
    private EpisodePlaybackOrchestrator playbackOrchestrator;
    private EpisodeWebViewSetupHelper webViewSetupHelper;
    private EpisodeWatchedStateCoordinator watchedCoordinator;
    private EpisodePlaybackActionCoordinator playbackActionCoordinator;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable revealPlaybackRunnable = () -> {
        if (!pageLoadedSuccessfully && !isPlaying) return;
        hideLoadingOverlayNow();
    };

    private void hideLoadingOverlayNow() {
        if (visualLoadingHelper != null) {
            visualLoadingHelper.hideLoadingOverlay();
        } else {
            stopLoadingAnimation();
            if (loadingOverlay != null) loadingOverlay.setVisibility(View.GONE);
            if (progressPlayer != null) progressPlayer.setVisibility(View.GONE);
            if (btnFullscreen != null) btnFullscreen.setVisibility(View.VISIBLE);
        }
    }

    private EpisodeVisualLoadingHelper visualLoadingHelper;

    private int serverRetryCount = 0;
    private long exoPlayerPosition = 0;
    private boolean wasExoPlayerPlaying = false;
    private ExoPlayerStallMonitor stallMonitor;

    private EpisodePlayerGestureController gestureController;
    private boolean isFullscreenMode = false;
    private boolean autoEnterFullscreenPending = true;

    private EpisodeNavigationCoordinator navigationCoordinator;
    private EpisodeWebTimingCoordinator webTimingCoordinator;
    private boolean episodeMarkedWatched = false;
    private long webBootstrapGeneration = 0L;
    private long currentServerStartedAtMs = 0L;
    private String currentPlaybackHost = "";

    // Nuevos managers unificados
    private LocalPersistenceManager localPersistenceManager;
    private SyncManager syncManager;
    private boolean managersInitialized = false;
    private final AnimeSourceResolver av1SourceResolver = new AnimeSourceResolver();
    private final EpisodeCrossSourceResolver crossSourceResolver = new EpisodeCrossSourceResolver();
    private boolean runtimeFallbackAttempted = false;
    private boolean currentEpisodeUsesAv1Data = false;
    private EpisodeDataLoader dataLoader;

    private Handler nextEpisodeCountdownHandler = new Handler(Looper.getMainLooper());
    private WebPlaybackProbeController probeController;
    private long nextExoEndCheckTime = 0;
    private boolean webJsEvalInFlight = false;
    private boolean isWebViewBusy = false;
    private long webJsEvalStartedAtMs = 0L;
    private long lastJsExecutionTime = 0L;
    private boolean isActivityPaused = false;
    private boolean replayFromStartRequested = false;
    private boolean ultraStableWebViewMode = true;
    private boolean skipOpeningToastShown = false;

    private EpisodeNextOverlayController nextOverlayController;
    private ImageView ivSeekFeedbackLeft;
    private ImageView ivSeekFeedbackRight;
    private boolean isJKAnimeNativePlayer() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        return EpisodeServerResolver.isJkLikeServer(serverList.get(currentServerIndex));
    }

    private boolean isCurrentServerJkLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        return EpisodeServerResolver.isJkLikeServer(serverList.get(currentServerIndex));
    }

    private boolean isJkLikeServer(@Nullable Server server) {
        return EpisodeServerResolver.isJkLikeServer(server);
    }

    private boolean isJKAnimeDirectUrl(String url) {
        return EpisodeServerResolver.isJKAnimeDirectUrl(url);
    }

    private boolean isAnimeV1Source() {
        return EpisodeUrlHelper.isAnimeV1Source(animeItem);
    }

    private boolean isAnimeAV1Source() {
        return EpisodeUrlHelper.isAnimeAV1Source(animeItem);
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
            replayFromStartRequested = savedInstanceState.getBoolean(ContinueWatchingManager.EXTRA_REPLAY_FROM_START, false);
        }

        setContentView(R.layout.activity_episode_detail);
        initViews();
        setupToolbar();

        // Inicializar managers unificados AHORA (no en handler diferido) para
        // que saveProgressToLocalPersistence funcione desde el primer momento.
        localPersistenceManager = LocalPersistenceManager.getInstance(this);
        syncManager = SyncManager.getInstance(this);
        managersInitialized = true;
        progressCoordinator = new EpisodeProgressSyncCoordinator(this, localPersistenceManager, createProgressSyncCallback());
        fullscreenController = new EpisodeFullscreenController(this, createFullscreenCallback());
        fullscreenController.bindViews(playerContainer, btnFullscreen, toolbar, scrollContent, btnPlayerBack, webViewPlayer, exoPlayerView);
        probeController = new WebPlaybackProbeController(createWebPlaybackProbeCallback());
        navigationCoordinator = new EpisodeNavigationCoordinator(this, createNavigationCallback());
        navigationCoordinator.bindViews(btnPrevEpisode, btnNextEpisode, btnPlayerPrevEpisode, btnPlayerNextEpisode);
        dataLoader = new EpisodeDataLoader(this, createDataLoaderCallback(), crossSourceResolver, av1SourceResolver, executor);
        webTimingCoordinator = new EpisodeWebTimingCoordinator(createWebTimingCallback());
        webTimingCoordinator.setUltraStableWebViewMode(ultraStableWebViewMode);
        exoPlaybackController = new EpisodeExoPlaybackController(createExoPlaybackCallback());
        playbackOrchestrator = new EpisodePlaybackOrchestrator(createPlaybackOrchestratorCallback(), executor);
        webViewSetupHelper = new EpisodeWebViewSetupHelper(createWebViewSetupCallback());
        watchedCoordinator = new EpisodeWatchedStateCoordinator(this, createWatchedCoordinatorCallback(), executor);
        playbackActionCoordinator = new EpisodePlaybackActionCoordinator(createPlaybackActionCallback());
        playbackTimeCoordinator = new EpisodePlaybackTimeCoordinator(createTimeCoordinatorHost());
        serverUiCoordinator = new EpisodeServerUiCoordinator(createServerUiCallback());
        playbackEngineCoordinator = new EpisodePlaybackEngineCoordinator(createPlaybackEngineHost());
        lifecycleCoordinator = new EpisodePlaybackLifecycleCoordinator(createLifecycleHost());
        episodeDataPresenter = new EpisodeDataPresenter(createDataPresenterHost());
        sessionTransitionCoordinator = new EpisodeSessionTransitionCoordinator(createSessionTransitionHost());

        // Defer non-critical initialization to reduce main thread blocking (fixes 1725ms onCreate)
        mainHandler.post(() -> {
            audioOptimizer = new AudioOptimizer(this);
            audioOptimizer.optimizeSystemAudio();
            BufferOptimizer.logBufferStrategy();

            // Inicializar gestor de idioma de audio
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            languageManager = new PlayerLanguageManager(EpisodeDetailActivity.this);
            languageManager.setOnLanguageChangeListener((newLangCode, needsServerReload) -> {
                if (needsServerReload && (isAnimeAV1Source() || isCurrentEpisodeAv1Playback())) {
                    reloadServersByLanguage(newLangCode);
                } else if (!needsServerReload && exoPlayer != null && audioTrackHelper != null) {
                    audioTrackHelper.selectBestAudioTrack(newLangCode);
                }
                updateLanguageBadge();
            });
            Log.d(TAG, "Audio preference loaded: " + languageManager.getCurrentLanguage());
            ultraStableWebViewMode = prefs.getBoolean(PREF_ULTRA_STABLE_WEBVIEW, true);
            if (webTimingCoordinator != null) {
                webTimingCoordinator.setUltraStableWebViewMode(ultraStableWebViewMode);
            }
            Log.d(TAG, "Ultra stable WebView mode: " + ultraStableWebViewMode);
        });

        // Disk cache eviction is already async via executor, call it directly
        evictExpiredDiskCache();

        setupServerRecyclerView();
        setupWebView();
        setupCustomControls();
        setupGestureDetector();

        if (animeItem == null) {
            animeItem = (AnimeItem) getIntent().getSerializableExtra("anime_item");
        }
        replayFromStartRequested = replayFromStartRequested
                || getIntent().getBooleanExtra(ContinueWatchingManager.EXTRA_REPLAY_FROM_START, false);
        if (replayFromStartRequested) {
            exoPlayerPosition = 0L;
            wasExoPlayerPlaying = false;
            if (progressCoordinator != null) {
                progressCoordinator.resetPlaybackPosition();
            }
        }

        if (animeItem != null) {
            com.example.anime.DismissedContinueWatchingManager.undismissAnime(this, animeItem.getTitulo(), animeItem.getDetailUrl());
            // No guardar en Continuar viendo si ya fue visto
            String tmpCleanUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
            if (!WatchedManager.isWatched(this, tmpCleanUrl)) {
                HomeFragment.saveToHistory(this, animeItem);
            }
            enterFullscreenOnEpisodeOpen();
            displayAnimeInfo();
            if (watchedCoordinator != null) watchedCoordinator.reset();
            episodeMarkedWatched = false;
            mainHandler.post(() -> loadEpisodeData());
        } else {
            Toast.makeText(this, "Error: No se recibieron datos del anime", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void enterFullscreenOnEpisodeOpen() {
        if (fullscreenController != null) {
            fullscreenController.enterFullscreenOnEpisodeOpen();
        }
    }

    private void initViews() {
        EpisodeUiInitializer.Views views = EpisodeUiInitializer.bindViews(this, new EpisodeUiInitializer.UiListeners() {
            @Override public void onPlayerBackClicked() { persistProgressAndFinish(); }
            @Override public void onPlayerPrevEpisodeClicked() {
                if (currentEpisodeNumber > 1) navigateToEpisode(currentEpisodeNumber - 1);
            }
            @Override public void onPlayerNextEpisodeClicked() { checkAndNavigateNext(false); }
            @Override public void onToggleFullscreenClicked() { toggleFullscreen(); }
            @Override public void onAnimeDetailClicked() { openAnimeDetail(); }
        });
        assignViewsFromHolder(views);
        initPlaybackMonitors();
        updateFullscreenButtonIcon();
    }

    private void initPlaybackMonitors() {
        visualLoadingHelper = new EpisodeVisualLoadingHelper(
                this,
                loadingOverlay,
                progressPlayer,
                tvLoadingStatus,
                btnFullscreen
        );

        nextOverlayController = new EpisodeNextOverlayController(
                findViewById(R.id.layoutNextEpisodeOverlay),
                findViewById(R.id.tvNextEpisodeLabel),
                findViewById(R.id.tvNextEpisodeCountdown),
                this::isCurrentPlayerAdvancing,
                () -> checkAndNavigateNext(false)
        );

        stallMonitor = new ExoPlayerStallMonitor(this, new ExoPlayerStallMonitor.Callback() {
            @Override public androidx.media3.exoplayer.ExoPlayer getPlayer() { return exoPlayer; }
            @Override public androidx.media3.exoplayer.trackselection.DefaultTrackSelector getTrackSelector() { return exoTrackSelector; }
            @Override public boolean isSeeking() { return isSeeking; }
            @Override public boolean isPageLoadedSuccessfully() { return pageLoadedSuccessfully; }
            @Override public boolean isUserPaused() { return isUserPaused; }
            @Override public boolean isCurrentServerJkLike() { return EpisodeDetailActivity.this.isCurrentServerJkLike(); }
            @Override public void onFallbackToWebView() { fallbackToWebView(); }
            @Override public void onServerLoadFailed() { EpisodeDetailActivity.this.onServerLoadFailed(); }
        });

        timeoutController = new EpisodeServerTimeoutController(serverName -> {
            if (!isPlaying && !isUserPaused && !pageLoadedSuccessfully) {
                Log.w(TAG, "Timeout: " + serverName);
                if (exoPlayer != null && isCurrentEpisodeAv1Playback()) {
                    Log.w(TAG, "ExoPlayer timeout on AV1, falling back to WebView for: " + serverName);
                    fallbackToWebView();
                    return;
                }
                onServerLoadFailed();
            }
        });
    }

    private void assignViewsFromHolder(EpisodeUiInitializer.Views v) {
        toolbar = v.toolbar;
        btnPrevEpisode = v.btnPrevEpisode;
        btnNextEpisode = v.btnNextEpisode;
        playerContainer = v.playerContainer;
        exoPlayerView = v.exoPlayerView;
        webViewPlayer = v.webViewPlayer;
        loadingOverlay = v.loadingOverlay;
        progressPlayer = v.progressPlayer;
        tvLoadingStatus = v.tvLoadingStatus;
        btnFullscreen = v.btnFullscreen;
        scrollContent = v.scrollContent;
        ivThumbnail = v.ivThumbnail;
        tvTitle = v.tvTitle;
        tvEpisode = v.tvEpisode;
        tvSubtitle = v.tvSubtitle;
        tvCurrentServer = v.tvCurrentServer;
        tvServersLabel = v.tvServersLabel;
        tvLatinoBadgeEpisode = v.tvLatinoBadgeEpisode;
        progressBar = v.progressBar;
        rvServers = v.rvServers;
        ivSeekFeedbackLeft = v.ivSeekFeedbackLeft;
        ivSeekFeedbackRight = v.ivSeekFeedbackRight;
        playerTouchOverlay = v.playerTouchOverlay;
        customControlsContainer = v.customControlsContainer;
        btnPlayPause = v.btnPlayPause;
        btnPlayerBack = v.btnPlayerBack;
        btnPlayerPrevEpisode = v.btnPlayerPrevEpisode;
        btnPlayerNextEpisode = v.btnPlayerNextEpisode;
        btnSkipOpening = v.btnSkipOpening;
        btnRewind = v.btnRewind;
        btnForward = v.btnForward;
        tvCurrentTime = v.tvCurrentTime;
        tvTotalTime = v.tvTotalTime;
        seekBar = v.seekBar;
    }

    private EpisodeUiInitializer.Views collectViewsHolder() {
        EpisodeUiInitializer.Views v = new EpisodeUiInitializer.Views();
        v.toolbar = toolbar;
        v.btnPrevEpisode = btnPrevEpisode;
        v.btnNextEpisode = btnNextEpisode;
        v.playerContainer = playerContainer;
        v.exoPlayerView = exoPlayerView;
        v.webViewPlayer = webViewPlayer;
        v.loadingOverlay = loadingOverlay;
        v.progressPlayer = progressPlayer;
        v.tvLoadingStatus = tvLoadingStatus;
        v.btnFullscreen = btnFullscreen;
        v.scrollContent = scrollContent;
        v.ivThumbnail = ivThumbnail;
        v.tvTitle = tvTitle;
        v.tvEpisode = tvEpisode;
        v.tvSubtitle = tvSubtitle;
        v.tvCurrentServer = tvCurrentServer;
        v.tvServersLabel = tvServersLabel;
        v.tvLatinoBadgeEpisode = tvLatinoBadgeEpisode;
        v.progressBar = progressBar;
        v.rvServers = rvServers;
        v.ivSeekFeedbackLeft = ivSeekFeedbackLeft;
        v.ivSeekFeedbackRight = ivSeekFeedbackRight;
        v.playerTouchOverlay = playerTouchOverlay;
        v.customControlsContainer = customControlsContainer;
        v.btnPlayPause = btnPlayPause;
        v.btnPlayerBack = btnPlayerBack;
        v.btnPlayerPrevEpisode = btnPlayerPrevEpisode;
        v.btnPlayerNextEpisode = btnPlayerNextEpisode;
        v.btnSkipOpening = btnSkipOpening;
        v.btnRewind = btnRewind;
        v.btnForward = btnForward;
        v.tvCurrentTime = tvCurrentTime;
        v.tvTotalTime = tvTotalTime;
        v.seekBar = seekBar;
        return v;
    }

    private void openAnimeDetail() {
        if (sessionTransitionCoordinator != null) {
            sessionTransitionCoordinator.openAnimeDetail();
        }
    }

    private void setupEpisodeNavButtons() {
        if (navigationCoordinator != null) {
            navigationCoordinator.setupEpisodeNavButtons();
        }
    }

    private void checkAndNavigateNext(boolean isAutomatic) {
        if (navigationCoordinator != null) {
            navigationCoordinator.checkAndNavigateNext(isAutomatic);
        }
    }

    private void requestNextEpisodeAvailabilityCheck() {
        if (navigationCoordinator != null) {
            navigationCoordinator.requestNextEpisodeAvailabilityCheck();
        }
    }

    private boolean isNextEpisodeKnownAvailable() {
        return navigationCoordinator != null && navigationCoordinator.isNextEpisodeKnownAvailable();
    }

    private void syncNextEpisodeUi() {
        if (navigationCoordinator != null) {
            navigationCoordinator.syncNextEpisodeUi();
        }
    }

    private boolean isAutoNextTriggered() {
        return navigationCoordinator != null && navigationCoordinator.isAutoNextTriggered();
    }

    private void setAutoNextTriggered(boolean triggered) {
        if (navigationCoordinator != null) {
            navigationCoordinator.setAutoNextTriggered(triggered);
        }
    }

    @Nullable
    private Boolean getNextEpisodeAvailable() {
        return navigationCoordinator != null ? navigationCoordinator.getNextEpisodeAvailable() : null;
    }
    private void markCurrentEpisodeWatched() {
        if (watchedCoordinator != null) {
            watchedCoordinator.markCurrentEpisodeWatched();
        }
    }

    private boolean isEpisodeMarkedWatched() {
        return watchedCoordinator != null ? watchedCoordinator.isEpisodeMarkedWatched() : episodeMarkedWatched;
    }

    private boolean tryAcquireWebJsSlot() {
        long now = System.currentTimeMillis();
        if (webJsEvalInFlight) {
            if ((now - webJsEvalStartedAtMs) <= WEB_JS_EVAL_STALE_MS) return false;
            webJsEvalInFlight = false;
        }
        if (!canExecuteJsNow()) return false;
        webJsEvalInFlight = true;
        isWebViewBusy = true;
        webJsEvalStartedAtMs = now;
        return true;
    }

    private void releaseWebJsSlot() {
        webJsEvalInFlight = false;
        isWebViewBusy = false;
    }

    private boolean canExecuteJsNow() {
        long now = System.currentTimeMillis();
        long minInterval = ultraStableWebViewMode
                ? EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_ULTRA_MS
                : EpisodeWebTimingCoordinator.WEB_JS_MIN_INTERVAL_MS;
        if (isWebViewBusy) return false;
        if ((now - lastJsExecutionTime) < minInterval) return false;
        lastJsExecutionTime = now;
        return true;
    }

    private boolean shouldPersistProgress(long currentMs) {
        return progressCoordinator != null && progressCoordinator.shouldPersistProgress(currentMs);
    }

    private boolean isProblematicWebFullscreenServer() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        return EpisodeFullscreenController.isProblematicWebFullscreenServer(serverList.get(currentServerIndex));
    }

    private long getWebBootstrapVerifyIntervalMs() {
        return webTimingCoordinator != null
                ? webTimingCoordinator.getWebBootstrapVerifyIntervalMs()
                : (ultraStableWebViewMode ? 2000L : 1500L);
    }

    private long getPlayPauseSyncDelayMs() {
        return webTimingCoordinator != null
                ? webTimingCoordinator.getPlayPauseSyncDelayMs()
                : (ultraStableWebViewMode ? 900L : 350L);
    }

    private long getProgressAutosaveIntervalMs() {
        return webTimingCoordinator != null
                ? webTimingCoordinator.getProgressAutosaveIntervalMs()
                : (ultraStableWebViewMode ? 10000L : 8000L);
    }

    private void startWebViewProgressMonitor() {
        if (webTimingCoordinator != null) {
            webTimingCoordinator.startWebViewProgressMonitor(webViewPlayer);
        }
    }

    private void setupExoPlayerAutoNext(androidx.media3.exoplayer.ExoPlayer player) {
        if (exoPlaybackController != null) {
            exoPlaybackController.setupPlayer(player);
        }
    }

    private boolean shouldFallbackToWebViewOnExoError(@Nullable androidx.media3.common.PlaybackException error) {
        String currentUrl = (currentServerIndex >= 0 && currentServerIndex < serverList.size() && serverList.get(currentServerIndex) != null)
                ? serverList.get(currentServerIndex).getEmbedUrl()
                : null;
        return EpisodeMediaSourceHelper.shouldFallbackToWebViewOnExoError(
                error,
                isLatinoYTSource(),
                isCurrentEpisodeAv1Playback(),
                currentUrl
        );
    }

    private void stopExoStallMonitor() {
        if (stallMonitor != null) stallMonitor.stop();
    }

    private void startExoStallMonitor() {
        if (stallMonitor != null) stallMonitor.start();
    }

    private void cancelExoLongBufferingCheck() {
        if (stallMonitor != null) stallMonitor.cancelLongBufferingCheck();
    }

    private void setPlayPauseIcon(boolean isPlayingNow) {
        if (btnPlayPause == null) return;
        btnPlayPause.setImageResource(isPlayingNow ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }

    private void syncPlayPauseIconFromCurrentPlayer() {
        if (exoPlayer != null) { setPlayPauseIcon(exoPlayer.isPlaying()); return; }
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_SYNC_PLAY_PAUSE_ICON,
                    value -> { try { boolean playing = value != null && value.replace("\"", "").trim().equals("1"); runOnUiThread(() -> setPlayPauseIcon(playing)); } catch (Exception ignored) {} });
        }
    }

    private void retryExoPlayback(String videoUrl, long positionMs, boolean playWhenReady) {
        if (videoUrl == null || videoUrl.isEmpty() || isFinishing() || isDestroyed()) return;
        try {
            Log.d(TAG, "retryExoPlayback: url=" + videoUrl + " pos=" + positionMs + "ms playWhenReady=" + playWhenReady);
            if (exoPlayer == null) {
                exoPlayerPosition = positionMs;
                wasExoPlayerPlaying = playWhenReady;
                playWithExoPlayer(videoUrl);
                return;
            }

            exoPlayer.setMediaSource(EpisodeMediaSourceHelper.buildMediaSource(this, videoUrl, animeItem, USER_AGENT));
            exoPlayer.prepare();
            if (positionMs > 500) {
                exoPlayer.seekTo(positionMs);
            }
            exoPlayer.setPlayWhenReady(playWhenReady);
            isPlaying = playWhenReady;
            isUserPaused = !playWhenReady;
            runOnUiThread(() -> setPlayPauseIcon(playWhenReady));
            if (playWhenReady) {
                startExoStallMonitor();
            } else {
                stopExoStallMonitor();
            }
        } catch (Exception e) {
            Log.e(TAG, "retryExoPlayback failed: " + e.getMessage(), e);
        }
    }

    private void fallbackToWebView() {
        if (playbackOrchestrator != null) {
            playbackOrchestrator.fallbackToWebView();
        }
    }

    private void startExoPlayerEndChecker() {
        if (exoPlaybackController != null) {
            exoPlaybackController.startExoPlayerEndChecker(exoPlayer);
        }
    }

    private void parseEpisodeUrl() {
        if (sessionTransitionCoordinator != null) {
            sessionTransitionCoordinator.parseEpisodeUrl();
        }
    }

    private void showLanguageSheet() {
        EpisodeLanguageDialogHelper.showLanguageSheet(
                this,
                getSupportFragmentManager(),
                languageManager,
                currentEpisodeData,
                audioTrackHelper,
                exoPlayer != null
        );
    }

    private void updateLanguageBadge() {
        ImageButton btnLanguage = findViewById(R.id.btnLanguage);
        if (btnLanguage != null && languageManager != null) {
            btnLanguage.setContentDescription(
                    "Idioma actual: " + languageManager.getLanguageDisplayName()
            );
        }
    }

    private void reloadServersByLanguage(String langCode) {
        if (episodeDataPresenter != null) {
            episodeDataPresenter.reloadServersByLanguage(langCode);
        }
    }

    private String buildEpisodeUrl(int episodeNumber) {
        return sessionTransitionCoordinator != null
                ? sessionTransitionCoordinator.buildEpisodeUrl(episodeNumber)
                : EpisodeUrlHelper.buildEpisodeUrl(animeBaseUrl, episodeNumber, animeEpisodeUrlSuffix);
    }

    private void returnToOriginAfterFinalEpisode() {
        if (navigationCoordinator != null) {
            navigationCoordinator.returnToOriginAfterFinalEpisode();
        }
    }

    private void navigateToEpisode(int episodeNumber) {
        if (sessionTransitionCoordinator != null) {
            sessionTransitionCoordinator.navigateToEpisode(episodeNumber);
        }
    }

    private void setupCustomControls() {
        EpisodeUiInitializer.setupCustomControls(
                this,
                collectViewsHolder(),
                playbackActionCoordinator,
                new EpisodeUiInitializer.CustomControlsCallbacks() {
                    @Override public void onPlayPauseClicked() { togglePlayPause(); startControlsTimer(); }
                    @Override public void onRewindClicked() { seekBy(-10000); startControlsTimer(); }
                    @Override public void onForwardClicked() { seekBy(10000); startControlsTimer(); }
                    @Override public void onSkipOpeningClicked() {
                        seekBy(87000);
                        if (!skipOpeningToastShown) {
                            skipOpeningToastShown = true;
                            Toast.makeText(EpisodeDetailActivity.this, "Opening saltado OP", Toast.LENGTH_SHORT).show();
                        }
                        startControlsTimer();
                    }
                    @Override public void onLanguageSheetRequested() { showLanguageSheet(); }
                    @Override public void onSeekToPosition(long positionMs) { seekToPosition(positionMs); startControlsTimer(); }
                    @Override public void onSeekTrackingStarted() {
                        isSeeking = true;
                        if (playbackActionCoordinator != null) playbackActionCoordinator.cancelControlsTimer();
                    }
                    @Override public void onSeekProgressChanged(int progress, boolean fromUser) {}
                    @Override public long getVideoDurationMs() { return EpisodeDetailActivity.this.getVideoDurationMs(); }
                    @Override public String formatTime(long millis) { return EpisodeDetailActivity.this.formatTime(millis); }
                    @Override public void syncNextEpisodeUi() { EpisodeDetailActivity.this.syncNextEpisodeUi(); }
                    @Override public void hidePlayerControlsImmediate() { EpisodeDetailActivity.this.hidePlayerControlsImmediate(); }
                }
        );
    }

    private void adjustControlSizesForOrientation() {
        EpisodeUiInitializer.adjustControlSizesForOrientation(this, collectViewsHolder());
    }

    private void setupGestureDetector() {
        gestureController = EpisodeUiInitializer.setupGestureDetector(
                collectViewsHolder(),
                playbackActionCoordinator,
                new EpisodeUiInitializer.GestureCallbacks() {
                    @Override public void onSingleTapToggleControls() { toggleControls(); }
                    @Override public void onSingleTapHideControlsImmediate() { hidePlayerControlsImmediate(); }
                    @Override public boolean areControlsVisible() {
                        return playbackActionCoordinator != null && playbackActionCoordinator.areControlsVisible();
                    }
                    @Override public void onDoubleTapSeek(long millis, boolean forward) { seekBy(millis, false); }
                    @Override public void onDoubleTapTogglePlayPause() { togglePlayPause(); }
                }
        );
    }

    private void togglePlayPause() {
        if (playbackActionCoordinator != null) {
            playbackActionCoordinator.togglePlayPause();
        }
    }

    private void seekBy(long millis) {
        seekBy(millis, true);
    }

    private void seekBy(long millis, boolean showControls) {
        if (playbackActionCoordinator != null) {
            playbackActionCoordinator.seekBy(millis, showControls);
        }
    }

    private void toggleControls() {
        if (playbackActionCoordinator != null) {
            playbackActionCoordinator.toggleControls();
        }
    }

    private void showControlsTemporarily() {
        if (playbackActionCoordinator != null) {
            playbackActionCoordinator.showControlsTemporarily();
        }
    }

    private void startLoadingAnimation() {
        if (visualLoadingHelper != null) visualLoadingHelper.startLoadingAnimation();
    }

    private void stopLoadingAnimation() {
        if (visualLoadingHelper != null) visualLoadingHelper.stopLoadingAnimation();
    }

    private void hidePlayerControlsImmediate() {
        if (playbackActionCoordinator != null) {
            playbackActionCoordinator.hidePlayerControlsImmediate();
        }
    }

    private void startControlsTimer() {
        if (playbackActionCoordinator != null) {
            playbackActionCoordinator.startControlsTimer();
        }
    }

    private boolean isCurrentPlayerAdvancing() {
        return playbackTimeCoordinator != null && playbackTimeCoordinator.isCurrentPlayerAdvancing();
    }

    private boolean isNextEpisodeOverlayShown() {
        return nextOverlayController != null && nextOverlayController.isShown();
    }

    private void startCountdownTicker() {
        if (nextOverlayController != null) {
            nextOverlayController.startCountdownTicker();
        }
    }

    private void stopCountdownTicker() {
        if (nextOverlayController != null) {
            nextOverlayController.stopCountdownTicker();
        }
    }

    private void showNextEpisodeOverlay(int secondsRemaining) {
        if (nextOverlayController != null) {
            nextOverlayController.show(secondsRemaining, currentEpisodeNumber, animeBaseUrl, getNextEpisodeAvailable());
        }
    }

    private void hideNextEpisodeOverlay() {
        if (nextOverlayController != null) {
            nextOverlayController.hide();
        }
    }

    private void syncOverlayForRemainingMs(long remainingMs) {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.syncOverlayForRemainingMs(remainingMs);
        }
    }

    private void syncOverlayFromRealPosition(long durationMs, long positionMs, boolean advancing) {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.syncOverlayFromRealPosition(durationMs, positionMs, advancing);
        }
    }

    private void syncOverlayFromActiveExoPlayer(androidx.media3.common.Player player) {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.syncOverlayFromActiveExoPlayer(player);
        }
    }

    private void invalidatePlaybackTiming() {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.invalidatePlaybackTiming();
        }
    }

    private long getVideoDurationMs() {
        return playbackTimeCoordinator != null ? playbackTimeCoordinator.getVideoDurationMs() : 0L;
    }

    private long getEstimatedRemainingSeconds() {
        return playbackTimeCoordinator != null ? playbackTimeCoordinator.getEstimatedRemainingSeconds() : -1L;
    }

    private long parseTimeToMs(String time) {
        return EpisodePlaybackTimeCoordinator.parseTimeToMs(time);
    }

    private void seekToPosition(long positionMs) {
        if (playbackActionCoordinator != null) {
            playbackActionCoordinator.seekToPosition(positionMs);
        }
    }

    private void updateTimeDisplay() {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.updateTimeDisplay();
        }
    }

    private void updateWebViewTimeFromCache() {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.updateWebViewTimeFromCache();
        }
    }

    /** Polls WebView for current time to update the seekbar and time labels in real time */
    private void refreshWebViewTimeDisplay() {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.refreshWebViewTimeDisplay();
        }
    }

    private void applyWebTimingResult(String result, boolean updateOverlay) {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.applyWebTimingResult(result, updateOverlay);
        }
    }

    private void updateTimeDisplayForCurrentPlayer() {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.updateTimeDisplayForCurrentPlayer();
        }
    }

    private void startTimeUpdater() {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.startTimeUpdater();
        }
    }

    private void stopTimeUpdater() {
        if (playbackTimeCoordinator != null) {
            playbackTimeCoordinator.stopTimeUpdater();
        }
    }

    private String formatTime(long ms) {
        return EpisodePlaybackTimeCoordinator.formatTime(ms);
    }

    private void setupToolbar() {
        EpisodeUiInitializer.setupToolbar(this, toolbar);
    }

    private void setupServerRecyclerView() {
        serverList = new ArrayList<>();
        serverAdapter = EpisodeUiInitializer.setupServerRecyclerView(this, rvServers, serverList, this);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        if (webViewSetupHelper != null && webViewPlayer != null) {
            webViewSetupHelper.setupWebView(webViewPlayer, USER_AGENT);
        }
    }

    private void ensureWebPlaybackStarts(WebView view) {
        if (webViewSetupHelper != null && view != null) {
            webViewSetupHelper.ensureWebPlaybackStarts(view);
        }
    }

    private void forceJKAnimeAutoplay(WebView view) {
        if (webViewSetupHelper != null && view != null) {
            webViewSetupHelper.forceJKAnimeAutoplay(view);
        }
    }

    private void forceWebAutoplayLoop(WebView view) {
        if (probeController != null) {
            probeController.forceWebAutoplayLoop(view);
        }
    }

    private void startWebPlaybackProbe() {
        if (webTimingCoordinator != null) {
            webTimingCoordinator.setLastWebPlaybackProgress(0f, 0L);
        }
        if (probeController != null) {
            probeController.startProbe(webViewPlayer);
        }
    }

    public void cancelWebPlaybackProbe() {
        if (probeController != null) {
            probeController.cancelProbe();
        }
    }

    private boolean isCurrentServerMoonLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        return EpisodeServerResolver.isMoonLikeServer(serverList.get(currentServerIndex));
    }

    private boolean isCurrentServerVoeLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        return EpisodeServerResolver.isVoeLikeServer(serverList.get(currentServerIndex));
    }

    private void displayAnimeInfo() {
        if (episodeDataPresenter != null) {
            episodeDataPresenter.displayAnimeInfo();
        }
    }

    public static void prewarmAV1EpisodeCache(
            android.content.Context context,
            String episodeUrl,
            ExecutorService backgroundExecutor) {
        EpisodeCacheManager.prewarmAV1EpisodeCache(context, episodeUrl, backgroundExecutor);
    }

    private void evictExpiredDiskCache() {
        if (dataLoader != null) {
            dataLoader.evictExpiredDiskCache();
        } else {
            EpisodeCacheManager.evictExpiredDiskCache(this);
        }
    }

    private void applyEpisodeData(JKAnimeScraper.EpisodeData data) {
        if (episodeDataPresenter != null) {
            episodeDataPresenter.applyEpisodeData(data);
        }
    }

    private void loadEpisodeData() {
        if (dataLoader != null) {
            final String episodeUrl = animeItem != null ? animeItem.getDetailUrl() : null;
            dataLoader.loadEpisodeData(episodeUrl, animeItem);
        }
    }

    private boolean isCurrentEpisodeAv1Playback() {
        return isAnimeAV1Source() || currentEpisodeUsesAv1Data;
    }

    private void prefetchNextEpisode() {
        if (dataLoader != null) {
            dataLoader.prefetchNextEpisode(currentEpisodeNumber, animeBaseUrl, animeItem);
        }
    }

    private List<Server> sortServersByPriority(List<Server> servers) {
        return serverUiCoordinator != null ? serverUiCoordinator.sortServersByPriority(servers) : servers;
    }

    private int getAv1ServerPriority(Server server) {
        return EpisodeServerPriorityManager.getAv1ServerPriority(server);
    }

    private boolean isFastStartPreferredServer(Server server) {
        return EpisodeServerPriorityManager.isFastStartPreferredServer(server, isCurrentEpisodeAv1Playback());
    }

    private int findPreferredAv1HlsIndex(List<Server> servers) {
        String langCode = languageManager != null ? languageManager.getCurrentLanguage() : null;
        return EpisodeServerPriorityManager.findPreferredAv1HlsIndex(servers, langCode);
    }

    private boolean isAv1HlsServer(@Nullable Server server) {
        return EpisodeServerPriorityManager.isAv1HlsServer(server);
    }

    private void autoPlayBestServer() {
        if (serverUiCoordinator != null) {
            serverUiCoordinator.autoPlayBestServer();
        }
    }

    private int resolveNextServerIndex() {
        return serverUiCoordinator != null ? serverUiCoordinator.resolveNextServerIndex() : -1;
    }

    private void playServer(int position) {
        if (playbackOrchestrator != null) {
            playbackOrchestrator.playServer(position);
        }
    }

    private boolean isDirectPlayableVideoUrl(String url) {
        return EpisodeServerPriorityManager.isDirectPlayableVideoUrl(url);
    }

    private void playWithWebView(String embedUrl) {
        if (playbackEngineCoordinator != null) {
            playbackEngineCoordinator.playWithWebView(embedUrl);
        }
    }

    private void dispatchCenterTap() {
        if (probeController != null) {
            probeController.dispatchCenterTap(webViewPlayer);
        }
    }

    private void simulateUserTapOnWebViewCenter(boolean oneShot) {
        if (probeController != null) {
            probeController.simulateUserTapOnWebViewCenter(webViewPlayer, oneShot);
        }
    }

    private String prepareEmbedUrlForAutoplay(String url) {
        return EpisodeUrlHelper.prepareEmbedUrlForAutoplay(url);
    }

    private void forceWebAudioUnmuteOnce() {
        if (webTimingCoordinator != null) {
            webTimingCoordinator.forceWebAudioUnmuteOnce(webViewPlayer);
        }
    }

    private boolean isLatinoYTSource() {
        return EpisodeUrlHelper.isLatinoYTSource(animeItem);
    }

    private java.util.Map<String, String> buildPlaybackHeaders(String embedUrl) {
        return EpisodeUrlHelper.buildPlaybackHeaders(animeItem != null ? animeItem.getDetailUrl() : null, embedUrl);
    }

    private void playWithExoPlayer(String videoUrl) {
        if (playbackEngineCoordinator != null) {
            playbackEngineCoordinator.playWithExoPlayer(videoUrl);
        }
    }

    private void showResumeFeedback(long positionMs) {
        if (visualLoadingHelper != null) visualLoadingHelper.showResumeFeedback(positionMs);
    }

    private void maybeAutoEnterFullscreen() {
        if (fullscreenController != null) {
            fullscreenController.maybeAutoEnterFullscreen();
        }
    }

    private void tryNextServer() {
        if (playbackOrchestrator != null) {
            playbackOrchestrator.tryNextServer();
        }
    }

    private void attemptRuntimeFallbackToJk() {
        if (playbackOrchestrator != null) {
            playbackOrchestrator.attemptRuntimeFallbackToJk();
        }
    }

    private void startTimeout() {
        String serverName = (currentServerIndex >= 0 && currentServerIndex < serverList.size())
                ? serverList.get(currentServerIndex).getNombre() : "";
        if (timeoutController != null) {
            timeoutController.startTimeout(serverName, isLatinoYTSource(), serverRetryCount);
        }
    }

    public void cancelTimeout() {
        if (timeoutController != null) {
            timeoutController.cancelTimeout();
        }
    }

    @Override public void onServerClick(Server server, int position) {
        cancelTimeout(); serverAdapter.setSelected(position); exoPlayerPosition = 0; wasExoPlayerPlaying = false;
        isUserPaused = false; exoErrorRetryCount = 0;
        if (exoPlaybackController != null) exoPlaybackController.resetErrorRetryCount();
        attemptedAutoServerIndexes.clear();
        if (webViewPlayer != null) webViewPlayer.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_WINDOW_CONFIRM_OVERRIDE, null);
        playServer(position);
    }

    private void openInBrowser() {
        if (sessionTransitionCoordinator != null) {
            sessionTransitionCoordinator.openInBrowser();
        }
    }

    private void toggleFullscreen() {
        if (fullscreenController != null) {
            fullscreenController.toggleFullscreen();
        }
    }

    private void updateFullscreenButtonIcon() {
        if (fullscreenController != null) {
            fullscreenController.updateFullscreenButtonIcon();
        }
    }

    private void triggerWebVideoFullscreenIfPossible() {
        if (fullscreenController != null) {
            fullscreenController.triggerWebVideoFullscreenIfPossible();
        }
    }

    private void applyWebViewFullscreenStyles(boolean fullscreen) {
        if (fullscreenController != null) {
            fullscreenController.applyWebViewFullscreenStyles(fullscreen);
        }
    }

    private void applyFullscreenLayout() {
        if (fullscreenController != null) {
            fullscreenController.applyFullscreenLayout();
        }
    }

    private void scheduleFullscreenReapply() {
        if (fullscreenController != null) {
            fullscreenController.scheduleFullscreenReapply();
        }
    }

    private void forcePlayerSurfacesToFullscreen() {
        if (fullscreenController != null) {
            fullscreenController.forcePlayerSurfacesToFullscreen();
        }
    }

    private boolean isCurrentServerAlphaLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        return EpisodeFullscreenController.isCurrentServerAlphaLike(serverList.get(currentServerIndex));
    }

    private void applyAlphaFullscreenHack() {
        if (fullscreenController != null) {
            fullscreenController.applyAlphaFullscreenHack();
        }
    }

    private int dpToPx(int dp) { return (int)(dp * getResources().getDisplayMetrics().density); }

    private String getProgressMsKey() { return EpisodePlaybackStorageHelper.getProgressMsKey(animeItem != null ? animeItem.getDetailUrl() : null); }
    private String getProgressMsKey(String detailUrl) { return EpisodePlaybackStorageHelper.getProgressMsKey(detailUrl); }
    private String getProgressSecKey() { return EpisodePlaybackStorageHelper.getProgressSecKey(animeItem != null ? animeItem.getDetailUrl() : null); }
    private String getProgressSecKey(String detailUrl) { return EpisodePlaybackStorageHelper.getProgressSecKey(detailUrl); }

    private String getNormalizedEpisodeIdentity() { return EpisodePlaybackStorageHelper.getNormalizedEpisodeIdentity(animeItem != null ? animeItem.getDetailUrl() : null); }
    private String getNormalizedEpisodeIdentity(String detailUrl) { return EpisodePlaybackStorageHelper.getNormalizedEpisodeIdentity(detailUrl); }

    private String getAnimeBaseUrl(String url) {
        return EpisodeUrlHelper.getAnimeBaseUrl(url);
    }

    private void saveCurrentProgressSnapshot() {
        if (progressCoordinator != null) {
            progressCoordinator.saveCurrentProgressSnapshot();
        }
    }

    private void saveProgressToLocalPersistence(String episodeUrl) {
        saveProgressToLocalPersistence(episodeUrl, false);
    }

    private void saveProgressToLocalPersistence(String episodeUrl, boolean forceCloudSync) {
        if (progressCoordinator != null) {
            progressCoordinator.saveProgressToLocalPersistence(episodeUrl, forceCloudSync);
        }
    }

    private void startProgressAutoSave() {
        if (progressCoordinator != null) {
            progressCoordinator.startProgressAutoSave(getProgressAutosaveIntervalMs());
        }
    }

    private void stopProgressAutoSave() {
        if (progressCoordinator != null) {
            progressCoordinator.stopProgressAutoSave();
        }
    }

    private String getSuccessfulServerUrlKey() {
        return EpisodePlaybackStorageHelper.getSuccessfulServerUrlKey(animeItem != null ? animeItem.getDetailUrl() : null);
    }

    private String getSuccessfulServerNameKey() {
        return EpisodePlaybackStorageHelper.getSuccessfulServerNameKey(animeItem != null ? animeItem.getDetailUrl() : null);
    }

    private String normalizeServerUrl(String url) {
        return EpisodePlaybackStorageHelper.normalizeServerUrl(url);
    }

    private void saveSuccessfulServerPreference() {
        if (serverUiCoordinator != null) {
            serverUiCoordinator.saveSuccessfulServerPreference();
        }
    }

    private void clearSuccessfulServerPreference() {
        if (serverUiCoordinator != null) {
            serverUiCoordinator.clearSuccessfulServerPreference();
        }
    }

    private int getSavedSuccessfulServerIndex() {
        return serverUiCoordinator != null ? serverUiCoordinator.getSavedSuccessfulServerIndex() : -1;
    }

    private void saveProgressMs(long progressMs) {
        if (progressCoordinator != null) {
            progressCoordinator.saveProgressMs(progressMs);
        }
    }

    private void saveProgressMsForUrl(long progressMs, String detailUrl) {
        if (progressCoordinator != null) {
            progressCoordinator.saveProgressMsForUrl(progressMs, detailUrl);
        }
    }

    private void clearProgressForUrl(String detailUrl) {
        if (progressCoordinator != null) {
            progressCoordinator.clearProgressForUrl(detailUrl);
        }
    }

    private long getSavedProgressMs() {
        return progressCoordinator != null ? progressCoordinator.getSavedProgressMs() : 0L;
    }

    private long getSavedProgressMsForUrl(String episodeUrl) {
        return progressCoordinator != null ? progressCoordinator.getSavedProgressMsForUrl(episodeUrl) : 0L;
    }

    private void persistProgressAndFinish() {
        if (progressCoordinator != null) {
            progressCoordinator.persistProgressAndFinish();
        } else {
            finish();
        }
    }

    private void saveWebViewProgress() { saveWebViewProgress(animeItem != null ? animeItem.getDetailUrl() : null); }
    private void saveWebViewProgress(String episodeUrl) {
        if (webTimingCoordinator != null) {
            webTimingCoordinator.saveWebViewProgress(webViewPlayer, episodeUrl);
        }
    }

    private void syncCloudPlaybackProgress(boolean force) {
        if (progressCoordinator != null) {
            progressCoordinator.syncCloudPlaybackProgress(force);
        }
    }

    private void showTryingServerUi(int position, @NonNull String serverName) {
        if (serverUiCoordinator != null) {
            serverUiCoordinator.showTryingServerUi(position, serverName);
        }
    }

    private void showConnectingBackupServerUi() {
        if (serverUiCoordinator != null) {
            serverUiCoordinator.showConnectingBackupServerUi();
        }
    }

    private void showAllServersFailedUi() {
        if (serverUiCoordinator != null) {
            serverUiCoordinator.showAllServersFailedUi();
        }
    }

    private void releaseExoPlayerForFallback() {
        if (playbackEngineCoordinator != null) {
            playbackEngineCoordinator.releaseExoPlayerForFallback();
        } else {
            if (exoPlayerView != null) exoPlayerView.setPlayer(null);
            if (exoPlayer != null) {
                try { exoPlayer.stop(); } catch (Exception ignored) {}
                exoPlayer.release();
                exoPlayer = null;
            }
            wasExoPlayerPlaying = false;
            exoTrackSelector = null;
            audioTrackHelper = null;
        }
    }

    private EpisodePlaybackOrchestrator.Callback createPlaybackOrchestratorCallback() {
        return new EpisodePlaybackOrchestrator.Callback() {
            @Override public boolean isHostFinishing() { return isFinishing(); }
            @Override public boolean isHostDestroyed() { return isDestroyed(); }
            @Override public int getCurrentServerIndex() { return currentServerIndex; }
            @Override public void setCurrentServerIndex(int index) { currentServerIndex = index; }
            @Override public boolean isPlaying() { return isPlaying; }
            @Override public void setPlaying(boolean playing) { isPlaying = playing; }
            @Override public boolean isUserPaused() { return isUserPaused; }
            @Override public void setUserPaused(boolean paused) { isUserPaused = paused; }
            @Override public boolean isPageLoadedSuccessfully() { return pageLoadedSuccessfully; }
            @Override public void setPageLoadedSuccessfully(boolean loaded) { pageLoadedSuccessfully = loaded; }
            @Override public void setAutoNextTriggered(boolean triggered) { EpisodeDetailActivity.this.setAutoNextTriggered(triggered); }
            @Override public void setCurrentServerStartedAtMs(long startedAtMs) { currentServerStartedAtMs = startedAtMs; }
            @Override public List<Server> getServerList() { return serverList; }
            @Override public Set<Integer> getAttemptedAutoServerIndexes() { return attemptedAutoServerIndexes; }
            @Override public void addAttemptedAutoServerIndex(int index) { attemptedAutoServerIndexes.add(index); }
            @Override public void clearAttemptedAutoServerIndexes() { attemptedAutoServerIndexes.clear(); }
            @Override public int getServerRetryCount() { return serverRetryCount; }
            @Override public void setServerRetryCount(int count) { serverRetryCount = count; }
            @Override public boolean isRuntimeFallbackAttempted() { return runtimeFallbackAttempted; }
            @Override public void setRuntimeFallbackAttempted(boolean attempted) { runtimeFallbackAttempted = attempted; }
            @Override public boolean isCurrentEpisodeAv1Playback() { return EpisodeDetailActivity.this.isCurrentEpisodeAv1Playback(); }
            @Override public void setCurrentEpisodeUsesAv1Data(boolean usesAv1) { currentEpisodeUsesAv1Data = usesAv1; }
            @Override public boolean isLatinoYTSource() { return EpisodeDetailActivity.this.isLatinoYTSource(); }
            @Override public boolean isAnimeV1Source() { return EpisodeDetailActivity.this.isAnimeV1Source(); }
            @Override public int resolveNextServerIndex() { return EpisodeDetailActivity.this.resolveNextServerIndex(); }
            @Override public List<Server> sortServersByPriority(List<Server> servers) { return EpisodeDetailActivity.this.sortServersByPriority(servers); }
            @Override @Nullable public AnimeItem getAnimeItem() { return animeItem; }
            @Override public long getExoPlayerPosition() { return exoPlayerPosition; }
            @Override public void setExoPlayerPosition(long positionMs) { exoPlayerPosition = positionMs; }
            @Override public float getLastKnownWebCurrentTimeSec() {
                return webTimingCoordinator != null ? webTimingCoordinator.getLastKnownWebCurrentTimeSec() : 0f;
            }
            @Override public void setLastKnownWebCurrentTimeSec(float sec) {
                if (webTimingCoordinator != null) webTimingCoordinator.setLastKnownWebCurrentTimeSec(sec);
            }
            @Override public void invalidatePlaybackTiming() { EpisodeDetailActivity.this.invalidatePlaybackTiming(); }
            @Override public void incrementWebBootstrapGeneration() { webBootstrapGeneration++; }
            @Override public void removeRevealPlaybackCallbacks() { mainHandler.removeCallbacks(revealPlaybackRunnable); }
            @Override public void resetAutoplayState() {
                if (probeController != null) probeController.resetAutoplayState();
            }
            @Override public void resetWebTimingProgress() {
                if (webTimingCoordinator != null) {
                    webTimingCoordinator.setAudioUnlocked(false);
                    webTimingCoordinator.setLastWebPlaybackProgress(0f, 0L);
                }
            }
            @Override public void resetWebFullscreenState() {
                if (fullscreenController != null) fullscreenController.resetWebFullscreenState();
            }
            @Override public void cancelWebPlaybackProbe() {
                if (probeController != null) probeController.cancelProbe();
            }
            @Override public void setCurrentPlaybackHost(@NonNull String host) { currentPlaybackHost = host; }
            @Override public void hideNextEpisodeOverlay() { EpisodeDetailActivity.this.hideNextEpisodeOverlay(); }
            @Override public void hidePlayerControlsImmediate() { EpisodeDetailActivity.this.hidePlayerControlsImmediate(); }
            @Override public void showTryingServerUi(int position, @NonNull String serverName) {
                EpisodeDetailActivity.this.showTryingServerUi(position, serverName);
            }
            @Override public void showConnectingBackupServerUi() {
                EpisodeDetailActivity.this.showConnectingBackupServerUi();
            }
            @Override public void onAllServersFailed() {
                EpisodeDetailActivity.this.showAllServersFailedUi();
            }
            @Override public void playWithWebView(@NonNull String embedUrl) {
                EpisodeDetailActivity.this.playWithWebView(embedUrl);
            }
            @Override public void playWithExoPlayer(@NonNull String directUrl) {
                EpisodeDetailActivity.this.playWithExoPlayer(directUrl);
            }
            @Override public void stopExoStallMonitor() {
                EpisodeDetailActivity.this.stopExoStallMonitor();
            }
            @Override public void releaseExoPlayer() {
                EpisodeDetailActivity.this.releaseExoPlayerForFallback();
            }
            @Override public void resetErrorRetryCount() {
                exoErrorRetryCount = 0;
                if (exoPlaybackController != null) exoPlaybackController.resetErrorRetryCount();
            }
            @Override public void postDelayedToWebView(@NonNull Runnable r, long delayMs) {
                if (webViewPlayer != null) webViewPlayer.postDelayed(r, delayMs);
            }
            @Override @Nullable public EpisodeDataLoader getDataLoader() { return dataLoader; }
            @Override public void onBackupServersReady(@NonNull List<Server> backupServers, long resumeMs) {
                serverList.clear();
                serverList.addAll(backupServers);
                serverAdapter.notifyDataSetChanged();
                tvServersLabel.setText("Servidores de respaldo (" + serverList.size() + ")");
                if (resumeMs > 0) {
                    exoPlayerPosition = resumeMs;
                    if (webTimingCoordinator != null) {
                        webTimingCoordinator.setLastKnownWebCurrentTimeSec((float)(resumeMs / 1000.0));
                    }
                }
            }
        };
    }

    private EpisodeWebViewSetupHelper.Callback createWebViewSetupCallback() {
        return new EpisodeWebViewSetupHelper.Callback() {
            @Override public boolean isActivityFinishingOrDestroyed() { return EpisodeDetailActivity.this.isFinishing() || EpisodeDetailActivity.this.isDestroyed(); }
            @Override public boolean isWebViewValid(@NonNull WebView view) { return EpisodeDetailActivity.this.webViewPlayer != null && EpisodeDetailActivity.this.webViewPlayer == view; }
            @Override public void onPlayStateChanged(boolean playing) { EpisodeDetailActivity.this.setPlayPauseIcon(playing); }
            @Override public void onCustomViewHidden() {
                if (EpisodeDetailActivity.this.fullscreenController != null) {
                    EpisodeDetailActivity.this.fullscreenController.handleOnHideCustomView();
                }
            }
            @Override public boolean isJKAnimeDirectUrl(@Nullable String url) { return EpisodeDetailActivity.this.isJKAnimeDirectUrl(url); }
            @Override public void onServerLoadFailed() { EpisodeDetailActivity.this.onServerLoadFailed(); }
            @Override public void onServerLoadSuccess() { EpisodeDetailActivity.this.onServerLoadSuccess(); }
            @Override public boolean hasAnimeItem() { return EpisodeDetailActivity.this.animeItem != null; }
            @Override public long getSavedProgressMs() { return EpisodeDetailActivity.this.getSavedProgressMs(); }
            @Override public void showResumeFeedback(long savedMs) { EpisodeDetailActivity.this.showResumeFeedback(savedMs); }
            @Override public boolean isPageLoadedSuccessfully() { return EpisodeDetailActivity.this.pageLoadedSuccessfully; }
            @Override public void setPageLoadedSuccessfully(boolean loaded) { EpisodeDetailActivity.this.pageLoadedSuccessfully = loaded; }
            @Override public boolean isPlaying() { return EpisodeDetailActivity.this.isPlaying; }
            @Override public int getCurrentServerIndex() { return EpisodeDetailActivity.this.currentServerIndex; }
            @Override @Nullable public List<Server> getServerList() { return EpisodeDetailActivity.this.serverList; }
            @Override public void simulateUserTapOnWebViewCenter(boolean oneShot) { EpisodeDetailActivity.this.simulateUserTapOnWebViewCenter(oneShot); }
            @Override public void dispatchCenterTap() { EpisodeDetailActivity.this.dispatchCenterTap(); }
            @Override public boolean isFullscreenMode() { return EpisodeDetailActivity.this.isFullscreenMode; }
            @Override public void scheduleFullscreenReapply() { EpisodeDetailActivity.this.scheduleFullscreenReapply(); }
            @Override public boolean isCurrentServerMoonLike() { return EpisodeDetailActivity.this.isCurrentServerMoonLike(); }
            @Override public boolean isCurrentServerVoeLike() { return EpisodeDetailActivity.this.isCurrentServerVoeLike(); }
            @Override public boolean isUserPaused() { return EpisodeDetailActivity.this.isUserPaused; }
            @NonNull @Override public String getCurrentPlaybackHost() { return EpisodeDetailActivity.this.currentPlaybackHost != null ? EpisodeDetailActivity.this.currentPlaybackHost : ""; }
            @Override public void setCurrentPlaybackHost(@NonNull String host) { EpisodeDetailActivity.this.currentPlaybackHost = host; }
            @Override public long getWebBootstrapGeneration() { return EpisodeDetailActivity.this.webBootstrapGeneration; }
            @Override public long incrementWebBootstrapGeneration() { return ++EpisodeDetailActivity.this.webBootstrapGeneration; }
            @Override public boolean isLatinoYTSource() { return EpisodeDetailActivity.this.isLatinoYTSource(); }
            @Override public boolean isJKAnimeNativePlayer() { return EpisodeDetailActivity.this.isJKAnimeNativePlayer(); }
            @Override public boolean tryAcquireWebJsSlot() { return EpisodeDetailActivity.this.tryAcquireWebJsSlot(); }
            @Override public void releaseWebJsSlot() { EpisodeDetailActivity.this.releaseWebJsSlot(); }
            @Override public long getWebBootstrapVerifyIntervalMs() { return EpisodeDetailActivity.this.getWebBootstrapVerifyIntervalMs(); }
            @Override public void cancelTimeout() { EpisodeDetailActivity.this.cancelTimeout(); }
            @Override public void startWebViewProgressMonitor() { EpisodeDetailActivity.this.startWebViewProgressMonitor(); }
            @Override public void startWebViewEndDetector() { EpisodeDetailActivity.this.startWebViewEndDetector(); }
            @Override public void forceWebAutoplayLoop(@NonNull WebView view) { EpisodeDetailActivity.this.forceWebAutoplayLoop(view); }
            @Override public void runOnUiThread(@NonNull Runnable r) { EpisodeDetailActivity.this.runOnUiThread(r); }
        };
    }

    private EpisodePlaybackActionCoordinator.Callback createPlaybackActionCallback() {
        return new EpisodePlaybackActionCoordinator.Callback() {
            @Override
            public boolean isHostFinishingOrDestroyed() {
                return EpisodeDetailActivity.this.isFinishing() || EpisodeDetailActivity.this.isDestroyed();
            }

            @Nullable
            @Override
            public androidx.media3.exoplayer.ExoPlayer getExoPlayer() {
                return EpisodeDetailActivity.this.exoPlayer;
            }

            @Nullable
            @Override
            public WebView getWebViewPlayer() {
                return EpisodeDetailActivity.this.webViewPlayer;
            }

            @Override
            public boolean isPlaying() {
                return EpisodeDetailActivity.this.isPlaying;
            }

            @Override
            public void setPlaying(boolean playing) {
                EpisodeDetailActivity.this.isPlaying = playing;
            }

            @Override
            public boolean isUserPaused() {
                return EpisodeDetailActivity.this.isUserPaused;
            }

            @Override
            public void setUserPaused(boolean paused) {
                EpisodeDetailActivity.this.isUserPaused = paused;
            }

            @Override
            public void setPlayPauseIcon(boolean isPlaying) {
                EpisodeDetailActivity.this.setPlayPauseIcon(isPlaying);
            }

            @Override
            public void cancelExoLongBufferingCheck() {
                EpisodeDetailActivity.this.cancelExoLongBufferingCheck();
            }

            @Override
            public long getExoPlayerPosition() {
                return EpisodeDetailActivity.this.exoPlayerPosition;
            }

            @Nullable
            @Override
            public String getCurrentExoVideoUrl() {
                return EpisodeDetailActivity.this.currentExoVideoUrl;
            }

            @Override
            public void retryExoPlayback(@NonNull String videoUrl, long positionMs, boolean playWhenReady) {
                EpisodeDetailActivity.this.retryExoPlayback(videoUrl, positionMs, playWhenReady);
            }

            @Override
            public long getPlaybackTimingGeneration() {
                return playbackTimeCoordinator != null ? playbackTimeCoordinator.getPlaybackTimingGeneration() : 0L;
            }

            @Override
            public void applyWebTimingResult(@Nullable String result, boolean updateOverlay) {
                EpisodeDetailActivity.this.applyWebTimingResult(result, updateOverlay);
            }

            @Override
            public void simulateUserTapOnWebViewCenter(boolean oneShot) {
                EpisodeDetailActivity.this.simulateUserTapOnWebViewCenter(oneShot);
            }

            @Override
            public void updateTimeDisplay() {
                EpisodeDetailActivity.this.updateTimeDisplay();
            }

            @Override
            public void updateTimeDisplayForCurrentPlayer() {
                EpisodeDetailActivity.this.updateTimeDisplayForCurrentPlayer();
            }

            @Override
            public void syncOverlayFromRealPosition(long durationMs, long positionMs, boolean isPlaying) {
                EpisodeDetailActivity.this.syncOverlayFromRealPosition(durationMs, positionMs, isPlaying);
            }

            @Override
            public void updatePlayerNavControlsVisibility() {
                EpisodeDetailActivity.this.updatePlayerNavControlsVisibility();
            }

            @Override
            public void runOnUiThread(@NonNull Runnable r) {
                EpisodeDetailActivity.this.runOnUiThread(r);
            }
        };
    }

    private EpisodePlaybackTimeCoordinator.TimeCoordinatorHost createTimeCoordinatorHost() {
        return new EpisodePlaybackTimeCoordinator.TimeCoordinatorHost() {
            @Override
            public androidx.media3.common.Player getExoPlayer() {
                return EpisodeDetailActivity.this.exoPlayer;
            }

            @Override
            public WebView getWebViewPlayer() {
                return EpisodeDetailActivity.this.webViewPlayer;
            }

            @Override
            public TextView getCurrentTimeView() {
                return EpisodeDetailActivity.this.tvCurrentTime;
            }

            @Override
            public TextView getTotalTimeView() {
                return EpisodeDetailActivity.this.tvTotalTime;
            }

            @Override
            public SeekBar getSeekBar() {
                return EpisodeDetailActivity.this.seekBar;
            }

            @Override
            public boolean isSeeking() {
                return EpisodeDetailActivity.this.isSeeking;
            }

            @Override
            public boolean isPlaying() {
                return EpisodeDetailActivity.this.isPlaying;
            }

            @Override
            public EpisodeWebTimingCoordinator getWebTimingCoordinator() {
                return EpisodeDetailActivity.this.webTimingCoordinator;
            }

            @Override
            public EpisodeExoPlaybackController getExoPlaybackController() {
                return EpisodeDetailActivity.this.exoPlaybackController;
            }

            @Override
            public EpisodeNextOverlayController getNextOverlayController() {
                return EpisodeDetailActivity.this.nextOverlayController;
            }

            @Override
            public int getCurrentEpisodeNumber() {
                return EpisodeDetailActivity.this.currentEpisodeNumber;
            }

            @Override
            public String getAnimeBaseUrl() {
                return EpisodeDetailActivity.this.animeBaseUrl;
            }

            @Override
            public Boolean getNextEpisodeAvailable() {
                return EpisodeDetailActivity.this.getNextEpisodeAvailable();
            }

            @Override
            public boolean isEpisodeMarkedWatched() {
                return EpisodeDetailActivity.this.isEpisodeMarkedWatched();
            }

            @Override
            public void markCurrentEpisodeWatched() {
                EpisodeDetailActivity.this.markCurrentEpisodeWatched();
            }
        };
    }

    private EpisodeServerUiCoordinator.Callback createServerUiCallback() {
        return new EpisodeServerUiCoordinator.Callback() {
            @Override public Context getContext() { return EpisodeDetailActivity.this; }
            @Override public ServerAdapter getServerAdapter() { return EpisodeDetailActivity.this.serverAdapter; }
            @Override public List<Server> getServerList() { return EpisodeDetailActivity.this.serverList; }
            @Override public int getCurrentServerIndex() { return EpisodeDetailActivity.this.currentServerIndex; }
            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @Nullable @Override public PlayerLanguageManager getLanguageManager() { return EpisodeDetailActivity.this.languageManager; }
            @NonNull @Override public Set<Integer> getAttemptedAutoServerIndexes() { return EpisodeDetailActivity.this.attemptedAutoServerIndexes; }
            @Override public boolean isCurrentEpisodeAv1Playback() { return EpisodeDetailActivity.this.isCurrentEpisodeAv1Playback(); }
            @Override public boolean isLatinoYTSource() { return EpisodeDetailActivity.this.isLatinoYTSource(); }
            @Override public boolean isPlaying() { return EpisodeDetailActivity.this.isPlaying; }
            @Override public void setPlaying(boolean playing) { EpisodeDetailActivity.this.isPlaying = playing; }
            @Override public boolean isUserPaused() { return EpisodeDetailActivity.this.isUserPaused; }
            @Override public boolean isFullscreenMode() { return EpisodeDetailActivity.this.isFullscreenMode; }
            @Nullable @Override public WebView getWebViewPlayer() { return EpisodeDetailActivity.this.webViewPlayer; }
            @Nullable @Override public View getExoPlayerView() { return EpisodeDetailActivity.this.exoPlayerView; }
            @Nullable @Override public View getLoadingOverlay() { return EpisodeDetailActivity.this.loadingOverlay; }
            @Nullable @Override public View getProgressPlayer() { return EpisodeDetailActivity.this.progressPlayer; }
            @Nullable @Override public TextView getTvLoadingStatus() { return EpisodeDetailActivity.this.tvLoadingStatus; }
            @Nullable @Override public TextView getTvCurrentServer() { return EpisodeDetailActivity.this.tvCurrentServer; }
            @Nullable @Override public ImageButton getBtnPlayPause() { return EpisodeDetailActivity.this.btnPlayPause; }
            @Nullable @Override public View getBtnFullscreen() { return EpisodeDetailActivity.this.btnFullscreen; }
            @Override public void startLoadingAnimation() { EpisodeDetailActivity.this.startLoadingAnimation(); }
            @Override public void stopLoadingAnimation() { EpisodeDetailActivity.this.stopLoadingAnimation(); }
            @Override public void hidePlayerControlsImmediate() { EpisodeDetailActivity.this.hidePlayerControlsImmediate(); }
            @Override public void startTimeUpdater() { EpisodeDetailActivity.this.startTimeUpdater(); }
            @Override public void maybeAutoEnterFullscreen() { EpisodeDetailActivity.this.maybeAutoEnterFullscreen(); }
            @Override public void scheduleFullscreenReapply() { EpisodeDetailActivity.this.scheduleFullscreenReapply(); }
            @Override public void applyWebViewFullscreenStyles(boolean fullscreen) { EpisodeDetailActivity.this.applyWebViewFullscreenStyles(fullscreen); }
            @Override public void triggerWebVideoFullscreenIfPossible() { EpisodeDetailActivity.this.triggerWebVideoFullscreenIfPossible(); }
            @Override public void syncPlayPauseIconFromCurrentPlayer() { EpisodeDetailActivity.this.syncPlayPauseIconFromCurrentPlayer(); }
            @Override public void forceWebAudioUnmuteOnce() { EpisodeDetailActivity.this.forceWebAudioUnmuteOnce(); }
            @Override public void cancelTimeout() { EpisodeDetailActivity.this.cancelTimeout(); }
            @Override public void tryNextServer() { EpisodeDetailActivity.this.tryNextServer(); }
            @Override public void playServer(int position) { EpisodeDetailActivity.this.playServer(position); }
            @Override public void postDelayedRevealPlayback(long delayMs) {
                mainHandler.removeCallbacks(revealPlaybackRunnable);
                mainHandler.postDelayed(revealPlaybackRunnable, delayMs);
            }
            @Override public long getPlayPauseSyncDelayMs() { return EpisodeDetailActivity.this.getPlayPauseSyncDelayMs(); }
        };
    }

    private EpisodePlaybackEngineCoordinator.Host createPlaybackEngineHost() {
        return new EpisodePlaybackEngineCoordinator.Host() {
            @NonNull @Override public Context getContext() { return EpisodeDetailActivity.this; }
            @Nullable @Override public androidx.media3.exoplayer.ExoPlayer getExoPlayer() { return EpisodeDetailActivity.this.exoPlayer; }
            @Override public void setExoPlayer(@Nullable androidx.media3.exoplayer.ExoPlayer player) { EpisodeDetailActivity.this.exoPlayer = player; }
            @Nullable @Override public androidx.media3.ui.PlayerView getExoPlayerView() { return EpisodeDetailActivity.this.exoPlayerView; }
            @Nullable @Override public WebView getWebViewPlayer() { return EpisodeDetailActivity.this.webViewPlayer; }
            @Nullable @Override public androidx.media3.exoplayer.trackselection.DefaultTrackSelector getTrackSelector() { return EpisodeDetailActivity.this.exoTrackSelector; }
            @Override public void setTrackSelector(@Nullable androidx.media3.exoplayer.trackselection.DefaultTrackSelector selector) { EpisodeDetailActivity.this.exoTrackSelector = selector; }
            @Nullable @Override public AudioTrackHelper getAudioTrackHelper() { return EpisodeDetailActivity.this.audioTrackHelper; }
            @Override public void setAudioTrackHelper(@Nullable AudioTrackHelper helper) { EpisodeDetailActivity.this.audioTrackHelper = helper; }
            @Override public void setWasExoPlayerPlaying(boolean playing) { EpisodeDetailActivity.this.wasExoPlayerPlaying = playing; }
            @Override public long getExoPlayerPosition() { return EpisodeDetailActivity.this.exoPlayerPosition; }
            @Override public long getSavedProgressMs() { return EpisodeDetailActivity.this.getSavedProgressMs(); }
            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @NonNull @Override public String getUserAgent() { return EpisodeDetailActivity.this.USER_AGENT; }
            @Override public int getCurrentServerIndex() { return EpisodeDetailActivity.this.currentServerIndex; }
            @Nullable @Override public List<Server> getServerList() { return EpisodeDetailActivity.this.serverList; }
            @Nullable @Override public PlayerLanguageManager getLanguageManager() { return EpisodeDetailActivity.this.languageManager; }
            @Nullable @Override public AudioOptimizer getAudioOptimizer() { return EpisodeDetailActivity.this.audioOptimizer; }
            @Override public long incrementWebBootstrapGeneration() { return ++EpisodeDetailActivity.this.webBootstrapGeneration; }
            @Override public void setCurrentPlaybackHost(@NonNull String host) { EpisodeDetailActivity.this.currentPlaybackHost = host; }
            @Override public void setCurrentExoVideoUrl(@Nullable String url) { EpisodeDetailActivity.this.currentExoVideoUrl = url; }
            @Override public void resetExoErrorRetryCount() {
                EpisodeDetailActivity.this.exoErrorRetryCount = 0;
                if (EpisodeDetailActivity.this.exoPlaybackController != null) {
                    EpisodeDetailActivity.this.exoPlaybackController.resetErrorRetryCount();
                }
            }
            @Override public void setPlaying(boolean isPlaying) { EpisodeDetailActivity.this.isPlaying = isPlaying; }
            @Override public void setUserPaused(boolean isPaused) { EpisodeDetailActivity.this.isUserPaused = isPaused; }
            @Override public void setPageLoadedSuccessfully(boolean loaded) { EpisodeDetailActivity.this.pageLoadedSuccessfully = loaded; }
            @Override public boolean isPlaying() { return EpisodeDetailActivity.this.isPlaying; }
            @Override public boolean isJKAnimeDirectUrl(@Nullable String url) { return EpisodeDetailActivity.this.isJKAnimeDirectUrl(url); }
            @Override public boolean isFullscreenMode() { return EpisodeDetailActivity.this.isFullscreenMode; }
            @Override public void invalidatePlaybackTiming() { EpisodeDetailActivity.this.invalidatePlaybackTiming(); }
            @Override public void stopExoStallMonitor() { EpisodeDetailActivity.this.stopExoStallMonitor(); }
            @Override public void resetStallMonitor() { if (EpisodeDetailActivity.this.stallMonitor != null) EpisodeDetailActivity.this.stallMonitor.reset(); }
            @Override public void stopTimeUpdater() { EpisodeDetailActivity.this.stopTimeUpdater(); }
            @Override public void startTimeUpdater() { EpisodeDetailActivity.this.startTimeUpdater(); }
            @Override public void startTimeout() { EpisodeDetailActivity.this.startTimeout(); }
            @Override public void cancelTimeout() { EpisodeDetailActivity.this.cancelTimeout(); }
            @Override public void startWebPlaybackProbe() { EpisodeDetailActivity.this.startWebPlaybackProbe(); }
            @Override public void cancelWebPlaybackProbe() { EpisodeDetailActivity.this.cancelWebPlaybackProbe(); }
            @Override public void startProgressAutoSave() { EpisodeDetailActivity.this.startProgressAutoSave(); }
            @Override public void showResumeFeedback(long positionMs) { EpisodeDetailActivity.this.showResumeFeedback(positionMs); }
            @Override public void maybeAutoEnterFullscreen() { EpisodeDetailActivity.this.maybeAutoEnterFullscreen(); }
            @Override public void scheduleFullscreenReapply() { EpisodeDetailActivity.this.scheduleFullscreenReapply(); }
            @Override public void hidePlayerControlsImmediate() { EpisodeDetailActivity.this.hidePlayerControlsImmediate(); }
            @Override public void postDelayedRevealPlayback(long delayMs) {
                EpisodeDetailActivity.this.mainHandler.removeCallbacks(EpisodeDetailActivity.this.revealPlaybackRunnable);
                EpisodeDetailActivity.this.mainHandler.postDelayed(EpisodeDetailActivity.this.revealPlaybackRunnable, delayMs);
            }
            @Override public void setServerActive(int index) { if (EpisodeDetailActivity.this.serverAdapter != null) EpisodeDetailActivity.this.serverAdapter.setActive(index); }
            @Nullable @Override public TextView getTvCurrentServer() { return EpisodeDetailActivity.this.tvCurrentServer; }
            @Nullable @Override public ImageButton getBtnPlayPause() { return EpisodeDetailActivity.this.btnPlayPause; }
            @Nullable @Override public View getLoadingOverlay() { return EpisodeDetailActivity.this.loadingOverlay; }
            @Override public void syncPlayPauseIconFromCurrentPlayer() { EpisodeDetailActivity.this.syncPlayPauseIconFromCurrentPlayer(); }
            @Override public long getPlayPauseSyncDelayMs() { return EpisodeDetailActivity.this.getPlayPauseSyncDelayMs(); }
            @Override public void setupExoPlayerAutoNext(@NonNull androidx.media3.exoplayer.ExoPlayer player) { EpisodeDetailActivity.this.setupExoPlayerAutoNext(player); }
            @Override public void stopAllWebMonitors() { if (EpisodeDetailActivity.this.webTimingCoordinator != null) EpisodeDetailActivity.this.webTimingCoordinator.stopAllMonitors(); }
            @Override public void dispatchCenterTap() { EpisodeDetailActivity.this.dispatchCenterTap(); }
            @Override public void simulateUserTapOnWebViewCenter(boolean oneShot) { EpisodeDetailActivity.this.simulateUserTapOnWebViewCenter(oneShot); }
            @Override public void forceWebAutoplayLoop(@NonNull WebView view) { EpisodeDetailActivity.this.forceWebAutoplayLoop(view); }
            @Override public void forceJKAnimeAutoplay(@NonNull WebView view) { EpisodeDetailActivity.this.forceJKAnimeAutoplay(view); }
        };
    }

    private EpisodePlaybackLifecycleCoordinator.Host createLifecycleHost() {
        return new EpisodePlaybackLifecycleCoordinator.Host() {
            @Nullable @Override public androidx.media3.exoplayer.ExoPlayer getExoPlayer() { return EpisodeDetailActivity.this.exoPlayer; }
            @Nullable @Override public WebView getWebViewPlayer() { return EpisodeDetailActivity.this.webViewPlayer; }
            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @Override public void setAnimeItem(@Nullable AnimeItem item) { EpisodeDetailActivity.this.animeItem = item; }
            @Override public long getExoPlayerPosition() { return EpisodeDetailActivity.this.exoPlayerPosition; }
            @Override public void setExoPlayerPosition(long positionMs) { EpisodeDetailActivity.this.exoPlayerPosition = positionMs; }
            @Override public boolean wasExoPlayerPlaying() { return EpisodeDetailActivity.this.wasExoPlayerPlaying; }
            @Override public void setWasExoPlayerPlaying(boolean wasPlaying) { EpisodeDetailActivity.this.wasExoPlayerPlaying = wasPlaying; }
            @Override public boolean isUserPaused() { return EpisodeDetailActivity.this.isUserPaused; }
            @Override public void setUserPaused(boolean paused) { EpisodeDetailActivity.this.isUserPaused = paused; }
            @Override public int getCurrentServerIndex() { return EpisodeDetailActivity.this.currentServerIndex; }
            @Override public void setCurrentServerIndex(int index) { EpisodeDetailActivity.this.currentServerIndex = index; }
            @Nullable @Override public List<Server> getServerList() { return EpisodeDetailActivity.this.serverList; }
            @Override public boolean isReplayFromStartRequested() { return EpisodeDetailActivity.this.replayFromStartRequested; }
            @Override public void setReplayFromStartRequested(boolean requested) { EpisodeDetailActivity.this.replayFromStartRequested = requested; }
            @Override public void setActivityPaused(boolean paused) { EpisodeDetailActivity.this.isActivityPaused = paused; }
            @Override public boolean isActivityPaused() { return EpisodeDetailActivity.this.isActivityPaused; }
            @Override public void stopLoadingAnimation() { EpisodeDetailActivity.this.stopLoadingAnimation(); }
            @Override public void stopTimeUpdater() { EpisodeDetailActivity.this.stopTimeUpdater(); }
            @Override public void startTimeUpdater() { EpisodeDetailActivity.this.startTimeUpdater(); }
            @Override public void stopCountdownTicker() { EpisodeDetailActivity.this.stopCountdownTicker(); }
            @Override public void stopProgressAutoSave() { EpisodeDetailActivity.this.stopProgressAutoSave(); }
            @Override public void stopExoStallMonitor() { EpisodeDetailActivity.this.stopExoStallMonitor(); }
            @Override public void startExoStallMonitor() { EpisodeDetailActivity.this.startExoStallMonitor(); }
            @Override public void cancelExoLongBufferingCheck() { EpisodeDetailActivity.this.cancelExoLongBufferingCheck(); }
            @Override public void stopAllWebMonitors() { if (EpisodeDetailActivity.this.webTimingCoordinator != null) EpisodeDetailActivity.this.webTimingCoordinator.stopAllMonitors(); }
            @Override public void saveCurrentProgressSnapshot() { EpisodeDetailActivity.this.saveCurrentProgressSnapshot(); }
            @Override public void syncCloudPlaybackProgress(boolean force) { EpisodeDetailActivity.this.syncCloudPlaybackProgress(force); }
            @Override public void releaseAudioFocus() { if (EpisodeDetailActivity.this.audioOptimizer != null) EpisodeDetailActivity.this.audioOptimizer.releaseAudioFocus(); }
            @Override public void requestAudioFocus() { if (EpisodeDetailActivity.this.audioOptimizer != null) EpisodeDetailActivity.this.audioOptimizer.requestAudioFocus(); }
            @Override public void setPlayPauseIcon(boolean playing) { EpisodeDetailActivity.this.setPlayPauseIcon(playing); }
            @Override public boolean tryAcquireWebJsSlot() { return EpisodeDetailActivity.this.tryAcquireWebJsSlot(); }
            @Override public void releaseWebJsSlot() { EpisodeDetailActivity.this.releaseWebJsSlot(); }
            @Override public long getSavedProgressMs() { return EpisodeDetailActivity.this.getSavedProgressMs(); }
            @Override public void startWebViewEndDetector() { EpisodeDetailActivity.this.startWebViewEndDetector(); }
            @Override public void startWebViewProgressMonitor() { EpisodeDetailActivity.this.startWebViewProgressMonitor(); }
            @Override public void notifyOverlayResume(boolean isActivityPaused) { if (EpisodeDetailActivity.this.nextOverlayController != null) EpisodeDetailActivity.this.nextOverlayController.onResume(isActivityPaused); }
            @Override public boolean isLastKnownWebPaused() { return EpisodeDetailActivity.this.webTimingCoordinator != null && EpisodeDetailActivity.this.webTimingCoordinator.isLastKnownWebPaused(); }
            @Nullable @Override public String getCurrentServerDirectUrl() { return EpisodeDetailActivity.this.getCurrentServerDirectUrl(); }
            @Override public void playWithExoPlayer(@NonNull String videoUrl) { EpisodeDetailActivity.this.playWithExoPlayer(videoUrl); }
        };
    }

    private EpisodeDataPresenter.Host createDataPresenterHost() {
        return new EpisodeDataPresenter.Host() {
            @NonNull @Override public Context getContext() { return EpisodeDetailActivity.this; }
            @Override public boolean isHostFinishingOrDestroyed() { return EpisodeDetailActivity.this.isFinishing() || EpisodeDetailActivity.this.isDestroyed(); }
            @Nullable @Override public ActionBar getSupportActionBar() { return EpisodeDetailActivity.this.getSupportActionBar(); }
            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @Nullable @Override public PlayerLanguageManager getLanguageManager() { return EpisodeDetailActivity.this.languageManager; }
            @Nullable @Override public ServerAdapter getServerAdapter() { return EpisodeDetailActivity.this.serverAdapter; }
            @Nullable @Override public List<Server> getServerList() { return EpisodeDetailActivity.this.serverList; }
            @Nullable @Override public JKAnimeScraper.EpisodeData getCurrentEpisodeData() { return EpisodeDetailActivity.this.currentEpisodeData; }
            @Override public void setCurrentEpisodeData(@Nullable JKAnimeScraper.EpisodeData data) { EpisodeDetailActivity.this.currentEpisodeData = data; }
            @NonNull @Override public Set<Integer> getAttemptedAutoServerIndexes() { return EpisodeDetailActivity.this.attemptedAutoServerIndexes; }
            @Override public int getCurrentServerIndex() { return EpisodeDetailActivity.this.currentServerIndex; }
            @Override public void setCurrentServerIndex(int index) { EpisodeDetailActivity.this.currentServerIndex = index; }
            @Override public void setServerRetryCount(int count) { EpisodeDetailActivity.this.serverRetryCount = count; }
            @Override public boolean isAnimeAV1Source() { return EpisodeDetailActivity.this.isAnimeAV1Source(); }
            @Override public boolean isCurrentEpisodeAv1Playback() { return EpisodeDetailActivity.this.isCurrentEpisodeAv1Playback(); }
            @Override public int getSavedSuccessfulServerIndex() { return EpisodeDetailActivity.this.getSavedSuccessfulServerIndex(); }
            @Override public int findPreferredAv1HlsIndex(@NonNull List<Server> servers) { return EpisodeDetailActivity.this.findPreferredAv1HlsIndex(servers); }
            @NonNull @Override public List<Server> sortServersByPriority(@NonNull List<Server> servers) { return EpisodeDetailActivity.this.sortServersByPriority(servers); }
            @Override public void autoPlayBestServer() { EpisodeDetailActivity.this.autoPlayBestServer(); }
            @Override public void playServer(int index) { EpisodeDetailActivity.this.playServer(index); }
            @Override public void prefetchNextEpisode() { EpisodeDetailActivity.this.prefetchNextEpisode(); }
            @Override public void parseEpisodeUrl() { EpisodeDetailActivity.this.parseEpisodeUrl(); }
            @Override public void setupEpisodeNavButtons() { EpisodeDetailActivity.this.setupEpisodeNavButtons(); }
            @Nullable @Override public TextView getTvTitle() { return EpisodeDetailActivity.this.tvTitle; }
            @Nullable @Override public TextView getTvEpisode() { return EpisodeDetailActivity.this.tvEpisode; }
            @Nullable @Override public TextView getTvPlayerTitle() { return EpisodeDetailActivity.this.findViewById(R.id.tvPlayerTitle); }
            @Nullable @Override public TextView getTvPlayerEpisode() { return EpisodeDetailActivity.this.findViewById(R.id.tvPlayerEpisode); }
            @Nullable @Override public ImageView getIvThumbnail() { return EpisodeDetailActivity.this.ivThumbnail; }
            @Nullable @Override public ProgressBar getProgressBar() { return EpisodeDetailActivity.this.progressBar; }
            @Nullable @Override public TextView getTvSynopsis() { return EpisodeDetailActivity.this.tvSynopsis; }
            @Nullable @Override public TextView getTvSubtitle() { return EpisodeDetailActivity.this.tvSubtitle; }
            @Nullable @Override public TextView getTvServersLabel() { return EpisodeDetailActivity.this.tvServersLabel; }
            @Nullable @Override public TextView getTvLoadingStatus() { return EpisodeDetailActivity.this.tvLoadingStatus; }
            @Nullable @Override public TextView getTvLatinoBadgeEpisode() { return EpisodeDetailActivity.this.tvLatinoBadgeEpisode; }
        };
    }

    private EpisodeSessionTransitionCoordinator.Host createSessionTransitionHost() {
        return new EpisodeSessionTransitionCoordinator.Host() {
            @NonNull @Override public Context getContext() { return EpisodeDetailActivity.this; }
            @Override public boolean isHostFinishingOrDestroyed() { return EpisodeDetailActivity.this.isFinishing() || EpisodeDetailActivity.this.isDestroyed(); }

            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @Override public void setAnimeItem(@Nullable AnimeItem item) { EpisodeDetailActivity.this.animeItem = item; }
            @NonNull @Override public String getAnimeBaseUrl() { return EpisodeDetailActivity.this.animeBaseUrl; }
            @Override public void setAnimeBaseUrl(@NonNull String url) { EpisodeDetailActivity.this.animeBaseUrl = url; }
            @Override public int getCurrentEpisodeNumber() { return EpisodeDetailActivity.this.currentEpisodeNumber; }
            @Override public void setCurrentEpisodeNumber(int number) { EpisodeDetailActivity.this.currentEpisodeNumber = number; }
            @NonNull @Override public String getAnimeEpisodeUrlSuffix() { return EpisodeDetailActivity.this.animeEpisodeUrlSuffix; }
            @Override public void setAnimeEpisodeUrlSuffix(@NonNull String suffix) { EpisodeDetailActivity.this.animeEpisodeUrlSuffix = suffix; }

            @Override public boolean isFullscreenMode() { return EpisodeDetailActivity.this.isFullscreenMode; }
            @Override public void setAutoEnterFullscreenPending(boolean pending) { EpisodeDetailActivity.this.autoEnterFullscreenPending = pending; }
            @Override public void setExoPlayerPosition(long positionMs) { EpisodeDetailActivity.this.exoPlayerPosition = positionMs; }
            @Override public void setWasExoPlayerPlaying(boolean wasPlaying) { EpisodeDetailActivity.this.wasExoPlayerPlaying = wasPlaying; }
            @Override public void setCurrentServerIndex(int index) { EpisodeDetailActivity.this.currentServerIndex = index; }
            @Override public void setPlaying(boolean playing) { EpisodeDetailActivity.this.isPlaying = playing; }
            @Override public void setRuntimeFallbackAttempted(boolean attempted) { EpisodeDetailActivity.this.runtimeFallbackAttempted = attempted; }
            @Override public void setPageLoadedSuccessfully(boolean loaded) { EpisodeDetailActivity.this.pageLoadedSuccessfully = loaded; }
            @Override public void setEpisodeMarkedWatched(boolean marked) { EpisodeDetailActivity.this.episodeMarkedWatched = marked; }
            @Override public void setSkipOpeningToastShown(boolean shown) { EpisodeDetailActivity.this.skipOpeningToastShown = shown; }

            @Override public void invalidatePlaybackTiming() { EpisodeDetailActivity.this.invalidatePlaybackTiming(); }
            @Override public void saveCurrentProgressSnapshot() { EpisodeDetailActivity.this.saveCurrentProgressSnapshot(); }
            @Override public void cancelTimeout() { EpisodeDetailActivity.this.cancelTimeout(); }
            @Override public void invalidateWebTiming() { if (EpisodeDetailActivity.this.webTimingCoordinator != null) EpisodeDetailActivity.this.webTimingCoordinator.invalidateTiming(); }
            @Override public void stopExoPlayerEndChecker() { if (EpisodeDetailActivity.this.exoPlaybackController != null) EpisodeDetailActivity.this.exoPlaybackController.stopExoPlayerEndChecker(); }
            @Override public void removeNextEpisodeCountdownCallbacks() { EpisodeDetailActivity.this.nextEpisodeCountdownHandler.removeCallbacksAndMessages(null); }
            @Override public void hideNextEpisodeOverlay() { EpisodeDetailActivity.this.hideNextEpisodeOverlay(); }
            @Override public void resetNavigationState() { if (EpisodeDetailActivity.this.navigationCoordinator != null) EpisodeDetailActivity.this.navigationCoordinator.resetNavigationState(); }
            @Override public void resetWatchedCoordinator() { if (EpisodeDetailActivity.this.watchedCoordinator != null) EpisodeDetailActivity.this.watchedCoordinator.reset(); }
            @Override public void releaseExoPlayer() {
                if (EpisodeDetailActivity.this.exoPlayer != null) {
                    EpisodeDetailActivity.this.exoPlayer.release();
                    EpisodeDetailActivity.this.exoPlayer = null;
                    EpisodeDetailActivity.this.audioTrackHelper = null;
                }
            }
            @Override public void resetWebViewToBlank() {
                if (EpisodeDetailActivity.this.webViewPlayer != null) {
                    EpisodeDetailActivity.this.webViewPlayer.loadUrl("about:blank");
                    EpisodeDetailActivity.this.webViewPlayer.setInitialScale(0);
                }
            }
            @Override public void clearServerList() { EpisodeDetailActivity.this.serverList.clear(); }
            @Override public void notifyServerAdapterChanged() { if (EpisodeDetailActivity.this.serverAdapter != null) EpisodeDetailActivity.this.serverAdapter.notifyDataSetChanged(); }

            @Override public void displayAnimeInfo() { EpisodeDetailActivity.this.displayAnimeInfo(); }
            @Override public void updatePlayerTitles(@NonNull String title, @NonNull String episodeText) {
                TextView tvPlayerTitle = EpisodeDetailActivity.this.findViewById(R.id.tvPlayerTitle);
                TextView tvPlayerEpisode = EpisodeDetailActivity.this.findViewById(R.id.tvPlayerEpisode);
                if (tvPlayerTitle != null) tvPlayerTitle.setText(title);
                if (tvPlayerEpisode != null) tvPlayerEpisode.setText(episodeText);
            }
            @Override public void loadEpisodeData() { EpisodeDetailActivity.this.loadEpisodeData(); }
            @Override public void reapplyFullscreen() {
                EpisodeDetailActivity.this.isFullscreenMode = true;
                EpisodeDetailActivity.this.applyFullscreenLayout();
                EpisodeDetailActivity.this.applyWebViewFullscreenStyles(true);
                EpisodeDetailActivity.this.updateFullscreenButtonIcon();
                EpisodeDetailActivity.this.scheduleFullscreenReapply();
            }
            @Override public void scrollToTop() {
                if (EpisodeDetailActivity.this.scrollContent != null) {
                    EpisodeDetailActivity.this.scrollContent.smoothScrollTo(0, 0);
                }
            }

            @Override public void startActivity(@NonNull Intent intent) { EpisodeDetailActivity.this.startActivity(intent); }
        };
    }

    private EpisodeWatchedStateCoordinator.Callback createWatchedCoordinatorCallback() {
        return new EpisodeWatchedStateCoordinator.Callback() {
            @Override public boolean isHostFinishingOrDestroyed() { return EpisodeDetailActivity.this.isFinishing() || EpisodeDetailActivity.this.isDestroyed(); }
            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @Override public int getCurrentEpisodeNumber() { return EpisodeDetailActivity.this.currentEpisodeNumber; }
            @Override public void setNextEpisodeAvailable(@Nullable Boolean available, @NonNull String nextUrl) {
                if (EpisodeDetailActivity.this.navigationCoordinator != null) {
                    EpisodeDetailActivity.this.navigationCoordinator.setNextEpisodeAvailable(available, nextUrl);
                }
            }
            @Override public void syncNextEpisodeUi() { EpisodeDetailActivity.this.syncNextEpisodeUi(); }
            @Override public boolean isNextEpisodeOverlayShown() { return EpisodeDetailActivity.this.isNextEpisodeOverlayShown(); }
            @Override public void hideNextEpisodeOverlay() { EpisodeDetailActivity.this.hideNextEpisodeOverlay(); }
        };
    }

    private EpisodeExoPlaybackController.Callback createExoPlaybackCallback() {
        return new EpisodeExoPlaybackController.Callback() {
            @Override public boolean isUserPaused() { return isUserPaused; }
            @Override public void setUserPaused(boolean paused) { isUserPaused = paused; }
            @Override public boolean isPlaying() { return isPlaying; }
            @Override public void setPlaying(boolean playing) { isPlaying = playing; }
            @Override public boolean isPageLoadedSuccessfully() { return pageLoadedSuccessfully; }
            @Override public void setPageLoadedSuccessfully(boolean loaded) { pageLoadedSuccessfully = loaded; }
            @Override public boolean isEpisodeMarkedWatched() { return EpisodeDetailActivity.this.isEpisodeMarkedWatched(); }
            @Override public void onMarkEpisodeWatched() {
                mainHandler.post(EpisodeDetailActivity.this::markCurrentEpisodeWatched);
            }
            @Override public boolean isAutoNextTriggered() { return EpisodeDetailActivity.this.isAutoNextTriggered(); }
            @Override public void onTriggerAutoNext() {
                EpisodeDetailActivity.this.setAutoNextTriggered(true);
                mainHandler.post(() -> {
                    hideNextEpisodeOverlay();
                    checkAndNavigateNext(true);
                });
            }
            @Override @Nullable public Boolean getNextEpisodeAvailable() {
                return EpisodeDetailActivity.this.getNextEpisodeAvailable();
            }
            @Override public void onServerLoadSuccess() {
                EpisodeDetailActivity.this.onServerLoadSuccess();
            }
            @Override public void onServerLoadFailed() {
                EpisodeDetailActivity.this.onServerLoadFailed();
            }
            @Override public void onHideLoadingOverlay() {
                EpisodeDetailActivity.this.hideLoadingOverlayNow();
            }
            @Override public void onSaveDuration(long durationMs) {
                if (animeItem != null) {
                    ContinueWatchingManager.saveDurationMs(EpisodeDetailActivity.this, animeItem.getDetailUrl(), durationMs);
                }
            }
            @Override public void onSyncOverlayFromRealPosition(long durationMs, long currentPosMs, boolean isPlaying) {
                EpisodeDetailActivity.this.syncOverlayFromRealPosition(durationMs, currentPosMs, isPlaying);
            }
            @Override public void onUpdateTimeDisplay() {
                EpisodeDetailActivity.this.updateTimeDisplay();
            }
            @Override public void onStartTimeUpdater() {
                EpisodeDetailActivity.this.startTimeUpdater();
            }
            @Override public void onSetPlayPauseIcon(boolean isPlaying) {
                EpisodeDetailActivity.this.setPlayPauseIcon(isPlaying);
            }
            @Override public void onResetControlsTimeout() {
                if (EpisodeDetailActivity.this.playbackActionCoordinator != null) {
                    EpisodeDetailActivity.this.playbackActionCoordinator.startControlsTimer(3000L);
                }
            }
            @Override public boolean isControlsVisible() {
                return EpisodeDetailActivity.this.playbackActionCoordinator != null && EpisodeDetailActivity.this.playbackActionCoordinator.isControlsVisible();
            }
            @Override public void onFallbackToWebView() {
                EpisodeDetailActivity.this.fallbackToWebView();
            }
            @Override public void onRetryExoPlayback(@NonNull String videoUrl, long positionMs) {
                EpisodeDetailActivity.this.retryExoPlayback(videoUrl, positionMs, true);
            }
            @Override @Nullable public String getCurrentExoVideoUrl() {
                return currentExoVideoUrl;
            }
            @Override public long getExoPlayerPosition() {
                return exoPlayerPosition;
            }
            @Override public void setExoPlayerPosition(long positionMs) {
                exoPlayerPosition = positionMs;
            }
            @Override public long getSavedProgressMs() {
                return EpisodeDetailActivity.this.getSavedProgressMs();
            }
            @Override public boolean shouldFallbackToWebViewOnExoError(@Nullable androidx.media3.common.PlaybackException error) {
                return EpisodeDetailActivity.this.shouldFallbackToWebViewOnExoError(error);
            }
            @Override public boolean isCurrentEpisodeAv1Playback() {
                return EpisodeDetailActivity.this.isCurrentEpisodeAv1Playback();
            }
            @Override public boolean isLatinoYTSource() {
                return EpisodeDetailActivity.this.isLatinoYTSource();
            }
            @Override public void onTracksChanged(@NonNull androidx.media3.common.Tracks tracks) {
                if (audioTrackHelper != null && languageManager != null) {
                    List<AudioLanguage> available = audioTrackHelper.getAvailableAudioTracks();
                    if (!available.isEmpty()) {
                        audioTrackHelper.selectBestAudioTrack(languageManager.getCurrentLanguage());
                    }
                }
            }
            @Override public void onStallBuffering() {
                if (stallMonitor != null) stallMonitor.onBuffering();
            }
            @Override public void onStallReady() {
                if (stallMonitor != null) stallMonitor.onReady();
            }
            @Override public void onStartStallMonitor() {
                EpisodeDetailActivity.this.startExoStallMonitor();
            }
            @Override public void onStopStallMonitor() {
                EpisodeDetailActivity.this.stopExoStallMonitor();
            }
            @Override public void onCancelLongBufferingCheck() {
                EpisodeDetailActivity.this.cancelExoLongBufferingCheck();
            }
            @Override public void onCancelTimeout() {
                EpisodeDetailActivity.this.cancelTimeout();
            }
        };
    }

    private EpisodeWebTimingCoordinator.Callback createWebTimingCallback() {
        return new EpisodeWebTimingCoordinator.Callback() {
            @Override public boolean isPlaying() { return isPlaying; }
            @Override public boolean isUserPaused() { return isUserPaused; }
            @Override public boolean isSeeking() { return isSeeking; }
            @Override public boolean isActivityPaused() { return isActivityPaused; }
            @Override public boolean isAutoNextTriggered() { return EpisodeDetailActivity.this.isAutoNextTriggered(); }
            @Override @Nullable public Boolean getNextEpisodeAvailable() { return EpisodeDetailActivity.this.getNextEpisodeAvailable(); }
            @Override public boolean isEpisodeMarkedWatched() { return EpisodeDetailActivity.this.isEpisodeMarkedWatched(); }
            @Override public boolean tryAcquireWebJsSlot() { return EpisodeDetailActivity.this.tryAcquireWebJsSlot(); }
            @Override public void releaseWebJsSlot() { EpisodeDetailActivity.this.releaseWebJsSlot(); }
            @Override public void onRealTimingUpdated(float currentSec, float durationSec, boolean paused, boolean updateOverlay) {
                isPlaying = !paused;
                isUserPaused = paused;
                runOnUiThread(() -> setPlayPauseIcon(!paused));
                runOnUiThread(() -> {
                    updateWebViewTimeFromCache();
                    if (updateOverlay && durationSec > 0f && currentSec >= 0f) {
                        syncOverlayFromRealPosition((long) (durationSec * 1000f), (long) (currentSec * 1000f), !paused);
                    }
                });
            }
            @Override public void onMarkEpisodeWatched() {
                mainHandler.post(EpisodeDetailActivity.this::markCurrentEpisodeWatched);
            }
            @Override public void onTriggerAutoNext() {
                EpisodeDetailActivity.this.setAutoNextTriggered(true);
                mainHandler.post(() -> {
                    hideNextEpisodeOverlay();
                    checkAndNavigateNext(true);
                });
            }
            @Override public void onReturnToOriginAfterFinalEpisode() {
                mainHandler.post(EpisodeDetailActivity.this::returnToOriginAfterFinalEpisode);
            }
            @Override public void onSaveDuration(long durationMs) {
                if (animeItem != null) {
                    ContinueWatchingManager.saveDurationMs(EpisodeDetailActivity.this, animeItem.getDetailUrl(), durationMs);
                }
            }
            @Override public void onSaveProgressMs(long progressMs, @NonNull String episodeUrl) {
                EpisodeDetailActivity.this.saveProgressMsForUrl(progressMs, episodeUrl);
            }
            @Override public boolean shouldPersistProgress(long currentMs) {
                return EpisodeDetailActivity.this.shouldPersistProgress(currentMs);
            }
        };
    }

    private EpisodeFullscreenController.FullscreenCallback createFullscreenCallback() {
        return new EpisodeFullscreenController.FullscreenCallback() {
            @Override
            public boolean isControlsVisible() {
                return EpisodeDetailActivity.this.playbackActionCoordinator != null && EpisodeDetailActivity.this.playbackActionCoordinator.isControlsVisible();
            }

            @Override
            public boolean isUltraStableWebViewMode() {
                return ultraStableWebViewMode;
            }

            @Override
            public boolean isWebPlayerVisible() {
                return webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE;
            }

            @Override
            public boolean tryAcquireWebJsSlot() {
                return EpisodeDetailActivity.this.tryAcquireWebJsSlot();
            }

            @Override
            public void releaseWebJsSlot() {
                EpisodeDetailActivity.this.releaseWebJsSlot();
            }

            @Override
            public boolean isProblematicWebFullscreenServer() {
                return EpisodeDetailActivity.this.isProblematicWebFullscreenServer();
            }

            @Override
            public boolean isCurrentServerAlphaLike() {
                return EpisodeDetailActivity.this.isCurrentServerAlphaLike();
            }

            @Override
            public void postWebAudioUnmute(long delayMs) {
                if (webViewPlayer != null) {
                    webViewPlayer.postDelayed(EpisodeDetailActivity.this::forceWebAudioUnmuteOnce, delayMs);
                }
            }

            @Override
            public boolean isActivityFinishingOrDestroyed() {
                return isFinishing() || isDestroyed();
            }

            @Override
            public void onFullscreenChanged(boolean isFullscreen) {
                isFullscreenMode = isFullscreen;
            }
        };
    }

    private EpisodeProgressSyncCoordinator.SyncCallback createProgressSyncCallback() {
        return new EpisodeProgressSyncCoordinator.SyncCallback() {
            @Nullable
            @Override
            public AnimeItem getAnimeItem() {
                return animeItem;
            }

            @Override
            public int getCurrentEpisodeNumber() {
                return currentEpisodeNumber;
            }

            @Override
            public boolean isManagersInitialized() {
                return managersInitialized;
            }

            @Override
            public boolean isPlaying() {
                return isPlaying;
            }

            @Override
            public boolean isExoPlayerActive() {
                return exoPlayer != null;
            }

            @Override
            public boolean isWebPlayerActive() {
                return webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE;
            }

            @Override
            public long getExoPosition() {
                return exoPlayer != null ? exoPlayer.getCurrentPosition() : 0L;
            }

            @Override
            public long getExoDuration() {
                return exoPlayer != null ? exoPlayer.getDuration() : 0L;
            }

            @Override
            public float getWebCurrentTimeSec() {
                return webTimingCoordinator != null ? webTimingCoordinator.getLastKnownWebCurrentTimeSec() : 0f;
            }

            @Override
            public float getWebDurationSec() {
                return webTimingCoordinator != null ? webTimingCoordinator.getLastKnownWebDurationSec() : 0f;
            }

            @Override
            public boolean isWebJsEvalInFlight() {
                return webJsEvalInFlight;
            }

            @Override
            public long getLastWebPlaybackProgressAt() {
                return webTimingCoordinator != null ? webTimingCoordinator.getLastWebPlaybackProgressAt() : 0L;
            }

            @Override
            public boolean isReplayFromStartRequested() {
                return replayFromStartRequested;
            }

            @Override
            public boolean isEpisodeMarkedWatched() {
                return EpisodeDetailActivity.this.isEpisodeMarkedWatched();
            }

            @Override
            public long getVideoDurationMs() {
                return EpisodeDetailActivity.this.getVideoDurationMs();
            }

            @Override
            public void onBridgeToHistory(@NonNull AnimeItem item) {
                HomeFragment.saveToHistory(EpisodeDetailActivity.this, item);
            }

            @Override
            public void onThreshold5PercentReached() {
                checkAndMarkPendingWatchedEpisode();
            }

            @Override
            public void onMarkEpisodeWatched() {
                markCurrentEpisodeWatched();
            }

            @Override
            public void onSaveWebViewProgress(@Nullable String episodeUrl) {
                saveWebViewProgress(episodeUrl);
            }

            @Override
            public void evaluateWebJavascript(@NonNull String script, @NonNull ValueCallback<String> callback) {
                if (webViewPlayer != null) {
                    webViewPlayer.evaluateJavascript(script, callback);
                }
            }

            @Override
            public boolean isActivityFinishingOrDestroyed() {
                return isFinishing() || isDestroyed();
            }

            @Override
            public void finishActivity() {
                finish();
            }
        };
    }

    private WebPlaybackProbeController.ProbeCallback createWebPlaybackProbeCallback() {
        return new WebPlaybackProbeController.ProbeCallback() {
            @Override public boolean isPlaying() { return isPlaying; }
            @Override public boolean isUserPaused() { return isUserPaused; }
            @Override public boolean isLastKnownWebPaused() { return webTimingCoordinator != null && webTimingCoordinator.isLastKnownWebPaused(); }
            @Override public boolean isUltraStableWebViewMode() { return ultraStableWebViewMode; }
            @Override public boolean tryAcquireWebJsSlot() { return EpisodeDetailActivity.this.tryAcquireWebJsSlot(); }
            @Override public void releaseWebJsSlot() { EpisodeDetailActivity.this.releaseWebJsSlot(); }
            @Override public float getLastKnownWebCurrentTimeSec() { return webTimingCoordinator != null ? webTimingCoordinator.getLastKnownWebCurrentTimeSec() : 0f; }
            @Override public long getLastWebPlaybackProgressAt() { return webTimingCoordinator != null ? webTimingCoordinator.getLastWebPlaybackProgressAt() : 0L; }
            @Override public void onWebPlaybackProgress(float currentSec, long progressAtMs) {
                if (webTimingCoordinator != null) {
                    webTimingCoordinator.setLastWebPlaybackProgress(currentSec, progressAtMs);
                }
            }
            @Override public boolean isCurrentServerMoonLike() { return EpisodeDetailActivity.this.isCurrentServerMoonLike(); }
            @Override public long getCurrentServerStartedAtMs() { return currentServerStartedAtMs; }
            @Nullable @Override public String getCurrentPlaybackHost() { return currentPlaybackHost; }
            @Override public void onPlaybackStarted() {
                cancelTimeout();
                onServerLoadSuccess();
                startWebViewProgressMonitor();
                startWebViewEndDetector();
            }
            @Override public void onPlaybackStallTimeout() {
                onServerLoadFailed();
            }
        };
    }

    private EpisodeNavigationCoordinator.Callback createNavigationCallback() {
        return new EpisodeNavigationCoordinator.Callback() {
            @Override public boolean isHostFinishing() { return isFinishing(); }
            @Override public boolean isHostDestroyed() { return isDestroyed(); }
            @Override public int getCurrentEpisodeNumber() { return currentEpisodeNumber; }
            @Override public String getAnimeBaseUrl() { return animeBaseUrl; }
            @Nullable @Override public AnimeItem getAnimeItem() { return animeItem; }
            @Override public String buildEpisodeUrl(int episodeNumber) {
                return EpisodeDetailActivity.this.buildEpisodeUrl(episodeNumber);
            }
            @Override public boolean isEpisodeMarkedWatched() { return EpisodeDetailActivity.this.isEpisodeMarkedWatched(); }
            @Override public long getPlaybackDurationMs() {
                return exoPlayer != null ? exoPlayer.getDuration() : (webTimingCoordinator != null ? (long) (webTimingCoordinator.getLastKnownWebDurationSec() * 1000f) : 0L);
            }
            @Override public long getPlaybackCurrentPositionMs() {
                return exoPlayer != null ? exoPlayer.getCurrentPosition() : (webTimingCoordinator != null ? (long) (webTimingCoordinator.getLastKnownWebCurrentTimeSec() * 1000f) : 0L);
            }
            @Override public void savePendingWatchedEpisode(String url, String title) {
                EpisodeDetailActivity.this.savePendingWatchedEpisode(url, title);
            }
            @Override public void markCurrentEpisodeWatched() {
                EpisodeDetailActivity.this.markCurrentEpisodeWatched();
            }
            @Override public void saveCurrentProgressSnapshot() {
                EpisodeDetailActivity.this.saveCurrentProgressSnapshot();
            }
            @Override public void hideNextEpisodeOverlay() {
                EpisodeDetailActivity.this.hideNextEpisodeOverlay();
            }
            @Override public void onNavigateToEpisode(int episodeNumber) {
                navigateToEpisode(episodeNumber);
            }
            @Override public void onReturnToOrigin() {
                if (isTaskRoot()) {
                    syncCloudPlaybackProgress(true);
                    Intent intent = new Intent(EpisodeDetailActivity.this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                    finish();
                    return;
                }
                persistProgressAndFinish();
            }
        };
    }

    private EpisodeDataLoader.Callback createDataLoaderCallback() {
        return new EpisodeDataLoader.Callback() {
            @Override
            public boolean isHostFinishingOrDestroyed() {
                return isFinishing() || isDestroyed();
            }

            @Override
            public void onLoadStarted() {
                progressBar.setVisibility(View.VISIBLE);
                tvServersLabel.setText(R.string.loading_servers);
                tvLoadingStatus.setText(R.string.loading_servers);
                runtimeFallbackAttempted = false;
            }

            @Override
            public void onEpisodeDataLoaded(@NonNull JKAnimeScraper.EpisodeData data, boolean fromAv1) {
                currentEpisodeUsesAv1Data = fromAv1;
                currentEpisodeData = data;
                applyEpisodeData(data);
            }

            @Override
            public void onEpisodeDataError(@NonNull Exception error) {
                progressBar.setVisibility(View.GONE);
                tvServersLabel.setText(R.string.no_servers);
                tvLoadingStatus.setText("Error: " + error.getMessage());
                Toast.makeText(EpisodeDetailActivity.this, "Error: " + error.getMessage(), Toast.LENGTH_LONG).show();
            }

            @Override
            public String buildEpisodeUrl(int episodeNumber) {
                return EpisodeDetailActivity.this.buildEpisodeUrl(episodeNumber);
            }
        };
    }

    @Override protected void onPause() {
        if (lifecycleCoordinator != null) {
            lifecycleCoordinator.onPause();
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (lifecycleCoordinator != null) {
            lifecycleCoordinator.onResume();
        }
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (lifecycleCoordinator != null) {
            lifecycleCoordinator.onSaveInstanceState(outState);
        }
    }

    @Override protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        if (lifecycleCoordinator != null) {
            lifecycleCoordinator.onRestoreInstanceState(savedInstanceState);
        }
    }

    @Override
    @SuppressLint("GestureBackNavigation")
    public void onBackPressed() {
        if (fullscreenController != null && fullscreenController.handleBackPressedCustomView()) {
            return;
        }
        persistProgressAndFinish();
    }
@Override public void onConfigurationChanged(Configuration newConfig) {
    super.onConfigurationChanged(newConfig);
    adjustControlSizesForOrientation();
    if (fullscreenController != null) {
        fullscreenController.handleConfigurationChanged(newConfig);
    }
    if (playbackActionCoordinator != null && playbackActionCoordinator.isControlsVisible()) {
        updatePlayerNavControlsVisibility();
    }
}

    private void updatePlayerNavControlsVisibility() {
        if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.VISIBLE);
        if (navigationCoordinator != null) {
            navigationCoordinator.updatePlayerNavControlsVisibility();
        }
    }

    @Override protected void onStop() {
        super.onStop();
        if (lifecycleCoordinator != null) {
            lifecycleCoordinator.onStop();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        if (lifecycleCoordinator != null) {
            lifecycleCoordinator.onStart();
        }
    }

    private String getCurrentServerDirectUrl() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return null;
        return EpisodeUrlHelper.getCurrentServerDirectUrl(serverList.get(currentServerIndex), isLatinoYTSource());
    }

    @Override protected void onDestroy() {
        ContinueWatchingTracker.setPlaybackSessionActive(false);
        stopLoadingAnimation();
        stopTimeUpdater(); stopCountdownTicker(); stopProgressAutoSave();
        stopExoStallMonitor();
        cancelExoLongBufferingCheck();
        if (stallMonitor != null) stallMonitor.release();
        if (visualLoadingHelper != null) visualLoadingHelper.release();
        if (timeoutController != null) timeoutController.release();
        if (fullscreenController != null) fullscreenController.release();
        if (progressCoordinator != null) progressCoordinator.release();
        if (gestureController != null) gestureController.cancelPendingSingleTap();
        if (webTimingCoordinator != null) webTimingCoordinator.release();
        if (exoPlaybackController != null) exoPlaybackController.release();
        if (playbackOrchestrator != null) playbackOrchestrator.release();
        nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
        if (probeController != null) probeController.release();
        mainHandler.removeCallbacksAndMessages(null);
        if (playbackActionCoordinator != null) playbackActionCoordinator.destroy();
        if (playbackTimeCoordinator != null) playbackTimeCoordinator.destroy();
        if (serverUiCoordinator != null) serverUiCoordinator.release();
        if (playbackEngineCoordinator != null) playbackEngineCoordinator.release();
        cancelTimeout();
        if (webViewPlayer != null) {
            try { webViewPlayer.removeJavascriptInterface("Android"); } catch (Exception ignored) {}
            ViewGroup p = (ViewGroup) webViewPlayer.getParent();
            if (p != null) p.removeView(webViewPlayer);
            webViewPlayer.stopLoading();
            webViewPlayer.destroy();
        }
        if (exoPlayer != null) {
            if (exoPlayerView != null) exoPlayerView.setPlayer(null);
            exoPlayer.release();
        }
        if (audioOptimizer != null) {
            audioOptimizer.releaseAudioFocus();
        }
        executor.shutdown();
        super.onDestroy();
    }

    // ==================== MÃƒâ€°TODOS PÃƒÅ¡BLICOS ====================

    public MaterialButton getBtnNextEpisode() { return btnNextEpisode; }
    public ImageButton getBtnPlayPause() { return btnPlayPause; }
    public void startTimeoutTimer() { startTimeout(); }
    public void restoreVideoProgress() {}

    public void reloadForNewEpisode(AnimeItem newItem) {
        if (sessionTransitionCoordinator != null) {
            sessionTransitionCoordinator.reloadForNewEpisode(newItem);
        }
    }

    public void enterWebViewFullscreen(View view, android.webkit.WebChromeClient.CustomViewCallback callback) {
        if (fullscreenController != null) {
            fullscreenController.enterWebViewFullscreen(view, callback);
        }
    }

    public void exitWebViewFullscreen() {
        if (fullscreenController != null) {
            fullscreenController.exitWebViewFullscreen();
        }
    }

    public void onServerLoadSuccess() {
        if (serverUiCoordinator != null) {
            serverUiCoordinator.onServerLoadSuccess();
        }
    }

    public void onServerLoadFailed() {
        if (serverUiCoordinator != null) {
            serverUiCoordinator.onServerLoadFailed();
        }
    }

    public void startWebViewEndDetector() {
        if (webTimingCoordinator != null) {
            webTimingCoordinator.startWebViewEndDetector(webViewPlayer);
        }
    }

    private void savePendingWatchedEpisode(String url, String title) {
        if (watchedCoordinator != null) {
            watchedCoordinator.savePendingWatchedEpisode(url, title);
        } else {
            EpisodePlaybackStorageHelper.savePendingWatchedEpisode(this, url, title);
        }
    }

    private void checkAndMarkPendingWatchedEpisode() {
        if (watchedCoordinator != null) {
            watchedCoordinator.checkAndMarkPendingWatchedEpisode(animeItem != null ? animeItem.getTitulo() : "Anime");
        } else {
            EpisodePlaybackStorageHelper.checkAndMarkPendingWatchedEpisode(this, animeItem != null ? animeItem.getTitulo() : "Anime");
        }
    }
}
