package com.example.anime.activities;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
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
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.data.sync.SyncManager;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.HumanRequestExecutor;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import com.example.anime.network.TrustAllOkHttpClient;
import com.example.anime.models.AudioLanguage;
import com.example.anime.player.AudioTrackHelper;
import com.example.anime.player.LanguageSelectorDialog;
import com.example.anime.player.PlayerLanguageManager;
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

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.drawable.GradientDrawable;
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

    private static final String PREFS_NAME = "video_progress";
    private static final String PREF_KEY_PROGRESS_MS_PREFIX = "progress_ms_";
    private static final String PREF_KEY_PROGRESS_SEC_PREFIX = "progress_sec_";
    private static final String PREF_KEY_SUCCESS_SERVER_URL_PREFIX = "success_server_url_";
    private static final String PREF_KEY_SUCCESS_SERVER_NAME_PREFIX = "success_server_name_";
    private static final String TAG = "EpisodeDetail";
    private static final long CLOUD_PROGRESS_SYNC_MIN_INTERVAL_MS = 180_000L;
    private static final long PLAYBACK_REVEAL_DELAY_MS = 300L;
    private static final long SERVER_PRELOAD_DELAY_MS = 200L;
    private static final String PREF_ULTRA_STABLE_WEBVIEW = "pref_ultra_stable_webview";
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
    private static final String EPISODE_DISK_CACHE_PREFS  = "av1_episode_disk_cache";
    private static final long   EPISODE_DISK_CACHE_TTL_MS = 4 * 60 * 60 * 1000L;
    private static final int    EPISODE_DISK_CACHE_VERSION = 2;
    private static final Set<String> PREWARM_IN_FLIGHT = new HashSet<>();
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
        final boolean fromAv1;
        CachedEpisodeData(JKAnimeScraper.EpisodeData data, long savedAtMs, boolean fromAv1) {
            this.data = data;
            this.savedAtMs = savedAtMs;
            this.fromAv1 = fromAv1;
        }
    }

    private static final long SERVER_TIMEOUT_BASE_MS = 5000;
    private static final long SERVER_TIMEOUT_SLOW_SERVERS_MS = 5000;
    private static final long SERVER_TIMEOUT_INCREMENT_MS = 500;
    private static final long EXO_BUFFERING_BURST_WINDOW_MS = 20000L;
    private static final int EXO_REBUFFER_THRESHOLD = 2;
    private static final int EXO_STABILITY_MIN_BITRATE_BPS = 0;
    private static final int EXO_STABILITY_MAX_BITRATE_BPS = 1500000;
    private static final int EXO_STABILITY_STAGE2_MAX_BITRATE_BPS = 900000;
    // Increased from 2200 to 5000 for better quality on stable connections.
    // Previously caused aggressive downscaling to <=720p on mobile data.
    private static final int EXO_AUTO_MAX_BITRATE_KBPS = 3000;
    private static final long EXO_STALL_CHECK_INTERVAL_MS = 2000L;
    private static final long EXO_STALL_MIN_ELAPSED_MS = 5000L;
    private static final long EXO_STALL_MIN_POSITION_ADVANCE_MS = 80L;
    private static final long EXO_STALL_RESET_WINDOW_MS = 60000L;
    private static final long EXO_LONG_BUFFERING_MS = 8000L;
    private static final long EXO_LONG_BUFFERING_MIN_INTERVAL_MS = 20000L;
    private static final long WEB_JS_EVAL_STALE_MS = 2500L;
    private static final long WEB_PROGRESS_ACTIVE_INTERVAL_MS = 1000L;
    private static final long WEB_PROGRESS_IDLE_INTERVAL_MS = 3500L;
    private static final long WEB_END_DETECTOR_INTERVAL_MS = 3000L;
    private static final long WEB_PROBE_INTERVAL_MS = 1800L;
    private static final long WEB_BOOTSTRAP_VERIFY_INTERVAL_MS = 1500L;
    private static final long FULLSCREEN_REAPPLY_DEBOUNCE_MS = 1800L;
    private static final long WEB_PROGRESS_ACTIVE_INTERVAL_ULTRA_MS = 1000L;
    private static final long WEB_PROGRESS_IDLE_INTERVAL_ULTRA_MS = 5000L;
    private static final long WEB_END_DETECTOR_INTERVAL_ULTRA_MS = 4000L;
    private static final long WEB_PROBE_INTERVAL_ULTRA_MS = 2400L;
    private static final long WEB_BOOTSTRAP_VERIFY_INTERVAL_ULTRA_MS = 2000L;
    private static final long FULLSCREEN_REAPPLY_DEBOUNCE_ULTRA_MS = 2500L;
    private static final long WEB_FULLSCREEN_TRIGGER_MIN_INTERVAL_MS = 1400L;
    private static final long WEB_FULLSCREEN_TRIGGER_MIN_INTERVAL_ULTRA_MS = 2600L;
    private static final long WEB_PLAYPAUSE_SYNC_DELAY_MS = 350L;
    private static final long WEB_PLAYPAUSE_SYNC_DELAY_ULTRA_MS = 900L;
    private static final long WEB_PROGRESS_AUTOSAVE_INTERVAL_MS = 8000L;
    private static final long WEB_PROGRESS_AUTOSAVE_INTERVAL_ULTRA_MS = 10000L;
    private static final long WEB_JS_MIN_INTERVAL_MS = 900L;
    private static final long WEB_JS_MIN_INTERVAL_ULTRA_MS = 1200L;
    private static final long WEB_PROGRESS_SAVE_MIN_INTERVAL_MS = 5000L;
    private static final long MIN_PROGRESS_DELTA_MS = 2000L;
    private static final long CONTINUE_HISTORY_BRIDGE_MIN_INTERVAL_MS = 25_000L;
    private static final long CONTINUE_HISTORY_BRIDGE_MIN_PROGRESS_DELTA_MS = 12_000L;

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
    private boolean controlsVisible = true;
    private Handler controlsHandler = new Handler();
    private Runnable hideControlsRunnable;

    private Handler timeHandler = new Handler();
    private Runnable timeUpdater = new Runnable() {
        @Override public void run() {
            if (exoPlayer != null) {
                updateTimeDisplay();
                syncOverlayFromActiveExoPlayer(exoPlayer);
            } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                updateWebViewTimeFromCache();
                refreshWebViewTimeDisplay();
                if (lastKnownWebDurationSec > 0f) {
                    float elapsed = lastKnownWebPaused ? 0f : (System.currentTimeMillis() - lastWebPlaybackProgressAt) / 1000f;
                    float curSec = Math.min(lastKnownWebDurationSec, lastKnownWebCurrentTimeSec + elapsed);
                    syncOverlayFromRealPosition((long) (lastKnownWebDurationSec * 1000f), (long) (curSec * 1000f), isPlaying && !lastKnownWebPaused);
                }
            }
            timeHandler.postDelayed(this, 250);
        }
    };

    private Handler progressSaveHandler = new Handler();
    private Runnable progressSaver = new Runnable() {
        @Override public void run() { saveCurrentProgressSnapshot(); progressSaveHandler.postDelayed(this, 1000); }
    };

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
    private Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private Runnable timeoutRunnable;
    private View customView;
    private android.webkit.WebChromeClient.CustomViewCallback customViewCallback;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService cloudSyncExecutor = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean cloudSyncInFlight = new java.util.concurrent.atomic.AtomicBoolean(false);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable revealPlaybackRunnable = () -> {
        if (!pageLoadedSuccessfully && !isPlaying) return;
        hideLoadingOverlayNow();
    };

    private void hideLoadingOverlayNow() {
        stopLoadingAnimation();
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.GONE);
        if (progressPlayer != null) progressPlayer.setVisibility(View.GONE);
        if (btnFullscreen != null) btnFullscreen.setVisibility(View.VISIBLE);
    }

    private GradientDrawable loadingGradient;
    private ValueAnimator gradientAnimator;
    private ObjectAnimator pulseAnimator;

    private int serverRetryCount = 0;
    private long exoPlayerPosition = 0;
    private boolean wasExoPlayerPlaying = false;
    private long exoBufferingStartedAtMs = 0L;
    private long exoLastBufferingAtMs = 0L;
    private int exoRecentBufferingCount = 0;
    private boolean exoLowBitrateFallbackApplied = false;
    private int exoStabilityLevel = 0;
    private final Handler exoStallHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private Runnable exoStallRunnable;
    private long exoLastObservedPositionMs = -1L;
    private long exoLastObservedRealtimeMs = 0L;
    private int exoStallRecoveryAttempts = 0;
    private long exoLastRecoveryAtMs = 0L;
    @Nullable
    private Runnable exoLongBufferingRunnable;
    private long lastExoLongBufferingAtMs = 0L;

    private GestureDetector gestureDetector;
    private float touchDownX = 0f;
    private float touchDownY = 0f;
    private long touchDownTime = 0L;
    private boolean isPotentialTap = false;
    private long lastTapTime = 0L;
    private float lastTapX = 0f;
    private float lastTapY = 0f;
    private final Runnable singleTapRunnable = () -> {
        lastTapTime = 0L;
        toggleControls();
    };
    private boolean isFullscreenMode = false;
    private boolean autoEnterFullscreenPending = true;

    private boolean autoNextTriggered = false;
    private boolean finalEpisodeReturnTriggered = false;
    private boolean episodeMarkedWatched = false;
    private boolean nextEpisodeOverlayShown = false;
    private int localCountdownRemaining = -1;
    /** Last value rendered by the overlay; prevents redundant UI updates between probes. */
    private int lastOverlayRemainingSecond = -1;
    /** Real WebView sample, used only to increase probe cadence near the overlay threshold. */
    private long lastConfirmedWebRemainingMs = -1L;
    private Runnable countdownRunnable;
    @Nullable
    private Boolean nextEpisodeAvailable = null;
    private String nextEpisodeAvailabilityUrl = "";
    private boolean nextEpisodeAvailabilityCheckInFlight = false;
    private boolean autoplayGestureSent = false;
    private int autoplayKickCount = 0;
    private long lastAutoplayKickAtMs = 0L;
    private long lastWebPlaybackProgressAt = 0L;
    private float lastKnownWebCurrentTimeSec = 0f;
    private float lastKnownWebDurationSec = 0f;
    private boolean lastKnownWebPaused = true;
    /** Invalidates asynchronous timing callbacks when the active playback changes. */
    private long playbackTimingGeneration = 0L;
    private long webBootstrapGeneration = 0L;
    private long lastCloudProgressSyncAt = 0L;
    private long currentServerStartedAtMs = 0L;
    private String currentPlaybackHost = "";

    // Nuevos managers unificados
    private LocalPersistenceManager localPersistenceManager;
    private SyncManager syncManager;
    private boolean managersInitialized = false;
    private final AnimeSourceResolver av1SourceResolver = new AnimeSourceResolver();
    @Nullable
    private String resolvedAv1BaseUrlForCurrentJkAnime;
    private boolean av1ResolutionAttemptedForCurrentJkAnime = false;
    @Nullable
    private String resolvedJkBaseUrlForCurrentAv1Anime;
    private boolean jkResolutionAttemptedForCurrentAv1Anime = false;
    private boolean runtimeFallbackAttempted = false;
    private boolean currentEpisodeUsesAv1Data = false;

    private Handler webViewEndHandler = new Handler(Looper.getMainLooper());
    private Handler webViewProgressHandler = new Handler(Looper.getMainLooper());
    private Handler nextEpisodeCountdownHandler = new Handler(Looper.getMainLooper());
    private Handler webPlaybackProbeHandler = new Handler(Looper.getMainLooper());
    private long nextExoEndCheckTime = 0;
    private long nextWebViewEndCheckTime = 0;
    private Runnable webPlaybackProbeRunnable;
    private boolean webJsEvalInFlight = false;
    private boolean isWebViewBusy = false;
    private long webJsEvalStartedAtMs = 0L;
    private long lastJsExecutionTime = 0L;
    private long lastWebProgressSaveAtMs = 0L;
    private long lastSavedPlaybackPositionMs = -1L;
    private long lastContinueHistoryBridgeAtMs = 0L;
    private long lastContinueHistoryBridgeProgressMs = -1L;
    private String lastContinueHistoryBridgeUrl = "";
    private boolean isActivityPaused = false;
    private boolean replayFromStartRequested = false;
    private boolean audioUnlocked = false;
    private boolean lastAppliedWebFullscreenState = false;
    private long lastFullscreenReapplyScheduledAtMs = 0L;
    private long lastWebFullscreenTriggerAtMs = 0L;
    @Nullable
    private Runnable webFullscreenRunnable;
    private boolean ultraStableWebViewMode = true;
    private boolean skipOpeningToastShown = false;

    private LinearLayout layoutNextEpisodeOverlay;
    private TextView tvNextEpisodeLabel;
    private TextView tvNextEpisodeCountdown;
    private ImageView ivSeekFeedbackLeft;
    private ImageView ivSeekFeedbackRight;

    private static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",
            "cdn.jkanime.net", "static.jkanime.net", "img.jkanime.net",
            "playmudos.com",
            "animev1.com",
            "animeav1.com", // AGREGADO: permitir animeav1
            "uns.bio", "upnshare.com", "byselapuix.com", "n1mwq.org", "jamesbornmain.com", "zilla-networks.com", "player.zilla-networks.com", "pixeldrain.com",
            
            "latinoyt.com", "burstcloud.co", "burstcloud.net",
            "sfastwish.com", "streamwish.com", "wishembed.com", "strwish.com",
            "strwishs.com", "wishfast.top", "embedwish.com", "awish.pro",
            "dwish.pro", "flaswish.com", "hlswish.com",
            "voe.sx", "voe.to", "voe.la", "voe.pm", "voe.de", "voex.net",
            "jeremyparticipantanything.com", "reputationscauseracially.com", "kennethwillsonslowly.com",
            "robertwholesalecarrier.com", "donaldthereforefrequently.com", "albertislandsconsequences.com",
            "tuktuk.online", "20demcar.com", "yugote.com",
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
            "imasdk.googleapis.com", "phruk.org", "ads-twitter.com",
            "popads.net", "popcash.net", "propellerads.com",
            "adsterra.com", "exoclick.com", "juicyads.com",
            "clickadu.com", "onclkds.com", "adcash.com",
            "monetag.com", "hilltopads.net", "hilltopads.com",
            "highperformancegate.com", "highcpmgate.com", "effectiveratecpm.com",
            "deloplen.com", "galaksion.com", "rollerads.com", "richpush.co",
            "onclickalgo.com", "onclickperformance.com", "cootlogu.net",
            "alwingulla.com", "admaven.com", "ad-maven.com",
            "tsyndicate.com", "trafficstars.com", "vlitag.com",
            "a-ads.com", "adtrue.com", "bidvertiser.com", "revenuehits.com", "yllix.com",
            "delivery-node.com", "m2pub.com", "exdynsrv.com", "ptengine.com", "histats.com",
            "popmyads.com", "adlightning.com", "clckr.com", "adsco.re", "adkernel.com",
            "trafficjunky.com", "adspirit.de", "adnxs.com", "criteo.com", "outbrain.com", "taboola.com",
            "shorte.st", "linkvertise.com", "adf.ly"
    ));

    private boolean isHardAdUrl(String lower) {
        if (lower == null || lower.isEmpty()) return false;
        return lower.contains("popunder") || lower.contains("popads") || lower.contains("popcash") ||
                lower.contains("adsterra") || lower.contains("clickadu") || lower.contains("propellerads") ||
                lower.contains("monetag") || lower.contains("hilltopads") || lower.contains("highperformancegate") ||
                lower.contains("highcpmgate") || lower.contains("exoclick") || lower.contains("juicyads") ||
                lower.contains("adcash") || lower.contains("onclkds") || lower.contains("deloplen") ||
                lower.contains("galaksion") || lower.contains("rollerads") || lower.contains("cootlogu") ||
                lower.contains("alwingulla") || lower.contains("admaven") || lower.contains("ad-maven") ||
                lower.contains("doubleclick") || lower.contains("googlesyndication") ||
                lower.contains("googleadservices") || lower.contains("vast.xml") ||
                lower.contains("imasdk.googleapis.com") || lower.contains("ima3.js") || lower.contains("phruk.org") ||
                lower.contains("delivery-node") || lower.contains("m2pub") || lower.contains("exdynsrv") ||
                lower.contains("popmyads") || lower.contains("clckr") || lower.contains("adsco.re") ||
                lower.contains("prebid") || lower.contains("adservice.google") ||
                lower.contains("/ads.js") || lower.contains("/ad.js") || lower.contains("/advert") ||
                lower.contains("banner.js");
    }

    private boolean isJKAnimeNativePlayer() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        return isJkLikeServer(serverList.get(currentServerIndex));
    }

    private boolean isCurrentServerJkLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        return isJkLikeServer(serverList.get(currentServerIndex));
    }

    private boolean isJkLikeServer(@Nullable Server server) {
        if (server == null) return false;
        try {
            String name = server.getNombre() == null ? "" : server.getNombre().toLowerCase();
            String url = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();
            return name.contains("desu") || name.contains("magi") || name.contains("jklatino")
                    || name.contains("jkanime player") || name.contains("jkplayer")
                    || url.contains("jkdesu.com") || url.contains("jkdesa.com")
                    || url.contains("jkplayers.com") || url.contains("playmudos.com");
        } catch (Exception e) { return false; }
    }

    private boolean isJKAnimeDirectUrl(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return lower.contains("jkanime.net") || lower.contains("jkdesu.com")
                || lower.contains("jkdesa.com") || lower.contains("jkplayers.com")
                || lower.contains("playmudos.com");
    }

    private boolean isAnimeV1Source() {
        if (animeItem == null) return false;
        String fuente = animeItem.getFuente() != null ? animeItem.getFuente().toLowerCase().trim() : "";
        if ("animev1".equals(fuente)) return true;
        String url = animeItem.getDetailUrl();
        return url != null && url.contains("animev1.com");
    }

    private boolean isAnimeAV1Source() {
        if (animeItem == null) return false;
        String fuente = animeItem.getFuente() != null ? animeItem.getFuente().toLowerCase().trim() : "";
        if ("animeav1".equals(fuente)) return true;
        String url = animeItem.getDetailUrl();
        return url != null && url.contains("animeav1.com");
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

        // Inicializar managers unificados AHORA (no en handler diferido) para
        // que saveProgressToLocalPersistence funcione desde el primer momento.
        localPersistenceManager = LocalPersistenceManager.getInstance(this);
        syncManager = SyncManager.getInstance(this);
        managersInitialized = true;

        // Defer non-critical initialization to reduce main thread blocking (fixes 1725ms onCreate)
        mainHandler.post(() -> {
            audioOptimizer = new AudioOptimizer(this);
            audioOptimizer.optimizeSystemAudio();
            BufferOptimizer.logBufferStrategy();

            // Inicializar gestor de idioma de audio
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            languageManager = new PlayerLanguageManager(EpisodeDetailActivity.this);
            languageManager.setOnLanguageChangeListener((newLangCode, needsServerReload) -> {
                if (needsServerReload && isAnimeAV1Source()) {
                    reloadServersByLanguage(newLangCode);
                } else if (!needsServerReload && exoPlayer != null && audioTrackHelper != null) {
                    audioTrackHelper.selectBestAudioTrack(newLangCode);
                }
                updateLanguageBadge();
            });
            Log.d(TAG, "Audio preference loaded: " + languageManager.getCurrentLanguage());
            ultraStableWebViewMode = prefs.getBoolean(PREF_ULTRA_STABLE_WEBVIEW, true);
            Log.d(TAG, "Ultra stable WebView mode: " + ultraStableWebViewMode);
        });

        // Disk cache eviction is already async via executor, call it directly
        evictExpiredDiskCache();

        setupToolbar();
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
            lastSavedPlaybackPositionMs = -1L;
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
            episodeMarkedWatched = false;
            mainHandler.post(() -> loadEpisodeData());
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
        ivSeekFeedbackLeft = findViewById(R.id.ivSeekFeedbackLeft);
        ivSeekFeedbackRight = findViewById(R.id.ivSeekFeedbackRight);
        if (layoutNextEpisodeOverlay != null) {
            layoutNextEpisodeOverlay.setOnClickListener(v -> {
                hideNextEpisodeOverlay();
                checkAndNavigateNext(false);
            });
        }

        playerTouchOverlay = findViewById(R.id.playerTouchOverlay);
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

        if (ivThumbnail != null) { ivThumbnail.setClickable(true); ivThumbnail.setOnClickListener(v -> openAnimeDetail()); }
        if (tvTitle != null) { tvTitle.setClickable(true); tvTitle.setOnClickListener(v -> openAnimeDetail()); }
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
        if (parsedBaseUrl != null && !parsedBaseUrl.isEmpty()) return parsedBaseUrl;
        if (episodeUrl == null || episodeUrl.isEmpty()) return "";

        String normalized = episodeUrl.trim();
        if (!normalized.endsWith("/")) normalized += "/";

        if (normalized.contains("latinoyt.com/anime/")) {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile("(https?://[^/]+/anime/)([^/]+)/?", java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher m = p.matcher(normalized);
            if (m.find()) {
                String slug = m.group(2).replaceAll("-capitulo-[0-9]+$", "").replaceAll("-episodio-[0-9]+$", "");
                return m.group(1) + slug + "/";
            }
        }

        if (normalized.contains("animev1.com/ver/")) {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile("https?://animev1\\.com/ver/(.+)-(\\d+)/?$", java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher m = p.matcher(normalized);
            if (m.find()) return "https://animev1.com/" + m.group(1) + "/";
        }

        try {
            String trimmed = normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
            int lastSlash = trimmed.lastIndexOf('/');
            if (lastSlash > 0) {
                String tail = trimmed.substring(lastSlash + 1);
                if (tail.matches("\\d+")) return trimmed.substring(0, lastSlash + 1);
            }
        } catch (Exception ignored) {}

        return normalized;
    }

        private void setupEpisodeNavButtons() {
        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) {
            if (btnPrevEpisode != null) { btnPrevEpisode.setEnabled(false); btnPrevEpisode.setAlpha(0.4f); }
            if (btnPlayerPrevEpisode != null) { btnPlayerPrevEpisode.setEnabled(false); btnPlayerPrevEpisode.setAlpha(0.4f); }
            nextEpisodeAvailable = Boolean.FALSE;
            nextEpisodeAvailabilityUrl = "";
            nextEpisodeAvailabilityCheckInFlight = false;
            syncNextEpisodeUi();
            return;
        }
        if (btnPrevEpisode != null) {
            boolean hasPrev = currentEpisodeNumber > 1;
            btnPrevEpisode.setEnabled(hasPrev); btnPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
            btnPrevEpisode.setOnClickListener(v -> { if (hasPrev) navigateToEpisode(currentEpisodeNumber - 1); });
            if (btnPlayerPrevEpisode != null) { btnPlayerPrevEpisode.setEnabled(hasPrev); btnPlayerPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f); }
        }
        if (btnNextEpisode != null) {
            btnNextEpisode.setOnClickListener(v -> checkAndNavigateNext(false));
        }
        if (btnPlayerNextEpisode != null) {
            btnPlayerNextEpisode.setOnClickListener(v -> checkAndNavigateNext(false));
        }
        requestNextEpisodeAvailabilityCheck();
        syncNextEpisodeUi();
    }

        private void checkAndNavigateNext(boolean isAutomatic) {
        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty() || isDestroyed() || isFinishing()) return;
        if (!isAutomatic && nextEpisodeAvailable == null) {
            Toast.makeText(this, "Verificando disponibilidad...", Toast.LENGTH_SHORT).show();
            return;
        }

        // --- NUEVO: Lógica 90% para salto manual ---
        if (!isAutomatic && !episodeMarkedWatched && animeItem != null) {
            long duration = exoPlayer != null ? exoPlayer.getDuration() : (long)(lastKnownWebDurationSec * 1000f);
            long current = exoPlayer != null ? exoPlayer.getCurrentPosition() : (long)(lastKnownWebCurrentTimeSec * 1000f);
            if (duration > 0 && current > 0) {
                float progressPercent = (float) current / duration;
                if (progressPercent >= 0.90f) {
                    savePendingWatchedEpisode(animeItem.getDetailUrl(), animeItem.getTitulo());
                }
            }
        }
        // -------------------------------------------

        if (isAutomatic) {
            markCurrentEpisodeWatched(); // idempotente por el flag episodeMarkedWatched
        }
        int nextEp = currentEpisodeNumber + 1;
        String nextUrl = buildEpisodeUrl(nextEp);
        if (Boolean.FALSE.equals(nextEpisodeAvailable) && nextUrl.equals(nextEpisodeAvailabilityUrl)) {
            hideNextEpisodeOverlay();
            if (isAutomatic) {
                returnToOriginAfterFinalEpisode();
            } else {
                Toast.makeText(this, "No hay episodio siguiente disponible", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (Boolean.TRUE.equals(nextEpisodeAvailable) && nextUrl.equals(nextEpisodeAvailabilityUrl)) {
            navigateToEpisode(nextEp);
            return;
        }
        executor.execute(() -> {
            boolean exists = false;
            for (int retry = 0; retry < (isAutomatic ? 3 : 1); retry++) {
                exists = episodeExists(nextUrl);
                if (exists) break;
                if (retry < 2) {
                    try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
                }
            }
            final boolean finalExists = exists;
            mainHandler.post(() -> {
                nextEpisodeAvailabilityCheckInFlight = false;
                nextEpisodeAvailabilityUrl = nextUrl;
                nextEpisodeAvailable = finalExists;
                syncNextEpisodeUi();
                if (finalExists) {
                    navigateToEpisode(nextEp);
                } else {
                    hideNextEpisodeOverlay();
                    if (isAutomatic) {
                        returnToOriginAfterFinalEpisode();
                    } else {
                        Toast.makeText(this, "No hay episodio siguiente disponible", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        });
    }

    private void requestNextEpisodeAvailabilityCheck() {
        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) {
            nextEpisodeAvailable = Boolean.FALSE;
            nextEpisodeAvailabilityUrl = "";
            nextEpisodeAvailabilityCheckInFlight = false;
            syncNextEpisodeUi();
            return;
        }
        String nextUrl = buildEpisodeUrl(currentEpisodeNumber + 1);
        if (nextUrl == null || nextUrl.isEmpty()) {
            nextEpisodeAvailable = Boolean.FALSE;
            nextEpisodeAvailabilityUrl = "";
            nextEpisodeAvailabilityCheckInFlight = false;
            syncNextEpisodeUi();
            return;
        }
        if (nextUrl.equals(nextEpisodeAvailabilityUrl) && nextEpisodeAvailable != null) {
            syncNextEpisodeUi();
            return;
        }
        if (nextEpisodeAvailabilityCheckInFlight && nextUrl.equals(nextEpisodeAvailabilityUrl)) {
            return;
        }
        nextEpisodeAvailabilityUrl = nextUrl;
        nextEpisodeAvailable = null;
        nextEpisodeAvailabilityCheckInFlight = true;
        syncNextEpisodeUi();
        executor.execute(() -> {
            boolean exists = episodeExists(nextUrl);
            mainHandler.post(() -> {
                String currentExpected = (currentEpisodeNumber > 0 && !animeBaseUrl.isEmpty())
                        ? buildEpisodeUrl(currentEpisodeNumber + 1)
                        : "";
                if (!nextUrl.equals(currentExpected)) {
                    return;
                }
                nextEpisodeAvailabilityCheckInFlight = false;
                nextEpisodeAvailabilityUrl = nextUrl;
                nextEpisodeAvailable = exists;
                if (exists && animeItem != null) {
                    NextEpisodeValidator.removePendingForEpisodeUrl(EpisodeDetailActivity.this, nextUrl);
                    NextEpisodeValidator.removePendingForAnime(EpisodeDetailActivity.this, animeItem.getDetailUrl());
                }
                syncNextEpisodeUi();
            });
        });
    }
    private boolean isNextEpisodeKnownAvailable() {
        return Boolean.TRUE.equals(nextEpisodeAvailable);
    }
    private boolean isLandscapeNow() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }
    private boolean shouldShowPlayerNextEpisodeButton() {
        // Se mantiene visible en controles (portrait y landscape) reflejando disponibilidad con enabled/alpha
        return true;
    }
    private void syncNextEpisodeUi() {
        runOnUiThread(() -> {
            boolean showNext = isNextEpisodeKnownAvailable();
            if (btnNextEpisode != null) {
                btnNextEpisode.setVisibility(View.VISIBLE);
                btnNextEpisode.setEnabled(showNext);
                btnNextEpisode.setAlpha(showNext ? 1.0f : 0.4f);
                btnNextEpisode.setText("Siguiente");
            }
            if (btnPlayerNextEpisode != null) {
                btnPlayerNextEpisode.setEnabled(showNext);
                btnPlayerNextEpisode.setAlpha(showNext ? 1.0f : 0.4f);
                btnPlayerNextEpisode.setVisibility(shouldShowPlayerNextEpisodeButton()
                        ? View.VISIBLE
                        : View.GONE);
            }
            if (Boolean.FALSE.equals(nextEpisodeAvailable)) {
                hideNextEpisodeOverlay();
            }
        });
    }
    private void markCurrentEpisodeWatched() {
        if (animeItem == null || animeItem.getDetailUrl() == null
                || animeItem.getDetailUrl().trim().isEmpty()) return;
        if (episodeMarkedWatched) return; // idempotente
        episodeMarkedWatched = true;

        // 1. Limpiar URL y marcar como visto
        String currentUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
        WatchedManager.markWatched(this, currentUrl, animeItem != null ? animeItem.getTitulo() : null);
        WatchedHistoryManager.addWatchedEpisode(
            this,
            animeItem,
            ContinueWatchingManager.getSavedProgressMs(this, currentUrl)
        );
        // Remover de inmediato para que no siga apareciendo en "Continuar viendo".
        // Si el siguiente episodio existe, se vuelve a guardar en el callback.
        HomeFragment.removeFromHistory(this, animeItem);

        // 2. Calcular URL del siguiente episodio
        String nextUrl = WatchedManager.buildNextEpisodeUrl(currentUrl);

        if (nextUrl == null || nextUrl.isEmpty()) {
            // Serie terminada: quitar del historial
            HomeFragment.removeFromHistory(this, animeItem);
            // TambiÃƒÂ©n limpiar cualquier pending registrado
            NextEpisodeValidator.removePendingForAnime(this, currentUrl);
            Log.d(TAG, "Continuar viendo Ã¢â€ â€™ serie terminada, removida del historial");
            return;
        }

        // 3. Validar en background si el siguiente episodio YA estÃƒÂ¡ disponible
        //    antes de guardarlo en "Continuar viendo". Esto corrige el bug principal:
        //    series en emisiÃƒÂ³n ya no avanzarÃƒÂ¡n a episodios inexistentes.
        Log.d(TAG, "Validando disponibilidad del siguiente episodio: " + nextUrl);

        NextEpisodeValidator.validateAndSaveNext(
                this,
                animeItem,
                currentEpisodeNumber,
                nextUrl,
                executor,
                (nextItem, isNew) -> {
                    if (nextItem != null) {
                        // El episodio existe → guardar en historial normalmente
                        // Si el episodio ya fue visto, no lo metas a Continuar Viendo
                        if (WatchedManager.isWatched(EpisodeDetailActivity.this, nextUrl)) {
                            nextEpisodeAvailable = Boolean.TRUE;
                            nextEpisodeAvailabilityUrl = nextUrl;
                            NextEpisodeValidator.removePendingForAnime(EpisodeDetailActivity.this, animeItem.getDetailUrl());
                            syncNextEpisodeUi();
                            Log.d(TAG, "Continuar viendo → siguiente ep ya visto, omitido: " + nextUrl);
                            return;
                        }
                        nextEpisodeAvailable = Boolean.TRUE;
                        nextEpisodeAvailabilityUrl = nextUrl;
                        HomeFragment.saveToHistory(this, nextItem);
                        syncNextEpisodeUi();
                        // El overlay ya se activó desde startExoPlayerEndChecker al llegar al trigger
                        Log.d(TAG, "Continuar viendo → siguiente ep disponible: " + nextUrl);
                    } else {
                        // El episodio NO existe aún (serie en emisión):
                        // - Se guardó un "pending" interno en NextEpisodeValidator
                        // - Quitar el episodio actual de "Continuar viendo" para no
                        //   mostrar contenido inaccesible
                        nextEpisodeAvailable = Boolean.FALSE;
                        nextEpisodeAvailabilityUrl = nextUrl;
                        syncNextEpisodeUi();
                        HomeFragment.removeFromHistory(this, animeItem);
                        // Ocultar overlay si estaba visible (el siguiente episodio no existe)
                        if (nextEpisodeOverlayShown) {
                            hideNextEpisodeOverlay();
                        }
                        Log.d(TAG, "Continuar viendo → ep siguiente no disponible aún, pending guardado");
                    }
                });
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
        long minInterval = ultraStableWebViewMode ? WEB_JS_MIN_INTERVAL_ULTRA_MS : WEB_JS_MIN_INTERVAL_MS;
        if (isWebViewBusy) return false;
        if ((now - lastJsExecutionTime) < minInterval) return false;
        lastJsExecutionTime = now;
        return true;
    }

    private boolean shouldPersistProgress(long currentMs) {
        if (currentMs <= 0) return false;
        if (lastSavedPlaybackPositionMs < 0) return true;
        return Math.abs(currentMs - lastSavedPlaybackPositionMs) >= MIN_PROGRESS_DELTA_MS;
    }

    private boolean isProblematicWebFullscreenServer() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        try {
            Server s = serverList.get(currentServerIndex);
            String name = s.getNombre() == null ? "" : s.getNombre().toLowerCase();
            String url = s.getEmbedUrl() == null ? "" : s.getEmbedUrl().toLowerCase();
            return name.contains("alpha") || name.contains("moon") || name.contains("streamwish")
                    || url.contains("burstcloud") || url.contains("filemoon") || url.contains("f75s")
                    || url.contains("streamwish") || url.contains("latinoyt.com/new/play/");
        } catch (Exception ignored) {
            return false;
        }
    }

    private long getWebProgressActiveIntervalMs() {
        return ultraStableWebViewMode ? WEB_PROGRESS_ACTIVE_INTERVAL_ULTRA_MS : WEB_PROGRESS_ACTIVE_INTERVAL_MS;
    }

    private long getWebProgressIdleIntervalMs() {
        return ultraStableWebViewMode ? WEB_PROGRESS_IDLE_INTERVAL_ULTRA_MS : WEB_PROGRESS_IDLE_INTERVAL_MS;
    }

    private long getWebOverlayProbeIntervalMs() {
        return lastConfirmedWebRemainingMs > 0L && lastConfirmedWebRemainingMs <= 105_000L
                ? 250L : 500L;
    }

    private long getWebEndDetectorIntervalMs() {
        return ultraStableWebViewMode ? WEB_END_DETECTOR_INTERVAL_ULTRA_MS : WEB_END_DETECTOR_INTERVAL_MS;
    }

    private long getWebProbeIntervalMs() {
        return ultraStableWebViewMode ? WEB_PROBE_INTERVAL_ULTRA_MS : WEB_PROBE_INTERVAL_MS;
    }

    private long getWebBootstrapVerifyIntervalMs() {
        return ultraStableWebViewMode ? WEB_BOOTSTRAP_VERIFY_INTERVAL_ULTRA_MS : WEB_BOOTSTRAP_VERIFY_INTERVAL_MS;
    }

    private long getFullscreenReapplyDebounceMs() {
        return ultraStableWebViewMode ? FULLSCREEN_REAPPLY_DEBOUNCE_ULTRA_MS : FULLSCREEN_REAPPLY_DEBOUNCE_MS;
    }

    private long getWebFullscreenTriggerMinIntervalMs() {
        return ultraStableWebViewMode ? WEB_FULLSCREEN_TRIGGER_MIN_INTERVAL_ULTRA_MS : WEB_FULLSCREEN_TRIGGER_MIN_INTERVAL_MS;
    }

    private long getPlayPauseSyncDelayMs() {
        return ultraStableWebViewMode ? WEB_PLAYPAUSE_SYNC_DELAY_ULTRA_MS : WEB_PLAYPAUSE_SYNC_DELAY_MS;
    }

    private long getProgressAutosaveIntervalMs() {
        return ultraStableWebViewMode ? WEB_PROGRESS_AUTOSAVE_INTERVAL_ULTRA_MS : WEB_PROGRESS_AUTOSAVE_INTERVAL_MS;
    }

    private void startWebViewProgressMonitor() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        final android.webkit.WebView activeWebView = webViewPlayer;
        final long generation = playbackTimingGeneration;
        webViewProgressHandler.removeCallbacksAndMessages(null);
        final Runnable[] progressChecker = {null};
        progressChecker[0] = () -> {
            if (generation != playbackTimingGeneration || webViewPlayer != activeWebView
                    || webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE || isSeeking) {
                webViewProgressHandler.postDelayed(progressChecker[0], getWebProgressIdleIntervalMs());
                return;
            }
            if (!tryAcquireWebJsSlot()) {
                long retryDelay = isPlaying ? getWebProgressActiveIntervalMs() : getWebProgressIdleIntervalMs();
                webViewProgressHandler.postDelayed(progressChecker[0], retryDelay);
                return;
            }
            try {
                if (activeWebView.getHandler() == null) {
                    releaseWebJsSlot();
                    webViewProgressHandler.removeCallbacksAndMessages(null);
                    return;
                }
                activeWebView.evaluateJavascript(
                        "(function(){" +
                        "try{document.querySelectorAll('.spin,[class*=\"spin\"],img.icon,#jw-loader,.guestMode,.jw-display-icon-container,.jw-display-icon-display,.jw-controls,.jw-controlbar').forEach(function(e){e.style.setProperty('display','none','important');e.style.setProperty('visibility','hidden','important');e.style.setProperty('opacity','0','important');e.style.setProperty('pointer-events','none','important');});}catch(e){}" +
                        "function fV(r){if(!r)return null;var v=r.querySelector('video');if(v)return v;var all=r.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){v=fV(all[i].shadowRoot);if(v)return v;}}return null;}" +
                        "var v=fV(document);" +
                        "if(typeof jwplayer!=='undefined'){" +
                        "  try{" +
                        "    var p=jwplayer();" +
                        "    if(p.getMute&&p.getMute()){p.setMute(false);p.setVolume(100);}" +
                        "    if(typeof p.setControls==='function')p.setControls(false);" +
                        "  }catch(e){}" +
                        "}" +
                        "if(v){" +
                        "  if(v.muted){try{v.muted=false;v.defaultMuted=false;v.removeAttribute('muted');v.volume=1.0;}catch(e){}}" +
                        "  var d=(v.duration&&isFinite(v.duration))?v.duration:0;return v.currentTime+','+d+','+(v.paused?1:0);" +
                        "}" +
                        "if(typeof jwplayer!=='undefined'){try{var p2=jwplayer();return (p2.getPosition?p2.getPosition():0)+','+(p2.getDuration?p2.getDuration():0)+','+(p2.getState&&p2.getState()==='playing'?0:1);}catch(e){}}" +
                        "var mp=document.querySelector('media-player');" +
                        "if(mp){if(mp.muted){try{mp.muted=false;}catch(e){}}return (mp.currentTime||0)+','+(mp.duration||0)+','+(mp.paused?1:0);}" +
                        "return '0,0,1';})();",
                        result -> {
                            releaseWebJsSlot();
                            if (generation != playbackTimingGeneration || webViewPlayer != activeWebView) return;
                            if (result != null && !result.equals("null") && !result.isEmpty()) {
                                try {
                                    String clean = result.replace("\"", "");
                                    String[] parts = clean.split(",");
                                    if (parts.length >= 2) {
                                        float current = Float.parseFloat(parts[0]);
                                        float duration = Float.parseFloat(parts[1]);
                                        boolean paused = parts.length >= 3 && "1".equals(parts[2]);
                                        if (duration > 0 && current >= 0) {
                                            applyRealWebViewTiming(current, duration, paused, true);
                                            if (animeItem != null) {
                                                ContinueWatchingManager.saveDurationMs(
                                                        EpisodeDetailActivity.this,
                                                        animeItem.getDetailUrl(),
                                                        (long)(duration * 1000f));
                                            }
                                        }
                                    }
                                } catch (Exception ignored) {}
                            }
                            long nextInterval = isPlaying ? getWebProgressActiveIntervalMs() : getWebProgressIdleIntervalMs();
                            webViewProgressHandler.postDelayed(progressChecker[0], nextInterval);
                        });
            } catch (Throwable t) {
                releaseWebJsSlot();
                Log.w(TAG, "WebView progress monitor stopped: " + t.getMessage());
                webViewProgressHandler.removeCallbacksAndMessages(null);
            }
        };
        webViewProgressHandler.postDelayed(progressChecker[0], 2500);
    }

    /** Uses a direct WebView video sample as the only source for overlay decisions. */
    private void applyRealWebViewTiming(float currentSec, float durationSec, boolean paused,
                                        boolean updateOverlay) {
        lastKnownWebPaused = paused;
        isPlaying = !paused;
        isUserPaused = paused;
        runOnUiThread(() -> setPlayPauseIcon(!paused));
        if (durationSec <= 0f || currentSec < 0f) return;
        lastKnownWebCurrentTimeSec = Math.min(currentSec, durationSec);
        lastKnownWebDurationSec = durationSec;
        lastWebPlaybackProgressAt = System.currentTimeMillis();
        lastConfirmedWebRemainingMs = Math.max(0L,
                (long) ((durationSec - lastKnownWebCurrentTimeSec) * 1000f));
        runOnUiThread(() -> {
            updateWebViewTimeFromCache();
            if (updateOverlay) {
                syncOverlayFromRealPosition((long) (durationSec * 1000f),
                        (long) (currentSec * 1000f), !paused);
            }
        });
    }

    private boolean episodeExists(String url) {
        return NextEpisodeValidator.checkEpisodeExists(url);
    }

    private void setupExoPlayerAutoNext(androidx.media3.exoplayer.ExoPlayer player) {
        player.addListener(new androidx.media3.common.Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == androidx.media3.common.Player.STATE_BUFFERING) {
                    if (exoBufferingStartedAtMs == 0L) {
                        exoBufferingStartedAtMs = System.currentTimeMillis();
                        Log.w(TAG, "ExoPlayer BUFFERING at " + player.getCurrentPosition() + "ms");
                    }

                    // Count only buffering events after playback has started.
                    if (pageLoadedSuccessfully) {
                        long now = System.currentTimeMillis();
                        if ((now - exoLastBufferingAtMs) > EXO_BUFFERING_BURST_WINDOW_MS) exoRecentBufferingCount = 1;
                        else exoRecentBufferingCount++;
                        exoLastBufferingAtMs = now;

                        if (exoStabilityLevel == 0 && exoRecentBufferingCount >= EXO_REBUFFER_THRESHOLD) {
                            applyExoStabilityFallback();
                        } else if (exoStabilityLevel == 1 && exoRecentBufferingCount >= (EXO_REBUFFER_THRESHOLD + 2)) {
                            applyExoStabilityFallback();
                        }

                        scheduleExoLongBufferingCheck();
                    }
                } else if (state == androidx.media3.common.Player.STATE_READY) {
                    cancelExoLongBufferingCheck();
                    if (exoBufferingStartedAtMs > 0L) {
                        long bufferingMs = System.currentTimeMillis() - exoBufferingStartedAtMs;
                        Log.w(TAG, "ExoPlayer READY after buffering " + bufferingMs + "ms");
                        exoBufferingStartedAtMs = 0L;
                    }

                    if (!pageLoadedSuccessfully) {
                        pageLoadedSuccessfully = true;
                        cancelTimeout();
                        runOnUiThread(() -> onServerLoadSuccess());
                    }
                    runOnUiThread(EpisodeDetailActivity.this::hideLoadingOverlayNow);

                    // Guardar duración real y calcular tiempo exacto para overlay (100s antes del final)
                    long durationMs = player.getDuration();
                    if (durationMs > 0 && durationMs != androidx.media3.common.C.TIME_UNSET) {
                        ContinueWatchingManager.saveDurationMs(EpisodeDetailActivity.this,
                                animeItem != null ? animeItem.getDetailUrl() : null, durationMs);
                        long currentPos = player.getCurrentPosition();
                        syncOverlayFromRealPosition(durationMs, currentPos, player.isPlaying());
                    }
                    runOnUiThread(() -> { updateTimeDisplay(); startTimeUpdater(); startExoPlayerEndChecker(); });
                    startExoStallMonitor();
                    mainHandler.postDelayed(() -> {
                        if (exoPlayer != null && exoPlayer.isPlaying()) {
                            androidx.media3.common.VideoSize vs = exoPlayer.getVideoSize();
                            if (vs.width == 0 || vs.height == 0) { Log.w(TAG, "ExoPlayer: video en blanco, cambiando a WebView"); runOnUiThread(() -> fallbackToWebView()); }
                        }
                    }, 4000);
                }
                if (state == androidx.media3.common.Player.STATE_ENDED) {
                    stopExoStallMonitor();
                    cancelExoLongBufferingCheck();
                    // Marcar como visto si no se marcó antes (ej. con el timer de 100s)
                    if (!episodeMarkedWatched) {
                        markCurrentEpisodeWatched();
                    }
                    if (!autoNextTriggered) {
                        autoNextTriggered = true;
                        hideNextEpisodeOverlay();
                        checkAndNavigateNext(true);
                    }
                }
            }
            @Override public void onPlayerError(androidx.media3.common.PlaybackException error) {
                stopExoStallMonitor();
                cancelExoLongBufferingCheck();
                Log.e(TAG, "ExoPlayer error: " + error.getMessage() + " (isUserPaused=" + isUserPaused + ", pageLoadedSuccessfully=" + pageLoadedSuccessfully + ")");
                isPlaying = false;

                // Si el usuario pausó el video y el servidor cerró el socket por inactividad, no cambiar de servidor
                if (isUserPaused) {
                    Log.d(TAG, "ExoPlayer error ignorado porque el usuario tiene el video en pausa (socket cerrado por inactividad).");
                    if (exoPlayer != null) {
                        exoPlayerPosition = Math.max(exoPlayerPosition, exoPlayer.getCurrentPosition());
                    }
                    runOnUiThread(() -> setPlayPauseIcon(false));
                    return;
                }

                // Si la reproducción ya había sido exitosa y hubo un corte temporal de red o timeout
                if (pageLoadedSuccessfully && exoErrorRetryCount < MAX_EXO_ERROR_RETRIES) {
                    exoErrorRetryCount++;
                    long retryPos = exoPlayer != null ? Math.max(0, exoPlayer.getCurrentPosition()) : exoPlayerPosition;
                    if (retryPos <= 0) retryPos = getSavedProgressMs();
                    final long finalRetryPos = retryPos;
                    Log.w(TAG, "ExoPlayer error en stream activo. Reintentando reconexión (" + exoErrorRetryCount + "/" + MAX_EXO_ERROR_RETRIES + ") en " + finalRetryPos + "ms");
                    runOnUiThread(() -> {
                        if (currentExoVideoUrl != null && !currentExoVideoUrl.isEmpty()) {
                            retryExoPlayback(currentExoVideoUrl, finalRetryPos, true);
                        } else {
                            fallbackToWebView();
                        }
                    });
                    return;
                }

                final boolean shouldFallbackWebView = shouldFallbackToWebViewOnExoError(error);
                runOnUiThread(() -> {
                    if (shouldFallbackWebView) {
                        Log.w(TAG, "ExoPlayer auth-like error. Falling back to WebView for current server.");
                        fallbackToWebView();
                        return;
                    }
                    if (isCurrentEpisodeAv1Playback()) {
                        Log.w(TAG, "ExoPlayer error on AV1. Falling back to WebView: " + error.getMessage());
                        fallbackToWebView();
                        return;
                    }
                    if (!isLatinoYTSource()) onServerLoadFailed();
                    else fallbackToWebView();
                });
            }
            @Override public void onIsPlayingChanged(boolean isPlayingNow) {
                isPlaying = isPlayingNow;
                if (isPlayingNow) {
                    isUserPaused = false;
                    startExoStallMonitor();
                    cancelTimeout();
                    cancelExoLongBufferingCheck();
                    runOnUiThread(EpisodeDetailActivity.this::hideLoadingOverlayNow);
                    if (controlsVisible) runOnUiThread(() -> {
                        controlsHandler.removeCallbacks(hideControlsRunnable);
                        controlsHandler.postDelayed(hideControlsRunnable, 3000);
                    });
                } else {
                    stopExoStallMonitor();
                    cancelExoLongBufferingCheck();
                    if (exoPlayer != null && !exoPlayer.getPlayWhenReady()) {
                        isUserPaused = true;
                    }
                }
                runOnUiThread(() -> { setPlayPauseIcon(isPlayingNow); updateTimeDisplay(); });
            }
        });
    }

    private boolean shouldFallbackToWebViewOnExoError(@Nullable androidx.media3.common.PlaybackException error) {
        if (error == null) return false;

        int responseCode = extractHttpResponseCode(error);
        if (responseCode != 401 && responseCode != 403 && responseCode != 429) {
            return false;
        }

        if (isLatinoYTSource()) return true;
        if (isCurrentEpisodeAv1Playback()) return true;

        String currentUrl = "";
        if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
            Server current = serverList.get(currentServerIndex);
            if (current != null && current.getEmbedUrl() != null) {
                currentUrl = current.getEmbedUrl().toLowerCase();
            }
        }

        return currentUrl.contains("zilla-networks")
                || currentUrl.contains("player.zilla")
                || currentUrl.contains("mp4upload")
                || currentUrl.contains("streamwish")
                || currentUrl.contains("filemoon")
                || currentUrl.contains("voe.");
    }

    private int extractHttpResponseCode(@Nullable Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            if (cursor instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                return ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) cursor).responseCode;
            }
            cursor = cursor.getCause();
        }
        return -1;
    }

    private void stopExoStallMonitor() {
        if (exoStallRunnable != null) {
            exoStallHandler.removeCallbacks(exoStallRunnable);
        }
        exoStallRunnable = null;
        exoLastObservedPositionMs = -1L;
        exoLastObservedRealtimeMs = 0L;
        cancelExoLongBufferingCheck();
    }

    private void startExoStallMonitor() {
        if (exoPlayer == null) return;
        stopExoStallMonitor();
        exoLastObservedPositionMs = exoPlayer.getCurrentPosition();
        exoLastObservedRealtimeMs = System.currentTimeMillis();

        exoStallRunnable = new Runnable() {
            @Override
            public void run() {
                if (exoPlayer == null) return;

                long now = System.currentTimeMillis();
                if (exoLastRecoveryAtMs > 0L && (now - exoLastRecoveryAtMs) > EXO_STALL_RESET_WINDOW_MS) {
                    exoStallRecoveryAttempts = 0;
                }

                long currentPosition = exoPlayer.getCurrentPosition();
                long duration = exoPlayer.getDuration();
                if (duration > 0 && duration != Long.MIN_VALUE && (duration - currentPosition) <= 2500) {
                    exoLastObservedPositionMs = currentPosition;
                    exoLastObservedRealtimeMs = now;
                    exoStallHandler.postDelayed(this, EXO_STALL_CHECK_INTERVAL_MS);
                    return;
                }

                boolean ready = exoPlayer.getPlaybackState() == androidx.media3.common.Player.STATE_READY;
                boolean playing = exoPlayer.isPlaying();

                if (ready && playing && !isSeeking && pageLoadedSuccessfully) {
                    long elapsed = now - exoLastObservedRealtimeMs;
                    long advanced = currentPosition - exoLastObservedPositionMs;
                    if (elapsed >= EXO_STALL_MIN_ELAPSED_MS && advanced < EXO_STALL_MIN_POSITION_ADVANCE_MS) {
                        recoverFromExoPlaybackStall();
                        exoLastObservedPositionMs = exoPlayer != null ? exoPlayer.getCurrentPosition() : currentPosition;
                        exoLastObservedRealtimeMs = now;
                    } else if (advanced >= EXO_STALL_MIN_POSITION_ADVANCE_MS) {
                        exoLastObservedPositionMs = currentPosition;
                        exoLastObservedRealtimeMs = now;
                    }
                } else {
                    exoLastObservedPositionMs = currentPosition;
                    exoLastObservedRealtimeMs = now;
                }

                exoStallHandler.postDelayed(this, EXO_STALL_CHECK_INTERVAL_MS);
            }
        };

        exoStallHandler.postDelayed(exoStallRunnable, EXO_STALL_CHECK_INTERVAL_MS);
    }

    private void recoverFromExoPlaybackStall() {
        if (exoPlayer == null || isUserPaused || !exoPlayer.getPlayWhenReady()) return;
        exoStallRecoveryAttempts++;
        exoLastRecoveryAtMs = System.currentTimeMillis();
        Log.w(TAG, "ExoPlayer stall detectado. Intento=" + exoStallRecoveryAttempts + " pos=" + exoPlayer.getCurrentPosition() + "ms");

        if (exoStabilityLevel < 2) {
            applyExoStabilityFallback();
        }

        try {
            long currentPosition = exoPlayer.getCurrentPosition();
            long duration = exoPlayer.getDuration();
            if (duration > 0 && duration != Long.MIN_VALUE && currentPosition < duration - 500) {
                exoPlayer.seekTo(currentPosition);
            }
            exoPlayer.setPlayWhenReady(true);
        } catch (Exception e) {
            Log.w(TAG, "Stall recovery failed: " + e.getMessage());
        }
    }

    private void scheduleExoLongBufferingCheck() {
        cancelExoLongBufferingCheck();
        exoLongBufferingRunnable = () -> {
            if (exoPlayer == null) return;
            if (exoPlayer.getPlaybackState() != androidx.media3.common.Player.STATE_BUFFERING) return;
            if (isUserPaused || !exoPlayer.getPlayWhenReady()) {
                Log.d(TAG, "ExoPlayer long buffering check ignorado porque la reproducción está en pausa");
                return;
            }

            long now = System.currentTimeMillis();
            if ((now - lastExoLongBufferingAtMs) < EXO_LONG_BUFFERING_MIN_INTERVAL_MS) return;
            lastExoLongBufferingAtMs = now;

            if (exoStabilityLevel < 2) {
                applyExoStabilityFallback();
                mainHandler.postDelayed(exoLongBufferingRunnable, EXO_LONG_BUFFERING_MS);
                return;
            }

            if (isCurrentServerJkLike()) {
                Log.w(TAG, "ExoPlayer prolonged buffering on JK-like server: switching to WebView fallback");
                fallbackToWebView();
                return;
            }

            Log.w(TAG, "ExoPlayer prolonged buffering: switching server");
            onServerLoadFailed();
        };
        mainHandler.postDelayed(exoLongBufferingRunnable, EXO_LONG_BUFFERING_MS);
    }

    private void cancelExoLongBufferingCheck() {
        if (exoLongBufferingRunnable != null) {
            mainHandler.removeCallbacks(exoLongBufferingRunnable);
            exoLongBufferingRunnable = null;
        }
    }

    private void applyExoStabilityFallback() {
        if (exoTrackSelector == null) return;
        try {
            if (exoStabilityLevel <= 0) {
                exoTrackSelector.setParameters(exoTrackSelector.buildUponParameters()
                        .setForceHighestSupportedBitrate(false)
                        .setForceLowestBitrate(false)
                        .setMinVideoBitrate(EXO_STABILITY_MIN_BITRATE_BPS)
                        .setMaxVideoBitrate(EXO_STABILITY_MAX_BITRATE_BPS));
                exoLowBitrateFallbackApplied = true;
                exoStabilityLevel = 1;
                Log.w(TAG, "ExoPlayer stability fallback L1 enabled. MaxBitrate=" + EXO_STABILITY_MAX_BITRATE_BPS + "bps");
                runOnUiThread(() -> Toast.makeText(this, "Ajustando calidad para evitar trabas", Toast.LENGTH_SHORT).show());
                return;
            }

            if (exoStabilityLevel == 1) {
                exoTrackSelector.setParameters(exoTrackSelector.buildUponParameters()
                        .setForceHighestSupportedBitrate(false)
                        .setForceLowestBitrate(true)
                        .setMinVideoBitrate(0)
                        .setMaxVideoBitrate(EXO_STABILITY_STAGE2_MAX_BITRATE_BPS));
                exoStabilityLevel = 2;
                Log.w(TAG, "ExoPlayer stability fallback L2 enabled. MaxBitrate=" + EXO_STABILITY_STAGE2_MAX_BITRATE_BPS + "bps");
                runOnUiThread(() -> Toast.makeText(this, "Modo ultra estable activado", Toast.LENGTH_SHORT).show());
            }
        } catch (Exception e) {
            Log.w(TAG, "ExoPlayer stability fallback failed: " + e.getMessage());
        }
    }

    private void setPlayPauseIcon(boolean isPlayingNow) {
        if (btnPlayPause == null) return;
        btnPlayPause.setImageResource(isPlayingNow ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }

    private void syncPlayPauseIconFromCurrentPlayer() {
        if (exoPlayer != null) { setPlayPauseIcon(exoPlayer.isPlaying()); return; }
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.evaluateJavascript("(function(){try{var v=document.querySelector('video');if(!v)return '0';return v.paused?'0':'1';}catch(e){return '0';}})();",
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

            OkHttpClient httpClient = TrustAllOkHttpClient.buildMediaClient(this);
            Map<String, String> exoHeaders = buildExoPlayerHeaders(videoUrl);
            OkHttpDataSource.Factory okHttpDataSourceFactory = new OkHttpDataSource.Factory(httpClient).setDefaultRequestProperties(exoHeaders);

            String lowerUrl = videoUrl.toLowerCase();
            boolean isHls = lowerUrl.contains("m3u8") || lowerUrl.contains("/hls");

            androidx.media3.common.MediaItem mediaItem = new androidx.media3.common.MediaItem.Builder().setUri(Uri.parse(videoUrl)).build();
            androidx.media3.exoplayer.source.MediaSource mediaSource;
            if (isHls) {
                mediaSource = new HlsMediaSource.Factory(okHttpDataSourceFactory).createMediaSource(mediaItem);
            } else {
                mediaSource = new ProgressiveMediaSource.Factory(okHttpDataSourceFactory).createMediaSource(mediaItem);
            }

            exoPlayer.setMediaSource(mediaSource);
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
        if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
            String embedUrl = serverList.get(currentServerIndex).getEmbedUrl();
            stopExoStallMonitor();
            if (exoPlayer != null) {
                if (exoPlayerView != null) exoPlayerView.setPlayer(null);
                exoPlayer.stop();
                exoPlayer.release();
                exoPlayer = null;
            }
            wasExoPlayerPlaying = false;
            exoTrackSelector = null;
            playWithWebView(embedUrl);
        }
    }

    private void startExoPlayerEndChecker() {
        // Detener checker anterior para evitar múltiples instancias compitiendo
        nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
        nextExoEndCheckTime = 0;
        final androidx.media3.common.Player activePlayer = exoPlayer;
        final long generation = playbackTimingGeneration;
        final Runnable[] checker = {null};
        checker[0] = () -> {
            long now = SystemClock.uptimeMillis();
            if (nextExoEndCheckTime == 0) nextExoEndCheckTime = now;
            nextExoEndCheckTime += 500;

            if (generation != playbackTimingGeneration || exoPlayer != activePlayer || activePlayer == null) {
                return;
            }

            long current = activePlayer.getCurrentPosition();
            long duration = activePlayer.getDuration();

            updateTimeDisplay();

                if (duration > 0 && duration != androidx.media3.common.C.TIME_UNSET) {
                    boolean advancing = activePlayer.isPlaying();
                    syncOverlayFromRealPosition(duration, current, advancing);

                    boolean nextAvailable = !Boolean.FALSE.equals(nextEpisodeAvailable);
                    if ((duration - current) <= 0L && !autoNextTriggered && nextAvailable) {
                        autoNextTriggered = true;
                        hideNextEpisodeOverlay();
                        checkAndNavigateNext(true);
                    }
                }

                if (!autoNextTriggered) {
                    long delay = Math.max(0, nextExoEndCheckTime - SystemClock.uptimeMillis());
                    nextEpisodeCountdownHandler.postDelayed(checker[0], Math.min(delay, 500));
                }
        };
        nextEpisodeCountdownHandler.postDelayed(checker[0], 500);
    }

    private void parseEpisodeUrl() {
        if (animeItem == null) return;
        String url = animeItem.getDetailUrl();
        if (url == null) { currentEpisodeNumber = -1; animeBaseUrl = ""; animeEpisodeUrlSuffix = "/"; return; }
        try {
            String cleanUrl = url.trim();
            int qIndex = cleanUrl.indexOf('?'); if (qIndex >= 0) cleanUrl = cleanUrl.substring(0, qIndex);
            int hIndex = cleanUrl.indexOf('#'); if (hIndex >= 0) cleanUrl = cleanUrl.substring(0, hIndex);
            if (!cleanUrl.endsWith("/")) cleanUrl += "/";

            // AnimeAV1: /media/slug/number
            java.util.regex.Matcher av1Matcher = java.util.regex.Pattern
                    .compile("^(https?://animeav1\\.com/media/[^/]+/)(\\d+)/?$", java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(cleanUrl);
            if (av1Matcher.find()) {
                animeBaseUrl = av1Matcher.group(1);
                currentEpisodeNumber = Integer.parseInt(av1Matcher.group(2));
                animeEpisodeUrlSuffix = "/";
                Log.d(TAG, "Parse AnimeAV1 OK. base=" + animeBaseUrl + ", ep=" + currentEpisodeNumber);
                return;
            }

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

            java.util.regex.Matcher v1Matcher = java.util.regex.Pattern
                    .compile("^(https?://animev1\\.com/ver/.+-)([0-9]+)(/?)$", java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(cleanUrl);
            if (v1Matcher.find()) {
                animeBaseUrl = v1Matcher.group(1);
                currentEpisodeNumber = Integer.parseInt(v1Matcher.group(2));
                animeEpisodeUrlSuffix = v1Matcher.group(3).isEmpty() ? "/" : v1Matcher.group(3);
                Log.d(TAG, "Parse AnimeV1 OK. base=" + animeBaseUrl + ", ep=" + currentEpisodeNumber);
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
            currentEpisodeNumber = -1; animeBaseUrl = ""; animeEpisodeUrlSuffix = "/";
            Log.e(TAG, "No se pudo parsear URL: " + url);
        }
    }

    private void showLanguageSheet() {
        if (languageManager == null) return;

        List<AudioLanguage> languages = new ArrayList<>();

        // 1. Trust episode metadata first. Latino sources often expose one stream
        // whose actual Exo track is unlabeled or mislabeled.
        if (currentEpisodeData != null && currentEpisodeData.availableLanguages != null) {
            for (AudioLanguage language : currentEpisodeData.availableLanguages) {
                addLanguageOption(languages, language);
            }
        }

        // 2. Detect from server language metadata/names as a fallback for cached
        // or mixed-source episodes that did not carry availableLanguages.
        if (currentEpisodeData != null && currentEpisodeData.servers != null) {
            for (Server server : currentEpisodeData.servers) {
                if (server.getLanguage() != null) {
                    addLanguageOption(languages, server.getLanguage());
                }

                String name = server.getNombre() != null ? server.getNombre().toLowerCase() : "";
                String url = server.getEmbedUrl() != null ? server.getEmbedUrl().toLowerCase() : "";
                boolean looksSpanish = name.contains("dub") || name.contains("latino")
                        || name.contains("espa") || name.contains("doblado")
                        || url.contains("dub") || url.contains("latino");
                if (looksSpanish) {
                    addLanguageOption(languages, PlayerLanguageManager.createSpanish());
                } else if (name.contains("sub")) {
                    addLanguageOption(languages, PlayerLanguageManager.createJapanese());
                }
            }
        }

        // 3. Add actual Exo tracks when they are available, without letting a
        // mislabeled active track hide the episode-level Latino option.
        if (exoPlayer != null && audioTrackHelper != null) {
            List<AudioLanguage> exoTracks = audioTrackHelper.getAvailableAudioTracks();
            if (exoTracks != null) {
                for (AudioLanguage language : exoTracks) {
                    addLanguageOption(languages, language);
                }
            }
        }

        // 4. Ultimate fallback: at least show Japanese
        if (languages.isEmpty()) {
            languages.add(PlayerLanguageManager.createJapanese());
        }

        LanguageSelectorDialog dialog = new LanguageSelectorDialog(
                languages, languageManager.getCurrentLanguage()
        );
        dialog.setOnLanguageSelectedListener(langCode -> {
            if (langCode.equals(languageManager.getCurrentLanguage())) return;

            boolean switched = false;
            if (exoPlayer != null && audioTrackHelper != null) {
                switched = audioTrackHelper.trySwitchLanguage(langCode);
            }
            if (!switched) {
                languageManager.setLanguage(langCode, true);
            } else {
                languageManager.setLanguage(langCode, false);
            }

            String msg = PlayerLanguageManager.LANG_SPANISH.equals(langCode)
                    ? "Cambiando a Espa\u00F1ol Latino..."
                    : "Cambiando a Japon\u00E9s Subtitulado...";
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });
        dialog.show(getSupportFragmentManager(), "LanguageSelector");
    }

    private static boolean containsCode(List<AudioLanguage> languages, String code) {
        for (AudioLanguage l : languages) {
            if (l.getCode().equals(code)) return true;
        }
        return false;
    }

    private static void addLanguageOption(List<AudioLanguage> languages, AudioLanguage language) {
        if (language == null || language.getCode() == null) return;
        if (!containsCode(languages, language.getCode())) {
            languages.add(language);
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
        if (!isAnimeAV1Source() || serverList == null || serverList.isEmpty()) return;

        List<Server> filtered = languageManager.filterServers(serverList);

        if (filtered.equals(serverList) && filtered.size() == serverList.size()) {
            return;
        }

        serverList.clear();
        serverList.addAll(filtered);
        serverAdapter.notifyDataSetChanged();

        if (!serverList.isEmpty()) playServer(0);
    }

    private String buildEpisodeUrl(int episodeNumber) {
        return animeBaseUrl + episodeNumber + animeEpisodeUrlSuffix;
    }

    private void returnToOriginAfterFinalEpisode() {
        if (finalEpisodeReturnTriggered || isFinishing() || isDestroyed()) return;
        finalEpisodeReturnTriggered = true;
        autoNextTriggered = true;
        hideNextEpisodeOverlay();
        markCurrentEpisodeWatched();
        saveCurrentProgressSnapshot();
        Toast.makeText(this, "No hay mas episodios disponibles", Toast.LENGTH_SHORT).show();

        if (isTaskRoot()) {
            syncCloudPlaybackProgress(true);
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
            return;
        }

        persistProgressAndFinish();
    }

    private void navigateToEpisode(int episodeNumber) {
    if (isDestroyed() || isFinishing()) return;
    invalidatePlaybackTiming();
    saveCurrentProgressSnapshot();
    String newUrl = buildEpisodeUrl(episodeNumber);
    AnimeItem newItem = new AnimeItem(animeItem.getTitulo(), "Episodio " + episodeNumber,
            animeItem.getImagenUrl(), newUrl, animeItem.getDayOfWeek());
    newItem.setFuente(animeItem.getFuente());

    boolean wasFullscreen = isFullscreenMode;
    cancelTimeout();
    webViewEndHandler.removeCallbacksAndMessages(null);
    webViewProgressHandler.removeCallbacksAndMessages(null);
    nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
    hideNextEpisodeOverlay();
    exoPlayerPosition = 0; wasExoPlayerPlaying = false;
    lastKnownWebCurrentTimeSec = 0f; lastWebPlaybackProgressAt = 0L;
    currentServerIndex = -1; isPlaying = false;
    runtimeFallbackAttempted = false;
    pageLoadedSuccessfully = false; autoNextTriggered = false;
    finalEpisodeReturnTriggered = false;
    nextEpisodeOverlayShown = false;
    autoEnterFullscreenPending = true;
    episodeMarkedWatched = false;
    skipOpeningToastShown = false;
    nextEpisodeAvailable = null;
    nextEpisodeAvailabilityUrl = "";
    nextEpisodeAvailabilityCheckInFlight = false;

    if (exoPlayer != null) { exoPlayer.release(); exoPlayer = null; }
    if (webViewPlayer != null) {
        webViewPlayer.loadUrl("about:blank");
        webViewPlayer.setInitialScale(0);
    }
    serverList.clear();
    serverAdapter.notifyDataSetChanged();

    animeItem = newItem;
    com.example.anime.DismissedContinueWatchingManager.undismissAnime(this, animeItem.getTitulo(), animeItem.getDetailUrl());
    HomeFragment.saveToHistory(this, animeItem);
    parseEpisodeUrl();

    displayAnimeInfo();  // Ã¢â€ Â Esto ya actualizarÃƒÂ¡ los textos
    
    // Ã¢Â­Â ACTUALIZAR TAMBIÃƒâ€°N LOS CONTROLES PERSONALIZADOS DIRECTAMENTE
    TextView tvPlayerTitle = findViewById(R.id.tvPlayerTitle);
    TextView tvPlayerEpisode = findViewById(R.id.tvPlayerEpisode);
    if (tvPlayerTitle != null) tvPlayerTitle.setText(animeItem.getTitulo());
    if (tvPlayerEpisode != null) tvPlayerEpisode.setText("Episodio " + episodeNumber);
    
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


    private void setupCustomControls() {
    if (customControlsContainer == null) customControlsContainer = findViewById(R.id.customControlsContainer);
    if (customControlsContainer != null) {
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnSkipOpening = findViewById(R.id.btnSkipOpening);
        btnRewind = findViewById(R.id.btnRewind);
        btnForward = findViewById(R.id.btnForward);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvTotalTime = findViewById(R.id.tvTotalTime);
        seekBar = findViewById(R.id.seekBar);

        // Ã¢Â­Â AJUSTAR TAMAÃƒâ€˜OS SEGÃƒÅ¡N ORIENTACIÃƒâ€œN
        adjustControlSizesForOrientation();

        // Ã¢Â­Â Configurar visibilidad de botones de navegaciÃƒÂ³n en landscape
        boolean isLandscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.VISIBLE);
        if (btnPlayerPrevEpisode != null) {
            btnPlayerPrevEpisode.setVisibility(View.VISIBLE);
            boolean hasPrev = currentEpisodeNumber > 1;
            btnPlayerPrevEpisode.setEnabled(hasPrev);
            btnPlayerPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
        }
        if (btnPlayerNextEpisode != null) {
            btnPlayerNextEpisode.setVisibility(View.VISIBLE);
            boolean showNext = isNextEpisodeKnownAvailable();
            btnPlayerNextEpisode.setEnabled(showNext);
            btnPlayerNextEpisode.setAlpha(showNext ? 1.0f : 0.4f);
        }

        // BotÃƒÂ³n de ajustes/idioma
        ImageButton btnSettings = findViewById(R.id.btnSettings);
        if (btnSettings != null) btnSettings.setOnClickListener(v -> showLanguageSheet());

        // BotÃƒÂ³n de cambio rÃƒÂ¡pido de idioma
        ImageButton btnLanguage = findViewById(R.id.btnLanguage);
        if (btnLanguage != null) {
            btnLanguage.setOnClickListener(v -> showLanguageSheet());
            btnLanguage.setContentDescription("Cambiar idioma de audio");
        }

        btnPlayPause.setOnClickListener(v -> { togglePlayPause(); startControlsTimer(); });
        if (btnSkipOpening != null) btnSkipOpening.setOnClickListener(v -> {
            seekBy(87000);
            if (!skipOpeningToastShown) {
                skipOpeningToastShown = true;
                Toast.makeText(this, "Opening saltado OP", Toast.LENGTH_SHORT).show();
            }
            startControlsTimer();
        });
        btnRewind.setOnClickListener(v -> { seekBy(-10000); startControlsTimer(); });
        btnForward.setOnClickListener(v -> { seekBy(10000); startControlsTimer(); });

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) { long totalMs = getVideoDurationMs(); if (totalMs > 0 && tvCurrentTime != null) tvCurrentTime.setText(formatTime(progress * totalMs / 1000)); }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { isSeeking = true; controlsHandler.removeCallbacks(hideControlsRunnable); }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                isSeeking = false;
                long totalMs = getVideoDurationMs();
                if (totalMs > 0) seekToPosition(sb.getProgress() * totalMs / 1000);
                startControlsTimer();
            }
        });

        hideControlsRunnable = () -> {
            if (!isPlaying) return;
            hidePlayerControlsImmediate();
        };

        hidePlayerControlsImmediate();
    }
}

// Ã¢Â­Â NUEVO MÃƒâ€°TODO: Ajustar tamaÃƒÂ±os segÃƒÂºn orientaciÃƒÂ³n
private void adjustControlSizesForOrientation() {
    boolean isLandscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    
    if (isLandscape) {
        // TamaÃƒÂ±os para LANDSCAPE (horizontal) - mÃƒÂ¡s grandes
        if (btnSkipOpening != null) {
            btnSkipOpening.getLayoutParams().width = dpToPx(54);
            btnSkipOpening.getLayoutParams().height = dpToPx(54);
            btnSkipOpening.setPadding(dpToPx(12), dpToPx(12), dpToPx(12), dpToPx(12));
        }
        if (btnRewind != null) {
            btnRewind.getLayoutParams().width = dpToPx(54);
            btnRewind.getLayoutParams().height = dpToPx(54);
            btnRewind.setPadding(dpToPx(11), dpToPx(11), dpToPx(11), dpToPx(11));
        }
        if (btnPlayPause != null) {
            btnPlayPause.getLayoutParams().width = dpToPx(76);
            btnPlayPause.getLayoutParams().height = dpToPx(76);
            btnPlayPause.setPadding(dpToPx(18), dpToPx(18), dpToPx(18), dpToPx(18));
        }
        if (btnForward != null) {
            btnForward.getLayoutParams().width = dpToPx(54);
            btnForward.getLayoutParams().height = dpToPx(54);
            btnForward.setPadding(dpToPx(11), dpToPx(11), dpToPx(11), dpToPx(11));
        }
        // TamaÃƒÂ±os de texto
        if (tvCurrentTime != null) tvCurrentTime.setTextSize(13);
        if (tvTotalTime != null) tvTotalTime.setTextSize(13);
    } else {
        // TamaÃƒÂ±os para PORTRAIT (vertical) - mÃƒÂ¡s pequeÃƒÂ±os y proporcionados
        if (btnSkipOpening != null) {
            btnSkipOpening.getLayoutParams().width = dpToPx(40);
            btnSkipOpening.getLayoutParams().height = dpToPx(40);
            btnSkipOpening.setPadding(dpToPx(9), dpToPx(9), dpToPx(9), dpToPx(9));
        }
        if (btnRewind != null) {
            btnRewind.getLayoutParams().width = dpToPx(40);
            btnRewind.getLayoutParams().height = dpToPx(40);
            btnRewind.setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(8));
        }
        if (btnPlayPause != null) {
            btnPlayPause.getLayoutParams().width = dpToPx(56);
            btnPlayPause.getLayoutParams().height = dpToPx(56);
            btnPlayPause.setPadding(dpToPx(14), dpToPx(14), dpToPx(14), dpToPx(14));
        }
        if (btnForward != null) {
            btnForward.getLayoutParams().width = dpToPx(40);
            btnForward.getLayoutParams().height = dpToPx(40);
            btnForward.setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(8));
        }
        // TamaÃƒÂ±os de texto mÃƒÂ¡s pequeÃƒÂ±os
        if (tvCurrentTime != null) tvCurrentTime.setTextSize(11);
        if (tvTotalTime != null) tvTotalTime.setTextSize(11);
    }
    
    // Solicitar que se apliquen los cambios de layout
    if (btnSkipOpening != null) btnSkipOpening.requestLayout();
    if (btnRewind != null) btnRewind.requestLayout();
    if (btnPlayPause != null) btnPlayPause.requestLayout();
    if (btnForward != null) btnForward.requestLayout();
}

    private void setupGestureDetector() {
        View.OnTouchListener touchListener = (v, event) -> handlePlayerTouch(v, event);

        if (playerTouchOverlay != null) {
            playerTouchOverlay.setOnTouchListener(touchListener);
            playerTouchOverlay.setClickable(true);
            playerTouchOverlay.setFocusable(true);
        }

        if (customControlsContainer != null) {
            customControlsContainer.setOnTouchListener(touchListener);
            customControlsContainer.setClickable(true);
            customControlsContainer.setFocusable(true);
        }
    }

    private boolean handlePlayerTouch(View v, MotionEvent event) {
        int pointerCount = event.getPointerCount();
        if (pointerCount > 1) {
            isPotentialTap = false;
            mainHandler.removeCallbacks(singleTapRunnable);
            return true; // Bloqueo total de zoom con dos dedos en WebView y player
        }

        int action = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                touchDownX = x;
                touchDownY = y;
                touchDownTime = android.os.SystemClock.uptimeMillis();
                isPotentialTap = true;
                long timeSinceLastTap = touchDownTime - lastTapTime;
                // Si este toque inicia dentro de la ventana de doble toque y cerca del anterior,
                // cancelamos de inmediato el singleTapRunnable para que no se abran los controles.
                if (timeSinceLastTap < 300
                        && Math.abs(x - lastTapX) <= dpToPx(45)
                        && Math.abs(y - lastTapY) <= dpToPx(45)) {
                    mainHandler.removeCallbacks(singleTapRunnable);
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (isPotentialTap) {
                    float dx = Math.abs(x - touchDownX);
                    float dy = Math.abs(y - touchDownY);
                    if (dx > dpToPx(24) || dy > dpToPx(24)) {
                        isPotentialTap = false;
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (isPotentialTap) {
                    long now = android.os.SystemClock.uptimeMillis();
                    long duration = now - touchDownTime;
                    float dx = Math.abs(x - touchDownX);
                    float dy = Math.abs(y - touchDownY);

                    if (duration < 500 && dx <= dpToPx(24) && dy <= dpToPx(24)) {
                        boolean isDoubleTap = (now - lastTapTime) < 300
                                && Math.abs(x - lastTapX) <= dpToPx(45)
                                && Math.abs(y - lastTapY) <= dpToPx(45);

                        if (isDoubleTap) {
                            mainHandler.removeCallbacks(singleTapRunnable);
                            lastTapTime = 0L;
                            int width = playerContainer != null ? playerContainer.getWidth() : 0;
                            if (width > 0 && x < width / 3f) {
                                hidePlayerControlsImmediate();
                                seekBy(-10000, false);
                                showSeekFeedback(false);
                            } else if (width > 0 && x > 2 * width / 3f) {
                                hidePlayerControlsImmediate();
                                seekBy(10000, false);
                                showSeekFeedback(true);
                            } else {
                                hidePlayerControlsImmediate();
                                togglePlayPause();
                            }
                        } else {
                            lastTapTime = now;
                            lastTapX = x;
                            lastTapY = y;
                            mainHandler.removeCallbacks(singleTapRunnable);

                            boolean areControlsVisible = controlsVisible
                                    && customControlsContainer != null
                                    && customControlsContainer.getVisibility() == View.VISIBLE;

                            if (areControlsVisible) {
                                // Tap simple con controles visibles: ocultar controles de inmediato
                                hidePlayerControlsImmediate();
                            } else {
                                // Tap simple con controles ocultos: esperar ventana de doble tap antes de mostrarlos
                                mainHandler.postDelayed(singleTapRunnable, 280);
                            }
                        }
                    }
                }
                isPotentialTap = false;
                return true;

            case MotionEvent.ACTION_CANCEL:
                isPotentialTap = false;
                return true;
        }
        return true;
    }

    private void togglePlayPause() {
        if (exoPlayer != null) {
            if (exoPlayer.isPlaying()) {
                exoPlayer.pause();
                isPlaying = false;
                isUserPaused = true;
                setPlayPauseIcon(false);
                cancelExoLongBufferingCheck();
            } else {
                isUserPaused = false;
                // Si el reproductor quedó en error o IDLE tras pausa prolongada por socket cerrado:
                if (exoPlayer.getPlayerError() != null || exoPlayer.getPlaybackState() == androidx.media3.common.Player.STATE_IDLE) {
                    long pos = Math.max(exoPlayerPosition, exoPlayer.getCurrentPosition());
                    Log.d(TAG, "Reanudando ExoPlayer tras error/idle en " + pos + "ms");
                    if (currentExoVideoUrl != null && !currentExoVideoUrl.isEmpty()) {
                        retryExoPlayback(currentExoVideoUrl, pos, true);
                        return;
                    }
                }
                exoPlayer.play();
                isPlaying = true;
                setPlayPauseIcon(true);
            }
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            final android.webkit.WebView activeWebView = webViewPlayer;
            final long generation = playbackTimingGeneration;
            activeWebView.evaluateJavascript(
                    "(function(){" +
                    "try{" +
                    "  document.querySelectorAll('.spin,[class*=\"spin\"],img.icon,#jw-loader,.guestMode,.jw-display-icon-container,.jw-display-icon-display,.jw-controls,.jw-controlbar').forEach(function(el){" +
                    "    el.style.setProperty('display','none','important');" +
                    "    el.style.setProperty('visibility','hidden','important');" +
                    "    el.style.setProperty('opacity','0','important');" +
                    "    el.style.setProperty('pointer-events','none','important');" +
                    "  });" +
                    "}catch(e){}" +
                    "function fV(r){if(!r)return null;var v=r.querySelector('video');if(v)return v;var all=r.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){v=fV(all[i].shadowRoot);if(v)return v;}}return null;}" +
                    "var v=fV(document);" +
                    "var isPlayingNow=false;" +
                    "var hasJw=false;" +
                    "if(typeof jwplayer!=='undefined'){" +
                    "  try{" +
                    "    var jw=jwplayer();" +
                    "    if(jw&&typeof jw.getState==='function'){" +
                    "      hasJw=true;" +
                    "      var s=jw.getState();" +
                    "      if(s==='playing'||s==='buffering')isPlayingNow=true;" +
                    "    }" +
                    "  }catch(e){}" +
                    "}" +
                    "if(!hasJw&&v){" +
                    "  if(!v.paused&&!v.ended&&v.currentTime>0)isPlayingNow=true;" +
                    "}" +
                    "var mp=document.querySelector('media-player');" +
                    "if(mp&&!mp.paused)isPlayingNow=true;" +
                    "var targetPlay=!isPlayingNow;" +
                    "if(hasJw){" +
                    "  try{" +
                    "    var jw=jwplayer();" +
                    "    if(typeof jw.setControls==='function')jw.setControls(false);" +
                    "    if(targetPlay){" +
                    "      jw.setMute(false);jw.setVolume(100);jw.play(true);" +
                    "    }else{" +
                    "      jw.pause();" +
                    "    }" +
                    "  }catch(e){}" +
                    "}" +
                    "if(mp){" +
                    "  try{" +
                    "    if(targetPlay){mp.muted=false;mp.play();}" +
                    "    else{mp.pause();}" +
                    "  }catch(e){}" +
                    "}" +
                    "if(v){" +
                    "  try{" +
                    "    if(targetPlay){" +
                    "      v.muted=false;v.defaultMuted=false;v.removeAttribute('muted');v.volume=1.0;" +
                    "      var p=v.play();if(p&&p.catch)p.catch(function(){});" +
                    "      try{v.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window}));}catch(e){}" +
                    "    }else{" +
                    "      v.pause();" +
                    "    }" +
                    "  }catch(e){}" +
                    "}" +
                    "if(targetPlay){" +
                    "  try{" +
                    "    var pbtns=document.querySelectorAll('#player-button,#player-button-container,.play-btn,.play-button,.play,[class*=\"play-btn\"],[class*=\"play-button\"],media-play-button,vds-play-button,.vds-play-button,.jw-display-icon-display,.vjs-big-play-button,button[title*=\"Play\" i],button[aria-label*=\"Play\" i],button[aria-label*=\"Reproducir\" i]');" +
                    "    pbtns.forEach(function(b){try{b.click();}catch(e){}}); " +
                    "  }catch(e){}" +
                    "}" +
                    "try{if(hasJw&&typeof jwplayer().setControls==='function')jwplayer().setControls(false);}catch(e){}" +
                    "var cur=(v&&v.currentTime)?v.currentTime:0;" +
                    "var dur=(v&&v.duration&&isFinite(v.duration))?v.duration:0;" +
                    "if(hasJw){try{var j2=jwplayer();if(j2.getPosition)cur=j2.getPosition();if(j2.getDuration)dur=j2.getDuration();}catch(e){}}" +
                    "return cur+','+dur+','+(targetPlay?0:1);" +
                    "})()",
                    result -> {
                        if (generation != playbackTimingGeneration || webViewPlayer != activeWebView) return;
                        applyWebTimingResult(result, true);
                    });
            if (!isPlaying) simulateUserTapOnWebViewCenter(false);
        }
    }

    private void seekBy(long millis) {
        seekBy(millis, true);
    }

    private void seekBy(long millis, boolean showControls) {
        if (exoPlayer != null) {
            long newPos = Math.max(0, Math.min(exoPlayer.getCurrentPosition() + millis, exoPlayer.getDuration()));
            exoPlayer.seekTo(newPos);
            updateTimeDisplay();
            long duration = exoPlayer.getDuration();
            if (duration > 0 && duration != androidx.media3.common.C.TIME_UNSET) {
                syncOverlayFromRealPosition(duration, newPos, exoPlayer.isPlaying());
            }
            if (showControls) showControlsTemporarily();
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            float s = millis / 1000.0f;
            webViewPlayer.evaluateJavascript("(function(){var v=document.querySelectorAll('video');if(v.length>0){v[0].currentTime=Math.max(0,Math.min(v[0].duration,v[0].currentTime+" + s + "));}})()", null);
            if (showControls) showControlsTemporarily();
        }
    }

    private void showSeekFeedback(boolean forward) {
        ImageView target = forward ? ivSeekFeedbackRight : ivSeekFeedbackLeft;
        if (target == null) return;
        target.animate().cancel();
        target.setVisibility(View.VISIBLE);
        target.setAlpha(0f);
        target.setScaleX(0.82f);
        target.setScaleY(0.82f);
        target.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(110)
                .withEndAction(() -> target.animate()
                        .alpha(0f)
                        .setDuration(180)
                        .withEndAction(() -> target.setVisibility(View.GONE))
                        .start())
                .start();
    }

    private void toggleControls() {
        if (customControlsContainer == null) return;
        boolean isCurrentlyVisible = controlsVisible && customControlsContainer.getVisibility() == View.VISIBLE;
        if (isCurrentlyVisible) {
            hidePlayerControlsImmediate();
        } else {
            showControlsTemporarily();
        }
    }

    private void showControlsTemporarily() {
        if (customControlsContainer == null) return;
        runOnUiThread(() -> {
            customControlsContainer.setVisibility(View.VISIBLE);
            customControlsContainer.bringToFront();
            updateTimeDisplayForCurrentPlayer();
            if (btnPlayerBack != null) {
                btnPlayerBack.setVisibility(View.VISIBLE);
            }
            if (btnPlayerPrevEpisode != null) {
                btnPlayerPrevEpisode.setVisibility(View.VISIBLE);
                boolean hasPrev = currentEpisodeNumber > 1;
                btnPlayerPrevEpisode.setEnabled(hasPrev);
                btnPlayerPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
            }
            if (btnPlayerNextEpisode != null) {
                btnPlayerNextEpisode.setVisibility(View.VISIBLE);
                boolean showNext = isNextEpisodeKnownAvailable();
                btnPlayerNextEpisode.setEnabled(showNext);
                btnPlayerNextEpisode.setAlpha(showNext ? 1.0f : 0.4f);
            }
            if (playerContainer != null) {
                playerContainer.bringChildToFront(customControlsContainer);
                playerContainer.requestLayout();
                playerContainer.invalidate();
            }
            controlsVisible = true;
            controlsHandler.removeCallbacks(hideControlsRunnable);
            controlsHandler.postDelayed(hideControlsRunnable, 3500);
        });
    }

    private void startLoadingAnimation() {
        if (loadingOverlay == null) return;
        if (loadingGradient == null) {
            loadingGradient = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF000000, 0xFF0a0a0a}
            );
            loadingGradient.setShape(GradientDrawable.RECTANGLE);
            loadingOverlay.setBackground(loadingGradient);
        }
        stopLoadingAnimation();
        gradientAnimator = ValueAnimator.ofFloat(0f, 1f);
        gradientAnimator.setDuration(5000);
        gradientAnimator.setRepeatCount(ValueAnimator.INFINITE);
        gradientAnimator.setRepeatMode(ValueAnimator.REVERSE);
        gradientAnimator.addUpdateListener(anim -> {
            float f = (float) anim.getAnimatedValue();
            int top = blendColors(0xFF000000, 0xFF1a1a1a, f);
            int bot = blendColors(0xFF0a0a0a, 0xFF000000, f);
            if (loadingGradient != null) loadingGradient.setColors(new int[]{top, bot});
        });
        gradientAnimator.start();
        if (tvLoadingStatus != null) {
            pulseAnimator = ObjectAnimator.ofFloat(tvLoadingStatus, "alpha", 0.4f, 1f);
            pulseAnimator.setDuration(1200);
            pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
            pulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
            pulseAnimator.start();
        }
    }

    private void stopLoadingAnimation() {
        if (gradientAnimator != null) { gradientAnimator.cancel(); gradientAnimator = null; }
        if (pulseAnimator != null) { pulseAnimator.cancel(); pulseAnimator = null; }
        if (tvLoadingStatus != null) tvLoadingStatus.setAlpha(1f);
    }

    private static int blendColors(int from, int to, float fraction) {
        int a = (from >> 24 & 0xff) + (int) (((to >> 24 & 0xff) - (from >> 24 & 0xff)) * fraction);
        int r = (from >> 16 & 0xff) + (int) (((to >> 16 & 0xff) - (from >> 16 & 0xff)) * fraction);
        int g = (from >> 8 & 0xff) + (int) (((to >> 8 & 0xff) - (from >> 8 & 0xff)) * fraction);
        int b = (from & 0xff) + (int) (((to & 0xff) - (from & 0xff)) * fraction);
        return a << 24 | r << 16 | g << 8 | b;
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

    private void startControlsTimer() { controlsHandler.removeCallbacks(hideControlsRunnable); controlsHandler.postDelayed(hideControlsRunnable, 3500); }

    private boolean isCurrentPlayerAdvancing() {
        if (exoPlayer != null) {
            return exoPlayer.isPlaying();
        }
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            return isPlaying && !lastKnownWebPaused;
        }
        return false;
    }

    private void startCountdownTicker() {
        stopCountdownTicker();
        countdownRunnable = new Runnable() {
            @Override
            public void run() {
                if (!nextEpisodeOverlayShown || isActivityPaused) return;
                boolean advancing = isCurrentPlayerAdvancing();
                if (advancing && localCountdownRemaining > 0) {
                    localCountdownRemaining--;
                    updateNextEpisodeCountdown(localCountdownRemaining);
                }
                if (nextEpisodeOverlayShown && localCountdownRemaining > 0) {
                    mainHandler.postDelayed(this, 1000);
                }
            }
        };
        mainHandler.postDelayed(countdownRunnable, 1000);
    }

    private void stopCountdownTicker() {
        if (countdownRunnable != null) {
            mainHandler.removeCallbacks(countdownRunnable);
            countdownRunnable = null;
        }
    }

    private void showNextEpisodeOverlay(int secondsRemaining) {
        if (nextEpisodeOverlayShown || currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) return;
        if (Boolean.FALSE.equals(nextEpisodeAvailable)) return;
        nextEpisodeOverlayShown = true;
        localCountdownRemaining = secondsRemaining;
        lastOverlayRemainingSecond = secondsRemaining;
        runOnUiThread(() -> {
            if (layoutNextEpisodeOverlay != null) {
                layoutNextEpisodeOverlay.setVisibility(View.VISIBLE);
                tvNextEpisodeLabel.setText("Siguiente episodio");
                tvNextEpisodeCountdown.setText(secondsRemaining + "s");
            }
        });
        startCountdownTicker();
    }

    private void updateNextEpisodeCountdown(int secondsRemaining) {
        if (lastOverlayRemainingSecond == secondsRemaining) return;
        lastOverlayRemainingSecond = secondsRemaining;
        runOnUiThread(() -> { if (tvNextEpisodeCountdown != null && layoutNextEpisodeOverlay != null && layoutNextEpisodeOverlay.getVisibility() == View.VISIBLE) tvNextEpisodeCountdown.setText(secondsRemaining + "s"); });
    }

    private void hideNextEpisodeOverlay() {
        nextEpisodeOverlayShown = false;
        localCountdownRemaining = -1;
        lastOverlayRemainingSecond = -1;
        stopCountdownTicker();
        runOnUiThread(() -> { if (layoutNextEpisodeOverlay != null) layoutNextEpisodeOverlay.setVisibility(View.GONE); });
    }

    private void syncOverlayForRemainingMs(long remainingMs) {
        if (remainingMs <= 0L || remainingMs > 100_000L) {
            if (nextEpisodeOverlayShown) hideNextEpisodeOverlay();
            return;
        }
        if (Boolean.FALSE.equals(nextEpisodeAvailable)) {
            if (nextEpisodeOverlayShown) hideNextEpisodeOverlay();
            return;
        }
        int remainingSeconds = (int) ((remainingMs + 999L) / 1000L);
        if (!nextEpisodeOverlayShown) {
            showNextEpisodeOverlay(remainingSeconds);
        } else {
            if (localCountdownRemaining <= 0 || Math.abs(localCountdownRemaining - remainingSeconds) > 2) {
                localCountdownRemaining = remainingSeconds;
                updateNextEpisodeCountdown(remainingSeconds);
            }
        }
    }

    /**
     * Shared overlay gate for ExoPlayer and WebView. It receives only a direct
     * duration/position sample from the active player, never an estimated counter.
     */
    private void syncOverlayFromRealPosition(long durationMs, long positionMs,
                                             boolean advancing) {
        if (durationMs <= 0L || durationMs == androidx.media3.common.C.TIME_UNSET) return;
        long boundedPosition = Math.max(0L, Math.min(positionMs, durationMs));
        long remainingMs = durationMs - boundedPosition;
        syncOverlayForRemainingMs(remainingMs);

        if (advancing && remainingMs > 0L && remainingMs <= 100_000L
                && !episodeMarkedWatched) {
            markCurrentEpisodeWatched();
        }
    }

    private void syncOverlayFromActiveExoPlayer(androidx.media3.common.Player player) {
        if (player == null || player != exoPlayer) return;
        long durationMs = player.getDuration();
        if (durationMs <= 0L || durationMs == androidx.media3.common.C.TIME_UNSET) return;
        syncOverlayFromRealPosition(durationMs, player.getCurrentPosition(), player.isPlaying());
    }

    private void invalidatePlaybackTiming() {
        playbackTimingGeneration++;
        lastKnownWebCurrentTimeSec = 0f;
        lastKnownWebDurationSec = 0f;
        lastKnownWebPaused = true;
        lastWebPlaybackProgressAt = 0L;
        lastConfirmedWebRemainingMs = -1L;
        lastOverlayRemainingSecond = -1;
        stopCountdownTicker();
    }

    private long getVideoDurationMs() {
        if (exoPlayer != null) { long d = exoPlayer.getDuration(); return (d > 0 && d != Long.MIN_VALUE) ? d : 0; }
        if (tvTotalTime != null) return parseTimeToMs(tvTotalTime.getText().toString());
        return 0;
    }

    private long getEstimatedRemainingSeconds() {
        if (exoPlayer != null) {
            long d = exoPlayer.getDuration();
            long c = exoPlayer.getCurrentPosition();
            if (d > 0 && d != Long.MIN_VALUE) return (d - c) / 1000;
        }
        return -1;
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
        if (exoPlayer != null) {
            exoPlayer.seekTo(positionMs);
            updateTimeDisplay();
            long durationMs = exoPlayer.getDuration();
            if (durationMs > 0 && durationMs != androidx.media3.common.C.TIME_UNSET) {
                syncOverlayFromRealPosition(durationMs, positionMs, exoPlayer.isPlaying());
            }
        }
        else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            float s = positionMs / 1000.0f;
            final android.webkit.WebView activeWebView = webViewPlayer;
            final long generation = playbackTimingGeneration;
            activeWebView.evaluateJavascript("(function(){var v=document.querySelector('video');if(!v||!v.duration)return '0,0,1';v.currentTime=Math.min(" + s + ",v.duration);return v.currentTime+','+v.duration+','+(v.paused?1:0);})()", result -> {
                if (generation != playbackTimingGeneration || webViewPlayer != activeWebView || result == null) return;
                applyWebTimingResult(result, true);
            });
        }
        showControlsTemporarily();
    }

    private void updateTimeDisplay() {
        if (isSeeking) return;
        if (exoPlayer != null && tvCurrentTime != null && tvTotalTime != null && seekBar != null) {
            long current = exoPlayer.getCurrentPosition();
            long total = exoPlayer.getDuration();
            if (total <= 0 || total == Long.MIN_VALUE) { tvCurrentTime.setText("00:00"); tvTotalTime.setText("--:--"); seekBar.setProgress(0); return; }
            tvCurrentTime.setText(formatTime(current)); tvTotalTime.setText(formatTime(total));
            seekBar.setProgress((int)(current * 1000 / total));
        }
    }


    private void updateWebViewTimeFromCache() {
        if (lastKnownWebDurationSec > 0 && tvCurrentTime != null && tvTotalTime != null && seekBar != null) {
            long elapsedSinceLastProbe = lastKnownWebPaused ? 0L
                    : System.currentTimeMillis() - lastWebPlaybackProgressAt;
            float estimatedCurrent = lastKnownWebCurrentTimeSec + (elapsedSinceLastProbe / 1000f);
            if (estimatedCurrent > lastKnownWebDurationSec) estimatedCurrent = lastKnownWebDurationSec;
            long currentMs = (long)(estimatedCurrent * 1000);
            long durationMs = (long)(lastKnownWebDurationSec * 1000);
            tvCurrentTime.setText(formatTime(currentMs));
            tvTotalTime.setText(formatTime(durationMs));
            seekBar.setProgress((int)(estimatedCurrent * 1000 / lastKnownWebDurationSec));
        }
    }

    /** Polls WebView for current time to update the seekbar and time labels in real time */
    private void refreshWebViewTimeDisplay() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        if (!tryAcquireWebJsSlot()) return;
        final android.webkit.WebView activeWebView = webViewPlayer;
        final long generation = playbackTimingGeneration;
        activeWebView.evaluateJavascript(
                "(function(){var v=document.querySelector('video');if(!v)return '0,0,1';var d=(v.duration&&isFinite(v.duration))?v.duration:0;return v.currentTime+','+d+','+(v.paused?1:0);})();",
                result -> {
                    releaseWebJsSlot();
                    if (generation != playbackTimingGeneration || webViewPlayer != activeWebView) return;
                    applyWebTimingResult(result, false);
                });
    }

    private void applyWebTimingResult(String result, boolean updateOverlay) {
        if (result == null || result.equals("null") || result.isEmpty()) return;
        try {
            String[] parts = result.replace("\"", "").split(",");
            if (parts.length < 2) return;
            float current = Float.parseFloat(parts[0]);
            float duration = Float.parseFloat(parts[1]);
            boolean paused = parts.length >= 3 && "1".equals(parts[2]);
            applyRealWebViewTiming(current, duration, paused, updateOverlay);
        } catch (Exception ignored) {
        }
    }

    private void updateTimeDisplayForCurrentPlayer() {
        if (exoPlayer != null && tvCurrentTime != null) {
            updateTimeDisplay();
        } else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            updateWebViewTimeFromCache();
            refreshWebViewTimeDisplay();
        }
    }

    private void startTimeUpdater() { timeHandler.removeCallbacks(timeUpdater); updateTimeDisplayForCurrentPlayer(); timeHandler.postDelayed(timeUpdater, 250); }
    private void stopTimeUpdater() { timeHandler.removeCallbacks(timeUpdater); }
    private String formatTime(long ms) { long s=ms/1000,m=s/60,h=m/60; s%=60;m%=60; return h>0?String.format("%d:%02d:%02d",h,m,s):String.format("%02d:%02d",m,s); }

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
        // Deshabilitar zoom y gestos de pinch para evitar cambio de dimensión del video
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        // Optimized WebView settings for smoother video playback
        settings.setDatabaseEnabled(true);
        settings.setEnableSmoothTransition(true);
        settings.setPluginState(WebSettings.PluginState.ON);
        webViewPlayer.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webViewPlayer.setScrollContainer(false);
        webViewPlayer.setHorizontalScrollBarEnabled(false); webViewPlayer.setVerticalScrollBarEnabled(false);

        webViewPlayer.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void onPlayStateChanged(boolean playing) { runOnUiThread(() -> setPlayPauseIcon(playing)); }
        }, "Android");

        webViewPlayer.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                Log.d(TAG, "Suppressed HTML5 onShowCustomView - using native fullscreen and custom controls");
                if (callback != null) {
                    try { callback.onCustomViewHidden(); } catch (Exception ignored) {}
                }
            }
            @Override public void onHideCustomView() {
                if (customViewCallback != null) {
                    try { customViewCallback.onCustomViewHidden(); } catch (Exception ignored) {}
                    customViewCallback = null;
                }
            }
            @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) { return false; }
            @Override public boolean onJsConfirm(WebView view, String url, String message, JsResult result) { result.confirm(); return true; }
            @Override public boolean onJsAlert(WebView view, String url, String message, JsResult result) { result.confirm(); return true; }
            @Override public boolean onJsPrompt(WebView view, String url, String message, String defaultValue, android.webkit.JsPromptResult result) { result.confirm(); return true; }
            @Override public boolean onJsBeforeUnload(WebView view, String url, String message, JsResult result) { result.confirm(); return true; }
            @androidx.annotation.Nullable @Override public Bitmap getDefaultVideoPoster() {
                return null;
            }
        });

        webViewPlayer.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                injectAggressiveAdBlock(view, url);
                super.onPageStarted(view, url, favicon);
            }
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (!isJKAnimeDirectUrl(url)) injectJavaScriptToKillMessages(view);
                else injectJKAnimePopupBlockOnly(view);
                injectAggressiveAdBlock(view, url);
                injectByseEmbedMode(view);
                injectServerSpecificStyles(view, url);
                view.evaluateJavascript(
                        "(function(){try{window.open=function(){return null;};document.addEventListener('click',function(e){var a=e.target&&e.target.closest?e.target.closest('a'):null;if(!a) return;var h=(a.getAttribute('href')||'').toLowerCase();if(!h) return;if(h.startsWith('javascript:')||h.includes('ad')||h.includes('popup')||h.includes('click')||h.includes('track')||h.includes('redirect')){e.preventDefault();e.stopPropagation();}},true);var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='width=device-width,initial-scale=1.0,maximum-scale=1.0,minimum-scale=1.0,user-scalable=no';document.documentElement.style.touchAction='none';document.body.style.touchAction='none';document.addEventListener('gesturestart',function(e){e.preventDefault();});document.addEventListener('gesturechange',function(e){e.preventDefault();});document.addEventListener('gestureend',function(e){e.preventDefault();});try{Element.prototype.requestFullscreen=function(){return Promise.reject(new Error('native'));};Element.prototype.webkitRequestFullscreen=function(){return Promise.reject(new Error('native'));};Document.prototype.requestFullscreen=function(){return Promise.reject(new Error('native'));};Document.prototype.webkitRequestFullscreen=function(){return Promise.reject(new Error('native'));};}catch(e){}}catch(e){}})();", null);
                view.evaluateJavascript("(function(){if(document.querySelector('video, iframe, media-player'))return 'ok';var t=(document.body?document.body.innerText:'').toLowerCase();if(t.indexOf('404 not found')>=0||t.indexOf('file not found')>=0||t.indexOf('file deleted')>=0||t.indexOf('archivo no encontrado')>=0||t.indexOf('video not found')>=0||t.indexOf('has been deleted')>=0||t.indexOf('file was deleted')>=0){return 'dead';}return 'ok';})()", r -> {
                    if (r != null && r.contains("dead")) {
                        Log.w(TAG, "Server page content indicates dead/deleted file, switching server");
                        runOnUiThread(EpisodeDetailActivity.this::onServerLoadFailed);
                    }
                });
                if (animeItem != null) {
                    long savedMs = getSavedProgressMs();
                    double savedTime = savedMs / 1000.0;
                    view.postDelayed(() -> {
                        if (savedMs > 0) {
                            view.evaluateJavascript("try{var handled=false;if(typeof videojs!=='undefined'){var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);if(vjs&&vjs.length>0){vjs.forEach(function(p){try{if(p&&!p.isDisposed()){p.currentTime(" + savedTime + ");p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr.catch)pr.catch(function(){});handled=true;}}catch(e){}});}}if(!handled){var v=document.querySelector('video');if(v){v.currentTime=" + savedTime + ";v.muted=true;var p=v.play();if(p&&p.catch){p.catch(function(){});}}}}catch(e){}", null);
                            if (savedMs >= 5000) showResumeFeedback(savedMs);
                        } else view.evaluateJavascript("try{if(typeof videojs!=='undefined'){var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()){p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr.catch)pr.catch(function(){});}}catch(e){}});}document.querySelectorAll('video').forEach(function(v){v.muted=true;var p=v.play();if(p&&p.catch){p.catch(function(){});}});}catch(e){}", null);
                    }, 1500);
                }
                pageLoadedSuccessfully = true;
                forceWebAutoplayLoop(view);
                ensureWebPlaybackStarts(view);
                final int pageLoadServerIndex = currentServerIndex;
                mainHandler.postDelayed(() -> {
                    if (!isPlaying && currentServerIndex == pageLoadServerIndex && pageLoadServerIndex >= 0 && serverList != null && pageLoadServerIndex < serverList.size()) {
                        view.evaluateJavascript("(function(){var v=document.querySelector('video'); return v ? (v.paused ? 'paused' : 'playing') : 'no-video';})();", r -> {
                            if (!isPlaying && currentServerIndex == pageLoadServerIndex) {
                                String clean = r == null ? "" : r.replace("\"", "").toLowerCase();
                                if ("paused".equals(clean) || "no-video".equals(clean)) {
                                    forceWebAutoplayLoop(view);
                                    if (!isPlaying) simulateUserTapOnWebViewCenter(false);
                                } else if ("playing".equals(clean)) {
                                    Log.d(TAG, "Page loaded and playing: " + clean + ", completing load");
                                    onServerLoadSuccess();
                                }
                            }
                        });
                    }
                }, 4500);
                if (isFullscreenMode) scheduleFullscreenReapply();
            }
            @Override public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (failingUrl != null && failingUrl.equals(view.getUrl())) {
                    if (isCurrentServerMoonLike()) { Log.w(TAG, "Ignored onReceivedError for Moon: " + failingUrl); return; }
                    if (isUserPaused || pageLoadedSuccessfully) {
                        Log.w(TAG, "Ignored onReceivedError because playback is paused or already loaded: " + failingUrl);
                        return;
                    }
                    onServerLoadFailed();
                }
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                super.onReceivedHttpError(view, request, errorResponse);
                if (request != null && request.isForMainFrame()) {
                    int code = errorResponse != null ? errorResponse.getStatusCode() : 0;
                    if (code == 404 || code == 410) {
                        if (isUserPaused || pageLoadedSuccessfully) {
                            Log.w(TAG, "Ignored onReceivedHttpError because playback is paused or already loaded: " + code);
                            return;
                        }
                        Log.w(TAG, "Main frame HTTP error " + code + " on " + request.getUrl());
                        runOnUiThread(EpisodeDetailActivity.this::onServerLoadFailed);
                    }
                }
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                String host = request.getUrl().getHost();

                String scheme = request.getUrl().getScheme();
                if (scheme != null && !scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https") && !scheme.equalsIgnoreCase("about")) {
                    Log.d(TAG, "Blocked external scheme navigation: " + url);
                    return true;
                }

                if (url.startsWith("blob:") || url.startsWith("data:")) return false;
                if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts")) return false;
                if (host == null) return true;

                if (isAdDomain(host)) return true;

                if (isDomainAllowed(host)) {
                    return false;
                }

                if (!currentPlaybackHost.isEmpty() && (host.equalsIgnoreCase(currentPlaybackHost) || host.endsWith("." + currentPlaybackHost))) {
                    return false;
                }

                String h = host.toLowerCase();
                boolean isVoeServer = isCurrentServerVoeLike() || currentPlaybackHost.contains("voe") || currentPlaybackHost.contains("jamesbornmain");
                if (isVoeServer && (url.contains("/e/") || url.contains("/download/") || url.contains("/hls/") || url.contains(".m3u8") || url.contains(".mp4"))) {
                    currentPlaybackHost = h;
                    return false;
                }

                if (h.contains("filemoon") || h.contains("moonplayer") || h.contains("f75s.com") || h.contains("voe") || h.contains("jamesbornmain") || h.contains("uns.bio") || h.contains("upnshare") || h.contains("byse") || h.contains("byselapuix") || h.contains("n1mwq.org")) {
                    return false;
                }

                Log.d(TAG, "Navigation blocked (unauthorized ad domain): " + host + " -> " + url);
                return true;
            }

            @Nullable @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                String lower = url.toLowerCase();
                String host = request.getUrl().getHost();
                boolean fileMoonLike = isFileMoonLikeHost(host);
                boolean isVoeOrUpnOrByse = host != null && (host.contains("voe") || host.contains("jamesbornmain") || host.contains("uns.bio") || host.contains("upnshare") || host.contains("byse") || host.contains("byselapuix"));

                if (lower.startsWith("blob:") || lower.startsWith("data:")) return super.shouldInterceptRequest(view, request);
                if (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".ts") || lower.contains("/hls") || lower.contains("/video")) return super.shouldInterceptRequest(view, request);
                if (lower.contains("f75s.com/player") || lower.contains("provider.hlsjs") || lower.contains("jw8_26")) return super.shouldInterceptRequest(view, request);

                // Bloquear SDKs de publicidad de video (Google IMA), rastreadores y popups
                if (lower.contains("imasdk.googleapis.com") || lower.contains("/ima3.js") ||
                        lower.contains("phruk.org") || lower.contains("ads-twitter.com") ||
                        lower.contains("doubleclick.net") || lower.contains("googlesyndication.com")) {
                    return new WebResourceResponse("application/javascript", "UTF-8", new java.io.ByteArrayInputStream("/* blocked ad */".getBytes()));
                }

                if (host != null && isAdDomain(host)) {
                    return new WebResourceResponse("text/plain", "UTF-8", new java.io.ByteArrayInputStream("".getBytes()));
                }

                if (isHardAdUrl(lower)) {
                    return new WebResourceResponse("application/javascript", "UTF-8", new java.io.ByteArrayInputStream("/* blocked */".getBytes()));
                }

                if (isVoeOrUpnOrByse && (lower.contains("fingerprint") || lower.contains("datadome") || lower.contains("perimeterx") || lower.contains("engine") || lower.contains("loader") || lower.contains("app.js") || lower.contains("index-") || lower.contains("assets/") || lower.contains("/api/videos/"))) {
                    return super.shouldInterceptRequest(view, request);
                }

                if (!isCurrentServerMoonLike() && !fileMoonLike) return super.shouldInterceptRequest(view, request);

                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    private boolean isFileMoonLikeHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase();
        return h.contains("filemoon") || h.contains("moonplayer") || h.contains("f75s.com");
    }

    private void injectJKAnimePopupBlockOnly(WebView view) {
        if (view == null) return;
        String js = "(function(){try{window.open=function(){return null;};window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};document.addEventListener('click',function(e){var t=e.target;if(!t) return;var a=t.closest?t.closest('a'):null;if(a){var h=(a.getAttribute('href')||'').toLowerCase();if(h.includes('casino')||h.includes('bet')||h.includes('click')||h.includes('track')||h.includes('popads')){e.preventDefault();e.stopPropagation();return;}}},true);setTimeout(function(){try{document.querySelectorAll('video').forEach(function(v){v.removeAttribute('controls');try{var p=v.play();if(p&&p.catch){p.catch(function(){});}}catch(e){}});}catch(e){}},800);setTimeout(function(){try{document.querySelectorAll('video').forEach(function(v){try{var p=v.play();if(p&&p.catch){p.catch(function(){});}}catch(e){}});}catch(e){}},2000);}catch(e){}})();";
        view.evaluateJavascript(js, null);
    }

    private void injectAggressiveAdBlock(WebView view, String pageUrl) {
        if (view == null) return;
        String lowerUrl = pageUrl == null ? "" : pageUrl.toLowerCase();
        boolean fileMoonLike = lowerUrl.contains("filemoon") || lowerUrl.contains("moonplayer") || lowerUrl.contains("f75s.com");
        if (isJKAnimeDirectUrl(lowerUrl)) return;

        String badKeywords = fileMoonLike
                ? "['doubleclick','googlesyndication','googleadservices','adservice','adsterra','popads','popcash','clickadu','onclk','popunder','casino','bet','slot']"
                : "['doubleclick','googlesyndication','googleadservices','adservice','adsterra','popads','popcash','clickadu','onclk','popunder','banner','redirect','track','casino','bet','slot']";

        String js = "(function(){try{var bad=" + badKeywords + ";function isBad(u){if(!u)return false;u=(u+'').toLowerCase();for(var i=0;i<bad.length;i++){if(u.indexOf(bad[i])>=0)return true;}return false;}window.open=function(){return null;};try{Object.defineProperty(window,'open',{value:function(){return null;},writable:false,configurable:false});}catch(e){}document.querySelectorAll('a[target=\\\"_blank\\\"]').forEach(function(a){a.removeAttribute('target');});function stopEvt(e){var t=e.target;var a=t&&t.closest?t.closest('a,button,[onclick],[data-href],[data-url]'):null;var href='';var oc='';if(a){href=(a.getAttribute('href')||a.getAttribute('data-href')||a.getAttribute('data-url')||'');oc=(a.getAttribute('onclick')||'');}var cls=((a&&a.className)||'')+'';if(isBad(href)||isBad(oc)||isBad(cls)){e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();return false;}}document.addEventListener('click',stopEvt,true);document.addEventListener('touchstart',stopEvt,true);document.addEventListener('mousedown',stopEvt,true);var sel='iframe[src*=\\\"ad\\\"],iframe[src*=\\\"doubleclick\\\"],iframe[src*=\\\"googlesyndication\\\"],iframe[src*=\\\"pop\\\"],.voe-ad,#voe-ad,[class*=\\\"voe-ad\\\"],[id*=\\\"voe-ad\\\"],.ad_container,.ad-container,[class*=\\\"ad-banner\\\"],[class*=\\\"banner-container\\\"],[class*=\\\"adsbox\\\"],[class*=\\\"ad-box\\\"],[id*=\\\"banner\\\"],[id*=\\\"ad-box\\\"],[id*=\\\"ad_container\\\"],[id*=\\\"ad-banner\\\"],[id=\\\"ad\\\"],[id=\\\"ads\\\"],[id=\\\"overlayads\\\"],.jw-ad,.jw-ad-container,.jw-ad-break,.jw-advertising,.jw-plugin-advertising,.jw-ad-ui,.jw-ad-topbar,.jw-skip';function kill(){try{document.querySelectorAll(sel).forEach(function(el){if(el&&(el.tagName==='VIDEO'||el.querySelector('video')||el.querySelector('iframe[src*=\\\"f75s\\\"]')||el.querySelector('media-player'))){return;}try{el.remove();}catch(e){}});}catch(e){}try{if(typeof jwplayer!=='undefined'){try{var jw=jwplayer();if(jw&&typeof jw.pauseAd==='function')jw.pauseAd();if(jw&&typeof jw.skipAd==='function')jw.skipAd();}catch(e){}}}catch(e){}try{document.querySelectorAll('a').forEach(function(a){var h=(a.getAttribute('href')||'');if(isBad(h)){a.removeAttribute('href');a.style.pointerEvents='none';}});}catch(e){}}kill();if(!window.__adblkIv){var __adblkCnt=0;window.__adblkIv=setInterval(function(){kill();__adblkCnt++;if(__adblkCnt>=18){clearInterval(window.__adblkIv);window.__adblkIv=null;}},1200);}if(!window.__adblkObs){window.__adblkObs=new MutationObserver(function(){kill();});window.__adblkObs.observe(document.documentElement,{subtree:true,childList:true,attributes:true,attributeFilter:['class','style','id','onclick','href']});}}catch(e){}})();";

        view.evaluateJavascript(js, null);
    }

    private void injectJavaScriptToKillMessages(WebView view) {
        String css = ".spin,.spin *,.spin-hidden,[class*=\"spin\"],img.icon,img[class*=\"icon\"],#jw-loader,#jw-loader *,.guestMode,.guestMode *,#a .jw-display-icon-container,#a .jw-display-icon-container *,#a .jw-display,#a .jw-display *,#a .jw-controls,#a .jw-controls *,.jw-controlbar,.jw-controls,.jw-controls *,.jw-display-icon-container,.jw-display-icon-display,.jw-icon-display,.jw-display,.jw-button-container,.jw-nextup-container,.jw-logo,.jw-title,.jw-captions,.jw-overlays,.jw-preview,.jw-preview *,.jw-state-paused .jw-display-icon-container,.jw-state-paused .jw-display-icon-display,.jw-state-idle .jw-display-icon-container,.jw-state-buffering .jw-display-icon-container,.jw-flag-user-inactive .jw-display-icon-container,.jw-flag-user-active .jw-display-icon-container,.vjs-control-bar,.vjs-loading-spinner,.vjs-error-display,.vjs-modal-dialog,.vjs-menu,.vjs-text-track-display,.vjs-poster,.plyr__controls,.plyr__control,.plyr__control--overlaid,.plyr__menu,.plyr__progress,.plyr__volume,.plyr--full-ui .plyr__controls,.plyr__captions,.plyr__tooltip,.fp-controls,.fp-ui,.fp-bar,.controlBar,.control-bar,.player-controls,.video-controls,.media-controls,.volume-control,.fullscreen-btn,.bottom-controls,.top-controls,.control-panel,.dplayer-mobile-play,.dplayer-pause-icon,.dplayer-play-icon,.dplayer-controller,media-control,media-controls,media-time,media-volume-range,media-mute-button,vds-controls,[class*=\"jw-display\"],[class*=\"display-icon\"],video::-webkit-media-controls,video::-webkit-media-controls-panel,video::-webkit-media-controls-timeline,video::-webkit-media-controls-current-time-display,video::-webkit-media-controls-time-remaining-display,video::-webkit-media-controls-mute-button,video::-webkit-media-controls-volume-slider,video::-webkit-media-controls-fullscreen-button{display:none!important;visibility:hidden!important;opacity:0!important;pointer-events:none!important;height:0!important;max-height:0!important;width:0!important;max-width:0!important;overflow:hidden!important;transform:translateY(100%)!important;}video{object-fit:contain!important;max-width:100vw!important;max-height:100vh!important;transform:none!important;}html,body{overflow:hidden!important;background:#000!important;}";

        String escapedCss = css.replace("\\", "\\\\").replace("'", "\\'").replace("\"", "\\\"");

        String js = "(function(){try{window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};window.open=function(){return null;};var s=document.getElementById('kcs_v2');if(!s){s=document.createElement('style');s.id='kcs_v2';s.textContent='" + escapedCss + "';document.head.appendChild(s);}function k(){try{if(typeof jwplayer!=='undefined'){try{jwplayer().setControls(false);}catch(e){}try{if(jwplayer.getInstances){jwplayer.getInstances().forEach(function(inst){try{inst.setControls(false);}catch(e){}});}}catch(e){}}}catch(e){}document.querySelectorAll('.spin,[class*=\"spin\"],img.icon,#jw-loader,.guestMode,.jw-display-icon-container,.jw-display-icon-display,.jw-controls,.jw-controlbar').forEach(function(el){el.style.setProperty('display','none','important');el.style.setProperty('visibility','hidden','important');el.style.setProperty('opacity','0','important');el.style.setProperty('pointer-events','none','important');});document.querySelectorAll('video').forEach(function(v){v.removeAttribute('controls');v.controls=false;v.style.cssText=v.style.cssText;});document.querySelectorAll('body>*').forEach(function(el){if(['SCRIPT','STYLE','VIDEO','IFRAME','MEDIA-PLAYER','MEDIA-PROVIDER'].indexOf(el.tagName)>=0)return;if(el.querySelector('video')||el.querySelector('iframe')||el.querySelector('media-player'))return;var c=window.getComputedStyle(el),b=c.backgroundColor||'';if((c.position==='fixed'||c.position==='absolute')&&parseInt(c.zIndex||0)>10&&(b==='rgb(0, 0, 0)'||b.startsWith('rgba(0, 0, 0')||b.startsWith('rgba(0,0,0'))){el.style.display='none!important';el.style.visibility='hidden';}});document.querySelectorAll('*').forEach(function(el){if(el.tagName==='VIDEO'||el.tagName==='IFRAME'||el.tagName==='MEDIA-PLAYER'||el.tagName==='MEDIA-PROVIDER')return;if(el.querySelector('video')||el.querySelector('iframe')||el.querySelector('media-player'))return;var c=window.getComputedStyle(el);if((c.position==='fixed'||c.position==='absolute')&&parseInt(c.zIndex||0)>999){el.style.display='none';el.style.visibility='hidden';}});document.querySelectorAll('[class*=overlay],[class*=control],[class*=Control],[class*=toolbar],[class*=Toolbar],[class*=display-icon],[class*=jw-display]').forEach(function(el){if(el.tagName==='VIDEO'||el.tagName==='IFRAME'||el.tagName==='MEDIA-PLAYER'||el.tagName==='MEDIA-PROVIDER')return;if(el.querySelector('video')||el.querySelector('iframe')||el.querySelector('media-player'))return;var c=window.getComputedStyle(el);if(c.position==='fixed'||c.position==='absolute'||c.display!=='none'){el.style.setProperty('display','none','important');el.style.setProperty('visibility','hidden','important');el.style.setProperty('opacity','0','important');el.style.setProperty('pointer-events','none','important');}});document.querySelectorAll('video,iframe,media-player').forEach(function(v){var p=v.parentElement;while(p&&p!==document.body&&p!==document.documentElement){var cs=window.getComputedStyle(p);if(cs.display==='none'||cs.visibility==='hidden'||cs.opacity==='0'||parseInt(cs.height)===0){p.style.setProperty('display','block','important');p.style.setProperty('visibility','visible','important');p.style.setProperty('opacity','1','important');p.style.setProperty('height','auto','important');p.style.setProperty('max-height','none','important');p.style.setProperty('overflow','visible','important');p.style.setProperty('transform','none','important');}p=p.parentElement;}});if(!document.getElementById('kcs_v2')){var s2=document.createElement('style');s2.id='kcs_v2';s2.textContent='" + escapedCss + "';document.head.appendChild(s2);}}k();if(!window._obsKcs){window._obsKcs=new MutationObserver(function(muts){muts.forEach(function(m){if(m.addedNodes.length>0)k();if(m.type==='attributes'&&m.attributeName==='controls'){if(m.target.tagName==='VIDEO'){m.target.removeAttribute('controls');m.target.controls=false;}}});});window._obsKcs.observe(document.documentElement,{childList:true,subtree:true,attributes:true,attributeFilter:['controls','class','style','hidden']});}if(!window._ivKcs){var cnt=0;window._ivKcs=setInterval(function(){k();cnt++;if(cnt>=8){clearInterval(window._ivKcs);window._ivKcs=null;}},2500);}}catch(e){console.log('kcs err:',e);}})();";

        view.evaluateJavascript(js, null);
    }

    private void ensureWebPlaybackStarts(WebView view) {
        final long currentGen = ++webBootstrapGeneration;
        final int pageServerIndex = currentServerIndex;
        final int[] attempts = {0};
        final int maxAttempts = isLatinoYTSource() ? 4 : 14;
        final Runnable[] verifier = {null};
        verifier[0] = () -> {
            if (currentGen != webBootstrapGeneration || currentServerIndex != pageServerIndex) return;
            if (webViewPlayer == null || webViewPlayer != view || currentServerIndex < 0 || isPlaying || isDestroyed() || isFinishing()) return;
            attempts[0]++;
            final Server activeServer = (currentServerIndex >= 0 && currentServerIndex < serverList.size()) ? serverList.get(currentServerIndex) : null;
            final String activeName = activeServer != null && activeServer.getNombre() != null ? activeServer.getNombre().toLowerCase() : "";
            final String activeUrl = activeServer != null && activeServer.getEmbedUrl() != null ? activeServer.getEmbedUrl().toLowerCase() : "";
            final boolean isMoonServer = activeName.contains("moon") || activeName.contains("descargar") || activeUrl.contains("filemoon") || activeUrl.contains("moonplayer");
            final boolean isJKNative = isJKAnimeNativePlayer() || (activeUrl.contains("jkdesu") || activeUrl.contains("jkdesa") || activeUrl.contains("jkplayers") || activeUrl.contains("playmudos"));
            final boolean isByse = activeName.contains("byse") || activeUrl.contains("byse");

            if (!tryAcquireWebJsSlot()) {
                if (attempts[0] < maxAttempts) mainHandler.postDelayed(verifier[0], getWebBootstrapVerifyIntervalMs());
                return;
            }

            view.evaluateJavascript(
                    "(function(){" +
                    "function findVid(root){if(!root)return null;var v=root.querySelector('video');if(v)return v;var all=root.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){var sv=findVid(all[i].shadowRoot);if(sv)return sv;}}return null;}" +
                    "var v=findVid(document);" +
                    "if(!v){" +
                    "  var mp=document.querySelector('media-player');" +
                    "  if(mp){try{mp.muted=true;mp.autoplay=true;if(typeof mp.play==='function'){var pr=mp.play();if(pr&&pr['catch'])pr['catch'](function(){});}}catch(e){}return (mp.paused?'ready-paused':'playing');}" +
                    "  var pb=document.querySelector('#player-button,#player-button-container');if(pb){try{pb.click();}catch(e){}return 'loading';}" +
                    "  var ifr=document.querySelector('iframe[src*=\"f75s\"],iframe[src*=\"filemoon\"],iframe[src*=\"jw\"],iframe[src*=\"n1mwq\"],iframe');" +
                    "  if(ifr){var a=ifr.getAttribute('allow')||'';if(!a.includes('autoplay'))ifr.setAttribute('allow',(a?a+'; ':'')+'autoplay *; fullscreen *');return 'iframe-ready';}" +
                    "  return 'no-video';" +
                    "}" +
                    "if(v.error)return 'error';" +
                    "try{" +
                    "  v.autoplay=true;v.playsInline=true;v.setAttribute('playsinline','');" +
                    "  if(v.paused){" +
                    "    v.muted=true;v.defaultMuted=true;v.setAttribute('muted','');" +
                    "    if(typeof videojs!=='undefined'){try{var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()&&p.paused()){p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr['catch'])pr['catch'](function(){});}}catch(e){}}); }catch(e){} }" +
                    "    var p=v.play();if(p&&p['catch']){p['catch'](function(){});}" +
                    "  }" +
                    "}catch(e){}" +
                    "if(v.readyState>=2){return (v.paused?'ready-paused':'playing');}" +
                    "if(v.currentSrc||v.src){return 'loading';}" +
                    "return 'no-src';" +
                    "})();",
                    result -> {
                        releaseWebJsSlot();
                        if (currentGen != webBootstrapGeneration || currentServerIndex != pageServerIndex) return;
                        if (webViewPlayer == null || webViewPlayer != view || currentServerIndex < 0 || isPlaying || isDestroyed() || isFinishing()) return;
                        String state = (result == null ? "" : result.replace("\"", "")).toLowerCase();
                        boolean playable;
                        if (isJKNative) playable = state.equals("playing") || (state.equals("ready-paused") && attempts[0] >= 3);
                        else if (isMoonServer) playable = state.equals("playing");
                        else playable = state.equals("playing") || (state.equals("ready-paused") && attempts[0] >= 5);

                        if (playable) { cancelTimeout(); onServerLoadSuccess(); startWebViewProgressMonitor(); startWebViewEndDetector(); return; }
                        if (state.equals("ready-paused") || state.equals("iframe-ready") || state.equals("loading") || state.equals("no-video") || state.equals("no-src")) {
                            forceWebAutoplayLoop(view);
                            if (isByse || state.equals("iframe-ready") || (state.equals("ready-paused") && attempts[0] >= 2)) {
                                dispatchCenterTap();
                            }
                        }
                        if (isJKNative && attempts[0] <= 4) forceJKAnimeAutoplay(view);
                        if (attempts[0] < maxAttempts) mainHandler.postDelayed(verifier[0], getWebBootstrapVerifyIntervalMs());
                        else if (!isPlaying) {
                            if (state.equals("iframe-ready") || state.equals("ready-paused")) {
                                Log.d(TAG, "Iframe/ready-paused after max attempts, assuming cross-origin or ready playback: " + state);
                                onServerLoadSuccess();
                                startWebViewProgressMonitor();
                                startWebViewEndDetector();
                            } else {
                                Log.w(TAG, "Web playback bootstrap timed out without playing (state: " + state + ")");
                                onServerLoadFailed();
                            }
                        }
                    });
        };
        mainHandler.postDelayed(verifier[0], 600);
    }

    private void forceJKAnimeAutoplay(WebView view) {
        if (view == null) return;
        String js = "(function(){try{if(typeof jwplayer!=='undefined'){try{var p=jwplayer();if(p&&typeof p.play==='function'){p.play(true);return 'jwplayer-play';}}catch(e){}try{var instances=jwplayer.getInstances?jwplayer.getInstances():[];if(instances&&instances.length>0){instances[0].play(true);return 'jwplayer-instance-play';}}catch(e){}}if(typeof videojs!=='undefined'){try{var players=Object.keys(videojs.players||{});if(players.length>0){videojs.players[players[0]].play();return 'videojs-play';}}catch(e){}}var v=document.querySelector('video');if(v){try{v.muted=false;}catch(e){}try{var p2=v.play();if(p2&&p2['catch']){p2['catch'](function(){});}return 'video-play';}catch(e){}}return 'no-player';}catch(e){return 'error';}})();";
        view.evaluateJavascript(js, result -> Log.d(TAG, "forceJKAnimeAutoplay: " + result));
    }

    private void forceWebAutoplayLoop(WebView view) {
        if (view == null || isPlaying) return;
        long now = System.currentTimeMillis();
        if (now - lastAutoplayKickAtMs < 1200) return;
        lastAutoplayKickAtMs = now;
        final String js = "(function(){try{" +
                "try{var ad=document.getElementById('overlayads');if(ad)ad.remove();}catch(e){}" +
                "function triggerEl(el){if(!el)return;try{el.dispatchEvent(new PointerEvent('pointerdown',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{el.dispatchEvent(new PointerEvent('pointerup',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{el.dispatchEvent(new MouseEvent('mousedown',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{el.dispatchEvent(new MouseEvent('mouseup',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{el.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{if(typeof el.click==='function')el.click();}catch(e){}}" +
                "function playEl(v){if(!v)return;if(!v.paused)return;try{v.muted=true;v.defaultMuted=true;v.setAttribute('muted','');v.autoplay=true;v.setAttribute('autoplay','');v.playsInline=true;v.setAttribute('playsinline','');v.setAttribute('webkit-playsinline','');}catch(e){}try{var p=v.play();if(p&&p['catch']){p['catch'](function(){try{v.muted=true;v.play();}catch(e2){}});}}catch(e){}}" +
                "function kick(root){if(!root)return;" +
                "var anyPlaying=false;" +
                "try{root.querySelectorAll('video').forEach(function(v){if(!v.paused)anyPlaying=true;else playEl(v);});}catch(e){}" +
                "try{if(typeof jwplayer!=='undefined'){try{var jws=jwplayer().getState();if(jws==='playing'||jws==='buffering')anyPlaying=true;else if(jws==='paused'||jws==='idle')jwplayer().play(true);}catch(e){}}}catch(e){}" +
                "try{root.querySelectorAll('media-player').forEach(function(mp){if(!mp.paused)anyPlaying=true;else{try{mp.muted=true;mp.autoplay=true;if(typeof mp.play==='function'){var p=mp.play();if(p&&p['catch'])p['catch'](function(){});}}catch(e){}}});}catch(e){}" +
                "if(anyPlaying)return;" +
                "try{if(typeof videojs!=='undefined'){var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()&&p.paused()){p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr['catch'])pr['catch'](function(){});}}catch(e){}});}}catch(e){}" +
                "try{root.querySelectorAll('iframe').forEach(function(ifr){var a=ifr.getAttribute('allow')||'';if(!a.includes('autoplay')){ifr.setAttribute('allow',(a?a+'; ':'')+'autoplay *; fullscreen *');}});}catch(e){}" +
                "try{var btns=root.querySelectorAll('#player-button,#player-button-container,.player-button,[id*=\"player-button\"],.resume-dialog-accept,[class*=\"resume-dialog-accept\"],media-play-button,vds-play-button,.vds-play-button,.vjs-big-play-button,.dplayer-mobile-play,.dplayer-play-icon,button[data-plyr=\"play\"],.play-button,.play-btn,.btn-play,[class*=\"play-btn\"],[class*=\"play-button\"],.play,[data-action=\"play\"],button[title*=\"Play\" i],button[aria-label*=\"Play\" i],button[aria-label*=\"Reproducir\" i]');btns.forEach(function(b){if(b.offsetWidth>0||b.offsetHeight>0||b.offsetParent!==null||b.id==='player-button'||b.id==='player-button-container'||b.tagName==='MEDIA-PLAY-BUTTON'||b.tagName==='VDS-PLAY-BUTTON')triggerEl(b);});}catch(e){}" +
                "try{root.querySelectorAll('*').forEach(function(el){if(el.shadowRoot)kick(el.shadowRoot);});}catch(e){}" +
                "}" +
                "kick(document);" +
                "try{document.querySelectorAll('iframe').forEach(function(ifr){try{if(ifr.contentDocument)kick(ifr.contentDocument);}catch(e){}});}catch(e){}" +
                "}catch(e){}})();";
        view.evaluateJavascript(js, null);
        if (autoplayKickCount < 3 && !isPlaying) {
            autoplayKickCount++;
            simulateUserTapOnWebViewCenter(false);
        }
    }

    private void injectByseEmbedMode(WebView view) {
        if (view == null) return;
        String js = "(function(){try{" +
                "if(document.documentElement&&!document.documentElement.classList.contains('video-embed-mode')){document.documentElement.classList.add('video-embed-mode');}" +
                "if(document.body&&!document.body.classList.contains('video-embed-mode')){document.body.classList.add('video-embed-mode');}" +
                "var st=document.getElementById('__byse_embed_fix');if(!st){st=document.createElement('style');st.id='__byse_embed_fix';document.head.appendChild(st);}" +
                "st.textContent='html,body,#root{margin:0!important;padding:0!important;width:100%!important;height:100%!important;overflow:hidden!important;background:#000!important;}iframe{width:100%!important;height:100%!important;border:none!important;}';" +
                "function fixIframes(){document.querySelectorAll('iframe').forEach(function(ifr){var a=ifr.getAttribute('allow')||'';if(!a.includes('autoplay')){ifr.setAttribute('allow',(a?a+'; ':'')+'autoplay *; fullscreen *');}});}fixIframes();" +
                "if(!window.__byseObs){window.__byseObs=new MutationObserver(fixIframes);window.__byseObs.observe(document.documentElement,{childList:true,subtree:true});}" +
                "function unlockGateAndPlay(){" +
                "  var gateBtns=document.querySelectorAll('.captcha-gate__play,.captcha-gate button,button[class*=\"captcha\"],[class*=\"captcha-gate\"] button');" +
                "  gateBtns.forEach(function(gb){try{gb.click();}catch(e){}try{gb.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true}));}catch(e){}});" +
                "  if(typeof jwplayer!=='undefined'){try{var jw=jwplayer();if(jw&&typeof jw.play==='function'){jw.setMute(false);jw.play(true);}}catch(e){}}" +
                "  document.querySelectorAll('video').forEach(function(v){try{v.muted=false;v.defaultMuted=false;v.autoplay=true;var pr=v.play();if(pr&&pr.catch)pr.catch(function(){});}catch(e){}});" +
                "  var pbtns=document.querySelectorAll('.jw-display-icon-display,.jw-display-icon-container,.play,.play-btn,.play-button,[class*=\"play\"],button[title*=\"Play\" i],button[aria-label*=\"Play\" i],.vjs-big-play-button,.dplayer-mobile-play');" +
                "  pbtns.forEach(function(b){try{b.click();}catch(e){}try{b.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true}));}catch(e){}});" +
                "}" +
                "unlockGateAndPlay();setTimeout(unlockGateAndPlay,200);setTimeout(unlockGateAndPlay,500);setTimeout(unlockGateAndPlay,1000);setTimeout(unlockGateAndPlay,1800);setTimeout(unlockGateAndPlay,2800);" +
                "}catch(e){}})();";
        view.evaluateJavascript(js, null);
    }

    private void injectServerSpecificStyles(WebView view, String embedUrl) {
        if (view == null || embedUrl == null) return;
        String lower = embedUrl.toLowerCase();
        if (lower.contains("voe") || lower.contains("jamesbornmain")) {
            String js = "try{var style=document.getElementById('voe_clean_css');if(!style){style=document.createElement('style');style.id='voe_clean_css';document.head.appendChild(style);}" +
                    "style.textContent='video{width:100%!important;height:100%!important;object-fit:contain!important;}.spin,.spin *,.spin-hidden,[class*=\"spin\"],img.icon,#jw-loader,#jw-loader *,.guestMode,.guestMode *,.jw-display-icon-container,.jw-display-icon-container *,.jw-display-icon-display,.jw-icon-display,.jw-display,.jw-controls,.jw-controls *,.jw-controlbar,.jw-controlbar *,[class*=\"banner\"],[id*=\"banner\"],.voe-ad,#voe-ad,[class*=\"voe-ad\"],[id*=\"voe-ad\"],.ad_container,.ad-container,[class*=\"ad-\"],[id*=\"ad-\"],[class*=\"-ad\"],[id*=\"-ad\"],iframe[src*=\"ad\"],iframe[src*=\"pop\"],#overlayads,.overlayads,.jw-ad,.jw-ad-container,.jw-ad-break,.jw-advertising,.jw-plugin-advertising,.jw-ad-ui,.jw-ad-topbar,.jw-skip{display:none!important;visibility:hidden!important;opacity:0!important;pointer-events:none!important;width:0!important;height:0!important;z-index:-9999!important;}';" +
                    "window.google=window.google||{};window.google.ima={AdDisplayContainer:function(){return{initialize:function(){}};},AdsLoader:function(){return{addEventListener:function(){},requestAds:function(){}};},AdsManagerLoadedEvent:{Type:{ADS_MANAGER_LOADED:'ADS_MANAGER_LOADED'}},AdsRequest:function(){},ViewMode:{NORMAL:'NORMAL',FULLSCREEN:'FULLSCREEN'}};" +
                    "function killVoeAds(){if(typeof jwplayer!=='undefined'){try{var jw=jwplayer();if(jw){if(typeof jw.pauseAd==='function')jw.pauseAd();if(typeof jw.skipAd==='function')jw.skipAd();}}catch(e){}}document.querySelectorAll('.jw-ad,.jw-ad-container,.jw-ad-break,.jw-advertising,.jw-ad-ui,.jw-skip,.voe-ad,#voe-ad').forEach(function(el){try{el.remove();}catch(e){}});}killVoeAds();if(!window._voeAdIv){window._voeAdIv=setInterval(killVoeAds,1000);}" +
                    "}catch(e){}";
            view.evaluateJavascript(js, null);
        } else if (lower.contains("mp4upload")) {
            String js = "try{var ad=document.getElementById('overlayads');if(ad)ad.remove();var style=document.getElementById('mp4_clean_css');if(!style){style=document.createElement('style');style.id='mp4_clean_css';document.head.appendChild(style);}style.textContent='#overlayads,.overlayads{display:none!important;pointer-events:none!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}';}catch(e){}";
            view.evaluateJavascript(js, null);
        }
    }

    private void startWebPlaybackProbe() {
        webPlaybackProbeHandler.removeCallbacksAndMessages(null);
        lastWebPlaybackProgressAt = 0L; lastKnownWebCurrentTimeSec = 0f;

        webPlaybackProbeRunnable = new Runnable() {
            @Override public void run() {
                if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE || isPlaying || isUserPaused) return;
                if (webViewPlayer.getHandler() == null) return;
                if (!tryAcquireWebJsSlot()) {
                    webPlaybackProbeHandler.postDelayed(webPlaybackProbeRunnable, getWebProbeIntervalMs());
                    return;
                }

                try {
                    webViewPlayer.evaluateJavascript(
                            "(function(){" +
                            "function fV(r){if(!r)return null;var v=r.querySelector('video');if(v)return v;var all=r.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){v=fV(all[i].shadowRoot);if(v)return v;}}return null;}" +
                            "var v=fV(document);" +
                            "if(v){var playing=(!v.paused&&!v.ended);return 'video,'+(v.currentTime||0)+','+(v.readyState||0)+','+(playing?1:0);}" +
                            "if(typeof jwplayer!=='undefined'){try{var s=jwplayer().getState();if(s==='playing')return 'video,1,4,1';if(s==='buffering')return 'video,0,2,0';}catch(e){}}" +
                            "var mp=document.querySelector('media-player');if(mp){var mpP=(!mp.paused&&(mp.currentTime>0||mp.state==='playing'));return 'video,'+(mp.currentTime||0)+',4,'+(mpP?1:0);}" +
                            "var ifr=document.querySelector('iframe[src*=\"f75s\"],iframe[src*=\"filemoon\"],iframe[src*=\"n1mwq\"],iframe');if(ifr)return 'iframe,0,0,0';return 'none,0,0,0';})();",
                            result -> {
                                releaseWebJsSlot();
                                if (webViewPlayer == null || isPlaying || isUserPaused) return;
                                String clean = result == null ? "" : result.replace("\"", "");
                                String[] p = clean.split(",");
                                String kind = p.length > 0 ? p[0] : "none";
                                float current = 0f; int ready = 0; boolean playing = false;
                                try { if (p.length > 1) current = Float.parseFloat(p[1]); if (p.length > 2) ready = Integer.parseInt(p[2]); if (p.length > 3) playing = "1".equals(p[3]); } catch (Exception ignored) {}

                                if (current > lastKnownWebCurrentTimeSec + 0.1f) { lastKnownWebCurrentTimeSec = current; lastWebPlaybackProgressAt = System.currentTimeMillis(); }

                                if (playing || current > 0.1f) { cancelTimeout(); onServerLoadSuccess(); startWebViewProgressMonitor(); startWebViewEndDetector(); return; }

                                if (isCurrentServerMoonLike()) {
                                    if (!lastKnownWebPaused && !isUserPaused) {
                                        long now = System.currentTimeMillis();
                                        if (now - currentServerStartedAtMs > 18000 && lastWebPlaybackProgressAt == 0L) { onServerLoadFailed(); return; }
                                        if (lastWebPlaybackProgressAt > 0L && (now - lastWebPlaybackProgressAt) > 12000) { onServerLoadFailed(); return; }
                                    }
                                }
                                if ("video".equals(kind) && ready >= 2 && !playing) forceWebAutoplayLoop(webViewPlayer);
                                if ("iframe".equals(kind)) forceWebAutoplayLoop(webViewPlayer);
                                webPlaybackProbeHandler.postDelayed(webPlaybackProbeRunnable, getWebProbeIntervalMs());
                            });
                } catch (Throwable t) {
                    releaseWebJsSlot();
                    webPlaybackProbeHandler.postDelayed(webPlaybackProbeRunnable, getWebProbeIntervalMs());
                }
            }
        };
        webPlaybackProbeHandler.postDelayed(webPlaybackProbeRunnable, getWebProbeIntervalMs());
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
        for (String d : BLOCKED_AD_DOMAINS) { if (host.equals(d) || host.endsWith("." + d)) return true; }
        return false;
    }

    private boolean isCurrentServerMoonLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        try {
            Server s = serverList.get(currentServerIndex);
            String name = s.getNombre() == null ? "" : s.getNombre().toLowerCase();
            String url = s.getEmbedUrl() == null ? "" : s.getEmbedUrl().toLowerCase();
            return name.contains("moon") || name.contains("descargar") || url.contains("filemoon") || url.contains("moonplayer") || url.contains("f75s.com");
        } catch (Exception e) { return false; }
    }

    private boolean isCurrentServerVoeLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        try {
            Server s = serverList.get(currentServerIndex);
            String name = s.getNombre() == null ? "" : s.getNombre().toLowerCase();
            String url = s.getEmbedUrl() == null ? "" : s.getEmbedUrl().toLowerCase();
            return name.contains("voe") || url.contains("voe") || url.contains("jamesbornmain");
        } catch (Exception e) { return false; }
    }

  private void displayAnimeInfo() {
    if (isDestroyed()) return;
    tvTitle.setText(animeItem.getTitulo()); 
    tvEpisode.setText(animeItem.getEpisodio());
    
    // Ã¢Â­Â ACTUALIZAR TÃƒÂTULO Y EPISODIO EN LOS CONTROLES PERSONALIZADOS
    TextView tvPlayerTitle = findViewById(R.id.tvPlayerTitle);
    TextView tvPlayerEpisode = findViewById(R.id.tvPlayerEpisode);
    if (tvPlayerTitle != null) {
        tvPlayerTitle.setText(animeItem.getTitulo());
    }
    if (tvPlayerEpisode != null) {
        tvPlayerEpisode.setText(animeItem.getEpisodio());
    }
    
    if (getSupportActionBar() != null) getSupportActionBar().setTitle(animeItem.getTitulo());
    if (animeItem.getImagenUrl() != null && !animeItem.getImagenUrl().isEmpty())
        Glide.with(this).load(animeItem.getImagenUrl()).placeholder(R.drawable.ic_launcher_foreground).error(R.drawable.ic_launcher_foreground).into(ivThumbnail);
    parseEpisodeUrl();
    setupEpisodeNavButtons();
}

    private CachedEpisodeData getCachedEpisodeData(String url) {
        if (url == null || url.isEmpty()) return null;
        String cacheKey = normalizeEpisodeCacheKey(url);
        if (cacheKey.isEmpty()) return null;
        // (a) Memoria primero — siempre rápido
        synchronized (EPISODE_DATA_CACHE) {
            CachedEpisodeData cached = EPISODE_DATA_CACHE.get(cacheKey);
            if (cached != null) {
                if (System.currentTimeMillis() - cached.savedAtMs <= EPISODE_CACHE_TTL_MS)
                    return cached;
                EPISODE_DATA_CACHE.remove(cacheKey);
            }
        }

        // (b) Disco — para AV1 directo o flujo JK->AV1, evita petición de red al abrir la app
        if (isAnimeAV1Source() || shouldTryAnimeAv1BeforeJk(url)) {
            JKAnimeScraper.EpisodeData diskData = loadEpisodeDiskCache(cacheKey);
            if (diskData != null) {
                // Calentar memoria para accesos subsiguientes en la misma sesión
                CachedEpisodeData cached = new CachedEpisodeData(diskData, System.currentTimeMillis(), true);
                synchronized (EPISODE_DATA_CACHE) {
                    EPISODE_DATA_CACHE.put(cacheKey, cached);
                }
                Log.d(TAG, "AV1 disk cache hit: " + cacheKey);
                return cached;
            }
        }
        return null;
    }

    private void cacheEpisodeData(String url, JKAnimeScraper.EpisodeData data, boolean fromAv1) {
        if (url == null || url.isEmpty() || data == null) return;
        String cacheKey = normalizeEpisodeCacheKey(url);
        if (cacheKey.isEmpty()) return;
        synchronized (EPISODE_DATA_CACHE) {
            EPISODE_DATA_CACHE.put(cacheKey, new CachedEpisodeData(data, System.currentTimeMillis(), fromAv1));
        }
        // Persistir en disco solo para AV1 (las otras fuentes usan HTTP cache de Jsoup)
        if (fromAv1) {
            saveEpisodeDiskCache(cacheKey, data);
        }
    }

    /**
     * Guarda la lista de servidores AV1 de un episodio en SharedPreferences (JSON).
     * Se llama desde el hilo de fondo del executor, no bloquea la UI.
     */
    private void saveEpisodeDiskCache(String url, JKAnimeScraper.EpisodeData data) {
        try {
            org.json.JSONArray serversJson = new org.json.JSONArray();
            for (Server s : data.servers) {
                org.json.JSONObject sj = new org.json.JSONObject();
                sj.put("name", s.getNombre()   != null ? s.getNombre()   : "");
                sj.put("url",  s.getEmbedUrl() != null ? s.getEmbedUrl() : "");
                serversJson.put(sj);
            }
            org.json.JSONObject entry = new org.json.JSONObject();
            entry.put("servers",   serversJson);
            if (data.availableLanguages != null) {
                org.json.JSONArray langCodes = new org.json.JSONArray();
                for (AudioLanguage al : data.availableLanguages) {
                    langCodes.put(al.getCode());
                }
                entry.put("languages", langCodes);
            }
            entry.put("titulo",    data.titulo != null ? data.titulo : "");
            entry.put("savedAt",   System.currentTimeMillis());
            entry.put("_cacheVersion", EPISODE_DISK_CACHE_VERSION);

            String cacheKey = normalizeEpisodeCacheKey(url);
            getSharedPreferences(EPISODE_DISK_CACHE_PREFS, MODE_PRIVATE)
                    .edit()
                    .putString(cacheKey, entry.toString())
                    .apply();
            Log.d(TAG, "AV1 disk cache saved: " + url + " (" + data.servers.size() + " servers)");
        } catch (Exception e) {
            Log.w(TAG, "saveEpisodeDiskCache failed: " + e.getMessage());
        }
    }

    /**
     * Lee la caché de disco para un episodio AV1. Devuelve null si expiró o no existe.
     */
    private JKAnimeScraper.EpisodeData loadEpisodeDiskCache(String url) {
        try {
            String cacheKey = normalizeEpisodeCacheKey(url);
            String raw = getSharedPreferences(EPISODE_DISK_CACHE_PREFS, MODE_PRIVATE)
                    .getString(cacheKey, null);
            if (raw == null) return null;

            org.json.JSONObject entry = new org.json.JSONObject(raw);
            long savedAt = entry.optLong("savedAt", 0L);
            int version = entry.optInt("_cacheVersion", 0);
            if (version != EPISODE_DISK_CACHE_VERSION) {
                getSharedPreferences(EPISODE_DISK_CACHE_PREFS, MODE_PRIVATE)
                        .edit().remove(cacheKey).apply();
                return null;
            }
            if (System.currentTimeMillis() - savedAt > EPISODE_DISK_CACHE_TTL_MS) {
                getSharedPreferences(EPISODE_DISK_CACHE_PREFS, MODE_PRIVATE)
                        .edit().remove(cacheKey).apply();
                return null;
            }

            JKAnimeScraper.EpisodeData data = new JKAnimeScraper.EpisodeData();
            data.titulo   = entry.optString("titulo", "");
            data.servers  = new ArrayList<>();
            data.availableLanguages = new ArrayList<>();

            if (entry.has("languages")) {
                org.json.JSONArray langCodes = entry.getJSONArray("languages");
                for (int i = 0; i < langCodes.length(); i++) {
                    String code = langCodes.getString(i);
                    if ("es".equals(code)) data.availableLanguages.add(PlayerLanguageManager.createSpanish());
                    else if ("ja".equals(code)) data.availableLanguages.add(PlayerLanguageManager.createJapanese());
                }
            } else if (entry.optBoolean("isLatino", false)) {
                data.availableLanguages.add(PlayerLanguageManager.createSpanish());
            } else {
                data.availableLanguages.add(PlayerLanguageManager.createJapanese());
            }

            org.json.JSONArray serversJson = entry.getJSONArray("servers");
            for (int i = 0; i < serversJson.length(); i++) {
                org.json.JSONObject sj = serversJson.getJSONObject(i);
                data.servers.add(new Server(sj.getString("name"),
                        sj.getString("url").replace("player.zilla-networks.com/play/", "player.zilla-networks.com/m3u8/")));
            }
            return data;
        } catch (Exception e) {
            Log.w(TAG, "loadEpisodeDiskCache failed: " + e.getMessage());
            return null;
        }
    }

    public static void prewarmAV1EpisodeCache(
            android.content.Context context,
            String episodeUrl,
            ExecutorService backgroundExecutor) {

        if (context == null || backgroundExecutor == null || episodeUrl == null || episodeUrl.isEmpty()) return;
        String cacheKey = normalizeEpisodeCacheKey(episodeUrl);
        if (cacheKey.isEmpty()) return;

        // Verificar si ya hay caché en disco vigente — no refetch innecesario
        try {
            String raw = context.getSharedPreferences(EPISODE_DISK_CACHE_PREFS, android.content.Context.MODE_PRIVATE)
                    .getString(cacheKey, null);
            if (raw != null) {
                org.json.JSONObject entry = new org.json.JSONObject(raw);
                long savedAt = entry.optLong("savedAt", 0L);
                int version = entry.optInt("_cacheVersion", 0);
                if (version == EPISODE_DISK_CACHE_VERSION && System.currentTimeMillis() - savedAt < EPISODE_DISK_CACHE_TTL_MS) {
                    Log.d("EpisodeDetailActivity", "Prewarm skip (disk cache fresh): " + cacheKey);
                    return;
                }
            }
        } catch (Exception ignored) {}

        synchronized (PREWARM_IN_FLIGHT) {
            if (!PREWARM_IN_FLIGHT.add(cacheKey)) {
                Log.d("EpisodeDetailActivity", "Prewarm skip (in-flight): " + cacheKey);
                return;
            }
        }

        // Caché expirada o inexistente → fetch en background silencioso
        backgroundExecutor.execute(() -> {
            try {
                Log.d("EpisodeDetailActivity", "Prewarm AV1: " + cacheKey);
                AnimeAV1Scraper.EpisodeData av1Data = AnimeAV1Scraper.getEpisodeData(episodeUrl);
                if (av1Data == null || av1Data.servers == null || av1Data.servers.isEmpty()) return;

                // Serializar a disco directamente (sin instancia de Activity)
                org.json.JSONArray serversJson = new org.json.JSONArray();
                for (Server s : av1Data.servers) {
                    org.json.JSONObject sj = new org.json.JSONObject();
                    sj.put("name", s.getNombre()   != null ? s.getNombre()   : "");
                    sj.put("url",  s.getEmbedUrl() != null ? s.getEmbedUrl() : "");
                    serversJson.put(sj);
                }
                org.json.JSONObject entry = new org.json.JSONObject();
                entry.put("servers",  serversJson);
                if (av1Data.availableLanguages != null) {
                    org.json.JSONArray langCodes = new org.json.JSONArray();
                    for (AudioLanguage al : av1Data.availableLanguages) {
                        langCodes.put(al.getCode());
                    }
                    entry.put("languages", langCodes);
                }
                entry.put("titulo",   av1Data.titulo != null ? av1Data.titulo : "");
                entry.put("savedAt",  System.currentTimeMillis());
                entry.put("_cacheVersion", EPISODE_DISK_CACHE_VERSION);

                context.getSharedPreferences(EPISODE_DISK_CACHE_PREFS, android.content.Context.MODE_PRIVATE)
                        .edit()
                        .putString(cacheKey, entry.toString())
                        .apply();

                Log.d("EpisodeDetailActivity", "Prewarm AV1 OK: " + cacheKey
                        + " (" + av1Data.servers.size() + " servers)");
            } catch (Exception e) {
                Log.w("EpisodeDetailActivity", "Prewarm AV1 failed: " + e.getMessage());
            } finally {
                synchronized (PREWARM_IN_FLIGHT) {
                    PREWARM_IN_FLIGHT.remove(cacheKey);
                }
            }
        });
    }

    private static String normalizeEpisodeCacheKey(String url) {
        return WatchedManager.normalize(url);
    }

    private void evictExpiredDiskCache() {
        executor.execute(() -> {
            try {
                android.content.SharedPreferences prefs =
                        getSharedPreferences(EPISODE_DISK_CACHE_PREFS, MODE_PRIVATE);
                android.content.SharedPreferences.Editor editor = prefs.edit();
                long now = System.currentTimeMillis();
                int removed = 0;
                for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                    try {
                        org.json.JSONObject obj = new org.json.JSONObject((String) entry.getValue());
                        if (now - obj.optLong("savedAt", 0L) > EPISODE_DISK_CACHE_TTL_MS) {
                            editor.remove(entry.getKey());
                            removed++;
                        }
                    } catch (Exception ignored) {}
                }
                if (removed > 0) { editor.apply(); Log.d(TAG, "Disk cache evicted: " + removed + " entries"); }
            } catch (Exception e) {
                Log.w(TAG, "evictExpiredDiskCache failed: " + e.getMessage());
            }
        });
    }

    private void applyEpisodeData(JKAnimeScraper.EpisodeData data) {
        progressBar.setVisibility(View.GONE);
        if (tvSynopsis != null) { if (data.sinopsis != null && !data.sinopsis.isEmpty()) tvSynopsis.setText(data.sinopsis); else tvSynopsis.setText(R.string.no_synopsis); }

        if (data.availableLanguages != null && !data.availableLanguages.isEmpty()) {
            boolean hasLatino = false;
            for (AudioLanguage al : data.availableLanguages) {
                if ("es".equals(al.getCode())) { hasLatino = true; break; }
            }
            if (hasLatino && tvLatinoBadgeEpisode != null) { tvLatinoBadgeEpisode.setVisibility(View.VISIBLE); tvSubtitle.setText("Espanol Latino"); }
            else if (tvLatinoBadgeEpisode != null) tvLatinoBadgeEpisode.setVisibility(View.GONE);
        } else if (tvLatinoBadgeEpisode != null) tvLatinoBadgeEpisode.setVisibility(View.GONE);

        if (data.servers.isEmpty()) {
            tvServersLabel.setText(R.string.no_servers);
            tvLoadingStatus.setText(R.string.no_servers);
            Toast.makeText(this, "No se encontraron servidores para este episodio", Toast.LENGTH_LONG).show();
            return;
        }

        // Ordenar servidores (para AnimeAV1, DUB primero)
        List<Server> sorted = sortServersByPriority(data.servers);

        // Mostrar TODOS los servidores en la fila (DUB + SUB)
        // El orden es: DUB/Latino primero, luego SUB
        // La reproducciÃ³n automÃ¡tica selecciona el primer servidor segÃºn preferencia de idioma
        Log.d(TAG, "Showing all servers in row: " + sorted.size() + " total");

        attemptedAutoServerIndexes.clear();
        serverList.clear(); 
        serverList.addAll(sorted);
        serverAdapter.notifyDataSetChanged();
        tvServersLabel.setText(getString(R.string.servers_available) + " (" + serverList.size() + ")");

        // 1. REGLA DE MEMORIA POR EPISODIO:
        // Si este episodio específico ya reprodujo exitosamente un servidor anteriormente (ej. Servidor 2 porque el 1 falló),
        // reproducir directamente ese servidor exitoso sin intentar el que falló.
        int savedServerIndex = getSavedSuccessfulServerIndex();
        if (savedServerIndex >= 0 && savedServerIndex < serverList.size()) {
            Log.d(TAG, "applyEpisodeData: Usando servidor exitoso guardado para este episodio (pos=" + savedServerIndex + ") -> " + serverList.get(savedServerIndex).getNombre());
            currentServerIndex = savedServerIndex;
            playServer(currentServerIndex);
            prefetchNextEpisode();
            return;
        }

        // 2. Si no hay servidor guardado previo para este episodio:
        // Regla principal AV1: iniciar siempre por HLS (mas estable),
        // priorizando coincidencia de idioma cuando exista.
        if (isCurrentEpisodeAv1Playback()) {
            int hlsIndex = findPreferredAv1HlsIndex(serverList);
            if (hlsIndex >= 0) {
                currentServerIndex = hlsIndex;
                playServer(currentServerIndex);
                prefetchNextEpisode();
                return;
            }
        }

        // Buscar servidor según preferencia de idioma
        if (isCurrentEpisodeAv1Playback() && languageManager != null) {
            int preferredIndex = languageManager.findBestServerIndex(serverList);
            if (preferredIndex > 0) {
                currentServerIndex = preferredIndex;
                playServer(currentServerIndex);
                prefetchNextEpisode();
                return;
            }
            if (preferredIndex == 0 && languageManager.isSpanish()
                    && serverList.get(0).getLanguage() != null
                    && "es".equals(serverList.get(0).getLanguage().getCode())) {
                currentServerIndex = 0;
                playServer(currentServerIndex);
                prefetchNextEpisode();
                return;
            }
        }

        // Fallback: seleccionar el mejor servidor automáticamente
        autoPlayBestServer();
        prefetchNextEpisode();
    }

    private void loadEpisodeData() {
        progressBar.setVisibility(View.VISIBLE);
        tvServersLabel.setText(R.string.loading_servers);
        tvLoadingStatus.setText(R.string.loading_servers);
        runtimeFallbackAttempted = false;

        final String episodeUrl = animeItem != null ? animeItem.getDetailUrl() : null;
        CachedEpisodeData cached = getCachedEpisodeData(episodeUrl);
        if (cached != null) {
            mainHandler.post(() -> {
                currentEpisodeUsesAv1Data = cached.fromAv1;
                currentEpisodeData = cached.data;
                applyEpisodeData(cached.data);
            });
            return;
        }

        executor.execute(() -> {
            try {
                EpisodeFetchResult fetchResult = fetchEpisodeDataBySource(episodeUrl);
                JKAnimeScraper.EpisodeData data = fetchResult.data;
                cacheEpisodeData(episodeUrl, data, fetchResult.usedAnimeAv1);
                // store original data for dialogs/heuristics and then apply
                mainHandler.post(() -> {
                    currentEpisodeUsesAv1Data = fetchResult.usedAnimeAv1;
                    currentEpisodeData = data;
                    applyEpisodeData(data);
                });
            } catch (Exception e) {
                Log.e(TAG, "Error loading episode data", e);
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    tvServersLabel.setText(R.string.no_servers);
                    tvLoadingStatus.setText("Error: " + e.getMessage());
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private static final class EpisodeFetchResult {
        final JKAnimeScraper.EpisodeData data;
        final boolean usedAnimeAv1;

        EpisodeFetchResult(JKAnimeScraper.EpisodeData data, boolean usedAnimeAv1) {
            this.data = data;
            this.usedAnimeAv1 = usedAnimeAv1;
        }
    }

    private EpisodeFetchResult fetchEpisodeDataBySource(String episodeUrl) throws Exception {
        if (episodeUrl == null || episodeUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("Episode URL vacia");
        }

        String lowerUrl = episodeUrl.toLowerCase();

        if (isAnimeV1Source() || lowerUrl.contains("animev1.com")) {
            Log.d(TAG, "fetchEpisodeDataBySource Ã¢â€ â€™ AnimeV1Scraper: " + episodeUrl);
            return new EpisodeFetchResult(AnimeV1Scraper.getEpisodeData(episodeUrl), false);
        }

        if (lowerUrl.contains("animeav1.com")) {
            Log.d(TAG, "fetchEpisodeDataBySource -> AnimeAV1Scraper: " + episodeUrl);
            try {
                AnimeAV1Scraper.EpisodeData av1Data = AnimeAV1Scraper.getEpisodeData(episodeUrl);
                if (av1Data != null && av1Data.servers != null && !av1Data.servers.isEmpty()) {
                    return new EpisodeFetchResult(mapAnimeAV1EpisodeData(av1Data), true);
                }
                Log.w(TAG, "AnimeAV1 sin servidores disponibles para: " + episodeUrl + ". Intentando fallback pasivo a JKAnime...");
            } catch (Exception av1Error) {
                Log.w(TAG, "AnimeAV1 no disponible (" + av1Error.getMessage() + "). Intentando fallback pasivo a JKAnime...");
            }

            // Fallback pasivo a JKAnime solo si AV1 falló o no tiene servidores
            String jkEpisodeUrl = resolveJkEpisodeUrlForAv1Episode(episodeUrl);
            if (jkEpisodeUrl != null && !jkEpisodeUrl.isEmpty()) {
                try {
                    JKAnimeScraper.EpisodeData jkData = JKAnimeScraper.getEpisodeData(jkEpisodeUrl);
                    if (jkData != null && jkData.servers != null && !jkData.servers.isEmpty()) {
                        Log.i(TAG, "fetchEpisodeDataBySource -> JKAnimeScraper (fallback pasivo desde AV1): " + jkEpisodeUrl);
                        return new EpisodeFetchResult(jkData, false);
                    }
                    Log.w(TAG, "JKAnime sin servidores para fallback de: " + episodeUrl);
                } catch (Exception jkError) {
                    Log.w(TAG, "JKAnime fallback error: " + jkError.getMessage());
                }
            }

            throw new Exception("No se encontraron servidores en AnimeAV1 ni en el respaldo de JKAnime");
        }

        if (shouldTryAnimeAv1BeforeJk(episodeUrl)) {
            String av1EpisodeUrl = resolveAnimeAv1EpisodeUrlForJkEpisode(episodeUrl);
            if (av1EpisodeUrl != null && !av1EpisodeUrl.isEmpty()) {
                try {
                    AnimeAV1Scraper.EpisodeData av1Data = AnimeAV1Scraper.getEpisodeData(av1EpisodeUrl);
                    if (av1Data != null && av1Data.servers != null && !av1Data.servers.isEmpty()) {
                        Log.d(TAG, "fetchEpisodeDataBySource -> AnimeAV1Scraper (prioridad sobre JK): " + av1EpisodeUrl);
                        return new EpisodeFetchResult(mapAnimeAV1EpisodeData(av1Data), true);
                    }
                    Log.w(TAG, "AV1 sin servidores, fallback a JKAnime: " + episodeUrl);
                } catch (Exception av1Error) {
                    Log.w(TAG, "AV1 no disponible para este episodio, fallback a JKAnime: " + av1Error.getMessage());
                }
            }
        }

        Log.d(TAG, "fetchEpisodeDataBySource -> JKAnimeScraper: " + episodeUrl);
        return new EpisodeFetchResult(JKAnimeScraper.getEpisodeData(episodeUrl), false);
    }

    private boolean isCurrentEpisodeAv1Playback() {
        return isAnimeAV1Source() || currentEpisodeUsesAv1Data;
    }

    private boolean shouldTryAnimeAv1BeforeJk(String episodeUrl) {
        if (episodeUrl == null || episodeUrl.trim().isEmpty()) return false;
        String lowerUrl = episodeUrl.toLowerCase();

        boolean isJkEpisode = lowerUrl.contains("jkanime.net")
                || lowerUrl.contains("jkdesu.com")
                || lowerUrl.contains("jkdesa.com")
                || lowerUrl.contains("jkplayers.com")
                || lowerUrl.contains("playmudos.com");

        if (!isJkEpisode) return false;

        if (animeItem == null) return true;
        String fuente = animeItem.getFuente() != null ? animeItem.getFuente().toLowerCase().trim() : "";
        return fuente.isEmpty() || "jkanime".equals(fuente);
    }

    @Nullable
    private String resolveJkEpisodeUrlForAv1Episode(String av1EpisodeUrl) {
        int episodeNumber = WatchedManager.extractEpisodeNumber(av1EpisodeUrl);
        if (episodeNumber <= 0 && animeItem != null) {
            episodeNumber = WatchedManager.extractEpisodeNumber(animeItem.getDetailUrl());
        }
        if (episodeNumber <= 0) return null;

        if (resolvedJkBaseUrlForCurrentAv1Anime != null && !resolvedJkBaseUrlForCurrentAv1Anime.isEmpty()) {
            return resolvedJkBaseUrlForCurrentAv1Anime + "/" + episodeNumber + "/";
        }

        if (jkResolutionAttemptedForCurrentAv1Anime) {
            String directSlug = com.example.anime.utils.CanonicalAnimeUtil.extractSlugFromUrl(av1EpisodeUrl);
            return directSlug.isEmpty() ? null : "https://jkanime.net/" + directSlug + "/" + episodeNumber + "/";
        }
        jkResolutionAttemptedForCurrentAv1Anime = true;

        String animeTitle = animeItem != null ? animeItem.getTitulo() : null;
        if (animeTitle != null && !animeTitle.trim().isEmpty()) {
            String cleanTitle = com.example.anime.utils.CanonicalAnimeUtil.normalizeAnimeTitle(animeTitle);
            try {
                List<AnimeItem> jkResults = JKAnimeScraper.searchAnime(cleanTitle);
                if (jkResults != null && !jkResults.isEmpty()) {
                    for (AnimeItem candidate : jkResults) {
                        if (candidate == null || candidate.getDetailUrl() == null) continue;
                        if (com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(candidate.getTitulo(), candidate.getDetailUrl(), animeTitle, av1EpisodeUrl)) {
                            String baseUrl = WatchedManager.getAnimeBaseUrl(candidate.getDetailUrl());
                            if (baseUrl.endsWith("/")) baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
                            resolvedJkBaseUrlForCurrentAv1Anime = baseUrl;
                            return resolvedJkBaseUrlForCurrentAv1Anime + "/" + episodeNumber + "/";
                        }
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Error buscando en JKAnime para fallback: " + e.getMessage());
            }
        }

        String directSlug = com.example.anime.utils.CanonicalAnimeUtil.extractSlugFromUrl(av1EpisodeUrl);
        if (!directSlug.isEmpty()) {
            resolvedJkBaseUrlForCurrentAv1Anime = "https://jkanime.net/" + directSlug;
            return resolvedJkBaseUrlForCurrentAv1Anime + "/" + episodeNumber + "/";
        }

        return null;
    }

    @Nullable
    private String resolveAnimeAv1EpisodeUrlForJkEpisode(String jkEpisodeUrl) {
        int episodeNumber = WatchedManager.extractEpisodeNumber(jkEpisodeUrl);
        if (episodeNumber <= 0 && animeItem != null) {
            episodeNumber = WatchedManager.extractEpisodeNumber(animeItem.getDetailUrl());
        }
        if (episodeNumber <= 0) return null;

        if (resolvedAv1BaseUrlForCurrentJkAnime != null && !resolvedAv1BaseUrlForCurrentJkAnime.isEmpty()) {
            return resolvedAv1BaseUrlForCurrentJkAnime + "/" + episodeNumber;
        }

        if (av1ResolutionAttemptedForCurrentJkAnime) {
            return null;
        }
        av1ResolutionAttemptedForCurrentJkAnime = true;

        String animeTitle = animeItem != null ? animeItem.getTitulo() : null;
        if (animeTitle == null || animeTitle.trim().isEmpty()) return null;

        AnimeItem resolved = av1SourceResolver.resolvePreferAnimeAV1(animeTitle);
        if (resolved == null || resolved.getDetailUrl() == null || resolved.getDetailUrl().trim().isEmpty()) {
            return null;
        }

        String resolvedUrl = resolved.getDetailUrl().trim();
        String resolvedSource = resolved.getFuente() != null ? resolved.getFuente().toLowerCase().trim() : "";
        boolean looksAv1 = "animeav1".equals(resolvedSource) || resolvedUrl.contains("animeav1.com/media/");
        if (!looksAv1) return null;

        if (resolvedUrl.endsWith("/")) {
            resolvedUrl = resolvedUrl.substring(0, resolvedUrl.length() - 1);
        }
        resolvedAv1BaseUrlForCurrentJkAnime = resolvedUrl;
        return resolvedAv1BaseUrlForCurrentJkAnime + "/" + episodeNumber;
    }

    private JKAnimeScraper.EpisodeData mapAnimeAV1EpisodeData(AnimeAV1Scraper.EpisodeData source) {
        JKAnimeScraper.EpisodeData mapped = new JKAnimeScraper.EpisodeData();
        if (source == null) {
            mapped.servers = new ArrayList<>();
            mapped.availableLanguages = new ArrayList<>();
            return mapped;
        }

        mapped.titulo = source.titulo;
        mapped.servers = source.servers != null ? source.servers : new ArrayList<>();
        mapped.availableLanguages = source.availableLanguages != null ? source.availableLanguages : new ArrayList<>();
        return mapped;
    }

    private void prefetchNextEpisode() {
        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) return;
        String nextUrl = buildEpisodeUrl(currentEpisodeNumber + 1);
        if (getCachedEpisodeData(nextUrl) != null) return;
        executor.execute(() -> {
            try {
                EpisodeFetchResult nextFetch = fetchEpisodeDataBySource(nextUrl);
                cacheEpisodeData(nextUrl, nextFetch.data, nextFetch.usedAnimeAv1);
            } catch (Exception e) {
                // Graceful: 404 means series has no more episodes (normal end of season)
                Log.d(TAG, "Prefetch no next ep (" + nextUrl + "): " + e.getMessage());
            }
        });
    }

    private List<Server> sortServersByPriority(List<Server> servers) {
        List<Server> sorted = new ArrayList<>();
        List<Server> remaining = new ArrayList<>(servers);

        // Para AnimeAV1: ordenar segÃƒÂºn preferencia de idioma
        if (isCurrentEpisodeAv1Playback()) {
            List<Server> preferred = new ArrayList<>();
            List<Server> other = new ArrayList<>();
            String langCode = languageManager != null ? languageManager.getCurrentLanguage() : "es";
            for (Server s : servers) {
                if (PlayerLanguageManager.serverMatchesLanguage(s, langCode)) {
                    preferred.add(s);
                    Log.d(TAG, "sortServersByPriority found preferred: " + s.getNombre());
                } else {
                    other.add(s);
                }
            }
            preferred.sort((a, b) -> Integer.compare(getAv1ServerPriority(a), getAv1ServerPriority(b)));
            other.sort((a, b) -> Integer.compare(getAv1ServerPriority(a), getAv1ServerPriority(b)));
            sorted.addAll(preferred);
            sorted.addAll(other);
            Log.d(TAG, "sortServersByPriority: Total=" + sorted.size() + ", preferred count=" + preferred.size());
            return sorted;
        }

        // Para otras fuentes, usar la prioridad original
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

    private int getAv1ServerPriority(Server server) {
        if (server == null) return Integer.MAX_VALUE;
        String name = server.getNombre() == null ? "" : server.getNombre().toLowerCase();
        String url = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();

        // 0: HLS / Zilla
        if (name.contains("hls") || url.contains(".m3u8") || url.contains("zilla-networks") || url.contains("player.zilla")) return 0;
        // 1: VOE (secundario - reproducción fluida)
        if (name.contains("voe") || url.contains("voe") || url.contains("jamesbornmain")) return 1;
        // 2: Mp4Upload (tercero)
        if (name.contains("mp4upload") || url.contains("mp4upload")) return 2;
        // 3: PixelDrain
        if (name.contains("pixel") || name.contains("pdrain") || url.contains("pixeldrain")) return 3;
        // 4: UPNShare
        if (name.contains("upnshare") || url.contains("upnshare") || url.contains("uns.bio")) return 4;
        // 5: Mega
        if (name.contains("mega") || url.contains("mega.nz") || url.contains("mega.co") || url.contains("mega.io")) return 5;
        // 10: Otros (Byse, etc.)
        return 10;
    }

    private boolean isFastStartPreferredServer(Server server) {
        if (server == null) return false;
        if (isCurrentEpisodeAv1Playback()) {
            return isAv1HlsServer(server);
        }
        // JK-like providers benefit from WebView-first start and optional Exo upgrade.
        return isJkLikeServer(server);
    }

    private int findPreferredAv1HlsIndex(List<Server> servers) {
        if (servers == null || servers.isEmpty()) return -1;

        if (languageManager != null) {
            String langCode = languageManager.getCurrentLanguage();
            for (int i = 0; i < servers.size(); i++) {
                Server server = servers.get(i);
                if (isAv1HlsServer(server) && PlayerLanguageManager.serverMatchesLanguage(server, langCode)) {
                    return i;
                }
            }
        }

        for (int i = 0; i < servers.size(); i++) {
            if (isAv1HlsServer(servers.get(i))) return i;
        }
        return -1;
    }

    private boolean isAv1HlsServer(@Nullable Server server) {
        if (server == null) return false;
        String name = server.getNombre() == null ? "" : server.getNombre().toLowerCase();
        String url = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();
        return name.contains("hls")
                || url.contains(".m3u8")
                || url.contains("master.m3u8")
                || url.contains("index.m3u8")
                || url.contains("/hls/")
                || url.contains("zilla-networks")
                || url.contains("player.zilla");
    }

    private void autoPlayBestServer() {
        if (serverList.isEmpty()) return;

        // Verificar si existe servidor exitoso guardado para este episodio que no haya fallado aún
        int savedIndex = getSavedSuccessfulServerIndex();
        if (savedIndex >= 0 && savedIndex < serverList.size() && !attemptedAutoServerIndexes.contains(savedIndex)) {
            Log.d(TAG, "autoPlayBestServer: usando servidor guardado exitoso (pos=" + savedIndex + ") -> " + serverList.get(savedIndex).getNombre());
            playServer(savedIndex);
            return;
        }

        // Para AnimeAV1: priorizar primero el idioma preferido del usuario
        if (isCurrentEpisodeAv1Playback()) {
            String langCode = languageManager != null ? languageManager.getCurrentLanguage() : "es";
            int bestLangIndex = -1;
            int bestLangPriority = Integer.MAX_VALUE;

            for (int i = 0; i < serverList.size(); i++) {
                if (attemptedAutoServerIndexes.contains(i)) continue;
                Server s = serverList.get(i);
                if (PlayerLanguageManager.serverMatchesLanguage(s, langCode)) {
                    int p = getAv1ServerPriority(s);
                    if (p < bestLangPriority) {
                        bestLangPriority = p;
                        bestLangIndex = i;
                    }
                }
            }

            if (bestLangIndex >= 0) {
                Log.d(TAG, "autoPlayBestServer AV1: servidor en idioma " + langCode + " (pos=" + bestLangIndex + ", p=" + bestLangPriority + ") -> " + serverList.get(bestLangIndex).getNombre());
                playServer(bestLangIndex);
                return;
            }

            // Si no hay servidores en el idioma preferido, seleccionar el mejor de cualquier idioma
            int bestOverallIndex = -1;
            int bestOverallPriority = Integer.MAX_VALUE;
            for (int i = 0; i < serverList.size(); i++) {
                if (attemptedAutoServerIndexes.contains(i)) continue;
                int p = getAv1ServerPriority(serverList.get(i));
                if (p < bestOverallPriority) {
                    bestOverallPriority = p;
                    bestOverallIndex = i;
                }
            }
            if (bestOverallIndex >= 0) {
                Log.d(TAG, "autoPlayBestServer AV1: sin servidores en idioma " + langCode + ", usando pos=" + bestOverallIndex + " -> " + serverList.get(bestOverallIndex).getNombre());
                playServer(bestOverallIndex);
                return;
            }
            playServer(0);
            return;
        }

        // Para LatinoYT
        if (isLatinoYTSource()) {
            int preferredIndex = findPreferredLatinoServerIndex(attemptedAutoServerIndexes);
            playServer(preferredIndex >= 0 ? preferredIndex : 0);
            return;
        }

        // Para otras fuentes
        int fallbackIndex = 0;
        for (int i = 0; i < serverList.size(); i++) {
            if (!attemptedAutoServerIndexes.contains(i)) {
                fallbackIndex = i;
                break;
            }
        }
        playServer(fallbackIndex);
    }

    private int findPreferredLatinoServerIndex(Set<Integer> excludedIndexes) {
        if (serverList.isEmpty()) return -1;
        for (String keyword : LATINO_SERVER_FALLBACK_ORDER) {
            for (int i = 0; i < serverList.size(); i++) {
                if (excludedIndexes != null && excludedIndexes.contains(i)) continue;
                String name = serverList.get(i).getNombre();
                if (name != null && name.toLowerCase().contains(keyword)) return i;
            }
        }
        return -1;
    }

    private int resolveNextServerIndex() {
        if (serverList.isEmpty()) return -1;
        if (isLatinoYTSource()) { int preferred = findPreferredLatinoServerIndex(attemptedAutoServerIndexes); if (preferred >= 0) return preferred; }
        int bestIndex = -1;
        int bestPriority = Integer.MAX_VALUE;
        for (int i = 0; i < serverList.size(); i++) {
            if (attemptedAutoServerIndexes.contains(i)) continue;
            int priority = isCurrentEpisodeAv1Playback() ? getAv1ServerPriority(serverList.get(i)) : i;
            if (priority < bestPriority) {
                bestPriority = priority;
                bestIndex = i;
            }
        }
        return bestIndex;
    }

    private void playServer(int position) {
        if (position < 0 || position >= serverList.size()) {
            tvLoadingStatus.setText(R.string.all_servers_failed); tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(getColor(R.color.error)); loadingOverlay.setVisibility(View.VISIBLE); progressPlayer.setVisibility(View.GONE); return;
        }
        if (position == 0) serverRetryCount = 0;

        Server server = serverList.get(position);
        final int requestedPosition = position;
        invalidatePlaybackTiming();
        webBootstrapGeneration++;
        mainHandler.removeCallbacks(revealPlaybackRunnable);
        attemptedAutoServerIndexes.add(position);
        currentServerIndex = position; isPlaying = false; isUserPaused = false; exoErrorRetryCount = 0; pageLoadedSuccessfully = false; autoNextTriggered = false; nextEpisodeOverlayShown = false;
        currentServerStartedAtMs = System.currentTimeMillis();
        autoplayGestureSent = false; autoplayKickCount = 0;
        audioUnlocked = false;
        lastKnownWebCurrentTimeSec = 0f; lastWebPlaybackProgressAt = 0L;
        lastAppliedWebFullscreenState = false;
        webPlaybackProbeHandler.removeCallbacksAndMessages(null);
        if (webFullscreenRunnable != null) mainHandler.removeCallbacks(webFullscreenRunnable);
        currentPlaybackHost = "";
        hideNextEpisodeOverlay(); hidePlayerControlsImmediate();
        serverAdapter.setSelected(position);
        tvLoadingStatus.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        loadingOverlay.setVisibility(View.VISIBLE); progressPlayer.setVisibility(View.VISIBLE); startLoadingAnimation();
        if (btnFullscreen != null) btnFullscreen.setVisibility(View.GONE);
        tvCurrentServer.setText(String.format(getString(R.string.trying_server), server.getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.warning)); tvCurrentServer.setVisibility(View.VISIBLE);
        exoPlayerView.setVisibility(View.GONE); webViewPlayer.setVisibility(View.GONE);

        if (isFastStartPreferredServer(server)) {
            Log.d(TAG, "[playServer] Fast start hybrid preferred server: " + server.getNombre());
            mainHandler.post(() -> {
                if (currentServerIndex != requestedPosition) return;
                Log.d(TAG, "[playServer] WebView fast start: " + server.getEmbedUrl());
                playWithWebView(server.getEmbedUrl());
            });
            executor.execute(() -> {
                String directUrl = null;
                try { directUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl()); } catch (Exception ignored) {}
                final String finalDirectUrl = directUrl;
                mainHandler.post(() -> {
                    if (currentServerIndex != requestedPosition || isPlaying) return;
                    if (isDirectPlayableVideoUrl(finalDirectUrl)) {
                        Log.d(TAG, "[playServer] Fast upgrade to ExoPlayer: " + finalDirectUrl);
                        playWithExoPlayer(finalDirectUrl);
                    }
                });
            });
            return;
        }

        executor.execute(() -> {
            String directUrl = null;
            String embed = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();
            boolean isLatinoTeraOnePhp = embed.contains("latinoyt.com/new/play/one.php");

            if (!isLatinoTeraOnePhp && !isAnimeV1Source()) {
                try { directUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl()); } catch (Exception ignored) {}
            }

            final String finalUrl = directUrl;
            mainHandler.postDelayed(() -> {
                if (currentServerIndex != requestedPosition) return;
                String lowerName = server.getNombre() != null ? server.getNombre().toLowerCase() : "";
                String lowerEmbed = server.getEmbedUrl() != null ? server.getEmbedUrl().toLowerCase() : "";
                boolean isMoonServer = lowerName.contains("moon") || lowerName.contains("descargar") || lowerEmbed.contains("filemoon") || lowerEmbed.contains("moonplayer");
                boolean preferWebViewForThisSource = !isLatinoYTSource();

                if (isDirectPlayableVideoUrl(finalUrl)) {
                    Log.d(TAG, "[playServer] ExoPlayer: " + finalUrl);
                    playWithExoPlayer(finalUrl);
                } else {
                    Log.d(TAG, "[playServer] WebView: " + server.getEmbedUrl());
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
                                        if (isDirectPlayableVideoUrl(fru)) {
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

    private boolean isDirectPlayableVideoUrl(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        String lower = url.trim().toLowerCase();

        if (lower.contains("pixeldrain.com/api/file/")) {
            return true;
        }

        String base = lower;
        int q = base.indexOf('?');
        if (q >= 0) base = base.substring(0, q);
        int h = base.indexOf('#');
        if (h >= 0) base = base.substring(0, h);

        if (base.endsWith(".css") || base.endsWith(".js") || base.endsWith(".json") ||
                base.endsWith(".png") || base.endsWith(".jpg") || base.endsWith(".jpeg") ||
                base.endsWith(".gif") || base.endsWith(".svg") || base.endsWith(".ico") ||
                base.endsWith(".woff") || base.endsWith(".woff2") || base.endsWith(".ttf") ||
                base.endsWith(".otf") || base.endsWith(".vtt") || base.endsWith(".srt")) {
            return false;
        }

        return base.matches(".*\\.(m3u8|mp4|webm|mkv|mpd)$") ||
                lower.contains("master.m3u8") || lower.contains("index.m3u8") || lower.contains("/hls/") || lower.contains("/m3u8/");
    }

    private void playWithWebView(String embedUrl) {
        invalidatePlaybackTiming();
        stopExoStallMonitor();
        if (exoPlayerView != null) exoPlayerView.setVisibility(View.GONE);
        if (exoPlayer != null) {
            try { exoPlayer.stop(); } catch (Exception ignored) {}
            if (exoPlayerView != null) exoPlayerView.setPlayer(null);
            exoPlayer.release();
            exoPlayer = null;
        }
        wasExoPlayerPlaying = false;
        exoTrackSelector = null;
        stopTimeUpdater();
        if (webViewPlayer == null) return;
        webBootstrapGeneration++;
        try { webViewPlayer.onResume(); webViewPlayer.resumeTimers(); } catch (Exception ignored) {}
        webViewPlayer.setInitialScale(0); webViewPlayer.setVisibility(View.VISIBLE);

        try { Uri u = Uri.parse(embedUrl); currentPlaybackHost = u.getHost() == null ? "" : u.getHost().toLowerCase(); } catch (Exception e) { currentPlaybackHost = ""; }

        String serverSpecificJs = "";
        if (embedUrl.contains("filemoon") || embedUrl.contains("moonplayer")) serverSpecificJs = "try{var style=document.createElement('style');style.textContent='body{background:black!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}.jw-controls,.jw-controlbar{opacity:0!important;}';document.head.appendChild(style);setTimeout(function(){document.querySelectorAll('video').forEach(v=>{v.style.width='100%';v.style.height='100%';})},1000);}catch(e){}";
        else if (embedUrl.contains("streamwish") || embedUrl.contains("sfastwish")) serverSpecificJs = "try{var style=document.createElement('style');style.textContent='#player,.player,.video-player{background:black!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}';document.head.appendChild(style);}catch(e){}";
        else if (embedUrl.contains("voe") || embedUrl.contains("jamesbornmain")) serverSpecificJs = "try{var style=document.createElement('style');style.textContent='video{width:100%!important;height:100%!important;object-fit:contain!important;}.spin,.spin *,.spin-hidden,[class*=\"spin\"],img.icon,#jw-loader,#jw-loader *,.guestMode,.guestMode *,.jw-display-icon-container,.jw-display-icon-container *,.jw-display-icon-display,.jw-icon-display,.jw-display,.jw-controls,.jw-controls *,.jw-controlbar,.jw-controlbar *,[class*=\"banner\"],[id*=\"banner\"],.voe-ad,.ad_container,.ad-container,[class*=\"ad-\"],[id*=\"ad-\"],[class*=\"-ad\"],[id*=\"-ad\"],iframe[src*=\"ad\"],iframe[src*=\"pop\"]{display:none!important;visibility:hidden!important;opacity:0!important;pointer-events:none!important;width:0!important;height:0!important;z-index:-9999!important;}';document.head.appendChild(style);document.querySelectorAll('video').forEach(v=>{v.style.width='100%';v.style.height='100%';});window.open=function(){return null;};}catch(e){}";
        else if (embedUrl.contains("mp4upload")) serverSpecificJs = "try{var ad=document.getElementById('overlayads');if(ad)ad.remove();var style=document.createElement('style');style.textContent='#overlayads{display:none!important;pointer-events:none!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}';document.head.appendChild(style);}catch(e){}";

        webViewPlayer.evaluateJavascript("window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};window.open=function(){return null;};", null);
        if (!serverSpecificJs.isEmpty()) webViewPlayer.evaluateJavascript(serverSpecificJs, null);

        java.util.Map<String, String> headers = buildPlaybackHeaders(embedUrl);
        webViewPlayer.loadUrl(prepareEmbedUrlForAutoplay(embedUrl), headers);

        webViewPlayer.postDelayed(() -> { if (!isPlaying) simulateUserTapOnWebViewCenter(true); }, 1200);

        if (embedUrl.contains("byse")) {
            webViewPlayer.postDelayed(() -> { if (!isPlaying) dispatchCenterTap(); }, 600);
            webViewPlayer.postDelayed(() -> { if (!isPlaying) dispatchCenterTap(); }, 1400);
            webViewPlayer.postDelayed(() -> { if (!isPlaying) dispatchCenterTap(); }, 2400);
            webViewPlayer.postDelayed(() -> { if (!isPlaying) dispatchCenterTap(); }, 3500);
        }
        if (embedUrl.contains("uns.bio") || embedUrl.contains("upnshare")) {
            webViewPlayer.postDelayed(() -> { if (!isPlaying && webViewPlayer != null) forceWebAutoplayLoop(webViewPlayer); }, 1500);
            webViewPlayer.postDelayed(() -> { if (!isPlaying && webViewPlayer != null) { forceWebAutoplayLoop(webViewPlayer); dispatchCenterTap(); } }, 2500);
            webViewPlayer.postDelayed(() -> { if (!isPlaying && webViewPlayer != null) { forceWebAutoplayLoop(webViewPlayer); dispatchCenterTap(); } }, 3500);
        }

        boolean isJKNativeEmbed = isJKAnimeDirectUrl(embedUrl);
        if (isJKNativeEmbed) {
            webViewPlayer.postDelayed(() -> { if (!isPlaying) { autoplayGestureSent = false; simulateUserTapOnWebViewCenter(false); if (webViewPlayer != null) forceJKAnimeAutoplay(webViewPlayer); } }, 1500);
            webViewPlayer.postDelayed(() -> { if (!isPlaying) { autoplayGestureSent = false; simulateUserTapOnWebViewCenter(false); if (webViewPlayer != null) forceJKAnimeAutoplay(webViewPlayer); } }, 3000);
        }

        webViewPlayer.postDelayed(() -> webViewPlayer.evaluateJavascript("try{document.querySelectorAll('video').forEach(v=>{v.style.setProperty('width','100%','important');v.style.setProperty('height','100%','important');v.style.setProperty('object-fit','contain','important');v.style.setProperty('transform','none','important');});document.querySelectorAll('.jw-video').forEach(v=>{v.style.setProperty('width','100%','important');v.style.setProperty('height','100%','important');v.style.setProperty('object-fit','contain','important');});}catch(e){}", null), 800);

        startTimeout(); startWebPlaybackProbe(); startProgressAutoSave();
    }

    private void dispatchCenterTap() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        try {
            long downTime = android.os.SystemClock.uptimeMillis();
            float w = webViewPlayer.getWidth();
            float h = webViewPlayer.getHeight();
            if (w <= 0 || h <= 0) {
                android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
                w = dm.widthPixels;
                h = dm.heightPixels * 0.35f;
            }
            float x = w / 2f; float y = h / 2f;
            MotionEvent down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0);
            MotionEvent up = MotionEvent.obtain(downTime, downTime + 60, MotionEvent.ACTION_UP, x, y, 0);
            webViewPlayer.onTouchEvent(down);
            webViewPlayer.onTouchEvent(up);
            down.recycle(); up.recycle();
        } catch (Throwable t) { Log.w(TAG, "dispatchCenterTap failed: " + t.getMessage()); }
    }

    private void simulateUserTapOnWebViewCenter(boolean oneShot) {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        if (isPlaying) return;
        if (oneShot && autoplayGestureSent) return;
        if (oneShot) autoplayGestureSent = true;
        dispatchCenterTap();
        String host = currentPlaybackHost == null ? "" : currentPlaybackHost.toLowerCase();
        if (host.contains("byse") || host.contains("uns.bio") || host.contains("upnshare")) {
            mainHandler.postDelayed(() -> {
                if (!isPlaying && webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                    dispatchCenterTap();
                }
            }, 350);
        }
    }

    private String prepareEmbedUrlForAutoplay(String url) {
        try {
            String lower = url == null ? "" : url.toLowerCase();
            if (lower.contains("latinoyt.com/new/play/one.php")) return url;
            if (lower.contains("uns.bio") || lower.contains("upnshare")) return url;
            boolean moonLike = lower.contains("filemoon") || lower.contains("moonplayer") || lower.contains("f75s");
            boolean isVoe = lower.contains("voe") || lower.contains("jamesbornmain");
            Uri uri = Uri.parse(url);
            Uri.Builder b = uri.buildUpon().appendQueryParameter("autoplay", "1").appendQueryParameter("playsinline", "1").appendQueryParameter("autostart", "1");
            if (!moonLike && !isVoe) b.appendQueryParameter("muted", "1");
            return b.build().toString();
        } catch (Exception e) { return url; }
    }

    private void forceWebAudioUnmuteOnce() {
        if (webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        if (!tryAcquireWebJsSlot()) return;
        String js = "(function(){try{" +
                "var unmuted=false;" +
                "function u(root){if(!root)return;" +
                "try{root.querySelectorAll('video,audio').forEach(function(v){try{v.muted=false;v.defaultMuted=false;v.removeAttribute('muted');v.volume=1.0;if(v.tagName==='AUDIO')v.style.display='none';unmuted=true;}catch(e){}});}catch(e){}" +
                "try{root.querySelectorAll('media-player').forEach(function(mp){try{mp.muted=false;unmuted=true;}catch(e){}});}catch(e){}" +
                "try{root.querySelectorAll('iframe').forEach(function(ifr){try{if(ifr.contentDocument)u(ifr.contentDocument);}catch(e){}});}catch(e){}" +
                "try{root.querySelectorAll('*').forEach(function(el){if(el.shadowRoot)u(el.shadowRoot);});}catch(e){}" +
                "}" +
                "u(document);" +
                "try{if(typeof jwplayer!=='undefined'){" +
                "try{jwplayer().setMute(false);jwplayer().setVolume(100);jwplayer().setControls(false);unmuted=true;}catch(e){}" +
                "try{if(jwplayer.getInstances){jwplayer.getInstances().forEach(function(p){try{p.setMute(false);p.setVolume(100);p.setControls(false);unmuted=true;}catch(e){}});}}catch(e){}" +
                "}}catch(e){}" +
                "try{if(typeof videojs!=='undefined'){var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()){p.muted(false);p.volume(1.0);unmuted=true;}}catch(e){}});}}catch(e){}" +
                "return unmuted?'1':'0';" +
                "}catch(e){return '0';}})();";
        webViewPlayer.evaluateJavascript(js, value -> {
            releaseWebJsSlot();
            if (value != null && value.contains("1")) {
                audioUnlocked = true;
            }
        });
    }

    private boolean isLatinoYTSource() {
        if (animeItem == null) return false;
        String fuente = animeItem.getFuente() != null ? animeItem.getFuente().toLowerCase() : "";
        if ("latinoyt".equals(fuente)) return true;
        String url = animeItem.getDetailUrl();
        return url != null && url.toLowerCase().contains("latinoyt.com");
    }

    private java.util.Map<String, String> buildPlaybackHeaders(String embedUrl) {
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        headers.put("Accept-Language", "es-419,es;q=0.9,en;q=0.8");
        String referer = "https://jkanime.net/"; String origin = "https://jkanime.net";
        try {
            if (animeItem != null && animeItem.getDetailUrl() != null && !animeItem.getDetailUrl().isEmpty()) {
                Uri detailUri = Uri.parse(animeItem.getDetailUrl());
                String host = detailUri.getHost(); String scheme = detailUri.getScheme() == null ? "https" : detailUri.getScheme();
                if (host != null && !host.isEmpty()) { origin = scheme + "://" + host; referer = origin + "/"; }
            }
        } catch (Exception ignored) {}
        if (embedUrl != null) {
            String lower = embedUrl.toLowerCase();
            if (lower.contains("latinoyt.com") || lower.contains("burstcloud")) { referer = "https://latinoyt.com/"; origin = "https://latinoyt.com"; }
            else if (lower.contains("animev1.com")) { referer = "https://animev1.com/"; origin = "https://animev1.com"; }
        }
        headers.put("Referer", referer); headers.put("Origin", origin);
        return headers;
    }

    private void playWithExoPlayer(String videoUrl) {
        invalidatePlaybackTiming();
        cancelTimeout();
        currentExoVideoUrl = videoUrl;
        exoErrorRetryCount = 0;
        isPlaying = false;
        isUserPaused = false;
        pageLoadedSuccessfully = false;
        exoBufferingStartedAtMs = 0L;
        exoLastBufferingAtMs = 0L;
        exoRecentBufferingCount = 0;
        exoLowBitrateFallbackApplied = false;
        exoStabilityLevel = 0;
        exoTrackSelector = null;
        exoStallRecoveryAttempts = 0;
        exoLastRecoveryAtMs = 0L;
        stopExoStallMonitor();
        webViewProgressHandler.removeCallbacksAndMessages(null);
        webViewEndHandler.removeCallbacksAndMessages(null);
        webPlaybackProbeHandler.removeCallbacksAndMessages(null);
        if (webViewPlayer != null) { webViewPlayer.setVisibility(View.GONE); try { webViewPlayer.onPause(); webViewPlayer.pauseTimers(); webViewPlayer.evaluateJavascript("(function(){try{document.querySelectorAll('video,audio').forEach(function(e){e.pause();e.currentTime=0;e.src='';e.load();});}catch(e){}})();", null); } catch (Exception ignored) {} }
        if (exoPlayer != null) {
            if (exoPlayerView != null) exoPlayerView.setPlayer(null);
            exoPlayer.release();
        }

        // Request audio focus to prevent interruptions from other apps
        if (audioOptimizer != null) {
            audioOptimizer.requestAudioFocus();
        }

        // ======== CALIDAD DE VIDEO: Aplicar preferencia de usuario ========
        // Obtener la calidad seleccionada por el usuario
        VideoQualityManager qualityManager = new VideoQualityManager(this);
        VideoQualityManager.Quality selectedQuality = qualityManager.getSelectedQuality();
        VideoQualityManager.Quality finalQuality = qualityManager.getFinalQuality();
        Log.d(TAG, "VIDEO QUALITY: User selected: " + selectedQuality + " | Will use: " + finalQuality);
        
        // Configurar mÃƒÂ¡ximo bitrate segÃƒÂºn calidad seleccionada
        int maxBitrateKbps;
        int maxWidth;
        int maxHeight;
        if (selectedQuality == VideoQualityManager.Quality.QUALITY_AUTO) {
            // AUTO must remain conservative to avoid recurring stalls on unstable mobile links.
            maxBitrateKbps = EXO_AUTO_MAX_BITRATE_KBPS;
            maxWidth = 1280;
            maxHeight = 720;
            Log.d(TAG, "QUALITY LIMIT: Auto estable (max " + EXO_AUTO_MAX_BITRATE_KBPS + " kbps, <=720p)");
        } else {
            switch (finalQuality) {
                case QUALITY_420P:
                    maxBitrateKbps = 1200;
                    maxWidth = 854;
                    maxHeight = 480;
                    Log.d(TAG, "QUALITY LIMIT: 420p (max 1200 kbps)");
                    break;
                case QUALITY_720P:
                    maxBitrateKbps = 2200;
                    maxWidth = 1280;
                    maxHeight = 720;
                    Log.d(TAG, "QUALITY LIMIT: 720p (max 2200 kbps)");
                    break;
                case QUALITY_1080P:
                    maxBitrateKbps = 3500;
                    maxWidth = 1920;
                    maxHeight = 1080;
                    Log.d(TAG, "QUALITY LIMIT: 1080p (max 3500 kbps)");
                    break;
                default:
                    maxBitrateKbps = EXO_AUTO_MAX_BITRATE_KBPS;
                    maxWidth = 1280;
                    maxHeight = 720;
                    Log.d(TAG, "QUALITY LIMIT: fallback auto estable (max " + EXO_AUTO_MAX_BITRATE_KBPS + " kbps)");
                    break;
            }
        }

        // Use optimized buffer settings from BufferOptimizer for better fluidity
        androidx.media3.exoplayer.LoadControl loadControl = BufferOptimizer.createOptimalLoadControl();
        // Optimized track selection for better audio/video sync
        exoTrackSelector = new androidx.media3.exoplayer.trackselection.DefaultTrackSelector(this);
        String preferredLang = languageManager != null ? languageManager.getCurrentLanguage() : "es";
        String preferredCode = PlayerLanguageManager.LANG_SPANISH.equals(preferredLang) ? "es" : "ja";
        exoTrackSelector.setParameters(exoTrackSelector.buildUponParameters()
                .setPreferredAudioLanguage(preferredCode)
                .setPreferredAudioMimeTypes("audio/aac", "audio/mp4")
                .setForceHighestSupportedBitrate(false)  // Adaptive bitrate for stability
                .setForceLowestBitrate(false)
                .setMinVideoBitrate(0)
                .setMaxVideoBitrate(maxBitrateKbps * 1000)
                .setMaxVideoSize(maxWidth, maxHeight));  // Aplicar lÃƒÂ­mite segÃƒÂºn calidad seleccionada (convertir de kbps a bps)

        exoPlayer = new androidx.media3.exoplayer.ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
            .setTrackSelector(exoTrackSelector)
                .setSeekBackIncrementMs(10000)
                .setSeekForwardIncrementMs(10000)
                .build();

        if (audioOptimizer != null) {
            audioOptimizer.optimizeExoPlayerAudio(exoPlayer);
        }

        audioTrackHelper = new AudioTrackHelper(exoPlayer, exoTrackSelector, languageManager);
        audioTrackHelper.configurePreferredLanguage(preferredLang);
        audioTrackHelper.setTrackChangeListener(tracks -> {
            if (tracks != null && !tracks.isEmpty()) {
                Log.d(TAG, "Available audio tracks: " + tracks.size());
            }
        });

        exoPlayer.addListener(new androidx.media3.common.Player.Listener() {
            @Override
            public void onTracksChanged(androidx.media3.common.Tracks tracks) {
                if (audioTrackHelper != null && languageManager != null) {
                    List<AudioLanguage> available = audioTrackHelper.getAvailableAudioTracks();
                    if (!available.isEmpty()) {
                        audioTrackHelper.selectBestAudioTrack(languageManager.getCurrentLanguage());
                    }
                }
            }
        });

        OkHttpClient httpClient = TrustAllOkHttpClient.buildMediaClient(this);
        Map<String, String> exoHeaders = buildExoPlayerHeaders(videoUrl);
        OkHttpDataSource.Factory okHttpDataSourceFactory = new OkHttpDataSource.Factory(httpClient).setDefaultRequestProperties(exoHeaders);

        String lowerUrl = videoUrl == null ? "" : videoUrl.toLowerCase();
        boolean isHls = lowerUrl.contains("m3u8") || lowerUrl.contains("/hls");

        androidx.media3.common.MediaItem mediaItem = new androidx.media3.common.MediaItem.Builder().setUri(Uri.parse(videoUrl)).build();
        androidx.media3.exoplayer.source.MediaSource mediaSource;
        if (isHls) { mediaSource = new HlsMediaSource.Factory(okHttpDataSourceFactory).createMediaSource(mediaItem); Log.d(TAG, "ExoPlayer HLS: " + videoUrl); }
        else { mediaSource = new ProgressiveMediaSource.Factory(okHttpDataSourceFactory).createMediaSource(mediaItem); Log.d(TAG, "ExoPlayer Progressive: " + videoUrl); }

        exoPlayerView.setPlayer(exoPlayer);
        exoPlayerView.setVisibility(View.VISIBLE); exoPlayerView.setUseController(false);
        exoPlayerView.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
        exoPlayerView.setKeepContentOnPlayerReset(true);
        exoPlayerView.setShutterBackgroundColor(android.graphics.Color.BLACK);  // Black background during loading

        setupExoPlayerAutoNext(exoPlayer);
        exoPlayer.setMediaSource(mediaSource); exoPlayer.prepare();
        startTimeout();

        // Only restore position from previous playback in same episode, not from navigation
        long savedMs = getSavedProgressMs();
        long targetPositionMs = Math.max(exoPlayerPosition, savedMs);
        if (targetPositionMs > 500) {  // Only seek if > 500ms to avoid micro-seeking
            Log.d(TAG, "Restoring playback position: " + targetPositionMs + "ms");
            exoPlayer.seekTo(targetPositionMs);
            if (targetPositionMs >= 5000) {
                showResumeFeedback(targetPositionMs);
            }
        }
        exoPlayer.setPlayWhenReady(true);

        if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);

        hidePlayerControlsImmediate(); startTimeUpdater();
        loadingOverlay.setVisibility(View.VISIBLE);
        mainHandler.removeCallbacks(revealPlaybackRunnable);
        mainHandler.postDelayed(revealPlaybackRunnable, PLAYBACK_REVEAL_DELAY_MS);
        serverAdapter.setActive(currentServerIndex);

        String serverName = serverList.get(currentServerIndex).getNombre();
        tvCurrentServer.setText(String.format(getString(R.string.playing_server), serverName));
        tvCurrentServer.setTextColor(getColor(R.color.success)); tvCurrentServer.setVisibility(View.VISIBLE);

        maybeAutoEnterFullscreen();
        if (isFullscreenMode) scheduleFullscreenReapply();
        syncPlayPauseIconFromCurrentPlayer();
        mainHandler.postDelayed(this::syncPlayPauseIconFromCurrentPlayer, getPlayPauseSyncDelayMs());
        startProgressAutoSave();
    }

    private void showResumeFeedback(long positionMs) {
        if (isFinishing() || isDestroyed()) return;
        mainHandler.post(() -> {
            try {
                String formatted = ContinueWatchingManager.formatTime(positionMs);
                Toast.makeText(this, "▶ Reanudando en " + formatted, Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
        });
    }

    private Map<String, String> buildExoPlayerHeaders(String videoUrl) {
        Map<String, String> headers = new HashMap<>();
        headers.put("User-Agent", USER_AGENT);
        headers.put("Accept", "*/*");
        headers.put("Accept-Language", "es-419,es;q=0.9,en;q=0.8");
        headers.put("Connection", "keep-alive");
        String referer = "https://jkanime.net/"; String origin = "https://jkanime.net";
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
        } catch (Exception ignored) {}
        try {
            if (videoUrl != null) {
                String lower = videoUrl.toLowerCase();
                if (lower.contains("latinoyt.com") || lower.contains("burstcloud")) { referer = "https://latinoyt.com/"; origin = "https://latinoyt.com"; }
                else if (lower.contains("animev1.com")) { referer = "https://animev1.com/"; origin = "https://animev1.com"; }
                else if (lower.contains("animeav1.com") || lower.contains("zilla-networks") || lower.contains("player.zilla")) {
                    referer = "https://animeav1.com/";
                    origin = "https://animeav1.com";
                }
                else if (lower.contains("pixeldrain.com")) { referer = "https://pixeldrain.com/"; origin = "https://pixeldrain.com"; }
                else if (lower.contains("mp4upload")) { referer = "https://www.mp4upload.com/"; origin = "https://www.mp4upload.com"; }
                else if (lower.contains("filemoon") || lower.contains("f75s.com")) { referer = "https://filemoon.sx/"; origin = "https://filemoon.sx"; }
                else if (lower.contains("streamwish") || lower.contains("sfastwish")) { referer = "https://streamwish.com/"; origin = "https://streamwish.com"; }
                else if (lower.contains("voe.")) { referer = "https://voe.sx/"; origin = "https://voe.sx"; }
                else if (lower.contains("jkdesu") || lower.contains("jkmagi") || lower.contains("jkplayer")) { referer = "https://jkanime.net/"; origin = "https://jkanime.net"; }
            }
        } catch (Exception ignored) {}
        headers.put("Referer", referer); headers.put("Origin", origin);

        try {
            if (videoUrl != null) {
                String cookie = android.webkit.CookieManager.getInstance().getCookie(videoUrl);
                if (cookie != null && !cookie.trim().isEmpty()) {
                    headers.put("Cookie", cookie);
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "No se pudo adjuntar cookie para ExoPlayer: " + e.getMessage());
        }
        return headers;
    }

    private void maybeAutoEnterFullscreen() {
        if (!autoEnterFullscreenPending) return;
        autoEnterFullscreenPending = false;
        if (isFullscreenMode || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            isFullscreenMode = true; applyFullscreenLayout(); applyWebViewFullscreenStyles(true); triggerWebVideoFullscreenIfPossible(); updateFullscreenButtonIcon(); return;
        }
        mainHandler.post(() -> { if (isFinishing() || isDestroyed()) return; toggleFullscreen(); });
    }

    private void tryNextServer() {
        serverRetryCount++;
        webPlaybackProbeHandler.removeCallbacksAndMessages(null);
        int next = resolveNextServerIndex();
        if (next >= 0) playServer(next);
        else {
            if (isCurrentEpisodeAv1Playback() && !runtimeFallbackAttempted) {
                attemptRuntimeFallbackToJk();
                return;
            }
            tvLoadingStatus.setText(R.string.all_servers_failed); tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(getColor(R.color.error)); loadingOverlay.setVisibility(View.VISIBLE); progressPlayer.setVisibility(View.GONE);
            Toast.makeText(this, R.string.all_servers_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void attemptRuntimeFallbackToJk() {
        if (runtimeFallbackAttempted) return;
        runtimeFallbackAttempted = true;

        final long resumeMs = (exoPlayer != null && exoPlayerPosition > 0)
                ? exoPlayerPosition : (long)(lastKnownWebCurrentTimeSec * 1000f);
        final String currentEpUrl = animeItem != null ? animeItem.getDetailUrl() : "";

        Log.i(TAG, "Todos los servidores de AnimeAV1 fallaron. Iniciando conmutacion en tiempo real a JKAnime...");
        tvLoadingStatus.setText("Servidores principales agotados. Conectando con servidor de respaldo...");
        tvCurrentServer.setText("Conectando respaldo (JKAnime)...");
        tvCurrentServer.setTextColor(getColor(R.color.white));
        loadingOverlay.setVisibility(View.VISIBLE);
        progressPlayer.setVisibility(View.VISIBLE);
        Toast.makeText(this, "Conectando con respaldo (JKAnime)...", Toast.LENGTH_SHORT).show();

        executor.execute(() -> {
            try {
                String jkEpisodeUrl = resolveJkEpisodeUrlForAv1Episode(currentEpUrl);
                if (jkEpisodeUrl == null || jkEpisodeUrl.isEmpty()) {
                    throw new Exception("No se pudo resolver el episodio en JKAnime");
                }

                JKAnimeScraper.EpisodeData jkData = JKAnimeScraper.getEpisodeData(jkEpisodeUrl);
                if (jkData == null || jkData.servers == null || jkData.servers.isEmpty()) {
                    throw new Exception("JKAnime no tiene servidores para este episodio");
                }

                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Log.i(TAG, "Respaldo JKAnime listo con " + jkData.servers.size() + " servidores. Reanudando en " + resumeMs + "ms");
                    currentEpisodeUsesAv1Data = false;
                    attemptedAutoServerIndexes.clear();
                    serverRetryCount = 0;
                    serverList.clear();
                    serverList.addAll(sortServersByPriority(jkData.servers));
                    serverAdapter.notifyDataSetChanged();
                    tvServersLabel.setText("Servidores de respaldo (" + serverList.size() + ")");

                    if (resumeMs > 0) {
                        exoPlayerPosition = resumeMs;
                        lastKnownWebCurrentTimeSec = (float)(resumeMs / 1000.0);
                    }

                    if (!serverList.isEmpty()) {
                        currentServerIndex = 0;
                        playServer(0);
                    } else {
                        tvLoadingStatus.setText(R.string.all_servers_failed);
                        tvCurrentServer.setText(R.string.all_servers_failed);
                        tvCurrentServer.setTextColor(getColor(R.color.error));
                        progressPlayer.setVisibility(View.GONE);
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "Fallo al conectar con servidor de respaldo JKAnime: " + e.getMessage());
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    tvLoadingStatus.setText(R.string.all_servers_failed);
                    tvCurrentServer.setText(R.string.all_servers_failed);
                    tvCurrentServer.setTextColor(getColor(R.color.error));
                    loadingOverlay.setVisibility(View.VISIBLE);
                    progressPlayer.setVisibility(View.GONE);
                    Toast.makeText(this, R.string.all_servers_failed, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void startTimeout() {
        cancelTimeout();
        final boolean latinoSource = isLatinoYTSource();
        long baseTimeout = latinoSource ? 5000L : 18000L;
        String tempServerName = "";
        try {
            if (currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
                tempServerName = serverList.get(currentServerIndex).getNombre().toLowerCase();
                if (tempServerName.contains("filemoon") || tempServerName.contains("streamwish") || tempServerName.contains("voe") || tempServerName.contains("moon")) baseTimeout = latinoSource ? 5000L : 25000L;
                if (!latinoSource && (tempServerName.contains("moon") || tempServerName.contains("descargar"))) baseTimeout = Math.max(baseTimeout, 45000L);
                if (tempServerName.contains("desu") || tempServerName.contains("magi") || tempServerName.contains("jklatino") || tempServerName.contains("jkanime player") || tempServerName.contains("jkplayer")) baseTimeout = Math.max(baseTimeout, 30000L);
                if (tempServerName.contains("hls")) baseTimeout = Math.max(baseTimeout, 35000L);
                if (tempServerName.contains("mp4upload")) baseTimeout = Math.max(baseTimeout, 32000L);
            }
        } catch (Exception e) { Log.e(TAG, "Error determining timeout: " + e.getMessage()); }

        long timeoutCap = latinoSource ? 5500L : 65000L;
        long timeoutIncrement = latinoSource ? 500L : 4000L;
        long adaptiveTimeout = Math.min(timeoutCap, baseTimeout + (serverRetryCount * timeoutIncrement));
        final String serverName = tempServerName; final long finalAdaptiveTimeout = adaptiveTimeout;
        Log.d(TAG, "Timeout: " + finalAdaptiveTimeout + "ms retry#" + serverRetryCount + " server:" + serverName);
        timeoutRunnable = () -> {
            if (!isPlaying && !isUserPaused && !pageLoadedSuccessfully) {
                Log.w(TAG, "Timeout: " + serverName);
                if (exoPlayer != null && isCurrentEpisodeAv1Playback()) {
                    Log.w(TAG, "ExoPlayer timeout on AV1, falling back to WebView for: " + serverName);
                    fallbackToWebView();
                    return;
                }
                onServerLoadFailed();
            }
        };
        timeoutHandler.postDelayed(timeoutRunnable, adaptiveTimeout);
    }

    public void cancelTimeout() { if (timeoutRunnable != null) { timeoutHandler.removeCallbacks(timeoutRunnable); timeoutRunnable = null; } }

    @Override public void onServerClick(Server server, int position) {
        cancelTimeout(); serverAdapter.setSelected(position); exoPlayerPosition = 0; wasExoPlayerPlaying = false;
        isUserPaused = false; exoErrorRetryCount = 0;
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
            applyFullscreenLayout(); applyWebViewFullscreenStyles(true); triggerWebVideoFullscreenIfPossible();
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) { webViewPlayer.postDelayed(this::forceWebAudioUnmuteOnce, 450); webViewPlayer.postDelayed(this::forceWebAudioUnmuteOnce, 1200); }
            updateFullscreenButtonIcon();
        } else {
            isFullscreenMode = false;
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            toolbar.setVisibility(View.VISIBLE); scrollContent.setVisibility(View.VISIBLE);
            playerContainer.getLayoutParams().height = dpToPx(220); playerContainer.requestLayout();
            applyWebViewFullscreenStyles(false);
            if (btnPlayerBack != null && controlsVisible) btnPlayerBack.setVisibility(View.VISIBLE);
            updateFullscreenButtonIcon();
        }
    }

    private void updateFullscreenButtonIcon() {
        if (btnFullscreen == null) return;
        btnFullscreen.setImageResource(isFullscreenMode ? R.drawable.ic_close_fullscreen : R.drawable.ic_full);
    }

    private void triggerWebVideoFullscreenIfPossible() {
        if (!isFullscreenMode || webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        applyWebViewFullscreenStyles(true);
    }

    private void applyWebViewFullscreenStyles(boolean fullscreen) {
        if (webViewPlayer == null) return;
        if (fullscreen) {
            if (!isFullscreenMode || webViewPlayer.getVisibility() != View.VISIBLE) return;
            if (!isProblematicWebFullscreenServer()) return;
            if (lastAppliedWebFullscreenState) return;
        } else if (!lastAppliedWebFullscreenState) {
            return;
        }

        if (!tryAcquireWebJsSlot()) return;

        String js;
        if (fullscreen) {
            js = "(function(){try{var st=document.getElementById('__app_fs_style');if(!st){st=document.createElement('style');st.id='__app_fs_style';document.head.appendChild(st);}st.textContent='html,body{margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;}#root{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;z-index:2147483647!important;background:#000!important;}#content,.wrapper,.postbody,.megavid,.video-content,#embed_holder,.player-embed,#pembed{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;margin:0!important;padding:0!important;background:#000!important;z-index:2147483647!important;}#pembed iframe,#embed_holder iframe,iframe,video{width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;object-fit:contain!important;background:#000!important;}.th,#main-menu,#sidebar,#footer,.entry-content,.bixbox,.item.meta,.ts-breadcrumb,.naveps,.video-nav,.sosmed{display:none!important;}';}catch(e){}})();";
        } else {
            js = "(function(){try{var st=document.getElementById('__app_fs_style');if(st&&st.parentNode){st.parentNode.removeChild(st);}document.documentElement.style.removeProperty('overflow');document.body.style.removeProperty('overflow');}catch(e){}})();";
        }
        final boolean finalFullscreen = fullscreen;
        webViewPlayer.evaluateJavascript(js, value -> {
            lastAppliedWebFullscreenState = finalFullscreen;
            releaseWebJsSlot();
        });
    }

    private void applyFullscreenLayout() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        toolbar.setVisibility(View.GONE); scrollContent.setVisibility(View.GONE);
        ViewGroup.LayoutParams lp = playerContainer.getLayoutParams();
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT; lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        playerContainer.setLayoutParams(lp); playerContainer.requestLayout();
        if (btnPlayerBack != null && controlsVisible) btnPlayerBack.setVisibility(View.VISIBLE);
    }

    private void scheduleFullscreenReapply() {
        if (!isFullscreenMode) return;
        long now = System.currentTimeMillis();
        if ((now - lastFullscreenReapplyScheduledAtMs) < getFullscreenReapplyDebounceMs()) return;
        lastFullscreenReapplyScheduledAtMs = now;
        Runnable pass = () -> {
            if (!isFullscreenMode || isFinishing() || isDestroyed()) return;
            applyFullscreenLayout(); forcePlayerSurfacesToFullscreen();
            if (exoPlayerView != null && exoPlayerView.getVisibility() == View.VISIBLE) { exoPlayerView.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT); exoPlayerView.requestLayout(); }
            if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) { applyWebViewFullscreenStyles(true); triggerWebVideoFullscreenIfPossible(); if (isCurrentServerAlphaLike()) applyAlphaFullscreenHack(); }
        };
        mainHandler.post(pass);
    }

    private void forcePlayerSurfacesToFullscreen() {
        if (playerContainer == null) return;
        if (webViewPlayer != null) { ViewGroup.LayoutParams wlp = webViewPlayer.getLayoutParams(); if (wlp != null) { wlp.width = ViewGroup.LayoutParams.MATCH_PARENT; wlp.height = ViewGroup.LayoutParams.MATCH_PARENT; webViewPlayer.setLayoutParams(wlp); } webViewPlayer.requestLayout(); }
        if (exoPlayerView != null) { ViewGroup.LayoutParams elp = exoPlayerView.getLayoutParams(); if (elp != null) { elp.width = ViewGroup.LayoutParams.MATCH_PARENT; elp.height = ViewGroup.LayoutParams.MATCH_PARENT; exoPlayerView.setLayoutParams(elp); } exoPlayerView.requestLayout(); }
    }

    private boolean isCurrentServerAlphaLike() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return false;
        try {
            Server s = serverList.get(currentServerIndex);
            String name = s.getNombre() == null ? "" : s.getNombre().toLowerCase();
            String url = s.getEmbedUrl() == null ? "" : s.getEmbedUrl().toLowerCase();
            return name.contains("alpha") || url.contains("latinoyt.com/new/play/") || url.contains("burstcloud");
        } catch (Exception ignored) { return false; }
    }

    private void applyAlphaFullscreenHack() {
        if (!isFullscreenMode || webViewPlayer == null || webViewPlayer.getVisibility() != View.VISIBLE) return;
        if (!isCurrentServerAlphaLike()) return;
        if (!tryAcquireWebJsSlot()) return;
        String js = "(function(){try{var css='html,body,#root,#content,#pembed,#embed_holder,.player-embed,.video-content,.wrapper{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;}#pembed iframe,#embed_holder iframe,iframe,video{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;transform:none!important;object-fit:contain!important;background:#000!important;}';var st=document.getElementById('__alpha_fs_fix');if(!st){st=document.createElement('style');st.id='__alpha_fs_fix';document.head.appendChild(st);}st.textContent=css;var v=document.querySelector('video');if(v){try{v.style.setProperty('width','100vw','important');v.style.setProperty('height','100vh','important');v.style.setProperty('max-width','100vw','important');v.style.setProperty('max-height','100vh','important');}catch(e){}}var ifr=document.querySelector('#pembed iframe,#embed_holder iframe,iframe');if(ifr){try{ifr.style.setProperty('width','100vw','important');ifr.style.setProperty('height','100vh','important');ifr.style.setProperty('max-width','100vw','important');ifr.style.setProperty('max-height','100vh','important');}catch(e){}}}catch(e){}})();";
        webViewPlayer.evaluateJavascript(js, value -> releaseWebJsSlot());
    }

    private int dpToPx(int dp) { return (int)(dp * getResources().getDisplayMetrics().density); }

    private String getProgressMsKey() { String ei = getNormalizedEpisodeIdentity(); if (ei == null) return null; return PREF_KEY_PROGRESS_MS_PREFIX + ei; }
    private String getProgressMsKey(String detailUrl) { String ei = getNormalizedEpisodeIdentity(detailUrl); if (ei == null) return null; return PREF_KEY_PROGRESS_MS_PREFIX + ei; }
    private String getProgressSecKey() { String ei = getNormalizedEpisodeIdentity(); if (ei == null) return null; return PREF_KEY_PROGRESS_SEC_PREFIX + ei; }
    private String getProgressSecKey(String detailUrl) { String ei = getNormalizedEpisodeIdentity(detailUrl); if (ei == null) return null; return PREF_KEY_PROGRESS_SEC_PREFIX + ei; }

    private String getNormalizedEpisodeIdentity() { if (animeItem == null || animeItem.getDetailUrl() == null) return null; return getNormalizedEpisodeIdentity(animeItem.getDetailUrl()); }
    private String getNormalizedEpisodeIdentity(String detailUrl) {
        if (detailUrl == null) return null;
        String clean = detailUrl.trim();
        int qIndex = clean.indexOf('?'); if (qIndex >= 0) clean = clean.substring(0, qIndex);
        int hIndex = clean.indexOf('#'); if (hIndex >= 0) clean = clean.substring(0, hIndex);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        return clean;
    }

    private String getAnimeBaseUrl(String url) {
        return WatchedManager.getAnimeBaseUrl(url);
    }

    private void saveCurrentProgressSnapshot() {
        if (animeItem == null) return;
        final String episodeUrl = animeItem.getDetailUrl();
        if (exoPlayer != null) { try { long current = exoPlayer.getCurrentPosition(); if (current > 0) saveProgressMsForUrl(current, episodeUrl); } catch (Exception ignored) {} }
        else if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            if (lastKnownWebCurrentTimeSec > 0f) saveProgressMsForUrl((long)(lastKnownWebCurrentTimeSec * 1000f), episodeUrl);
            saveWebViewProgress(episodeUrl);
        }
        // Guardar también en LocalPersistenceManager unificado y forzar encolado para sync cloud en eventos de snapshot (pausa/cierre/cambio)
        saveProgressToLocalPersistence(episodeUrl, true);
    }

    private void saveProgressToLocalPersistence(String episodeUrl) {
        saveProgressToLocalPersistence(episodeUrl, false);
    }

    private void saveProgressToLocalPersistence(String episodeUrl, boolean forceCloudSync) {
        if (!managersInitialized || animeItem == null || episodeUrl == null) return;
        try {
            long progressMs = getSavedProgressMsForUrl(episodeUrl);
            if (progressMs > 0) {
                String cleanEpisodeUrl = WatchedManager.cleanUrl(episodeUrl);
                String animeBaseUrl = getAnimeBaseUrl(cleanEpisodeUrl);
                String canonicalId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(
                        animeItem != null ? animeItem.getTitulo() : null, cleanEpisodeUrl);
                String animeId = !canonicalId.isEmpty() ? canonicalId
                        : LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);
                boolean legacyWatched = WatchedManager.isWatched(this, cleanEpisodeUrl);

                WatchHistoryEntity historyEntity = new WatchHistoryEntity(
                        animeId,
                        animeItem.getTitulo(),
                        animeItem.getImagenUrl(),
                        animeBaseUrl,
                        animeItem.getFuente()
                );
                historyEntity.setProgressMs(progressMs);
                historyEntity.setEpisodeNumber(currentEpisodeNumber);
                historyEntity.setLastEpisodeUrl(cleanEpisodeUrl);
                historyEntity.setLastEpisodeNumber(currentEpisodeNumber);
                historyEntity.setWatchedAt(System.currentTimeMillis());
                // También guardar ContinueWatching para que llegue a Firestore
                com.example.anime.data.local.entity.ContinueWatchingEntity cwEntity =
                        new com.example.anime.data.local.entity.ContinueWatchingEntity(
                                animeId,
                                animeItem.getTitulo(),
                                animeItem.getImagenUrl(),
                                cleanEpisodeUrl,
                                animeItem.getFuente()
                        );
                cwEntity.setEpisodeUrl(cleanEpisodeUrl);
                cwEntity.setEpisodeNumber(currentEpisodeNumber);
                cwEntity.setProgressMs(progressMs);
                cwEntity.setLastWatchedAt(System.currentTimeMillis());
                long durationMs = getVideoDurationMs();
                if (durationMs <= 0L) {
                    durationMs = ContinueWatchingManager.getSavedDurationMs(this, cleanEpisodeUrl);
                }
                if (durationMs > 0L) {
                    historyEntity.setDurationMs(durationMs);
                    cwEntity.setDurationMs(durationMs);
                    cwEntity.setProgressPercent((int) Math.min(100L, (progressMs * 100L) / durationMs));
                    ContinueWatchingManager.saveDurationMs(this, cleanEpisodeUrl, durationMs);
                }
                // Si el episodio tiene flag de nuevo, preservarlo para que llegue a cloud
                if (animeItem.isNewEpisode()) {
                    cwEntity.setHasNewEpisode(true);
                }
                // Player snapshots run on UI; Room work remains ordered on the
                // persistence executor so stale snapshots cannot overtake newer ones.
                localPersistenceManager.executeAsync(() -> {
                    boolean alreadyWatched = legacyWatched
                            || localPersistenceManager.isEpisodeWatched(cleanEpisodeUrl);
                    localPersistenceManager.saveProgress(historyEntity, forceCloudSync);
                    if (alreadyWatched) {
                        localPersistenceManager.removeContinueWatching(animeId);
                    } else {
                        localPersistenceManager.saveContinueWatching(cwEntity, forceCloudSync);
                    }
                    syncCloudPlaybackProgress(forceCloudSync);
                });

                Log.d(TAG, "Progress snapshot queued for Room: " + cleanEpisodeUrl + " ms=" + progressMs + " forceCloud=" + forceCloudSync);
            }
        } catch (Exception e) {
            Log.w(TAG, "Error saving progress to LocalPersistenceManager: " + e.getMessage());
        }
    }

    private void startProgressAutoSave() { 
        final long autoSaveIntervalMs = getProgressAutosaveIntervalMs();
        progressSaveHandler.removeCallbacks(progressSaver); 
        progressSaver = new Runnable() {
            @Override
            public void run() {
                // Solo guardar si hay reproducción real, no en pausa
                if (isPlaying) {
                    if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
                        long currentMs = (long) (lastKnownWebCurrentTimeSec * 1000f);
                        if (shouldPersistProgress(currentMs)) {
                            saveProgressMsForUrl(currentMs, animeItem != null ? animeItem.getDetailUrl() : null);
                            saveProgressToLocalPersistence(animeItem != null ? animeItem.getDetailUrl() : null);
                        } else if (!webJsEvalInFlight && (System.currentTimeMillis() - lastWebPlaybackProgressAt) >= WEB_PROGRESS_SAVE_MIN_INTERVAL_MS) {
                            saveWebViewProgress(animeItem != null ? animeItem.getDetailUrl() : null);
                        }
                    } else if (exoPlayer != null) {
                        long pos = exoPlayer.getCurrentPosition();
                        if (shouldPersistProgress(pos)) {
                            saveProgressMs(pos);
                            saveProgressToLocalPersistence(animeItem != null ? animeItem.getDetailUrl() : null);
                        }
                    }
                    
                    // --- NUEVO: Validar progreso para Episodio Anterior (5%) ---
                    long dur = exoPlayer != null ? exoPlayer.getDuration() : (long)(lastKnownWebDurationSec * 1000f);
                    long cur = exoPlayer != null ? exoPlayer.getCurrentPosition() : (long)(lastKnownWebCurrentTimeSec * 1000f);
                    if (dur > 0 && cur > 0) {
                        float pct = (float) cur / dur;
                        if (pct >= 0.05f) {
                            checkAndMarkPendingWatchedEpisode();
                        }
                    }
                    // -------------------------------------------------------------
                }
                progressSaveHandler.postDelayed(this, autoSaveIntervalMs);
            }
        };
        progressSaveHandler.postDelayed(progressSaver, autoSaveIntervalMs); 
    }

    private String getSuccessfulServerUrlKey() {
        if (animeItem == null || animeItem.getDetailUrl() == null) return null;
        String cleanUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
        return PREF_KEY_SUCCESS_SERVER_URL_PREFIX + (!cleanUrl.isEmpty() ? cleanUrl : animeItem.getDetailUrl());
    }

    private String getSuccessfulServerNameKey() {
        if (animeItem == null || animeItem.getDetailUrl() == null) return null;
        String cleanUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
        return PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + (!cleanUrl.isEmpty() ? cleanUrl : animeItem.getDetailUrl());
    }

    private String normalizeServerUrl(String url) {
        if (url == null) return "";
        String clean = url.trim().toLowerCase();
        int q = clean.indexOf('?'); if (q >= 0) clean = clean.substring(0, q);
        int h = clean.indexOf('#'); if (h >= 0) clean = clean.substring(0, h);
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
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(urlKey, embedUrl)
                .putString(nameKey, name)
                .apply();
        Log.d(TAG, "saveSuccessfulServerPreference: Servidor exitoso guardado para episodio [" + animeItem.getDetailUrl() + "] -> pos=" + currentServerIndex + ", nombre=" + name + ", embedUrl=" + embedUrl);
    }

    private void clearSuccessfulServerPreference() {
        if (animeItem == null) return;
        String urlKey = getSuccessfulServerUrlKey();
        String nameKey = getSuccessfulServerNameKey();
        android.content.SharedPreferences.Editor editor = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit();
        if (urlKey != null) editor.remove(urlKey);
        if (nameKey != null) editor.remove(nameKey);
        if (animeItem.getDetailUrl() != null) {
            editor.remove(PREF_KEY_SUCCESS_SERVER_URL_PREFIX + animeItem.getDetailUrl());
            editor.remove(PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + animeItem.getDetailUrl());
        }
        editor.apply();
        Log.d(TAG, "clearSuccessfulServerPreference: Servidor exitoso limpiado para episodio [" + animeItem.getDetailUrl() + "]");
    }

    private int getSavedSuccessfulServerIndex() {
        if (animeItem == null || serverList.isEmpty()) return -1;
        String urlKey = getSuccessfulServerUrlKey();
        String nameKey = getSuccessfulServerNameKey();
        if (urlKey == null || nameKey == null) return -1;
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String savedUrl = prefs.getString(urlKey, "");
        String savedName = prefs.getString(nameKey, "");
        if (savedUrl.isEmpty() && (savedName == null || savedName.trim().isEmpty()) && animeItem.getDetailUrl() != null) {
            savedUrl = prefs.getString(PREF_KEY_SUCCESS_SERVER_URL_PREFIX + animeItem.getDetailUrl(), "");
            savedName = prefs.getString(PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + animeItem.getDetailUrl(), "");
        }
        if (savedUrl.isEmpty() && (savedName == null || savedName.trim().isEmpty())) {
            return -1;
        }

        // 1. Comparación por URL normalizada
        String normalizedSavedUrl = normalizeServerUrl(savedUrl);
        if (!normalizedSavedUrl.isEmpty()) {
            for (int i = 0; i < serverList.size(); i++) {
                String embed = serverList.get(i).getEmbedUrl();
                if (normalizedSavedUrl.equals(normalizeServerUrl(embed))) return i;
            }
        }

        // 2. Comparación por nombre exacto
        if (savedName != null && !savedName.trim().isEmpty()) {
            for (int i = 0; i < serverList.size(); i++) {
                String name = serverList.get(i).getNombre();
                if (name != null && name.equalsIgnoreCase(savedName)) return i;
            }

            // 3. Comparación por nombre base (ej. "Mp4Upload" en "Mp4Upload (Japones Subtitulado)")
            String baseSavedName = savedName.split("\\(")[0].trim().toLowerCase();
            if (!baseSavedName.isEmpty()) {
                for (int i = 0; i < serverList.size(); i++) {
                    String name = serverList.get(i).getNombre();
                    if (name != null) {
                        String baseName = name.split("\\(")[0].trim().toLowerCase();
                        if (baseSavedName.equals(baseName)) return i;
                    }
                }
            }
        }
        return -1;
    }

    private void saveProgressMs(long progressMs) { saveProgressMsForUrl(progressMs, animeItem != null ? animeItem.getDetailUrl() : null); }

    private void saveProgressMsForUrl(long progressMs, String detailUrl) {
        if (progressMs < 0) return;
        // Ã¢â€â‚¬Ã¢â€â‚¬ Limpiar URL antes de usar como clave Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬
        String cleanDetailUrl = WatchedManager.cleanUrl(detailUrl != null ? detailUrl : "");
        if (cleanDetailUrl.isEmpty()) return;

        String msKey  = getProgressMsKey(cleanDetailUrl);
        String secKey = getProgressSecKey(cleanDetailUrl);
        if (msKey == null || secKey == null) return;
        long previousMs = getSavedProgressMsForUrl(cleanDetailUrl);
        if (previousMs <= 0L && progressMs < ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS) {
            return;
        }
        if (previousMs > 0L && progressMs == previousMs) {
            lastSavedPlaybackPositionMs = progressMs;
            return;
        }

        float seconds = progressMs / 1000f;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putLong(msKey, progressMs)
                .putFloat(secKey, seconds)
                .putFloat(cleanDetailUrl, seconds)  // clave legacy por URL directa
                .apply();
        lastSavedPlaybackPositionMs = progressMs;
        if (shouldBridgeContinueWatchingToHistory(cleanDetailUrl, progressMs)) {
            HomeFragment.saveToHistory(this, animeItem);
        }
        syncCloudPlaybackProgress(false);
    }

    private boolean shouldBridgeContinueWatchingToHistory(String cleanDetailUrl, long progressMs) {
        if (animeItem == null || cleanDetailUrl == null || cleanDetailUrl.isEmpty()) return false;
        String currentEpisodeUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
        if (!cleanDetailUrl.equals(currentEpisodeUrl)) return false;
        if (progressMs < ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS) return false;

        long now = System.currentTimeMillis();
        boolean sameEpisode = cleanDetailUrl.equals(lastContinueHistoryBridgeUrl);
        long progressDeltaMs = sameEpisode && lastContinueHistoryBridgeProgressMs >= 0L
                ? Math.abs(progressMs - lastContinueHistoryBridgeProgressMs)
                : Long.MAX_VALUE;

        boolean shouldPersist = !sameEpisode
                || lastContinueHistoryBridgeAtMs <= 0L
                || progressDeltaMs >= CONTINUE_HISTORY_BRIDGE_MIN_PROGRESS_DELTA_MS
                || (now - lastContinueHistoryBridgeAtMs) >= CONTINUE_HISTORY_BRIDGE_MIN_INTERVAL_MS;

        if (shouldPersist) {
            lastContinueHistoryBridgeUrl = cleanDetailUrl;
            lastContinueHistoryBridgeProgressMs = progressMs;
            lastContinueHistoryBridgeAtMs = now;
            return true;
        }
        return false;
    }

    private void clearProgressForUrl(String detailUrl) {
        if (detailUrl == null || detailUrl.trim().isEmpty()) return;
        String cleanUrl = WatchedManager.cleanUrl(detailUrl);
        String msKey = getProgressMsKey(!cleanUrl.isEmpty() ? cleanUrl : detailUrl);
        String secKey = getProgressSecKey(!cleanUrl.isEmpty() ? cleanUrl : detailUrl);
        if (msKey == null || secKey == null) return;
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().remove(msKey).remove(secKey).remove(detailUrl)
                .remove(PREF_KEY_SUCCESS_SERVER_URL_PREFIX + detailUrl)
                .remove(PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + detailUrl)
                .remove(PREF_KEY_SUCCESS_SERVER_URL_PREFIX + cleanUrl)
                .remove(PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + cleanUrl)
                .apply();
        syncCloudPlaybackProgress(true);
        Log.d(TAG, "Progress cleared for: " + detailUrl);
    }

    private long getSavedProgressMs() {
        if (animeItem == null || animeItem.getDetailUrl() == null) return 0L;
        return getSavedProgressMsForUrl(animeItem.getDetailUrl());
    }

    private long getSavedProgressMsForUrl(String episodeUrl) {
        if (episodeUrl == null) return 0L;
        // Limpiar URL antes de buscar la clave
        String detailUrl = WatchedManager.cleanUrl(episodeUrl);
        if (detailUrl.isEmpty()) return 0L;

        if (replayFromStartRequested && animeItem != null) {
            String currentEpisodeUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
            if (!currentEpisodeUrl.isEmpty() && currentEpisodeUrl.equals(detailUrl)) {
                return 0L;
            }
        }

        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String msKey = getProgressMsKey(detailUrl);
        if (msKey != null) { long ms = prefs.getLong(msKey, 0L); if (ms > 0) return ms; }

        // Legacy fallback
        long legacyMs = prefs.getLong(PREF_KEY_PROGRESS_MS_PREFIX + detailUrl, 0L);
        if (legacyMs > 0) return legacyMs;

        String secKey = getProgressSecKey(detailUrl);
        float seconds = secKey != null ? prefs.getFloat(secKey, 0f) : 0f;
        if (seconds <= 0f) seconds = prefs.getFloat(PREF_KEY_PROGRESS_SEC_PREFIX + detailUrl, 0f);
        if (seconds <= 0f) seconds = prefs.getFloat(detailUrl, 0f);
        if (seconds > 0f) return (long)(seconds * 1000f);

        // Fallback al animeItem si viene con progreso (ej. de ContinueWatching de cloud)
        if (animeItem != null && animeItem.getProgressMs() > 0L) {
            String currentEp = WatchedManager.cleanUrl(animeItem.getDetailUrl());
            if (currentEp.equals(detailUrl)) {
                return animeItem.getProgressMs();
            }
        }

        // Fallback a LocalPersistenceManager (Room/Memoria sincronizado con la nube)
        try {
            if (localPersistenceManager != null) {
                long roomMs = localPersistenceManager.getEpisodeProgressMs(detailUrl);
                if (roomMs > 0L) {
                    if (msKey != null) prefs.edit().putLong(msKey, roomMs).apply();
                    return roomMs;
                }
            }
        } catch (Exception ignored) {}

        return 0L;
    }

    private void persistProgressAndFinish() {
        if (exoPlayer != null) {
            try {
                exoPlayerPosition = exoPlayer.getCurrentPosition();
                long durationMs = exoPlayer.getDuration();
                // Umbral a 100s como fallback; el marcado en tiempo real es el trigger principal
                if (!episodeMarkedWatched && durationMs > 0
                        && durationMs != androidx.media3.common.C.TIME_UNSET
                        && (durationMs - exoPlayerPosition) <= 100_000L) {
                    markCurrentEpisodeWatched();
                }
                saveProgressMs(exoPlayerPosition);
            } catch (Exception ignored) {}
            syncCloudPlaybackProgress(true);
        }
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE && !isDestroyed() && !isFinishing()) {
            final String episodeUrl = animeItem != null ? animeItem.getDetailUrl() : null;
            webViewPlayer.evaluateJavascript("(function(){try{var v=document.querySelector('video');if(!v)return '0,0,0';var c=isFinite(v.currentTime)?Math.floor(v.currentTime*1000):0;var d=isFinite(v.duration)?Math.floor(v.duration*1000):0;var e=v.ended?1:0;return c+','+d+','+e;}catch(e){return '0,0,0';}})();",
                    value -> {
                        if (isDestroyed() || isFinishing()) return;
                        try {
                            if (value != null && !"null".equals(value)) {
                                String clean = value.replace("\"", "");
                                String[] parts = clean.split(",");
                                long ms = parts.length > 0 ? Long.parseLong(parts[0]) : 0L;
                                long durationMs = parts.length > 1 ? Long.parseLong(parts[1]) : 0L;
                                boolean ended = parts.length > 2 && "1".equals(parts[2]);
                                // ended es el trigger principal; 100s como fallback
                                if (!episodeMarkedWatched && (ended
                                        || (durationMs > 0 && (durationMs - ms) <= 100_000L))) {
                                    markCurrentEpisodeWatched();
                                }
                                if (ms > 0) saveProgressMsForUrl(ms, episodeUrl);
                            }
                        } catch (Exception ignored) {}
                        syncCloudPlaybackProgress(true);
                        finish();
                    });
            return;
        }
        syncCloudPlaybackProgress(true);
        finish();
    }

    private void saveWebViewProgress() { saveWebViewProgress(animeItem != null ? animeItem.getDetailUrl() : null); }
    private void saveWebViewProgress(String episodeUrl) {
        if (webViewPlayer == null || episodeUrl == null || episodeUrl.trim().isEmpty()) return;
        long now = System.currentTimeMillis();
        if ((now - lastWebProgressSaveAtMs) < WEB_PROGRESS_SAVE_MIN_INTERVAL_MS) return;
        if (!tryAcquireWebJsSlot()) return;
        lastWebProgressSaveAtMs = now;
        // JS devuelve "currentTimeMs,durationMs,ended" (mismo formato que persistProgressAndFinish)
        webViewPlayer.evaluateJavascript("(function(){try{var v=document.querySelector('video');if(!v)return '0,0,0';var c=isFinite(v.currentTime)?Math.floor(v.currentTime*1000):0;var d=isFinite(v.duration)?Math.floor(v.duration*1000):0;var e=v.ended?1:0;return c+','+d+','+e;}catch(e){return '0,0,0';}})();",
                value -> {
                    releaseWebJsSlot();
                    try {
                        if (value != null && !"null".equals(value)) {
                            String clean = value.replace("\"", "");
                            String[] parts = clean.split(",");
                            long ms = parts.length > 0 ? Long.parseLong(parts[0]) : 0L;
                            boolean ended = parts.length > 2 && "1".equals(parts[2]);
                            // Detectar finalización del video durante reproducción
                            if (ended && !episodeMarkedWatched) {
                                runOnUiThread(() -> markCurrentEpisodeWatched());
                            }
                            if (shouldPersistProgress(ms)) saveProgressMsForUrl(ms, episodeUrl);
                        }
                    } catch (Exception ignored) {}
                });
    }

    private void syncCloudPlaybackProgress(boolean force) {
        long now = System.currentTimeMillis();
        long minInterval = force ? 2000L : CLOUD_PROGRESS_SYNC_MIN_INTERVAL_MS;
        if ((now - lastCloudProgressSyncAt) < minInterval) return;
        lastCloudProgressSyncAt = now;
        if (!cloudSyncInFlight.compareAndSet(false, true)) return;
        cloudSyncExecutor.execute(() -> {
            try {
                SyncEngine.getInstance(getApplicationContext()).processQueue();
            } catch (Exception e) {
                Log.d(TAG, "Cloud sync skipped: " + e.getMessage());
            } finally {
                cloudSyncInFlight.set(false);
            }
        });
    }

    @Override protected void onPause() {
        isActivityPaused = true;
        stopTimeUpdater(); stopCountdownTicker(); progressSaveHandler.removeCallbacks(progressSaver); super.onPause();
        stopExoStallMonitor();
        cancelExoLongBufferingCheck();
        webViewEndHandler.removeCallbacksAndMessages(null);
        webViewProgressHandler.removeCallbacksAndMessages(null);
        if (webFullscreenRunnable != null) mainHandler.removeCallbacks(webFullscreenRunnable);
        if (exoPlayer != null) { exoPlayerPosition = exoPlayer.getCurrentPosition(); wasExoPlayerPlaying = exoPlayer.isPlaying(); exoPlayer.pause(); }
        saveCurrentProgressSnapshot();
        syncCloudPlaybackProgress(true);
        if (webViewPlayer != null) { webViewPlayer.onPause(); webViewPlayer.pauseTimers(); }
        if (audioOptimizer != null) {
            audioOptimizer.releaseAudioFocus();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        isActivityPaused = false;
        if (exoPlayer != null) {
            long currentPos = exoPlayer.getCurrentPosition();
            if (exoPlayerPosition > 0 && Math.abs(currentPos - exoPlayerPosition) > 1500) {
                exoPlayer.seekTo(exoPlayerPosition);
            }
            if (wasExoPlayerPlaying) {
                isUserPaused = false;
                exoPlayer.play();
                startExoStallMonitor();
            } else {
                isUserPaused = true;
                exoPlayer.pause();
                stopExoStallMonitor();
            }
            setPlayPauseIcon(wasExoPlayerPlaying);
            startTimeUpdater();
        }
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.onResume(); webViewPlayer.resumeTimers();
            final boolean resumeWebPlaying = wasExoPlayerPlaying || (!lastKnownWebPaused && !isUserPaused);
            webViewPlayer.postDelayed(() -> {
                if (!tryAcquireWebJsSlot()) return;
                long tMs = animeItem != null ? getSavedProgressMs() : 0L;
                double t = tMs / 1000.0;
                String action = resumeWebPlaying ? "v.play();" : "v.pause();";
                String fallbackAction = resumeWebPlaying ? "document.querySelectorAll('video').forEach(function(x){x.play();});" : "";
                String unifiedJs = "(function(){try{" +
                        "document.querySelectorAll('div').forEach(function(el){if(!el.querySelector('video')){var c=window.getComputedStyle(el);if((c.position==='fixed'||c.position==='absolute')&&(c.backgroundColor.includes('rgba(0,0,0,')||c.backgroundColor.includes('rgb(0,0,0)'))&&parseInt(c.zIndex)>100){el.remove();}}});" +
                        "document.querySelectorAll('video').forEach(function(v){v.removeAttribute('controls');v.controls=false;});" +
                        "var v=document.querySelector('video');if(v){if(" + tMs + ">0){v.currentTime=" + t + ";}" + action + "}else{" + fallbackAction + "}" +
                        "}catch(e){}})();";
                webViewPlayer.evaluateJavascript(unifiedJs, value -> releaseWebJsSlot());
                startWebViewEndDetector();
                startWebViewProgressMonitor();
            }, 800);
        }
        if (nextEpisodeOverlayShown && localCountdownRemaining > 0) {
            startCountdownTicker();
        }
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong("exoPlayerPosition", exoPlayerPosition); outState.putBoolean("wasExoPlayerPlaying", wasExoPlayerPlaying);
        outState.putInt("currentServerIndex", currentServerIndex); if (animeItem != null) outState.putSerializable("animeItem", animeItem);
        outState.putBoolean(ContinueWatchingManager.EXTRA_REPLAY_FROM_START, replayFromStartRequested);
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

    @Override
    @SuppressLint("GestureBackNavigation")
    public void onBackPressed() {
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
    
    // Ã¢Â­Â REAJUSTAR TAMAÃƒâ€˜OS DE CONTROLES AL ROTAR
    adjustControlSizesForOrientation();
    
    if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        isFullscreenMode = true; 
        playerContainer.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT; 
        playerContainer.requestLayout();
        applyWebViewFullscreenStyles(true); 
        updateFullscreenButtonIcon();
        
        if (controlsVisible) {
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.VISIBLE);
            if (btnPlayerPrevEpisode != null) {
                btnPlayerPrevEpisode.setVisibility(View.VISIBLE);
                boolean hasPrev = currentEpisodeNumber > 1;
                btnPlayerPrevEpisode.setEnabled(hasPrev);
                btnPlayerPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
            }
            if (btnPlayerNextEpisode != null) {
                btnPlayerNextEpisode.setVisibility(View.VISIBLE);
                boolean showNext = isNextEpisodeKnownAvailable();
                btnPlayerNextEpisode.setEnabled(showNext);
                btnPlayerNextEpisode.setAlpha(showNext ? 1.0f : 0.4f);
            }
        }
    }
    if (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
        isFullscreenMode = false; 
        if (playerContainer != null) {
            playerContainer.getLayoutParams().height = dpToPx(220);
            playerContainer.requestLayout();
        }
        applyWebViewFullscreenStyles(false); 
        updateFullscreenButtonIcon();
        
        if (controlsVisible) {
            if (btnPlayerBack != null) btnPlayerBack.setVisibility(View.VISIBLE);
            if (btnPlayerPrevEpisode != null) {
                btnPlayerPrevEpisode.setVisibility(View.VISIBLE);
                boolean hasPrev = currentEpisodeNumber > 1;
                btnPlayerPrevEpisode.setEnabled(hasPrev);
                btnPlayerPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
            }
            if (btnPlayerNextEpisode != null) {
                btnPlayerNextEpisode.setVisibility(View.VISIBLE);
                boolean showNext = isNextEpisodeKnownAvailable();
                btnPlayerNextEpisode.setEnabled(showNext);
                btnPlayerNextEpisode.setAlpha(showNext ? 1.0f : 0.4f);
            }
        }
    }
}

    @Override protected void onStop() {
        super.onStop();
        ContinueWatchingTracker.setPlaybackSessionActive(false);
        if (exoPlayer != null) {
            exoPlayerPosition = exoPlayer.getCurrentPosition();
            wasExoPlayerPlaying = exoPlayer.isPlaying();
            exoPlayer.pause();
        }
        saveCurrentProgressSnapshot();
        syncCloudPlaybackProgress(true);
        if (audioOptimizer != null) {
            audioOptimizer.releaseAudioFocus();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        ContinueWatchingTracker.setPlaybackSessionActive(true);
        if (exoPlayer == null && wasExoPlayerPlaying && currentServerIndex >= 0 && currentServerIndex < serverList.size()) {
            String videoUrl = getCurrentServerDirectUrl();
            if (videoUrl != null) {
                playWithExoPlayer(videoUrl);
            }
        } else if (exoPlayer != null && wasExoPlayerPlaying) {
            exoPlayer.play();
            startExoStallMonitor();
            startTimeUpdater();
        }
        if (exoPlayer != null && audioOptimizer != null) {
            audioOptimizer.requestAudioFocus();
        }
    }

    private String getCurrentServerDirectUrl() {
        if (currentServerIndex < 0 || currentServerIndex >= serverList.size()) return null;
        Server server = serverList.get(currentServerIndex);
        String embedUrl = server.getEmbedUrl();
        if (embedUrl == null || embedUrl.isEmpty()) return null;
        try {
            boolean latinoSource = isLatinoYTSource();
            String lower = embedUrl.toLowerCase();
            if (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".webm")) return embedUrl;
            if (!latinoSource && (lower.contains("jkanime") || lower.contains("jkplayers") || lower.contains("playmudos") || lower.contains("jkdesu"))) return embedUrl;
            return embedUrl;
        } catch (Exception e) {
            return embedUrl;
        }
    }

    @Override protected void onDestroy() {
        ContinueWatchingTracker.setPlaybackSessionActive(false);
        stopTimeUpdater(); stopCountdownTicker(); progressSaveHandler.removeCallbacks(progressSaver);
        stopExoStallMonitor();
        webViewEndHandler.removeCallbacksAndMessages(null); nextEpisodeCountdownHandler.removeCallbacksAndMessages(null);
        webPlaybackProbeHandler.removeCallbacksAndMessages(null);
        mainHandler.removeCallbacks(revealPlaybackRunnable);
        mainHandler.removeCallbacks(singleTapRunnable);
        controlsHandler.removeCallbacksAndMessages(null);  // FIX: Limpiar controlsHandler callbacks
        timeHandler.removeCallbacksAndMessages(null);      // FIX: Limpiar timeHandler callbacks
        timeoutHandler.removeCallbacksAndMessages(null);   // FIX: Limpiar timeoutHandler callbacks
        cancelTimeout();
        if (webViewPlayer != null) { ViewGroup p = (ViewGroup) webViewPlayer.getParent(); if (p != null) p.removeView(webViewPlayer); webViewPlayer.stopLoading(); webViewPlayer.destroy(); }
        if (exoPlayer != null) {
            if (exoPlayerView != null) exoPlayerView.setPlayer(null);
            exoPlayer.release();
        }
        if (audioOptimizer != null) {
            audioOptimizer.releaseAudioFocus();
        }
        cloudSyncExecutor.shutdown();
        executor.shutdown();
        super.onDestroy();
    }

    // ==================== MÃƒâ€°TODOS PÃƒÅ¡BLICOS ====================

    public MaterialButton getBtnNextEpisode() { return btnNextEpisode; }
    public ImageButton getBtnPlayPause() { return btnPlayPause; }
    public void startTimeoutTimer() { startTimeout(); }
    public void restoreVideoProgress() {}

    public void reloadForNewEpisode(AnimeItem newItem) { animeItem = newItem; parseEpisodeUrl(); navigateToEpisode(currentEpisodeNumber); }

    public void enterWebViewFullscreen(View view, android.webkit.WebChromeClient.CustomViewCallback callback) {
        if (customView != null) { callback.onCustomViewHidden(); return; }
        customView = view; customViewCallback = callback;
        toolbar.setVisibility(View.GONE); scrollContent.setVisibility(View.GONE);
        FrameLayout dv = (FrameLayout) getWindow().getDecorView();
        dv.addView(customView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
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
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.postDelayed(this::forceWebAudioUnmuteOnce, 300);
            webViewPlayer.postDelayed(this::forceWebAudioUnmuteOnce, 1000);
            webViewPlayer.postDelayed(this::forceWebAudioUnmuteOnce, 2200);
        }
        saveSuccessfulServerPreference();
        loadingOverlay.setVisibility(View.VISIBLE);
        mainHandler.removeCallbacks(revealPlaybackRunnable);
        mainHandler.postDelayed(revealPlaybackRunnable, PLAYBACK_REVEAL_DELAY_MS);
        serverAdapter.setActive(currentServerIndex);
        tvCurrentServer.setText(String.format(getString(R.string.playing_server), serverList.get(currentServerIndex).getNombre()));
        tvCurrentServer.setTextColor(getColor(R.color.success)); tvCurrentServer.setVisibility(View.VISIBLE);
        if (btnPlayPause != null) btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
        if (isFullscreenMode && webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) { applyWebViewFullscreenStyles(true); triggerWebVideoFullscreenIfPossible(); }
        hidePlayerControlsImmediate();
        startTimeUpdater();
        maybeAutoEnterFullscreen();
        if (isFullscreenMode) scheduleFullscreenReapply();
        syncPlayPauseIconFromCurrentPlayer();
        mainHandler.postDelayed(this::syncPlayPauseIconFromCurrentPlayer, getPlayPauseSyncDelayMs());
    }

    public void onServerLoadFailed() {
        if (currentServerIndex < 0 || isPlaying || isUserPaused) {
            Log.d(TAG, "onServerLoadFailed ignorado: isPlaying=" + isPlaying + ", isUserPaused=" + isUserPaused);
            return;
        }
        cancelTimeout();
        serverAdapter.setError(currentServerIndex);
        if (getSavedSuccessfulServerIndex() == currentServerIndex) {
            clearSuccessfulServerPreference();
        }
        Toast.makeText(this, String.format(getString(R.string.server_failed), serverList.get(currentServerIndex).getNombre()), Toast.LENGTH_SHORT).show();
        tryNextServer();
    }

    public void startWebViewEndDetector() {
        webViewEndHandler.removeCallbacksAndMessages(null);
        final android.webkit.WebView activeWebView = webViewPlayer;
        final long generation = playbackTimingGeneration;
        final Runnable[] checker = {null};
        checker[0] = () -> {
            if (generation != playbackTimingGeneration || isActivityPaused || activeWebView == null
                    || webViewPlayer != activeWebView || activeWebView.getVisibility() != View.VISIBLE
                    || autoNextTriggered) {
                if (!autoNextTriggered && !isActivityPaused)
                    webViewEndHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
                return;
            }
            if (!isPlaying) {
                webViewEndHandler.postDelayed(checker[0], getWebProgressIdleIntervalMs());
                return;
            }
            if (!tryAcquireWebJsSlot()) {
                webViewEndHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
                return;
            }
            try {
                activeWebView.evaluateJavascript(
                        "(function(){" +
                        "function fV(r){if(!r)return null;var v=r.querySelector('video');if(v)return v;var all=r.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){v=fV(all[i].shadowRoot);if(v)return v;}}return null;}" +
                        "var v=fV(document);" +
                        "var cur=0,dur=0,paused=1,ended=false;" +
                        "if(v){cur=v.currentTime||0;dur=(v.duration&&isFinite(v.duration))?v.duration:0;paused=v.paused?1:0;ended=v.ended||(dur>0&&dur-cur<=0);}" +
                        "else if(typeof jwplayer!=='undefined'){try{var p=jwplayer();cur=p.getPosition?p.getPosition():0;dur=p.getDuration?p.getDuration():0;paused=(p.getState&&p.getState()==='playing')?0:1;ended=(p.getState&&p.getState()==='complete');}catch(e){}}" +
                        "else{var mp=document.querySelector('media-player');if(mp){cur=mp.currentTime||0;dur=mp.duration||0;paused=mp.paused?1:0;ended=mp.ended||(dur>0&&dur-cur<=0);}}" +
                        "if(!v&&cur===0&&dur===0){var tries=window.__webviewVideoTries||0;window.__webviewVideoTries=tries+1;if(tries>10)return 'none,0,0,1';return 'retry,0,0,1';}" +
                        "window.__webviewVideoTries=0;" +
                        "if(!dur||isNaN(dur))return 'playing,0,0,1';" +
                        "var r=dur-cur;" +
                        "var state=ended||r<=0?'ended':(paused===1?'paused':(r<=100?'near':'playing'));" +
                        "return state+','+cur+','+dur+','+paused;})();",
                        result -> {
                            releaseWebJsSlot();
                            if (generation != playbackTimingGeneration || webViewPlayer != activeWebView
                                    || result == null || autoNextTriggered) return;
                            String clean = result.replace("\"", "");
                            String[] parts = clean.split(",");
                            String state = parts[0];

                            if (state.equals("retry") || state.equals("none")) {
                                webViewEndHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
                                return;
                            }

                            try {
                                float current = parts.length > 1 ? Float.parseFloat(parts[1]) : 0f;
                                float duration = parts.length > 2 ? Float.parseFloat(parts[2]) : 0f;
                                boolean paused = parts.length > 3 && "1".equals(parts[3]);
                                if (duration > 0f && current >= 0f) {
                                    applyRealWebViewTiming(current, duration, paused, true);
                                }
                            } catch (Exception ignored) {
                            }

                            if ((state.equals("near") || state.equals("ended"))
                                    && !episodeMarkedWatched) {
                                mainHandler.post(this::markCurrentEpisodeWatched);
                            }

                            boolean nextAvailable = !Boolean.FALSE.equals(nextEpisodeAvailable);

                            if (state.equals("ended") && !autoNextTriggered && nextAvailable) {
                                autoNextTriggered = true;
                                mainHandler.post(() -> {
                                    hideNextEpisodeOverlay();
                                    checkAndNavigateNext(true);
                                });
                            } else if (state.equals("ended") && !autoNextTriggered && Boolean.FALSE.equals(nextEpisodeAvailable)) {
                                mainHandler.post(this::returnToOriginAfterFinalEpisode);
                            }
                            if (!autoNextTriggered)
                                webViewEndHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
                        });
            } catch (Throwable t) {
                releaseWebJsSlot();
                if (!autoNextTriggered)
                    webViewEndHandler.postDelayed(checker[0], getWebOverlayProbeIntervalMs());
            }
        };
        webViewEndHandler.postDelayed(checker[0], 500);
    }

    // =========================================================================
    //  TRACKING DE PROGRESO MANUAL (SALTO DE EPISODIO >90% -> 5%)
    // =========================================================================
    private static final String PREF_PENDING_WATCH = "PendingWatchedPrefs";
    private static final String KEY_PENDING_URL = "pending_url";
    private static final String KEY_PENDING_TITLE = "pending_title";

    private void savePendingWatchedEpisode(String url, String title) {
        if (url == null || url.trim().isEmpty()) return;
        getSharedPreferences(PREF_PENDING_WATCH, MODE_PRIVATE).edit()
                .putString(KEY_PENDING_URL, url)
                .putString(KEY_PENDING_TITLE, title)
                .apply();
    }

    private void checkAndMarkPendingWatchedEpisode() {
        SharedPreferences prefs = getSharedPreferences(PREF_PENDING_WATCH, MODE_PRIVATE);
        String pendingUrl = prefs.getString(KEY_PENDING_URL, null);
        if (pendingUrl != null) {
            String pendingTitle = prefs.getString(KEY_PENDING_TITLE, animeItem != null ? animeItem.getTitulo() : "Anime");
            WatchedManager.markWatched(this, pendingUrl, pendingTitle);
            prefs.edit().remove(KEY_PENDING_URL).remove(KEY_PENDING_TITLE).apply();
            Log.d(TAG, "Episodio anterior marcado como visto tras alcanzar 5% del nuevo.");
        }
    }
}







