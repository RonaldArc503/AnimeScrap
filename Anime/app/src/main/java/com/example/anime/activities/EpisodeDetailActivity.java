package com.example.anime.activities;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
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
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.common.util.UnstableApi;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.comments.EpisodeCommentsSection;
import com.example.anime.AnimeDetailActivity;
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
import com.example.anime.player.EpisodeFullscreenCallback;
import com.example.anime.player.EpisodeExoPlaybackController;
import com.example.anime.player.EpisodePlaybackOrchestrator;
import com.example.anime.player.EpisodeWebViewSetupHelper;
import com.example.anime.player.EpisodeWatchedStateCoordinator;
import com.example.anime.player.EpisodeWatchedCallback;
import com.example.anime.player.EpisodePlaybackActionCoordinator;
import com.example.anime.player.EpisodePlaybackState;
import com.example.anime.player.EpisodePlaybackTimeCoordinator;
import com.example.anime.player.EpisodeServerSection;
import com.example.anime.player.EpisodeServerUiCoordinator;
import com.example.anime.player.EpisodePlaybackEngineCoordinator;
import com.example.anime.player.EpisodePlaybackLifecycleCoordinator;
import com.example.anime.player.EpisodeDataPresenter;
import com.example.anime.player.EpisodeSessionTransitionCoordinator;
import com.example.anime.player.EpisodeUiInitializer;
import com.example.anime.player.EpisodeProgressSyncCoordinator;
import com.example.anime.player.EpisodeProgressPlaybackSource;
import com.example.anime.player.VideoSettingsDialog;
import com.example.anime.player.VideoSettingsManager;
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
import com.example.anime.player.EpisodeDataLoadCallback;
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
import com.example.anime.player.EpisodeWebPlaybackProbeCallback;
import com.example.anime.player.WebJsExecutionGate;
import com.example.anime.player.EpisodeWebPolicyManager;
import com.example.anime.player.EpisodeWebTimingCoordinator;
import com.example.anime.player.EpisodeWebProgressPresenter;
import com.example.anime.player.EpisodeWebEndActions;
import com.example.anime.player.EpisodeWebTimingCallback;
import com.example.anime.utils.AudioOptimizer;
import com.example.anime.utils.NextEpisodeValidator;
import com.example.anime.video.VideoQualityManager;
import okhttp3.OkHttpClient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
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
    private static final String PLAYBACK_FULLSCREEN = "playback_fullscreen";
    private static final String COMMENT_THREAD = "comment_thread";
    private static final String REPLY_TO_THREAD = "reply_to_thread";

    public static Intent openCommentIntent(Context context, AnimeItem episode, String thread, boolean respond) {
        return new Intent(context, EpisodeDetailActivity.class)
                .putExtra("anime_item", episode)
                .putExtra(PLAYBACK_FULLSCREEN, false)
                .putExtra(COMMENT_THREAD, thread)
                .putExtra(REPLY_TO_THREAD, respond);
    }

    private static final long PLAYBACK_REVEAL_DELAY_MS = 300L;
    private static final long SERVER_PRELOAD_DELAY_MS = 200L;
    private static final String PREF_ULTRA_STABLE_WEBVIEW = "pref_ultra_stable_webview";
    public static final String EPISODE_DISK_CACHE_PREFS = EpisodeCacheManager.EPISODE_DISK_CACHE_PREFS;
    public static final long EPISODE_DISK_CACHE_TTL_MS = EpisodeCacheManager.EPISODE_DISK_CACHE_TTL_MS;
    public static final int EPISODE_DISK_CACHE_VERSION = EpisodeCacheManager.EPISODE_DISK_CACHE_VERSION;

    // Increased from 2200 to 5000 for better quality on stable connections.
    // Previously caused aggressive downscaling to <=720p on mobile data.
    private static final int EXO_AUTO_MAX_BITRATE_KBPS = EpisodeMediaSourceHelper.EXO_AUTO_MAX_BITRATE_KBPS;

    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    // Vistas
    private EpisodeUiInitializer.Views uiViews;
    private androidx.media3.ui.PlayerView exoPlayerView;
    private androidx.media3.exoplayer.ExoPlayer exoPlayer;
    private androidx.media3.exoplayer.trackselection.DefaultTrackSelector exoTrackSelector;
    private AudioOptimizer audioOptimizer;
    private WebView webViewPlayer;
    private FrameLayout playerContainer;
    private androidx.core.widget.NestedScrollView scrollContent;
    private LinearLayout loadingOverlay;
    private ProgressBar progressPlayer;
    private TextView tvLoadingStatus;
    private ImageView btnFullscreen;
    private MaterialToolbar toolbar;
    private ImageView ivThumbnail;
    private TextView tvTitle;
    private TextView tvEpisode;
    private TextView tvCurrentServer;
    private TextView tvSynopsis;
    private EpisodeCommentsSection commentsSection;
    private ProgressBar progressBar;
    private RecyclerView rvServers;
    private MaterialButton btnExpandPlayer;

    public boolean isOfflinePlayback() {
        return getIntent().hasExtra(com.example.anime.offline.OfflineDownloads.EXTRA_DOWNLOAD_ID);
    }

    // Controles personalizados
    private View customControlsContainer;
    private View playerTouchOverlay;
    private ImageButton btnPlayerPrevEpisode;
    private ImageButton btnPlayerNextEpisode;
    // Gestor de idioma de audio
    private PlayerLanguageManager languageManager;
    private AudioTrackHelper audioTrackHelper;
    private VideoSettingsManager videoSettingsManager;
    private ImageButton btnPlayPause;
    private ImageButton btnSkipOpening;
    private ImageButton btnRewind;
    private ImageButton btnForward;
    private TextView tvCurrentTime;
    private TextView tvTotalTime;
    private SeekBar seekBar;
    private final EpisodePlaybackState playbackState = new EpisodePlaybackState();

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
    private final EpisodePlaybackOrchestrator.Selection serverSelection = new EpisodePlaybackOrchestrator.Selection();
    private String currentExoVideoUrl = null;
    private int exoErrorRetryCount = 0;
    private static final int MAX_EXO_ERROR_RETRIES = 2;
    private boolean pageLoadedSuccessfully = false;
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
        if (!pageLoadedSuccessfully && !playbackState.isPlaying()) return;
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

    private ExoPlayerStallMonitor stallMonitor;

    private EpisodePlayerGestureController gestureController;
    private boolean isFullscreenMode = false;

    private EpisodeNavigationCoordinator navigationCoordinator;
    private EpisodeWebTimingCoordinator webTimingCoordinator;
    private boolean episodeMarkedWatched = false;
    private long webBootstrapGeneration = 0L;
    private String currentPlaybackHost = "";

    // Nuevos managers unificados
    private LocalPersistenceManager localPersistenceManager;
    private SyncManager syncManager;
    private boolean managersInitialized = false;
    private final AnimeSourceResolver av1SourceResolver = new AnimeSourceResolver();
    private final EpisodeCrossSourceResolver crossSourceResolver = new EpisodeCrossSourceResolver();
    private boolean currentEpisodeUsesAv1Data = false;
    private com.example.anime.player.SourceRecoveryController sourceRecovery;
    private String recoveryEpisodeUrl;
    private EpisodeDataLoader dataLoader;

    private Handler nextEpisodeCountdownHandler = new Handler(Looper.getMainLooper());
    private WebPlaybackProbeController probeController;
    private long nextExoEndCheckTime = 0;
    private final WebJsExecutionGate webJsExecutionGate = new WebJsExecutionGate();
    private boolean ultraStableWebViewMode = true;
    private boolean skipOpeningToastShown = false;

    private EpisodeNextOverlayController nextOverlayController;
    private ImageView ivSeekFeedbackLeft;
    private ImageView ivSeekFeedbackRight;
    private boolean isJKAnimeNativePlayer() {
        if (serverSelection.getCurrentServerIndex() < 0 || serverSelection.getCurrentServerIndex() >= serverList.size()) return false;
        return EpisodeServerResolver.isJkLikeServer(serverList.get(serverSelection.getCurrentServerIndex()));
    }

    private boolean isCurrentServerJkLike() {
        if (serverSelection.getCurrentServerIndex() < 0 || serverSelection.getCurrentServerIndex() >= serverList.size()) return false;
        return EpisodeServerResolver.isJkLikeServer(serverList.get(serverSelection.getCurrentServerIndex()));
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
        videoSettingsManager = new VideoSettingsManager(this);
        if (EpisodePlaybackLifecycleCoordinator.isBackgroundSessionExpired(savedInstanceState)) {
            returnToHomeAfterBackground();
            return;
        }
        getOnBackPressedDispatcher().addCallback(this, new com.example.anime.player.EpisodeBackCallback(
                () -> fullscreenController != null && fullscreenController.handleBackPressedCustomView(),
                this::persistProgressAndFinish));

        boolean startFullscreen = getIntent().getBooleanExtra(PLAYBACK_FULLSCREEN, true);
        isFullscreenMode = savedInstanceState == null
                ? startFullscreen : savedInstanceState.getBoolean(PLAYBACK_FULLSCREEN, startFullscreen);
        setRequestedOrientation(isFullscreenMode
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);

        if (savedInstanceState != null) {
            playbackState.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(
                    savedInstanceState.getLong("exoPlayerPosition", 0),
                    savedInstanceState.getBoolean("wasExoPlayerPlaying", false)));
            serverSelection.setCurrentServerIndex(savedInstanceState.getInt("currentServerIndex", -1));
            animeItem = (AnimeItem) savedInstanceState.getSerializable("animeItem");
        }

        setContentView(R.layout.activity_episode_detail);
        initViews();
        setupToolbar();
        setupCommentViewport();

        // Inicializar managers unificados AHORA (no en handler diferido) para
        // que saveProgressToLocalPersistence funcione desde el primer momento.
        localPersistenceManager = LocalPersistenceManager.getInstance(this);
        syncManager = SyncManager.getInstance(this);
        managersInitialized = true;
        progressCoordinator = new EpisodeProgressSyncCoordinator(this, localPersistenceManager, createProgressSyncCallback(), playbackState,
                new EpisodeProgressPlaybackSource(uiViews, () -> exoPlayer, () -> webTimingCoordinator,
                        () -> playbackTimeCoordinator, webJsExecutionGate));
        fullscreenController = new EpisodeFullscreenController(this, createFullscreenCallback(), webJsExecutionGate);
        fullscreenController.bindViews(playerContainer, btnFullscreen, toolbar, scrollContent, webViewPlayer, exoPlayerView);
        probeController = new WebPlaybackProbeController(createWebPlaybackProbeCallback(), webJsExecutionGate);
        navigationCoordinator = new EpisodeNavigationCoordinator(this, createNavigationCallback(), uiViews);
        dataLoader = new EpisodeDataLoader(this, createDataLoaderCallback(), crossSourceResolver, av1SourceResolver, executor);
        sourceRecovery = new com.example.anime.player.SourceRecoveryController(new com.example.anime.player.SourceRecoveryController.Host() {
            @Override public boolean canRetry() {
                return !isFinishing() && !isDestroyed() && !playbackState.isPlaying() && !playbackState.isUserPaused();
            }
            @Override public void retry() {
                if (animeItem != null) dataLoader.loadEpisodeData(animeItem.getDetailUrl(), animeItem, true);
            }
            @Override public void showWaiting(boolean prolonged) {
                if (serverUiCoordinator != null) serverUiCoordinator.showAllServersFailedUi();
                tvLoadingStatus.setText(prolonged ? R.string.sources_waiting : R.string.sources_loading);
                findViewById(R.id.sourceRecoveryActions).setVisibility(prolonged ? View.VISIBLE : View.GONE);
            }
        });
        findViewById(R.id.btnRetrySources).setOnClickListener(v -> sourceRecovery.retryNow());
        findViewById(R.id.btnBackSources).setOnClickListener(v -> persistProgressAndFinish());
        webTimingCoordinator = new EpisodeWebTimingCoordinator(createWebTimingCallback(), webJsExecutionGate);
        webTimingCoordinator.setUltraStableWebViewMode(ultraStableWebViewMode);
        exoPlaybackController = new EpisodeExoPlaybackController(createExoPlaybackCallback(), playbackState);
        playbackOrchestrator = new EpisodePlaybackOrchestrator(createPlaybackOrchestratorCallback(), executor, playbackState,
                serverSelection, () -> serverUiCoordinator, timeoutController);
        webViewSetupHelper = new EpisodeWebViewSetupHelper(createWebViewSetupCallback(), webJsExecutionGate, playbackState, serverSelection);
        watchedCoordinator = new EpisodeWatchedStateCoordinator(
                this,
                new EpisodeWatchedCallback(
                        () -> isFinishing() || isDestroyed(),
                        () -> animeItem,
                        () -> currentEpisodeNumber,
                        navigationCoordinator,
                        nextOverlayController),
                executor);
        playbackTimeCoordinator = new EpisodePlaybackTimeCoordinator(
                createTimeCoordinatorHost(), uiViews, webTimingCoordinator, exoPlaybackController, nextOverlayController, playbackState);
        playbackActionCoordinator = new EpisodePlaybackActionCoordinator(createPlaybackActionCallback(), uiViews, playbackTimeCoordinator, playbackState);
        serverUiCoordinator = new EpisodeServerUiCoordinator(createServerUiCallback(), uiViews, playbackState,
                serverSelection, () -> playbackOrchestrator, timeoutController);
        playbackEngineCoordinator = new EpisodePlaybackEngineCoordinator(createPlaybackEngineHost(), uiViews, playbackState, serverSelection);
        lifecycleCoordinator = new EpisodePlaybackLifecycleCoordinator(createLifecycleHost(), webJsExecutionGate, uiViews, playbackState, serverSelection, progressCoordinator);
        lifecycleCoordinator.onRestoreInstanceState(savedInstanceState);
        episodeDataPresenter = new EpisodeDataPresenter(createDataPresenterHost(), uiViews, playbackOrchestrator, serverSelection);
        sessionTransitionCoordinator = new EpisodeSessionTransitionCoordinator(createSessionTransitionHost(), playbackState, serverSelection, progressCoordinator);

        // Defer non-critical initialization to reduce main thread blocking (fixes 1725ms onCreate)
        mainHandler.post(() -> {
            audioOptimizer = new AudioOptimizer(this);
            audioOptimizer.optimizeSystemAudio();

            // Inicializar gestor de idioma de audio y ajustes de video
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            languageManager = new PlayerLanguageManager(EpisodeDetailActivity.this);
            languageManager.setOnLanguageChangeListener((newLangCode, needsServerReload) -> {
                if (isOfflinePlayback()) return;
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
        commentsSection = new EpisodeCommentsSection(scrollContent);
        setupWebView();
        EpisodeUiInitializer.setupCustomControls(this, uiViews, playbackActionCoordinator);
        gestureController = EpisodeUiInitializer.setupGestureDetector(uiViews, playbackActionCoordinator);
        setupDownloads();

        if (animeItem == null) {
            animeItem = (AnimeItem) getIntent().getSerializableExtra("anime_item");
        }
        if (savedInstanceState == null) ContinueWatchingManager.prepareEpisodeReplay(this, animeItem);

        if (animeItem != null) {
            localPersistenceManager.recordEpisodeHistory(animeItem,
                    WatchedManager.isWatched(this, animeItem.getDetailUrl()));
            com.example.anime.DismissedContinueWatchingManager.undismissAnime(this, animeItem.getTitulo(), animeItem.getDetailUrl());
            // No guardar en Continuar viendo si ya fue visto
            String tmpCleanUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
            if (animeItem.getReplayStartedAt() <= 0L && !WatchedManager.isWatched(this, tmpCleanUrl)) {
                HomeFragment.saveToHistory(this, animeItem);
            }
            fullscreenController.initializeMode(isFullscreenMode);
            displayAnimeInfo();
            if (savedInstanceState == null) {
                String thread = getIntent().getStringExtra(COMMENT_THREAD);
                if (thread != null) commentsSection.openThread(thread, getIntent().getBooleanExtra(REPLY_TO_THREAD, false));
            }
            if (watchedCoordinator != null) watchedCoordinator.reset();
            episodeMarkedWatched = savedInstanceState != null
                    && savedInstanceState.getBoolean("episodeMarkedWatched");
            if (watchedCoordinator != null) watchedCoordinator.setEpisodeMarkedWatched(episodeMarkedWatched);
            mainHandler.post(() -> loadEpisodeData());
        } else {
            Toast.makeText(this, "Error: No se recibieron datos del anime", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void initViews() {
        uiViews = EpisodeUiInitializer.bindViews(this, new EpisodeUiInitializer.UiListeners() {
            @Override public void onPlayerBackClicked() { persistProgressAndFinish(); }
            @Override public void onPlayerPrevEpisodeClicked() {
                if (currentEpisodeNumber > 1) navigateToEpisode(currentEpisodeNumber - 1);
            }
            @Override public void onPlayerNextEpisodeClicked() { checkAndNavigateNext(false); }
            @Override public void onToggleFullscreenClicked() { toggleFullscreen(); }
            @Override public void onAnimeDetailClicked() { openAnimeDetail(); }
        });
        assignViewsFromHolder(uiViews);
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
                () -> playbackTimeCoordinator != null && playbackTimeCoordinator.isCurrentPlayerAdvancing(),
                () -> checkAndNavigateNext(false)
        );

        stallMonitor = new ExoPlayerStallMonitor(this, new ExoPlayerStallMonitor.Callback() {
            @Override public androidx.media3.exoplayer.ExoPlayer getPlayer() { return exoPlayer; }
            @Override public androidx.media3.exoplayer.trackselection.DefaultTrackSelector getTrackSelector() { return exoTrackSelector; }
            @Override public boolean isPageLoadedSuccessfully() { return pageLoadedSuccessfully; }
            @Override public boolean isCurrentServerJkLike() { return EpisodeDetailActivity.this.isCurrentServerJkLike(); }
            @Override public void onFallbackToWebView() { fallbackToWebView(); }
            @Override public void onServerLoadFailed() { EpisodeDetailActivity.this.onServerLoadFailed(); }
        }, playbackState);

        timeoutController = new EpisodeServerTimeoutController(serverName -> {
            if (playbackOrchestrator != null) playbackOrchestrator.onServerTimeout(serverName);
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
        tvCurrentServer = v.tvCurrentServer;
        progressBar = v.progressBar;
        rvServers = v.rvServers;
        ivSeekFeedbackLeft = v.ivSeekFeedbackLeft;
        ivSeekFeedbackRight = v.ivSeekFeedbackRight;
        playerTouchOverlay = v.playerTouchOverlay;
        customControlsContainer = v.customControlsContainer;
        btnPlayPause = v.btnPlayPause;
        btnPlayerPrevEpisode = v.btnPlayerPrevEpisode;
        btnPlayerNextEpisode = v.btnPlayerNextEpisode;
        btnSkipOpening = v.btnSkipOpening;
        btnRewind = v.btnRewind;
        btnForward = v.btnForward;
        tvCurrentTime = v.tvCurrentTime;
        tvTotalTime = v.tvTotalTime;
        seekBar = v.seekBar;
    }

    private void openAnimeDetail() {
        if (isOfflinePlayback()) {
            startActivity(new Intent(this, com.example.anime.offline.DownloadsActivity.class));
            return;
        }
        if (sessionTransitionCoordinator != null) {
            sessionTransitionCoordinator.openAnimeDetail();
        }
    }

    private void setupEpisodeNavButtons() {
        if (isOfflinePlayback()) { setupOfflineNavigation(); return; }
        if (navigationCoordinator != null) {
            navigationCoordinator.setupEpisodeNavButtons();
        }
    }

    private void checkAndNavigateNext(boolean isAutomatic) {
        if (isOfflinePlayback()) {
            if (offlineEpisode(currentEpisodeNumber + 1) != null) {
                if (isAutomatic) markCurrentEpisodeWatched();
                navigateToEpisode(currentEpisodeNumber + 1);
            } else if (!isAutomatic) Toast.makeText(this, R.string.offline_next_missing, Toast.LENGTH_SHORT).show();
            return;
        }
        if (navigationCoordinator != null) {
            navigationCoordinator.checkAndNavigateNext(isAutomatic);
        }
    }

    private void requestNextEpisodeAvailabilityCheck() {
        if (isOfflinePlayback()) { setupOfflineNavigation(); return; }
        if (navigationCoordinator != null) {
            navigationCoordinator.requestNextEpisodeAvailabilityCheck();
        }
    }

    private boolean isNextEpisodeKnownAvailable() {
        if (isOfflinePlayback()) return offlineEpisode(currentEpisodeNumber + 1) != null;
        return navigationCoordinator != null && navigationCoordinator.isNextEpisodeKnownAvailable();
    }

    private void syncNextEpisodeUi() {
        if (isOfflinePlayback()) { setupOfflineNavigation(); return; }
        if (navigationCoordinator != null) {
            navigationCoordinator.syncNextEpisodeUi();
        }
        checkAutoNextAt90s();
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
        if (isOfflinePlayback()) return offlineEpisode(currentEpisodeNumber + 1) != null;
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


    private boolean isProblematicWebFullscreenServer() {
        if (serverSelection.getCurrentServerIndex() < 0 || serverSelection.getCurrentServerIndex() >= serverList.size()) return false;
        return EpisodeFullscreenController.isProblematicWebFullscreenServer(serverList.get(serverSelection.getCurrentServerIndex()));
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
        String currentUrl = (serverSelection.getCurrentServerIndex() >= 0 && serverSelection.getCurrentServerIndex() < serverList.size() && serverList.get(serverSelection.getCurrentServerIndex()) != null)
                ? serverList.get(serverSelection.getCurrentServerIndex()).getEmbedUrl()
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
        if (isOfflinePlayback()) return;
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
                playbackState.setRecoveryPositionMs(positionMs);
                playbackState.setPlayingBeforePause(playWhenReady);
                playWithExoPlayer(videoUrl);
                return;
            }

            exoPlayer.setMediaSource(EpisodeMediaSourceHelper.buildMediaSource(this, videoUrl, animeItem, USER_AGENT));
            exoPlayer.prepare();
            if (positionMs > 500) {
                exoPlayer.seekTo(positionMs);
            }
            exoPlayer.setPlayWhenReady(playWhenReady);
            playbackState.setPlaying(playWhenReady);
            playbackState.setUserPaused(!playWhenReady);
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
        if (isOfflinePlayback()) { onServerLoadFailed(); return; }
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

    private void showVideoSettingsDialog() {
        if (isFinishing() || isDestroyed()) return;
        VideoSettingsDialog dialog = VideoSettingsDialog.newInstance();
        android.os.Bundle playbackInfo = new android.os.Bundle();
        androidx.media3.common.Format format = exoPlayer != null ? exoPlayer.getVideoFormat() : null;
        if (format != null && format.width > 0 && format.height > 0) {
            playbackInfo.putString("playback_info", getString(R.string.actual_video_resolution, format.width, format.height)
                    + "\n" + getString(ExoPlayerStallMonitor.hasAdaptiveVideo(exoPlayer)
                    ? R.string.adaptive_video_quality : R.string.single_video_quality));
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            playbackInfo.putString("playback_info", getString(R.string.web_video_quality));
        }
        dialog.setArguments(playbackInfo);
        dialog.setOnSettingsChangeListener(() -> checkAutoNextAt90s());
        dialog.show(getSupportFragmentManager(), "VideoSettings");
    }

    private void triggerAutoNext() {
        setAutoNextTriggered(true);
        mainHandler.post(() -> {
            if (nextOverlayController != null) nextOverlayController.hide();
            checkAndNavigateNext(true);
        });
    }

    private void checkAutoNextAt90s() {
        if (isFinishing() || isDestroyed()) return;
        if (videoSettingsManager == null || !videoSettingsManager.isAutoNext90sEnabled()) return;
        if (isAutoNextTriggered()) return;
        if (!Boolean.TRUE.equals(getNextEpisodeAvailable())) return;

        if (playbackTimeCoordinator != null) {
            long remainingSec = playbackTimeCoordinator.getEstimatedRemainingSeconds();
            if (remainingSec > 0 && remainingSec <= 90) {
                triggerAutoNext();
            }
        }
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
        if (isOfflinePlayback()) return;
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
        if (isOfflinePlayback()) {
            androidx.media3.exoplayer.offline.Download download = offlineEpisode(episodeNumber);
            if (download != null) {
                startActivity(com.example.anime.offline.OfflineDownloads.playbackIntent(this, download)
                        .putExtra(PLAYBACK_FULLSCREEN, isFullscreenMode));
                persistProgressAndFinish();
            } else Toast.makeText(this, R.string.offline_next_missing, Toast.LENGTH_SHORT).show();
            return;
        }
        if (sessionTransitionCoordinator != null) {
            sessionTransitionCoordinator.navigateToEpisode(episodeNumber);
        }
    }

    private void adjustControlSizesForOrientation() {
        EpisodeUiInitializer.adjustControlSizesForOrientation(this, uiViews);
    }

    private void startLoadingAnimation() {
        if (visualLoadingHelper != null) visualLoadingHelper.startLoadingAnimation();
    }

    private void stopLoadingAnimation() {
        if (visualLoadingHelper != null) visualLoadingHelper.stopLoadingAnimation();
    }

    private void setupDownloads() {
        toolbar.getMenu().add(0, R.id.menu_downloads, 0, R.string.offline_downloads)
                .setIcon(R.drawable.ic_download).setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() != R.id.menu_downloads) return false;
            startActivity(new Intent(this, com.example.anime.offline.DownloadsActivity.class));
            return true;
        });
    }

    @Nullable private androidx.media3.exoplayer.offline.Download offlineEpisode(int number) {
        if (number <= 0 || animeBaseUrl == null || animeBaseUrl.isEmpty()) return null;
        com.example.anime.offline.OfflineDownloads store = com.example.anime.offline.OfflineDownloads.get(this);
        androidx.media3.exoplayer.offline.Download current = store.playable(
                getIntent().getStringExtra(com.example.anime.offline.OfflineDownloads.EXTRA_DOWNLOAD_ID));
        com.example.anime.offline.OfflineEpisode episode = current == null ? null
                : com.example.anime.offline.OfflineEpisode.decode(current.request.data);
        return store.findEpisode(buildEpisodeUrl(number), episode == null ? null : episode.language);
    }

    private void setupOfflineNavigation() {
        boolean previous = offlineEpisode(currentEpisodeNumber - 1) != null;
        boolean next = offlineEpisode(currentEpisodeNumber + 1) != null;
        for (View button : new View[]{btnPrevEpisode, uiViews.btnPlayerPrevEpisode}) {
            if (button != null) {
                button.setEnabled(previous);
                if (button == uiViews.btnPlayerPrevEpisode) button.setAlpha(previous ? 1f : .4f);
                button.setOnClickListener(view -> navigateToEpisode(currentEpisodeNumber - 1));
            }
        }
        for (View button : new View[]{btnNextEpisode, uiViews.btnPlayerNextEpisode}) {
            if (button != null) {
                button.setEnabled(next);
                if (button == uiViews.btnPlayerNextEpisode) button.setAlpha(next ? 1f : .4f);
                button.setOnClickListener(view -> checkAndNavigateNext(false));
            }
        }
    }

    private void setupToolbar() {
        EpisodeUiInitializer.setupToolbar(this, toolbar);
        if (toolbar != null) {
            final int basePaddingTop = toolbar.getPaddingTop();
            final int basePaddingStart = toolbar.getPaddingStart();
            final int basePaddingEnd = toolbar.getPaddingEnd();
            final int basePaddingBottom = toolbar.getPaddingBottom();

            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (v, windowInsets) -> {
                Insets topInsets = windowInsets.getInsets(
                        WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout()
                );
                v.setPaddingRelative(
                        basePaddingStart,
                        basePaddingTop + topInsets.top,
                        basePaddingEnd,
                        basePaddingBottom
                );
                return windowInsets;
            });
            ViewCompat.requestApplyInsets(toolbar);
        }
    }

    private void setupCommentViewport() {
        View input = findViewById(R.id.episodeCommentInput);
        View composer = findViewById(R.id.episodeCommentComposer);
        View divider = findViewById(R.id.episodeCommentDivider);
        // A resize-triggered focus animation would override the divider alignment.
        input.setOnFocusChangeListener((view, focused) -> scrollContent.setSmoothScrollingEnabled(!focused));
        int baseBottomMargin = ((ViewGroup.MarginLayoutParams) scrollContent.getLayoutParams()).bottomMargin;
        ViewCompat.setOnApplyWindowInsetsListener(scrollContent, (view, windowInsets) -> {
            int bottomInset = isFullscreenMode ? 0 : windowInsets.getInsets(
                    WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.ime()
            ).bottom;
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            int bottomMargin = baseBottomMargin + bottomInset;
            if (params.bottomMargin != bottomMargin) {
                params.bottomMargin = bottomMargin;
                view.setLayoutParams(params);
            }
            return windowInsets;
        });
        scrollContent.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            int viewportHeight = bottom - top;
            if (viewportHeight >= oldBottom - oldTop || !input.isShown() || !input.hasFocus()) return;
            WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(view);
            if (insets == null || !insets.isVisible(WindowInsetsCompat.Type.ime())) return;

            Rect visibleArea = new Rect();
            composer.getDrawingRect(visibleArea);
            scrollContent.offsetDescendantRectToMyCoords(composer, visibleArea);
            int composerTop = visibleArea.top;
            divider.getDrawingRect(visibleArea);
            scrollContent.offsetDescendantRectToMyCoords(divider, visibleArea);
            if (visibleArea.bottom - composerTop <= viewportHeight) {
                scrollContent.scrollTo(scrollContent.getScrollX(), visibleArea.bottom - viewportHeight);
                return;
            }
            if (input.getHeight() <= viewportHeight) {
                input.getDrawingRect(visibleArea);
            } else {
                input.getFocusedRect(visibleArea);
            }
            input.requestRectangleOnScreen(visibleArea, true);
        });
    }

    private void setupServerRecyclerView() {
        serverList = new ArrayList<>();
        serverAdapter = EpisodeUiInitializer.setupServerRecyclerView(this, rvServers, serverList, this);
        uiViews.serverSection = new EpisodeServerSection(findViewById(R.id.episodeServers),
                serverAdapter, serverList, playbackOrchestrator);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        if (webViewSetupHelper != null && webViewPlayer != null) {
            webViewSetupHelper.setupWebView(webViewPlayer, USER_AGENT);
        }
    }

    private void ensurePlaybackView(boolean web) {
        if (web && webViewPlayer == null) {
            webViewPlayer = (WebView) ((android.view.ViewStub) findViewById(R.id.webPlayerStub)).inflate();
            uiViews.webViewPlayer = webViewPlayer;
            setupWebView();
        } else if (!web && exoPlayerView == null) {
            exoPlayerView = (androidx.media3.ui.PlayerView)
                    ((android.view.ViewStub) findViewById(R.id.exoPlayerStub)).inflate();
            uiViews.exoPlayerView = exoPlayerView;
        }
        fullscreenController.bindViews(playerContainer, btnFullscreen, toolbar, scrollContent,
                webViewPlayer, exoPlayerView);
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
        if (serverSelection.getCurrentServerIndex() < 0 || serverSelection.getCurrentServerIndex() >= serverList.size()) return false;
        return EpisodeServerResolver.isMoonLikeServer(serverList.get(serverSelection.getCurrentServerIndex()));
    }

    private boolean isCurrentServerVoeLike() {
        if (serverSelection.getCurrentServerIndex() < 0 || serverSelection.getCurrentServerIndex() >= serverList.size()) return false;
        return EpisodeServerResolver.isVoeLikeServer(serverList.get(serverSelection.getCurrentServerIndex()));
    }

    private void displayAnimeInfo() {
        if (episodeDataPresenter != null) {
            episodeDataPresenter.displayAnimeInfo(!isOfflinePlayback());
        }
        if (commentsSection != null && animeItem != null) {
            commentsSection.showEpisode(animeItem.getTitulo(), animeItem.getDetailUrl(), currentEpisodeNumber);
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
        if (isOfflinePlayback()) {
            com.example.anime.offline.OfflineDownloads downloads = com.example.anime.offline.OfflineDownloads.get(this);
            downloads.whenReady(() -> {
                if (isFinishing() || isDestroyed()) return;
                String id = getIntent().getStringExtra(com.example.anime.offline.OfflineDownloads.EXTRA_DOWNLOAD_ID);
                if (downloads.playable(id) == null) { onServerLoadFailed(); return; }
                findViewById(R.id.episodeServers).setVisibility(View.GONE);
                if (uiViews.btnLanguage != null) uiViews.btnLanguage.setVisibility(View.GONE);
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                if (tvCurrentServer != null) tvCurrentServer.setText(R.string.offline_ready);
                playWithExoPlayer(com.example.anime.offline.OfflineDownloads.playbackUri(id));
            });
            return;
        }
        if (dataLoader != null) {
            final String episodeUrl = animeItem != null ? animeItem.getDetailUrl() : null;
            if (!java.util.Objects.equals(recoveryEpisodeUrl, episodeUrl)) {
                recoveryEpisodeUrl = episodeUrl;
                if (sourceRecovery != null) sourceRecovery.reset();
            }
            dataLoader.loadEpisodeData(episodeUrl, animeItem);
        }
    }

    private boolean isCurrentEpisodeAv1Playback() {
        return currentEpisodeUsesAv1Data;
    }

    private void waitForSources() {
        cancelTimeout();
        if (progressCoordinator != null) {
            long positionMs = progressCoordinator.getSavedProgressMs();
            if (positionMs > 0) playbackState.setRecoveryPositionMs(positionMs);
        }
        playbackState.setPlaying(false);
        serverSelection.setCurrentServerIndex(-1);
        webBootstrapGeneration++;
        mainHandler.removeCallbacks(revealPlaybackRunnable);
        if (playbackTimeCoordinator != null) playbackTimeCoordinator.invalidatePlaybackTiming();
        playbackState.setPlayingBeforePause(false);
        playbackState.setUserPaused(false);
        pageLoadedSuccessfully = false;
        if (probeController != null) probeController.cancelProbe();
        releaseExoPlayerForFallback();
        if (webViewPlayer != null) {
            webViewPlayer.stopLoading();
            webViewPlayer.loadUrl("about:blank");
            webViewPlayer.setVisibility(View.GONE);
        }
        if (sourceRecovery != null) sourceRecovery.failed();
    }

    private void prefetchNextEpisode() {
        if (isOfflinePlayback()) return;
        if (dataLoader != null) {
            dataLoader.prefetchNextEpisode(currentEpisodeNumber, animeBaseUrl, animeItem);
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

    public void cancelTimeout() {
        if (timeoutController != null) {
            timeoutController.cancelTimeout();
        }
    }

    @Override public void onServerClick(Server server, int position) {
        if (sourceRecovery != null) sourceRecovery.reset();
        findViewById(R.id.sourceRecoveryActions).setVisibility(View.GONE);
        if (playbackOrchestrator != null) playbackOrchestrator.selectManualServer(position);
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
        if (serverSelection.getCurrentServerIndex() < 0 || serverSelection.getCurrentServerIndex() >= serverList.size()) return false;
        return EpisodeFullscreenController.isCurrentServerAlphaLike(serverList.get(serverSelection.getCurrentServerIndex()));
    }

    private void applyAlphaFullscreenHack() {
        if (fullscreenController != null) {
            fullscreenController.applyAlphaFullscreenHack();
        }
    }

    private int dpToPx(int dp) { return (int)(dp * getResources().getDisplayMetrics().density); }




















    private void persistProgressAndFinish() {
        if (progressCoordinator != null) {
            progressCoordinator.persistProgressAndFinish();
        } else {
            finish();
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
            playbackState.setPlayingBeforePause(false);
            exoTrackSelector = null;
            audioTrackHelper = null;
        }
    }

    private EpisodePlaybackOrchestrator.Callback createPlaybackOrchestratorCallback() {
        return new EpisodePlaybackOrchestrator.Callback() {
            @Override public boolean isHostFinishing() { return isFinishing(); }
            @Override public boolean isHostDestroyed() { return isDestroyed(); }
            @Override public boolean hasNativePlayer() { return exoPlayer != null; }
            @Override public boolean isPageLoadedSuccessfully() { return pageLoadedSuccessfully; }
            @Override public void setPageLoadedSuccessfully(boolean loaded) { pageLoadedSuccessfully = loaded; }
            @Override public void setAutoNextTriggered(boolean triggered) { EpisodeDetailActivity.this.setAutoNextTriggered(triggered); }
            @Override public List<Server> getServerList() { return serverList; }
            @Override public boolean isCurrentEpisodeAv1Playback() { return EpisodeDetailActivity.this.isCurrentEpisodeAv1Playback(); }
            @Override public void setCurrentEpisodeUsesAv1Data(boolean usesAv1) { currentEpisodeUsesAv1Data = usesAv1; }
            @Override public void setCurrentEpisodeData(JKAnimeScraper.EpisodeData data) { currentEpisodeData = data; }
            @Override public void onSourcesUnavailable() { waitForSources(); }
            @Override public boolean isLatinoYTSource() { return EpisodeDetailActivity.this.isLatinoYTSource(); }
            @Override public boolean isAnimeV1Source() { return EpisodeDetailActivity.this.isAnimeV1Source(); }
            @Override @Nullable public AnimeItem getAnimeItem() { return animeItem; }
            @Override public PlayerLanguageManager getLanguageManager() { return languageManager; }
            @Override public void onManualServerSelected(int position) {
                cancelTimeout();
                serverAdapter.setSelected(position);
                playbackState.setRecoveryPositionMs(0);
                playbackState.setPlayingBeforePause(false);
                playbackState.setUserPaused(false);
                exoErrorRetryCount = 0;
                if (exoPlaybackController != null) exoPlaybackController.resetErrorRetryCount();
                if (webViewPlayer != null) webViewPlayer.evaluateJavascript(WebPlayerScriptProvider.SCRIPT_WINDOW_CONFIRM_OVERRIDE, null);
            }
            @Override public float getLastKnownWebCurrentTimeSec() {
                return webTimingCoordinator != null ? webTimingCoordinator.getLastKnownWebCurrentTimeSec() : 0f;
            }
            @Override public void setLastKnownWebCurrentTimeSec(float sec) {
                if (webTimingCoordinator != null) webTimingCoordinator.setLastKnownWebCurrentTimeSec(sec);
            }
            @Override public void invalidatePlaybackTiming() { if (playbackTimeCoordinator != null) playbackTimeCoordinator.invalidatePlaybackTiming(); }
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
            @Override public void hideNextEpisodeOverlay() { if (nextOverlayController != null) nextOverlayController.hide(); }
            @Override public void hidePlayerControlsImmediate() { if (playbackActionCoordinator != null) playbackActionCoordinator.hidePlayerControlsImmediate(); }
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
            @Override @Nullable public EpisodeDataLoader getDataLoader() { return dataLoader; }
            @Override public void onBackupServersReady(@NonNull List<Server> backupServers, long resumeMs) {
                serverList.clear();
                serverList.addAll(backupServers);
                serverAdapter.resetStates();
                if (resumeMs > 0) {
                    playbackState.setRecoveryPositionMs(resumeMs);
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
            @Override public void onWebVideoReady() { hideLoadingOverlayNow(); }
            @Override public void onWebPlaybackUnconfirmed() {
                hideLoadingOverlayNow();
                if (tvCurrentServer != null) tvCurrentServer.setText(R.string.web_playback_unconfirmed);
            }
            @Override public boolean hasAnimeItem() { return EpisodeDetailActivity.this.animeItem != null; }
            @Override public long getSavedProgressMs() { return progressCoordinator != null ? progressCoordinator.getSavedProgressMs() : 0L; }
            @Override public void showResumeFeedback(long savedMs) { EpisodeDetailActivity.this.showResumeFeedback(savedMs); }
            @Override public boolean isPageLoadedSuccessfully() { return EpisodeDetailActivity.this.pageLoadedSuccessfully; }
            @Override public void setPageLoadedSuccessfully(boolean loaded) { EpisodeDetailActivity.this.pageLoadedSuccessfully = loaded; }
            @Override @Nullable public List<Server> getServerList() { return EpisodeDetailActivity.this.serverList; }
            @Override public void simulateUserTapOnWebViewCenter(boolean oneShot) { EpisodeDetailActivity.this.simulateUserTapOnWebViewCenter(oneShot); }
            @Override public void dispatchCenterTap() { EpisodeDetailActivity.this.dispatchCenterTap(); }
            @Override public boolean isFullscreenMode() { return EpisodeDetailActivity.this.isFullscreenMode; }
            @Override public void scheduleFullscreenReapply() { EpisodeDetailActivity.this.scheduleFullscreenReapply(); }
            @Override public boolean isCurrentServerMoonLike() { return EpisodeDetailActivity.this.isCurrentServerMoonLike(); }
            @Override public boolean isCurrentServerVoeLike() { return EpisodeDetailActivity.this.isCurrentServerVoeLike(); }
            @NonNull @Override public String getCurrentPlaybackHost() { return EpisodeDetailActivity.this.currentPlaybackHost != null ? EpisodeDetailActivity.this.currentPlaybackHost : ""; }
            @Override public void setCurrentPlaybackHost(@NonNull String host) { EpisodeDetailActivity.this.currentPlaybackHost = host; }
            @Override public long getWebBootstrapGeneration() { return EpisodeDetailActivity.this.webBootstrapGeneration; }
            @Override public long incrementWebBootstrapGeneration() { return ++EpisodeDetailActivity.this.webBootstrapGeneration; }
            @Override public boolean isLatinoYTSource() { return EpisodeDetailActivity.this.isLatinoYTSource(); }
            @Override public boolean isJKAnimeNativePlayer() { return EpisodeDetailActivity.this.isJKAnimeNativePlayer(); }
            @Override public boolean isUltraStableWebViewMode() { return ultraStableWebViewMode; }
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

            @Override
            public void cancelExoLongBufferingCheck() {
                EpisodeDetailActivity.this.cancelExoLongBufferingCheck();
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
            public void simulateUserTapOnWebViewCenter(boolean oneShot) {
                EpisodeDetailActivity.this.simulateUserTapOnWebViewCenter(oneShot);
            }

            @Override
            public void updatePlayerNavButtonsState() {
                EpisodeDetailActivity.this.updatePlayerNavButtonsState();
            }

            @Override public void onLanguageSheetRequested() { showLanguageSheet(); }
            @Override public void onVideoSettingsRequested() { showVideoSettingsDialog(); }
            @Override public void onOpeningSkipped() {
                if (!skipOpeningToastShown) {
                    skipOpeningToastShown = true;
                    Toast.makeText(EpisodeDetailActivity.this, "Opening saltado OP", Toast.LENGTH_SHORT).show();
                }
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

            @Override
            public boolean isAutoNext90sEnabled() {
                return videoSettingsManager != null && videoSettingsManager.isAutoNext90sEnabled();
            }

            @Override
            public boolean isAutoNextTriggered() {
                return EpisodeDetailActivity.this.isAutoNextTriggered();
            }

            @Override
            public void onTriggerAutoNext() {
                EpisodeDetailActivity.this.triggerAutoNext();
            }
        };
    }

    private EpisodeServerUiCoordinator.Callback createServerUiCallback() {
        return new EpisodeServerUiCoordinator.Callback() {
            @Override public Context getContext() { return EpisodeDetailActivity.this; }
            @Override public ServerAdapter getServerAdapter() { return EpisodeDetailActivity.this.serverAdapter; }
            @Override public List<Server> getServerList() { return EpisodeDetailActivity.this.serverList; }
            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @Override public boolean isFullscreenMode() { return EpisodeDetailActivity.this.isFullscreenMode; }
            @Override public void startLoadingAnimation() { EpisodeDetailActivity.this.startLoadingAnimation(); }
            @Override public void stopLoadingAnimation() { EpisodeDetailActivity.this.stopLoadingAnimation(); }
            @Override public void hidePlayerControlsImmediate() { if (playbackActionCoordinator != null) playbackActionCoordinator.hidePlayerControlsImmediate(); }
            @Override public void startTimeUpdater() { if (playbackTimeCoordinator != null) playbackTimeCoordinator.startTimeUpdater(); }
            @Override public void scheduleFullscreenReapply() { EpisodeDetailActivity.this.scheduleFullscreenReapply(); }
            @Override public void applyWebViewFullscreenStyles(boolean fullscreen) { EpisodeDetailActivity.this.applyWebViewFullscreenStyles(fullscreen); }
            @Override public void triggerWebVideoFullscreenIfPossible() { EpisodeDetailActivity.this.triggerWebVideoFullscreenIfPossible(); }
            @Override public void syncPlayPauseIconFromCurrentPlayer() { EpisodeDetailActivity.this.syncPlayPauseIconFromCurrentPlayer(); }
            @Override public void forceWebAudioUnmuteOnce() { EpisodeDetailActivity.this.forceWebAudioUnmuteOnce(); }
            @Override public void revealPlayback() {
                mainHandler.removeCallbacks(revealPlaybackRunnable);
                hideLoadingOverlayNow();
            }
            @Override public long getPlayPauseSyncDelayMs() { return EpisodeDetailActivity.this.getPlayPauseSyncDelayMs(); }
        };
    }

    private EpisodePlaybackEngineCoordinator.Host createPlaybackEngineHost() {
        return new EpisodePlaybackEngineCoordinator.Host() {
            @Override public void ensureWebPlayerView() { ensurePlaybackView(true); }
            @Override public void ensureNativePlayerView() { ensurePlaybackView(false); }
            @NonNull @Override public Context getContext() { return EpisodeDetailActivity.this; }
            @Nullable @Override public androidx.media3.exoplayer.ExoPlayer getExoPlayer() { return EpisodeDetailActivity.this.exoPlayer; }
            @Override public void setExoPlayer(@Nullable androidx.media3.exoplayer.ExoPlayer player) { EpisodeDetailActivity.this.exoPlayer = player; }
            @Nullable @Override public androidx.media3.exoplayer.trackselection.DefaultTrackSelector getTrackSelector() { return EpisodeDetailActivity.this.exoTrackSelector; }
            @Override public void setTrackSelector(@Nullable androidx.media3.exoplayer.trackselection.DefaultTrackSelector selector) { EpisodeDetailActivity.this.exoTrackSelector = selector; }
            @Nullable @Override public AudioTrackHelper getAudioTrackHelper() { return EpisodeDetailActivity.this.audioTrackHelper; }
            @Override public void setAudioTrackHelper(@Nullable AudioTrackHelper helper) { EpisodeDetailActivity.this.audioTrackHelper = helper; }
            @Override public long getSavedProgressMs() { return progressCoordinator != null ? progressCoordinator.getSavedProgressMs() : 0L; }
            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @NonNull @Override public String getUserAgent() { return EpisodeDetailActivity.this.USER_AGENT; }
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
            @Override public void setPageLoadedSuccessfully(boolean loaded) { EpisodeDetailActivity.this.pageLoadedSuccessfully = loaded; }
            @Override public boolean isJKAnimeDirectUrl(@Nullable String url) { return EpisodeDetailActivity.this.isJKAnimeDirectUrl(url); }
            @Override public boolean isFullscreenMode() { return EpisodeDetailActivity.this.isFullscreenMode; }
            @Override public void invalidatePlaybackTiming() { if (playbackTimeCoordinator != null) playbackTimeCoordinator.invalidatePlaybackTiming(); }
            @Override public void stopExoStallMonitor() { EpisodeDetailActivity.this.stopExoStallMonitor(); }
            @Override public void resetStallMonitor() { if (EpisodeDetailActivity.this.stallMonitor != null) EpisodeDetailActivity.this.stallMonitor.reset(); }
            @Override public void stopTimeUpdater() { if (playbackTimeCoordinator != null) playbackTimeCoordinator.stopTimeUpdater(); }
            @Override public void startTimeUpdater() { if (playbackTimeCoordinator != null) playbackTimeCoordinator.startTimeUpdater(); }
            @Override public void startTimeout() { if (!isOfflinePlayback() && playbackOrchestrator != null) playbackOrchestrator.startTimeout(); }
            @Override public void cancelTimeout() { EpisodeDetailActivity.this.cancelTimeout(); }
            @Override public void startWebPlaybackProbe() { EpisodeDetailActivity.this.startWebPlaybackProbe(); }
            @Override public void cancelWebPlaybackProbe() { EpisodeDetailActivity.this.cancelWebPlaybackProbe(); }
            @Override public void startProgressAutoSave() { if (progressCoordinator != null) progressCoordinator.startProgressAutoSave(getProgressAutosaveIntervalMs()); }
            @Override public void showResumeFeedback(long positionMs) { EpisodeDetailActivity.this.showResumeFeedback(positionMs); }
            @Override public void scheduleFullscreenReapply() { EpisodeDetailActivity.this.scheduleFullscreenReapply(); }
            @Override public void hidePlayerControlsImmediate() { if (playbackActionCoordinator != null) playbackActionCoordinator.hidePlayerControlsImmediate(); }
            @Override public void postDelayedRevealPlayback(long delayMs) {
                EpisodeDetailActivity.this.mainHandler.removeCallbacks(EpisodeDetailActivity.this.revealPlaybackRunnable);
                EpisodeDetailActivity.this.mainHandler.postDelayed(EpisodeDetailActivity.this.revealPlaybackRunnable, delayMs);
            }
            @Override public void setServerActive(int index) { if (EpisodeDetailActivity.this.serverAdapter != null) EpisodeDetailActivity.this.serverAdapter.setActive(index); }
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
            @Override public void startProgressAutoSave() { progressCoordinator.startProgressAutoSave(getProgressAutosaveIntervalMs()); }
            @Override public void returnToHome() { returnToHomeAfterBackground(); }
            @Nullable @Override public androidx.media3.exoplayer.ExoPlayer getExoPlayer() { return EpisodeDetailActivity.this.exoPlayer; }
            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @Override public void setAnimeItem(@Nullable AnimeItem item) { EpisodeDetailActivity.this.animeItem = item; }
            @Nullable @Override public List<Server> getServerList() { return EpisodeDetailActivity.this.serverList; }
            @Override public void stopLoadingAnimation() { EpisodeDetailActivity.this.stopLoadingAnimation(); }
            @Override public void stopTimeUpdater() { if (playbackTimeCoordinator != null) playbackTimeCoordinator.stopTimeUpdater(); }
            @Override public void startTimeUpdater() { if (playbackTimeCoordinator != null) playbackTimeCoordinator.startTimeUpdater(); }
            @Override public void stopCountdownTicker() { if (nextOverlayController != null) nextOverlayController.stopCountdownTicker(); }
            @Override public void stopExoStallMonitor() { EpisodeDetailActivity.this.stopExoStallMonitor(); }
            @Override public void startExoStallMonitor() { EpisodeDetailActivity.this.startExoStallMonitor(); }
            @Override public void cancelExoLongBufferingCheck() { EpisodeDetailActivity.this.cancelExoLongBufferingCheck(); }
            @Override public void stopAllWebMonitors() { if (EpisodeDetailActivity.this.webTimingCoordinator != null) EpisodeDetailActivity.this.webTimingCoordinator.stopAllMonitors(); }
            @Override public void releaseAudioFocus() { if (EpisodeDetailActivity.this.audioOptimizer != null) EpisodeDetailActivity.this.audioOptimizer.releaseAudioFocus(); }
            @Override public boolean isHostFinishingOrDestroyed() { return isFinishing() || isDestroyed(); }
            @Override public void requestAudioFocus() { if (EpisodeDetailActivity.this.audioOptimizer != null) EpisodeDetailActivity.this.audioOptimizer.requestAudioFocus(); }
            @Override public boolean isUltraStableWebViewMode() { return ultraStableWebViewMode; }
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
            @Override public void onSourcesUnavailable() { waitForSources(); }
            @Override public boolean isHostFinishingOrDestroyed() { return EpisodeDetailActivity.this.isFinishing() || EpisodeDetailActivity.this.isDestroyed(); }
            @Nullable @Override public ActionBar getSupportActionBar() { return EpisodeDetailActivity.this.getSupportActionBar(); }
            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @Nullable @Override public PlayerLanguageManager getLanguageManager() { return EpisodeDetailActivity.this.languageManager; }
            @Nullable @Override public ServerAdapter getServerAdapter() { return EpisodeDetailActivity.this.serverAdapter; }
            @Nullable @Override public List<Server> getServerList() { return EpisodeDetailActivity.this.serverList; }
            @Nullable @Override public JKAnimeScraper.EpisodeData getCurrentEpisodeData() { return EpisodeDetailActivity.this.currentEpisodeData; }
            @Override public void setCurrentEpisodeData(@Nullable JKAnimeScraper.EpisodeData data) { EpisodeDetailActivity.this.currentEpisodeData = data; }
            @Override public boolean isAnimeAV1Source() { return EpisodeDetailActivity.this.isAnimeAV1Source(); }
            @Override public boolean isCurrentEpisodeAv1Playback() { return EpisodeDetailActivity.this.isCurrentEpisodeAv1Playback(); }
            @Override public void prefetchNextEpisode() { EpisodeDetailActivity.this.prefetchNextEpisode(); }
            @Override public void parseEpisodeUrl() { EpisodeDetailActivity.this.parseEpisodeUrl(); }
            @Override public void setupEpisodeNavButtons() { EpisodeDetailActivity.this.setupEpisodeNavButtons(); }
            @Nullable @Override public TextView getTvPlayerTitle() { return EpisodeDetailActivity.this.findViewById(R.id.tvPlayerTitle); }
            @Nullable @Override public TextView getTvPlayerEpisode() { return EpisodeDetailActivity.this.findViewById(R.id.tvPlayerEpisode); }
            @Nullable @Override public TextView getTvSynopsis() { return EpisodeDetailActivity.this.tvSynopsis; }
        };
    }

    private EpisodeSessionTransitionCoordinator.Host createSessionTransitionHost() {
        return new EpisodeSessionTransitionCoordinator.Host() {
            @NonNull @Override public Context getContext() { return EpisodeDetailActivity.this; }
            @Override public boolean isHostFinishingOrDestroyed() { return EpisodeDetailActivity.this.isFinishing() || EpisodeDetailActivity.this.isDestroyed(); }

            @Nullable @Override public AnimeItem getAnimeItem() { return EpisodeDetailActivity.this.animeItem; }
            @Override public void setAnimeItem(@Nullable AnimeItem item) {
                ContinueWatchingManager.prepareEpisodeReplay(EpisodeDetailActivity.this, item);
                EpisodeDetailActivity.this.animeItem = item;
            }
            @NonNull @Override public String getAnimeBaseUrl() { return EpisodeDetailActivity.this.animeBaseUrl; }
            @Override public void setAnimeBaseUrl(@NonNull String url) { EpisodeDetailActivity.this.animeBaseUrl = url; }
            @Override public int getCurrentEpisodeNumber() { return EpisodeDetailActivity.this.currentEpisodeNumber; }
            @Override public void setCurrentEpisodeNumber(int number) { EpisodeDetailActivity.this.currentEpisodeNumber = number; }
            @NonNull @Override public String getAnimeEpisodeUrlSuffix() { return EpisodeDetailActivity.this.animeEpisodeUrlSuffix; }
            @Override public void setAnimeEpisodeUrlSuffix(@NonNull String suffix) { EpisodeDetailActivity.this.animeEpisodeUrlSuffix = suffix; }

            @Override public boolean isFullscreenMode() { return EpisodeDetailActivity.this.isFullscreenMode; }
            @Override public void setPageLoadedSuccessfully(boolean loaded) { EpisodeDetailActivity.this.pageLoadedSuccessfully = loaded; }
            @Override public void setEpisodeMarkedWatched(boolean marked) { EpisodeDetailActivity.this.episodeMarkedWatched = marked; }
            @Override public void setSkipOpeningToastShown(boolean shown) { EpisodeDetailActivity.this.skipOpeningToastShown = shown; }

            @Override public void invalidatePlaybackTiming() { if (playbackTimeCoordinator != null) playbackTimeCoordinator.invalidatePlaybackTiming(); }
            @Override public void cancelTimeout() { EpisodeDetailActivity.this.cancelTimeout(); }
            @Override public void invalidateWebTiming() { if (EpisodeDetailActivity.this.webTimingCoordinator != null) EpisodeDetailActivity.this.webTimingCoordinator.invalidateTiming(); }
            @Override public void stopExoPlayerEndChecker() { if (EpisodeDetailActivity.this.exoPlaybackController != null) EpisodeDetailActivity.this.exoPlaybackController.stopExoPlayerEndChecker(); }
            @Override public void removeNextEpisodeCountdownCallbacks() { EpisodeDetailActivity.this.nextEpisodeCountdownHandler.removeCallbacksAndMessages(null); }
            @Override public void hideNextEpisodeOverlay() { if (nextOverlayController != null) nextOverlayController.hide(); }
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

    private EpisodeExoPlaybackController.Callback createExoPlaybackCallback() {
        return new EpisodeExoPlaybackController.Callback() {
            @Override public boolean isPageLoadedSuccessfully() { return pageLoadedSuccessfully; }
            @Override public void setPageLoadedSuccessfully(boolean loaded) { pageLoadedSuccessfully = loaded; }
            @Override public boolean isEpisodeMarkedWatched() { return EpisodeDetailActivity.this.isEpisodeMarkedWatched(); }
            @Override public void onMarkEpisodeWatched() {
                mainHandler.post(EpisodeDetailActivity.this::markCurrentEpisodeWatched);
            }
            @Override public boolean isAutoNextTriggered() { return EpisodeDetailActivity.this.isAutoNextTriggered(); }
            @Override public boolean isAutoNextAtEndEnabled() {
                return videoSettingsManager != null && videoSettingsManager.isAutoNextAtEndEnabled();
            }
            @Override public void onTriggerAutoNext() {
                EpisodeDetailActivity.this.triggerAutoNext();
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
                if (playbackTimeCoordinator != null) playbackTimeCoordinator.syncOverlayFromRealPosition(durationMs, currentPosMs, isPlaying);
            }
            @Override public void onUpdateTimeDisplay() {
                if (playbackTimeCoordinator != null) playbackTimeCoordinator.updateTimeDisplay();
            }
            @Override public void onStartTimeUpdater() {
                if (playbackTimeCoordinator != null) playbackTimeCoordinator.startTimeUpdater();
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
            @Override public long getSavedProgressMs() {
                return progressCoordinator != null ? progressCoordinator.getSavedProgressMs() : 0L;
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
                if (!isOfflinePlayback() && stallMonitor != null) stallMonitor.onBuffering();
            }
            @Override public void onWatchBufferingIntent() {
                if (!isOfflinePlayback() && stallMonitor != null && pageLoadedSuccessfully) stallMonitor.scheduleLongBufferingCheck();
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
        EpisodeWebProgressPresenter webProgress = new EpisodeWebProgressPresenter(
                uiViews, () -> playbackTimeCoordinator, this::runOnUiThread, progressCoordinator);
        EpisodeWebEndActions webEnd = new EpisodeWebEndActions(
                mainHandler::post, () -> navigationCoordinator, () -> watchedCoordinator, nextOverlayController);
        return new EpisodeWebTimingCallback(playbackState, this::isEpisodeMarkedWatched,
                () -> videoSettingsManager != null && videoSettingsManager.isAutoNextAtEndEnabled(),
                webProgress, webEnd, durationMs -> {
            if (animeItem != null) {
                ContinueWatchingManager.saveDurationMs(EpisodeDetailActivity.this, animeItem.getDetailUrl(), durationMs);
            }
        });
    }

    private EpisodeFullscreenController.FullscreenCallback createFullscreenCallback() {
        return new EpisodeFullscreenCallback(new EpisodeFullscreenCallback.Host() {
            @Override
            public boolean isUltraStableWebViewMode() {
                return ultraStableWebViewMode;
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
            public boolean isActivityFinishingOrDestroyed() {
                return isFinishing() || isDestroyed();
            }

            @Override
            public void onFullscreenChanged(boolean isFullscreen) {
                isFullscreenMode = isFullscreen;
                ViewCompat.requestApplyInsets(scrollContent);
                EpisodeControlsBinder.updateFullscreenControlsVisibility(uiViews, isFullscreen);
            }
        }, uiViews, this::forceWebAudioUnmuteOnce);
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
            public boolean isEpisodeMarkedWatched() {
                return EpisodeDetailActivity.this.isEpisodeMarkedWatched();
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
        return new EpisodeWebPlaybackProbeCallback(new EpisodeWebPlaybackProbeCallback.Host() {
            @Override public boolean isUltraStableWebViewMode() { return ultraStableWebViewMode; }
            @Override public boolean isCurrentServerMoonLike() { return EpisodeDetailActivity.this.isCurrentServerMoonLike(); }
            @Override public long getCurrentServerStartedAtMs() { return serverSelection.getCurrentServerStartedAtMs(); }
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
        }, () -> webTimingCoordinator, playbackState);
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
                if (progressCoordinator != null) progressCoordinator.saveCurrentProgressSnapshot();
            }
            @Override public void hideNextEpisodeOverlay() {
                if (nextOverlayController != null) nextOverlayController.hide();
            }
            @Override public void onNavigateToEpisode(int episodeNumber) {
                navigateToEpisode(episodeNumber);
            }
            @Override public void onReturnToOrigin() {
                if (isTaskRoot()) {
                    if (progressCoordinator != null) progressCoordinator.syncCloudPlaybackProgress(true);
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
        return new EpisodeDataLoadCallback(this, uiViews, new EpisodeDataLoadCallback.Host() {
            @Override
            public boolean isHostFinishingOrDestroyed() {
                return isFinishing() || isDestroyed();
            }

            @Override
            public void resetRuntimeFallback() {
                serverSelection.setRuntimeFallbackAttempted(false);
                serverSelection.setCurrentServerIndex(-1);
                serverList.clear();
                if (uiViews.serverSection != null) uiViews.serverSection.setAdditionalState(EpisodeServerUiCoordinator.AdditionalJkState.HIDDEN);
                if (serverAdapter != null) serverAdapter.resetStates();
                findViewById(R.id.sourceRecoveryActions).setVisibility(View.GONE);
            }

            @Override
            public void onEpisodeDataLoaded(@NonNull JKAnimeScraper.EpisodeData data, boolean fromAv1) {
                currentEpisodeUsesAv1Data = fromAv1;
                currentEpisodeData = data;
                applyEpisodeData(data);
            }

            @Override public void onSourcesUnavailable() { waitForSources(); }

            @Override
            public String buildEpisodeUrl(int episodeNumber) {
                return EpisodeDetailActivity.this.buildEpisodeUrl(episodeNumber);
            }
        });
    }

    @Override protected void onPause() {
        if (commentsSection != null) commentsSection.setForeground(false);
        if (playbackOrchestrator != null) playbackOrchestrator.setForeground(false);
        if (sourceRecovery != null) sourceRecovery.setForeground(false);
        if (dataLoader != null) dataLoader.setForeground(false);
        playbackState.setActivityPaused(true);
        if (playbackActionCoordinator != null) playbackActionCoordinator.pauseInteraction();
        if (gestureController != null) gestureController.cancelPendingSingleTap();
        if (lifecycleCoordinator != null) {
            lifecycleCoordinator.onPause();
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        if (commentsSection != null) commentsSection.setForeground(true);
        if (lifecycleCoordinator != null) {
            lifecycleCoordinator.onResume();
        }
        if (dataLoader != null) dataLoader.setForeground(true);
        if (playbackOrchestrator != null) playbackOrchestrator.setForeground(true);
        if (sourceRecovery != null) sourceRecovery.setForeground(true);
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("episodeMarkedWatched", isEpisodeMarkedWatched());
        outState.putBoolean(PLAYBACK_FULLSCREEN, isFullscreenMode);
        if (lifecycleCoordinator != null) {
            lifecycleCoordinator.onSaveInstanceState(outState);
        }
    }

    private void returnToHomeAfterBackground() {
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_SHOW_HOME, true));
        finish();
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        adjustControlSizesForOrientation();
        if (fullscreenController != null) fullscreenController.applyCurrentModeLayout();
    }

    private void updatePlayerNavButtonsState() {
        if (!isOfflinePlayback() && navigationCoordinator != null) {
            navigationCoordinator.updatePlayerNavButtonsState();
        }
    }

    @Override protected void onStop() {
        super.onStop();
        if (playbackOrchestrator != null) playbackOrchestrator.setForeground(false);
        if (sourceRecovery != null) sourceRecovery.setForeground(false);
        if (dataLoader != null) dataLoader.setForeground(false);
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
        if (serverSelection.getCurrentServerIndex() < 0 || serverSelection.getCurrentServerIndex() >= serverList.size()) return null;
        return EpisodeUrlHelper.getCurrentServerDirectUrl(serverList.get(serverSelection.getCurrentServerIndex()), isLatinoYTSource());
    }

    @Override protected void onDestroy() {
        if (commentsSection != null) commentsSection.close();
        if (lifecycleCoordinator != null) lifecycleCoordinator.close();
        if (sourceRecovery != null) sourceRecovery.release();
        if (dataLoader != null) dataLoader.release();
        if (webViewSetupHelper != null) webViewSetupHelper.release();
        playbackState.setActivityPaused(true);
        playbackState.setSeeking(false);
        stopLoadingAnimation();
        if (progressCoordinator != null) progressCoordinator.stopProgressAutoSave();
        if (playbackActionCoordinator != null) playbackActionCoordinator.destroy();
        if (playbackTimeCoordinator != null) playbackTimeCoordinator.destroy();
        if (gestureController != null) gestureController.destroy();
        if (nextOverlayController != null) nextOverlayController.destroy();
        stopExoStallMonitor();
        cancelExoLongBufferingCheck();
        if (stallMonitor != null) stallMonitor.release();
        if (visualLoadingHelper != null) visualLoadingHelper.release();
        if (timeoutController != null) timeoutController.release();
        if (fullscreenController != null) fullscreenController.release();
        if (progressCoordinator != null) progressCoordinator.release();
        if (webTimingCoordinator != null) webTimingCoordinator.release();
        if (exoPlaybackController != null) exoPlaybackController.release();
        if (playbackOrchestrator != null) playbackOrchestrator.release();
        nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
        if (probeController != null) probeController.release();
        mainHandler.removeCallbacksAndMessages(null);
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
    public void startTimeoutTimer() { if (playbackOrchestrator != null) playbackOrchestrator.startTimeout(); }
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
        if (serverSelection.getCurrentServerIndex() < 0) return;
        prefetchNextEpisode();
        if (sourceRecovery != null) sourceRecovery.reset();
        findViewById(R.id.sourceRecoveryActions).setVisibility(View.GONE);
        if (serverUiCoordinator != null) {
            serverUiCoordinator.onServerLoadSuccess();
        }
    }

    public void onServerLoadFailed() {
        if (isOfflinePlayback()) {
            Toast.makeText(this, R.string.offline_playback_error, Toast.LENGTH_LONG).show();
            com.example.anime.offline.OfflineDownloads.get(this).invalidate(getIntent().getStringExtra(
                    com.example.anime.offline.OfflineDownloads.EXTRA_DOWNLOAD_ID));
            persistProgressAndFinish();
            return;
        }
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
