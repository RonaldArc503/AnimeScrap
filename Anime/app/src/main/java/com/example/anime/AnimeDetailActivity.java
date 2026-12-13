package com.example.anime;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.LayoutInflater;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.ConcatAdapter;
import com.example.anime.ui.DetailContentRows;
import com.example.anime.ui.DetailScrollPosition;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.button.MaterialButton;
import com.example.anime.CompletedManager;
import com.example.anime.adapters.SeasonAdapter;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.sync.SyncManager;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.network.AnimeDetailScraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AniListApiClient;
import com.example.anime.activities.GeneroAnimeActivity;
import com.example.anime.data.remote.FirestoreService;
import com.example.anime.models.CatalogAnimeMetadata;
import com.example.anime.models.CatalogAudioInfo;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.BroadcastScheduleResolver;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.GsonInstance;
import com.example.anime.utils.DetailArtworkState;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AnimeDetailActivity extends AppCompatActivity {

    // ─── Views hero ───────────────────────────────────────────────
    private ImageView ivAnimeImage, ivPosterSmall;
    private CollapsingToolbarLayout collapsingToolbar;
    private com.example.anime.ui.DetailStickyHeader stickyHeader;
    private FloatingActionButton fabFavorite;

    // ─── Views info ───────────────────────────────────────────────
    private TextView tvAnimeTitle, tvAnimeSynopsis, tvSynopsisToggle;
    private TextView tvEpisodeCount, tvStatus, tvDetailError, tvLatinoBadge, tvAudioBadgeDetail;
    private TextView tvDetailScore;
    private TextView tvPrimaryActionHint;
    private ViewGroup llGenreTags;
    private View viewStatusDot, layoutStats, layoutSynopsisOuter, layoutRelated, layoutPrimaryAction;
    private LinearLayout llRelatedItems;
    private CardView cardPoster;
    private MaterialButton btnPrimaryAction;
    private com.example.anime.ui.GlassBackButton btnDownloadSeason;

    // ─── Floating bar ─────────────────────────────────────────────
    private MaterialCardView cardFloatingBottomBar;
    private MaterialButton btnFloatingPrimaryAction;
    private ImageButton btnFloatingFavorite;
    private DetailContentRows contentRows;
    private ConcatAdapter detailRows;
    private boolean isFloatingBarVisible = false;
    private final int[] actionScreenPosition = new int[2], toolbarScreenPosition = new int[2];

    // ─── Episodes ─────────────────────────────────────────────────
    private RecyclerView rvSeasons;
    private ProgressBar progress;

    // ─── State ────────────────────────────────────────────────────
    private String detailUrl;
    private SeasonAdapter seasonAdapter;
    private Bundle episodePageState;
    private Bundle pendingDetailScroll;
    private List<String> seasonUrls = new ArrayList<>();
    private AnimeItem parentAnimeItem;
    private AnimeItem currentFavItem;
    private AnimeDetail currentDetail;
    private com.example.anime.player.SourceRecoveryController detailRecovery;
    private String currentAnimeTitle = "";
    private String currentAnimePoster = "";
    private String currentAnimeFuente = "jkanime";
    private String lastLoadedPosterUrl = "";
    private String lastLoadedHeroUrl = "";
    private final DetailArtworkState artworkState = new DetailArtworkState();
    private Runnable pendingCatalogDetailRefresh;
    private boolean artworkRecoveryRequested;
    private String pendingPosterRecoveryUrl = "";
    private CacheRepository cacheRepository;
    private ExecutorService executor = Executors.newSingleThreadExecutor();
    private Set<String> loadingSeasonUrls = new HashSet<>();

    // Nuevos managers unificados
    private LocalPersistenceManager localPersistenceManager;
    private SyncManager syncManager;

    // Flag para evitar escaneo repetido de episodios nuevos en Continuar viendo
    private boolean continueWatchingCheckDone = false;

    private boolean synopsisExpanded = false;
    private static final int SYNOPSIS_MAX_LINES = 4;
    private final Runnable downloadsChanged = () -> {
        if (!isFinishing() && !isDestroyed() && seasonAdapter != null) seasonAdapter.refreshEpisodeStatuses();
    };

    private int initialHintedEpisodeNumber = 0;
    private volatile long lastNetworkFetchAtMs = 0L;

    private static final long DETAIL_CACHE_TTL_MS = 10 * 60 * 1000L;
    private static final long AIRING_REVALIDATE_TTL_MS = 5 * 60 * 1000L;
    private static final long FINISHED_REVALIDATE_TTL_MS = 24 * 60 * 60 * 1000L;
    private static final int DETAIL_CACHE_MAX_ENTRIES = 40;
    private static final Map<String, MemoryCachedAnimeDetail> DETAIL_CACHE =
            new LinkedHashMap<String, MemoryCachedAnimeDetail>(DETAIL_CACHE_MAX_ENTRIES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, MemoryCachedAnimeDetail> eldest) {
                    return size() > DETAIL_CACHE_MAX_ENTRIES;
                }
            };

    private static class MemoryCachedAnimeDetail {
        final AnimeDetail detail;
        final long savedAtMs;

        MemoryCachedAnimeDetail(AnimeDetail detail, long savedAtMs) {
            this.detail = detail;
            this.savedAtMs = savedAtMs;
        }
    }

    public static void invalidateMemoryDetailCache(String detailUrl) {
        if (detailUrl == null || detailUrl.isEmpty()) return;
        String clean = detailUrl.trim().toLowerCase(Locale.ROOT).replaceAll("/+$", "");
        if (clean.isEmpty()) return;
        synchronized (DETAIL_CACHE) {
            DETAIL_CACHE.entrySet().removeIf(entry -> {
                String key = entry.getKey();
                if (key == null) return false;
                String k = key.toLowerCase(Locale.ROOT).replaceAll("/+$", "");
                return k.contains(clean) || clean.contains(k);
            });
        }
    }

    private <T extends View> T detailView(int id) {
        T attached = super.findViewById(id);
        return attached != null ? attached : contentRows.findView(id);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            episodePageState = savedInstanceState.getBundle("episode_pages");
            pendingDetailScroll = savedInstanceState.getBundle("detail_scroll_anchor");
        }
        setContentView(R.layout.activity_anime_detail);
        rvSeasons = super.findViewById(R.id.rvSeasons);
        rvSeasons.setLayoutManager(new LinearLayoutManager(this));
        contentRows = new DetailContentRows((ViewGroup) getLayoutInflater().inflate(R.layout.detail_content_rows, rvSeasons, false));
        rvSeasons.setSaveEnabled(false); // Restore our URL/season anchor after catalog data arrives.
        rvSeasons.setItemAnimator(null);
        contentRows.setHasStableIds(true);
        detailRows = new ConcatAdapter(new ConcatAdapter.Config.Builder()
                .setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS).build(), contentRows);
        rvSeasons.setAdapter(detailRows);
        cacheRepository = CacheRepository.getInstance(this);

        // Inicializar managers unificados
        localPersistenceManager = LocalPersistenceManager.getInstance(this);
        syncManager = SyncManager.getInstance(this);
        localPersistenceManager.getContinueWatchingLive().observe(this, rows -> refreshReplayStatus());

        // ── Toolbar ──────────────────────────────────────────────
        androidx.appcompat.widget.Toolbar toolbar = detailView(R.id.toolbar);
        collapsingToolbar = detailView(R.id.collapsingToolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(false);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        com.example.anime.ui.GlassBackButton backButton = new com.example.anime.ui.GlassBackButton(this);
        // La toolbar es una capa fija fuera del AppBar desplazable.
        int backTouchSize = dpToPx(48);
        toolbar.addView(backButton, new androidx.appcompat.widget.Toolbar.LayoutParams(
                backTouchSize, backTouchSize, android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL));
        backButton.setBackdrop(detailView(R.id.ivAnimeImage));
        backButton.setOnClickListener(v -> finish());
        btnDownloadSeason = new com.example.anime.ui.GlassBackButton(this);
        btnDownloadSeason.setImageResource(R.drawable.ic_download);
        btnDownloadSeason.setContentDescription(getString(R.string.offline_download_season));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(btnDownloadSeason, getString(R.string.offline_download_season));
        btnDownloadSeason.setBackdrop(detailView(R.id.ivAnimeImage));
        btnDownloadSeason.setEnabled(false);
        androidx.appcompat.widget.Toolbar.LayoutParams downloadLayout = new androidx.appcompat.widget.Toolbar.LayoutParams(
                dpToPx(48), dpToPx(48), android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        downloadLayout.setMarginEnd(dpToPx(8));
        toolbar.addView(btnDownloadSeason, downloadLayout);
        btnDownloadSeason.setOnClickListener(view -> chooseSeasonDownload());
        collapsingToolbar.setTitle("");

        // ── Bind views ───────────────────────────────────────────
        ivAnimeImage      = detailView(R.id.ivAnimeImage);
        ivPosterSmall     = detailView(R.id.ivPosterSmall);
        tvAnimeTitle      = detailView(R.id.tvAnimeTitle);
        stickyHeader = new com.example.anime.ui.DetailStickyHeader(
                toolbar, ivAnimeImage, tvAnimeTitle, collapsingToolbar, rvSeasons);
        tvAnimeSynopsis   = detailView(R.id.tvAnimeSynopsis);
        tvSynopsisToggle  = detailView(R.id.tvSynopsisToggle);
        tvEpisodeCount    = detailView(R.id.tvEpisodeCount);
        tvStatus          = detailView(R.id.tvStatus);
        tvDetailScore     = detailView(R.id.tvDetailScore);
        llGenreTags       = detailView(R.id.llGenreTags);
        tvDetailError     = detailView(R.id.tvDetailError);
        detailRecovery = new com.example.anime.player.SourceRecoveryController(new com.example.anime.player.SourceRecoveryController.Host() {
            @Override public boolean canRetry() {
                return !isFinishing() && !isDestroyed() && currentDetail == null && !artworkState.isRequestInFlight();
            }
            @Override public void retry() {
                fetchDetailForUrl(detailUrl, detectFuente(), "animeav1");
            }
            @Override public void showWaiting(boolean prolonged) {
                showDetailSourceLoading();
                detailView(R.id.detailSourceRecoveryActions).setVisibility(prolonged ? View.VISIBLE : View.GONE);
            }
        });
        detailView(R.id.btnRetrySources).setOnClickListener(v -> detailRecovery.retryNow());
        detailView(R.id.btnBackSources).setOnClickListener(v -> finish());
        tvLatinoBadge     = detailView(R.id.tvLatinoBadge);
        tvAudioBadgeDetail = detailView(R.id.tvAudioBadgeDetail);
        btnPrimaryAction  = detailView(R.id.btnPrimaryAction);
        tvPrimaryActionHint = detailView(R.id.tvPrimaryActionHint);
        viewStatusDot     = detailView(R.id.viewStatusDot);
        layoutPrimaryAction = detailView(R.id.layoutPrimaryAction);
        layoutStats       = detailView(R.id.layoutStats);
        layoutSynopsisOuter = detailView(R.id.layoutSynopsisOuter);
        layoutRelated     = detailView(R.id.layoutRelated);
        llRelatedItems    = detailView(R.id.llRelatedItems);
        cardPoster        = detailView(R.id.cardPoster);
        rvSeasons         = detailView(R.id.rvSeasons);
        progress          = detailView(R.id.progressDetail);
        fabFavorite       = detailView(R.id.fabFavorite);

        // ── Barra flotante ───────────────────────────────────────
        cardFloatingBottomBar    = detailView(R.id.cardFloatingBottomBar);
        btnFloatingPrimaryAction = detailView(R.id.btnFloatingPrimaryAction);
        btnFloatingFavorite      = detailView(R.id.btnFloatingFavorite);

        setupMangaButton(detailView(R.id.fabManga));
        setupMangaButton(detailView(R.id.btnFloatingManga));

        rvSeasons.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@androidx.annotation.NonNull RecyclerView recycler, int dx, int dy) {
                checkFloatingBarVisibility();
            }
        });
        rvSeasons.setItemViewCacheSize(4);

        // ── Synopsis toggle ──────────────────────────────────────
        tvSynopsisToggle.setOnClickListener(v -> toggleSynopsis());

        // ── Intent data ──────────────────────────────────────────
        detailUrl = getIntent().getStringExtra("detailUrl");

        try {
            parentAnimeItem = (AnimeItem) getIntent().getSerializableExtra("animeItem");
            if (parentAnimeItem != null && parentAnimeItem.getSeasonUrls() != null) {
                seasonUrls = parentAnimeItem.getSeasonUrls();
            }
        } catch (Exception e) {
            android.util.Log.w("AnimeDetailActivity", "Could not get animeItem: " + e.getMessage());
        }

        initialHintedEpisodeNumber = computeInitialHintedEpisodeNumber();

        if (parentAnimeItem != null) {
            currentFavItem = parentAnimeItem;
            updateFabIcon(parentAnimeItem);
            fabFavorite.setOnClickListener(v -> handleFavoriteToggle());
            if (btnFloatingFavorite != null) {
                btnFloatingFavorite.setOnClickListener(v -> handleFavoriteToggle());
            }

            // ── Carga Inmediata Optimista (0 ms) desde Intent ──
            String initialTitle = parentAnimeItem.getTitulo();
            if (initialTitle != null && !initialTitle.trim().isEmpty()) {
                currentAnimeTitle = initialTitle.trim();
                applyDynamicTitleStyling(currentAnimeTitle);
                tvAnimeTitle.setText(currentAnimeTitle);
                collapsingToolbar.setTitle(currentAnimeTitle);
            }

            String initialPoster = DetailArtworkState.posterFor(parentAnimeItem);
            if (initialPoster != null && !initialPoster.trim().isEmpty()) {
                currentAnimePoster = initialPoster.trim();
                loadPosterImages(currentAnimePoster, parentAnimeItem.getAnimeBannerUrl());
            }
        } else if (detailUrl != null && !detailUrl.isEmpty()) {
            // Si no viene parentAnimeItem, revisar si ya existe en la memoria caché rápida
            String initialFuente = getIntent().getStringExtra("fuente");
            if (initialFuente == null) initialFuente = detectFuente();
            String cacheKey = buildDetailCacheKey(detailUrl, initialFuente);
            MemoryCachedAnimeDetail mem = getMemoryCachedAnimeDetail(cacheKey);
            if (mem != null && mem.detail != null) {
                if (mem.detail.getTitle() != null && !mem.detail.getTitle().trim().isEmpty()) {
                    currentAnimeTitle = mem.detail.getTitle().trim();
                    applyDynamicTitleStyling(currentAnimeTitle);
                    tvAnimeTitle.setText(currentAnimeTitle);
                    collapsingToolbar.setTitle(currentAnimeTitle);
                }
                if (mem.detail.getPoster() != null && !mem.detail.getPoster().trim().isEmpty()) {
                    currentAnimePoster = mem.detail.getPoster().trim();
                    loadPosterImages(currentAnimePoster, mem.detail.getCover());
                }
            }
        }

        if (detailUrl == null || detailUrl.isEmpty()) {
            Toast.makeText(this, "No se recibió la URL de detalle", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // ── Shimmer / entrada ─────────────────────────────────────
        animateEntrance();

        // ── Carga ────────────────────────────────────────────────
        progress.setVisibility(View.VISIBLE);
        tvDetailError.setVisibility(View.GONE);

        String fuente = getIntent().getStringExtra("fuente");
        if (fuente == null) fuente = detectFuente();
        String preferSource = getIntent().getStringExtra("preferSource");
        fetchDetailForUrl(detailUrl, fuente, preferSource);
    }

    // ═══════════════════════════════════════════════════════════════
    //  ANIMACIONES DE ENTRADA
    // ═══════════════════════════════════════════════════════════════

    private void animateEntrance() {
        // Poster entra desde abajo con fade
        cardPoster.setAlpha(0f);
        cardPoster.setTranslationY(40f);
        cardPoster.animate()
                .alpha(1f).translationY(0f)
                .setDuration(500).setStartDelay(200)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();

        layoutPrimaryAction.setAlpha(0f);
        layoutPrimaryAction.setTranslationY(24f);
        layoutPrimaryAction.animate()
                .alpha(1f).translationY(0f)
                .setDuration(420).setStartDelay(260)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();

        // Stats row entrada
        layoutStats.setAlpha(0f);
        layoutStats.setTranslationY(24f);
        layoutStats.animate()
                .alpha(1f).translationY(0f)
                .setDuration(450).setStartDelay(320)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();
    }

    // ═══════════════════════════════════════════════════════════════
    //  TOGGLE SYNOPSIS
    // ═══════════════════════════════════════════════════════════════

    private void toggleSynopsis() {
        synopsisExpanded = !synopsisExpanded;
        if (synopsisExpanded) {
            tvAnimeSynopsis.setMaxLines(Integer.MAX_VALUE);
            tvAnimeSynopsis.setEllipsize(null);
            tvSynopsisToggle.setText("Ver menos ▴");
        } else {
            tvAnimeSynopsis.setMaxLines(SYNOPSIS_MAX_LINES);
            tvAnimeSynopsis.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tvSynopsisToggle.setText("Ver más ▾");
        }

        // Pequeño bounce en el toggle
        tvSynopsisToggle.animate()
                .scaleX(0.9f).scaleY(0.9f).setDuration(80)
                .withEndAction(() -> tvSynopsisToggle.animate()
                        .scaleX(1f).scaleY(1f).setDuration(80).start())
                .start();
    }

    // ═══════════════════════════════════════════════════════════════
    //  FUENTE / SCRAPER
    // ═══════════════════════════════════════════════════════════════

    private String detectFuente() {
        if (detailUrl != null) {
            String lower = detailUrl.toLowerCase();
            if (lower.contains("animeav1.com")) return "animeav1";
            if (lower.contains("animev1.com"))  return "animev1";
            if (lower.contains("latinoyt.com")) return "latinoyt";
        }
        try {
            if (parentAnimeItem != null && parentAnimeItem.getFuente() != null) {
                return parentAnimeItem.getFuente().toLowerCase();
            }
        } catch (Exception ignored) {}
        return "jkanime";
    }

    private int computeInitialHintedEpisodeNumber() {
        int hinted = 0;
        if (parentAnimeItem != null) {
            if (parentAnimeItem.getDetailUrl() != null) {
                int fromUrl = WatchedManager.extractEpisodeNumber(parentAnimeItem.getDetailUrl());
                if (fromUrl > hinted) hinted = fromUrl;
            }
            if (parentAnimeItem.getEpisodio() != null) {
                try {
                    String digits = parentAnimeItem.getEpisodio().replaceAll("[^0-9]", "");
                    if (!digits.isEmpty()) {
                        int fromBadge = Integer.parseInt(digits);
                        if (fromBadge > hinted && fromBadge < 5000) hinted = fromBadge;
                    }
                } catch (Exception ignored) {}
            }
        }
        if (detailUrl != null) {
            int fromDetail = WatchedManager.extractEpisodeNumber(detailUrl);
            if (fromDetail > hinted) hinted = fromDetail;
        }
        return hinted;
    }

    private int getMaxEpisodeNumber(@Nullable AnimeDetail detail) {
        if (detail == null || detail.getSeasons() == null) return 0;
        int max = 0;
        for (Season s : detail.getSeasons()) {
            if (s == null || s.getEpisodes() == null) continue;
            for (Episode ep : s.getEpisodes()) {
                if (ep == null) continue;
                int n = ep.getEpisodeNumberInt() > 0 ? ep.getEpisodeNumberInt()
                        : WatchedManager.extractEpisodeNumber(ep.getDetailUrl());
                if (n > max) max = n;
            }
        }
        return max;
    }

    private boolean shouldRevalidateFromNetwork(@Nullable AnimeDetail detail, long cachedAtMs, String url) {
        if (detail == null || detail.getSeasons() == null || detail.getSeasons().isEmpty()) {
            return true;
        }

        // 1. Estado faltante o sospechoso
        String status = detail.getStatusText();
        boolean hasValidStatus = status != null && !status.trim().isEmpty() && !"--".equals(status.trim());
        if (!hasValidStatus) return true;

        boolean isFinished = detail.isFinalizado();
        if (isFinished && detail.getTotalEpisodes() <= 4) return true;

        // 2. Miniaturas faltantes
        for (Season s : detail.getSeasons()) {
            if (s != null && s.getEpisodes() != null) {
                for (Episode ep : s.getEpisodes()) {
                    if (ep != null && (ep.getThumbnail() == null || ep.getThumbnail().trim().isEmpty())) {
                        return true;
                    }
                }
            }
        }

        // 3. Pista de que existe un episodio más reciente que el máximo en caché
        int cachedMaxEp = getMaxEpisodeNumber(detail);
        String baseAnimeUrl = WatchedManager.getAnimeBaseUrl(url != null ? url : detailUrl);
        if (baseAnimeUrl.isEmpty() && url != null) baseAnimeUrl = normalizeDetailUrlForCache(url);
        int knownCount = WatchedManager.getLastKnownEpisodeCount(this, baseAnimeUrl);
        int maxWatched = WatchedManager.getMaxWatchedEpisodeForAnime(this, baseAnimeUrl);

        String slug = CanonicalAnimeUtil.extractSlugFromUrl(baseAnimeUrl);
        if (!slug.isEmpty()) {
            String jkSlugUrl = "https://jkanime.net/" + slug + "/";
            String av1SlugUrl = "https://animeav1.com/media/" + slug + "/";
            knownCount = Math.max(knownCount, WatchedManager.getLastKnownEpisodeCount(this, jkSlugUrl));
            knownCount = Math.max(knownCount, WatchedManager.getLastKnownEpisodeCount(this, av1SlugUrl));
            maxWatched = Math.max(maxWatched, WatchedManager.getMaxWatchedEpisodeForAnime(this, jkSlugUrl));
            maxWatched = Math.max(maxWatched, WatchedManager.getMaxWatchedEpisodeForAnime(this, av1SlugUrl));
        }

        if (initialHintedEpisodeNumber > cachedMaxEp || knownCount > cachedMaxEp || maxWatched > cachedMaxEp) {
            android.util.Log.d("AnimeDetailActivity", "Revalidating from network due to newer episode hint: hinted="
                    + initialHintedEpisodeNumber + ", known=" + knownCount + ", maxWatched=" + maxWatched
                    + ", cachedMax=" + cachedMaxEp);
            return true;
        }

        // 4. Si el anime está en emisión, revalidar en segundo plano (stale-while-revalidate) tras 5 min
        long ageMs = cachedAtMs > 0 ? (System.currentTimeMillis() - cachedAtMs) : Long.MAX_VALUE;
        if (!isFinished && ageMs > AIRING_REVALIDATE_TTL_MS) {
            android.util.Log.d("AnimeDetailActivity", "Revalidating airing anime from network (cache age=" + (ageMs / 1000) + "s)");
            return true;
        }

        // 5. Si está finalizado pero superó las 24h
        if (isFinished && ageMs > FINISHED_REVALIDATE_TTL_MS) {
            return true;
        }

        return false;
    }

    private void fetchDetailForUrl(String url, String fuente) {
        fetchDetailForUrl(url, fuente, null);
    }

    private void fetchDetailForUrl(String url, String fuente, @Nullable String preferSource) {
        final long request = artworkState.beginRequest();
        if (request == 0L) return;
        if (currentDetail == null) showDetailSourceLoading();
        try {
            loadDetailForRequest(url, fuente, preferSource, request);
        } catch (RuntimeException e) {
            artworkState.finishRequest(request);
            throw e;
        }
    }

    private void loadDetailForRequest(String url, String fuente, @Nullable String preferSource, long request) {
        final String requestedTitle = parentAnimeItem != null && parentAnimeItem.getTitulo() != null
                ? parentAnimeItem.getTitulo() : buildTitleFromDetailUrl(url);
        boolean hasBoundFromMem = false;
        if (preferSource == null || preferSource.isEmpty()) {
            final String cacheKey = buildDetailCacheKey(url, fuente);
            MemoryCachedAnimeDetail memEntry = getMemoryCachedAnimeDetail(cacheKey);
            if (memEntry != null && memEntry.detail != null) {
                progress.setVisibility(View.GONE);
                bindDetail(memEntry.detail);
                hasBoundFromMem = true;
                if (!seasonUrls.isEmpty()) loadAdditionalSeasons(memEntry.detail);
                android.util.Log.d("AnimeDetailActivity", "Detail cache hit (memory): " + cacheKey);
                if (!shouldRevalidateFromNetwork(memEntry.detail, memEntry.savedAtMs, url)) {
                    finishDetailRequest(request);
                    return;
                }
            }
        }

        final boolean alreadyBoundOnMain = hasBoundFromMem;
        executor.execute(() -> {
            try {
                if (!isCurrentDetailRequest(request)) return;
                String targetUrl = url;
                String targetFuente = fuente;

                AnimeItem savedFallback = com.example.anime.network.JKAnimeDetailFallback.cached(this, url, requestedTitle);
                if (savedFallback != null) {
                    targetUrl = savedFallback.getDetailUrl();
                    targetFuente = "animeav1";
                    android.util.Log.d("AnimeDetailActivity", "Using saved AnimeAV1 fallback: " + targetUrl);
                }

                // ── RESOLUCIÓN INTELIGENTE: Si se prefiere AnimeAV1 (ej. desde el Calendario) ──
                if (savedFallback == null && "animeav1".equalsIgnoreCase(preferSource) && parentAnimeItem != null) {
                    String animeTitle = parentAnimeItem.getTitulo();
                    if (animeTitle != null && !animeTitle.trim().isEmpty()) {
                        try {
                            android.util.Log.d("AnimeDetailActivity", "Resolviendo AnimeAV1 para: " + animeTitle);
                            AnimeSourceResolver resolver = new AnimeSourceResolver();
                            AnimeItem av1Match = resolver.resolveAnimeAV1Only(animeTitle, true);
                            if (av1Match != null && av1Match.getDetailUrl() != null && av1Match.getDetailUrl().contains("animeav1.com")) {
                                targetUrl = av1Match.getDetailUrl();
                                targetFuente = "animeav1";
                                android.util.Log.d("AnimeDetailActivity", "Match exitoso en AnimeAV1: " + targetUrl);
                            } else {
                                android.util.Log.d("AnimeDetailActivity", "No se encontró en AnimeAV1. Usando fallback de JKAnime: " + url);
                            }
                        } catch (Exception e) {
                            android.util.Log.w("AnimeDetailActivity", "Error al resolver en AnimeAV1: " + e.getMessage());
                        }
                    }
                }

                final String cacheKey = buildDetailCacheKey(targetUrl, targetFuente);
                final String normalizedUrl = normalizeDetailUrlForCache(targetUrl);
                final boolean targetBoundOnMain = alreadyBoundOnMain && targetUrl.equals(url);

                // 1. Revisar caché en memoria
                if (!targetBoundOnMain) {
                    MemoryCachedAnimeDetail memCached = getMemoryCachedAnimeDetail(cacheKey);
                    if (memCached != null && memCached.detail != null) {
                        final String finalTargetUrl = targetUrl;
                        final String finalTargetFuente = targetFuente;
                        runOnUiThread(() -> {
                            if (!isCurrentDetailRequest(request)) return;
                            progress.setVisibility(View.GONE);
                            applyResolvedSource(finalTargetUrl, finalTargetFuente);
                            bindDetail(memCached.detail);
                            if (!seasonUrls.isEmpty()) loadAdditionalSeasons(memCached.detail);
                        });
                        if (!shouldRevalidateFromNetwork(memCached.detail, memCached.savedAtMs, normalizedUrl)) {
                            return;
                        }
                    }
                }

                // 2. Revisar caché persistente (Room)
                boolean shouldFetchFromNetwork = true;
                if (cacheRepository != null) {
                    try {
                        com.example.anime.database.entities.CachedAnimeDetail diskCached =
                                cacheRepository.peekAnimeDetail(normalizedUrl);
                        if (diskCached != null) {
                            if (lastLoadedPosterUrl.isEmpty() && diskCached.posterUrl != null && !diskCached.posterUrl.trim().isEmpty()) {
                                final String cachedPoster = diskCached.posterUrl.trim();
                                final String cachedTitle = diskCached.title != null ? diskCached.title.trim() : "";
                                runOnUiThread(() -> {
                                    if (!isCurrentDetailRequest(request)) return;
                                    if (currentAnimeTitle.isEmpty() && !cachedTitle.isEmpty()) {
                                        currentAnimeTitle = cachedTitle;
                                        applyDynamicTitleStyling(cachedTitle);
                                        tvAnimeTitle.setText(cachedTitle);
                                        collapsingToolbar.setTitle(cachedTitle);
                                    }
                                    if (lastLoadedPosterUrl.isEmpty()) {
                                        currentAnimePoster = cachedPoster;
                                        loadPosterImages(cachedPoster);
                                    }
                                });
                            }
                        }
                        if (diskCached != null && diskCached.jsonData != null && !diskCached.jsonData.isEmpty()) {
                            AnimeDetail diskDetail = GsonInstance.getInstance().fromJson(diskCached.jsonData, AnimeDetail.class);
                            if (diskDetail != null && diskDetail.getSeasons() != null && !diskDetail.getSeasons().isEmpty()) {
                                long diskTimestamp = diskCached.cachedAt > 0 ? diskCached.cachedAt : System.currentTimeMillis();
                                putCachedAnimeDetail(cacheKey, diskDetail, diskTimestamp);
                                if (!targetBoundOnMain) {
                                    final String finalTargetUrl = targetUrl;
                                    final String finalTargetFuente = targetFuente;
                                    runOnUiThread(() -> {
                                        if (!isCurrentDetailRequest(request)) return;
                                        progress.setVisibility(View.GONE);
                                        applyResolvedSource(finalTargetUrl, finalTargetFuente);
                                        bindDetail(diskDetail);
                                        if (!seasonUrls.isEmpty()) loadAdditionalSeasons(diskDetail);
                                    });
                                }
                                shouldFetchFromNetwork = shouldRevalidateFromNetwork(diskDetail, diskTimestamp, normalizedUrl);
                                android.util.Log.d("AnimeDetailActivity", "Detail cache hit (disk): " + normalizedUrl
                                        + " shouldFetchFromNetwork=" + shouldFetchFromNetwork);
                            }
                        }
                    } catch (Exception e) {
                        android.util.Log.w("AnimeDetailActivity", "Error reading detail from persistent cache: " + e.getMessage());
                    }
                }

                if (!shouldFetchFromNetwork) {
                    return;
                }

                // 3. Carga desde red con fallback automático (limpiando caché interna de JKAnime para garantizar datos frescos)
                JKAnimeScraper.invalidateDetailCache(targetUrl);
                if (url != null && !url.equals(targetUrl)) {
                    JKAnimeScraper.invalidateDetailCache(url);
                }

                AnimeDetail detail = null;
                String activeFuente = targetFuente;
                String activeUrl = targetUrl;

                if (com.example.anime.network.AnimeAV1ScheduleIdentity.isSeriesUrl(activeUrl)) {
                    activeFuente = "animeav1";
                    try {
                        detail = AnimeAV1Scraper.getAnimeDetail(activeUrl);
                    } catch (Exception av1Error) {
                        android.util.Log.w("AnimeDetailActivity", "AnimeAV1 scraping falló (" + av1Error.getMessage() + "). Fallback a JKAnime...");
                        detail = null;
                    }
                }

                // Fallback a JKAnime (o AnimeV1 si correspondía originalmente)
                if (detail == null) {
                    activeUrl = url;
                    if ("animev1".equals(fuente) || (url != null && url.toLowerCase().contains("animev1.com"))) {
                        activeFuente = "animev1";
                        detail = AnimeV1Scraper.getAnimeDetail(url);
                    } else {
                        activeFuente = "jkanime";
                        if (com.example.anime.network.JKAnimeDetailFallback.isJkUrl(url)) {
                            com.example.anime.network.JKAnimeDetailFallback.Result loaded =
                                    com.example.anime.network.JKAnimeDetailFallback.load(url, requestedTitle);
                            detail = loaded.detail;
                            activeUrl = loaded.url;
                            activeFuente = loaded.source;
                            com.example.anime.network.JKAnimeDetailFallback.remember(this, url, loaded);
                            if ("animeav1".equals(activeFuente)) {
                                android.util.Log.d("AnimeDetailActivity", "JKAnime fallback loaded from AnimeAV1: " + activeUrl);
                            }
                        } else {
                            AnimeItem jkMatch = new AnimeSourceResolver().resolveJKAnimeOnly(requestedTitle);
                            if (jkMatch == null || !com.example.anime.network.JKAnimeDetailFallback.isJkUrl(jkMatch.getDetailUrl())) {
                                throw new java.io.IOException("No se pudo cargar el detalle de la fuente");
                            }
                            activeUrl = jkMatch.getDetailUrl();
                            JKAnimeScraper.invalidateDetailCache(activeUrl);
                            detail = JKAnimeScraper.getAnimeDetail(activeUrl);
                        }
                    }
                }

                final String finalActiveUrl = activeUrl;
                final String finalActiveFuente = activeFuente;
                final AnimeDetail finalDetail = detail;
                if (!isCurrentDetailRequest(request)) return;

                if (finalDetail != null && finalDetail.getSeasons() != null && !finalDetail.getSeasons().isEmpty()) {
                    long freshTimestamp = System.currentTimeMillis();
                    lastNetworkFetchAtMs = freshTimestamp;
                    putCachedAnimeDetail(buildDetailCacheKey(finalActiveUrl, finalActiveFuente), finalDetail, freshTimestamp);
                    if (cacheRepository != null) {
                        cacheRepository.cacheAnimeDetail(
                                normalizeDetailUrlForCache(finalActiveUrl),
                                finalDetail.getTitle() != null ? finalDetail.getTitle() : "",
                                finalDetail.getPoster() != null ? finalDetail.getPoster() : "",
                                finalDetail.getDescription() != null ? finalDetail.getDescription() : "",
                                GsonInstance.getInstance().toJson(finalDetail),
                                finalActiveFuente,
                                freshTimestamp
                        );
                    }
                    AnimeItem nextTracked = com.example.anime.tracking.WatchTrackingRepository.get(this).reconcile(
                            finalDetail.getTitle(), finalDetail.getPoster(), finalActiveUrl, finalActiveFuente,
                            finalDetail, freshTimestamp, false);
                    if (nextTracked != null) HomeFragment.saveToHistory(this, nextTracked);
                    saveCatalogMetadataIfAppropriate(finalDetail);
                }

                runOnUiThread(() -> {
                    if (!isCurrentDetailRequest(request)) return;
                    progress.setVisibility(View.GONE);
                    applyResolvedSource(finalActiveUrl, finalActiveFuente);
                    if (finalDetail != null && finalDetail.getSeasons() != null && !finalDetail.getSeasons().isEmpty()) {
                        bindDetail(finalDetail);
                        if (!seasonUrls.isEmpty()) loadAdditionalSeasons(finalDetail);
                    } else if (currentDetail == null) {
                        detailRecovery.failed();
                    }
                });
            } catch (Exception e) {
                android.util.Log.e("AnimeDetailActivity", "Error fetching detail", e);
                runOnUiThread(() -> {
                    if (!isCurrentDetailRequest(request)) return;
                    progress.setVisibility(View.GONE);
                    if (currentDetail != null) {
                        android.util.Log.w("AnimeDetailActivity", "Detail refresh failed but cached UI is active");
                        return;
                    }
                    detailRecovery.failed();
                });
            } finally {
                // Keep the load pending until the queued UI result has been applied.
                runOnUiThread(() -> finishDetailRequest(request));
            }
        });
    }

    private void finishDetailRequest(long request) {
        artworkState.finishRequest(request);
        if (!artworkState.isRequestInFlight() && pendingCatalogDetailRefresh != null) {
            Runnable refresh = pendingCatalogDetailRefresh;
            pendingCatalogDetailRefresh = null;
            refresh.run();
        }
    }

    private void showDetailSourceLoading() {
        if (progress != null) progress.setVisibility(View.GONE);
        tvDetailError.setVisibility(View.GONE);
        com.facebook.shimmer.ShimmerFrameLayout skeleton = detailView(R.id.detailSourcesSkeleton);
        skeleton.setVisibility(View.VISIBLE);
        if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) skeleton.startShimmer();
    }

    private void applyResolvedSource(String finalUrl, String finalFuente) {
        if (com.example.anime.network.JKAnimeDetailFallback.isJkUrl(detailUrl)
                && com.example.anime.network.AnimeAV1ScheduleIdentity.isSeriesUrl(finalUrl)) {
            seasonUrls = new ArrayList<>();
            if (parentAnimeItem != null) parentAnimeItem.setSeasonUrls(seasonUrls);
        }
        detailUrl = finalUrl;
        currentAnimeFuente = finalFuente;
        if (parentAnimeItem != null) {
            parentAnimeItem.setDetailUrl(finalUrl);
            parentAnimeItem.setFuente(finalFuente);
        }
    }

    private boolean isCurrentDetailRequest(long request) {
        return !isDestroyed() && !isFinishing() && artworkState.isCurrent(request);
    }

    private boolean isCurrentDetailRequest(long request, AnimeDetail detail) {
        return isCurrentDetailRequest(request) && artworkState.isCurrent(request, detail);
    }

    private String buildDetailCacheKey(String url, String fuente) {
        String source = fuente == null ? detectFuente() : fuente.toLowerCase();
        return source + "|" + normalizeDetailUrlForCache(url);
    }

    private String normalizeDetailUrlForCache(String url) {
        if (url == null) return "";
        String clean = url.trim();
        int queryIdx = clean.indexOf('?');
        if (queryIdx >= 0) clean = clean.substring(0, queryIdx);
        int hashIdx = clean.indexOf('#');
        if (hashIdx >= 0) clean = clean.substring(0, hashIdx);
        return clean.endsWith("/") ? clean : (clean + "/");
    }

    @Nullable
    private MemoryCachedAnimeDetail getMemoryCachedAnimeDetail(String cacheKey) {
        synchronized (DETAIL_CACHE) {
            MemoryCachedAnimeDetail cached = DETAIL_CACHE.get(cacheKey);
            if (cached == null) return null;
            if ((System.currentTimeMillis() - cached.savedAtMs) > DETAIL_CACHE_TTL_MS) {
                DETAIL_CACHE.remove(cacheKey);
                return null;
            }
            if (cached.detail == null || cached.detail.getSeasons() == null || cached.detail.getSeasons().isEmpty()) {
                DETAIL_CACHE.remove(cacheKey);
                return null;
            }
            return cached;
        }
    }

    private void putCachedAnimeDetail(String cacheKey, AnimeDetail detail) {
        putCachedAnimeDetail(cacheKey, detail, System.currentTimeMillis());
    }

    private void putCachedAnimeDetail(String cacheKey, AnimeDetail detail, long savedAtMs) {
        if (detail == null) return;
        boolean hasSeasons = detail.getSeasons() != null && !detail.getSeasons().isEmpty();
        if (!hasSeasons) return;

        long effectiveTime = savedAtMs > 0 ? savedAtMs : System.currentTimeMillis();
        synchronized (DETAIL_CACHE) {
            DETAIL_CACHE.put(cacheKey, new MemoryCachedAnimeDetail(detail, effectiveTime));
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  CARGA OPTIMIZADA DE POSTERS Y BANNERS ULTRA HD (PROGRESIVA)
    // ═══════════════════════════════════════════════════════════════

    private void loadHeroImage(String heroUrl) {
        if (heroUrl == null || heroUrl.trim().isEmpty() || ivAnimeImage == null) return;
        String cleanUrl = heroUrl.trim();

        // Anti-flicker: si ya tenemos la misma imagen cargada en el hero, no reiniciar Glide
        if (cleanUrl.equals(lastLoadedHeroUrl) && ivAnimeImage.getDrawable() != null) {
            return;
        }

        boolean isFirstLoad = (lastLoadedHeroUrl == null || lastLoadedHeroUrl.isEmpty());
        lastLoadedHeroUrl = cleanUrl;

        com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> req = Glide.with(this)
                .load(cleanUrl)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .disallowHardwareConfig() // El cristal del botón toma una muestra del banner con Canvas.
                .dontTransform() // Validar proporcion original; el ImageView mantiene su recorte visual.
                .listener(new RequestListener<Drawable>() {
                    @Override public boolean onLoadFailed(@Nullable GlideException error, Object model,
                            Target<Drawable> target, boolean first) {
                        rejectBanner(cleanUrl);
                        return true;
                    }
                    @Override public boolean onResourceReady(Drawable image, Object model, Target<Drawable> target,
                            DataSource source, boolean first) {
                        if (!cleanUrl.equals(artworkState.hero())) return true;
                        if (cleanUrl.equals(artworkState.poster())
                                && !DetailArtworkState.isPortrait(image.getIntrinsicWidth(), image.getIntrinsicHeight())) {
                            rejectPoster(cleanUrl);
                            return true;
                        }
                        if (cleanUrl.equals(artworkState.banner()) && image.getIntrinsicWidth() < image.getIntrinsicHeight()) {
                            rejectBanner(cleanUrl);
                            return true;
                        }
                        return false;
                    }
                });

        if (isFirstLoad) {
            req = req.placeholder(R.drawable.bg_poster_placeholder);
        } else {
            // Actualización progresiva a Ultra HD: transición suave de crossfade sobre la imagen previa
            req = req.transition(DrawableTransitionOptions.withCrossFade(450));
        }

        req.error(R.drawable.bg_poster_placeholder)
                .into(ivAnimeImage);
    }

    private void rejectBanner(String failedUrl) {
        if (isDestroyed() || isFinishing() || !failedUrl.equals(artworkState.banner())) return;
        artworkState.failBanner(failedUrl);
        lastLoadedHeroUrl = "";
        ivAnimeImage.post(() -> {
            if (!isDestroyed() && !isFinishing()) loadHeroImage(artworkState.hero());
        });
    }

    private void loadPosterCardImage(String posterUrl) {
        if (com.example.anime.utils.ArtworkUrls.isTemporary(posterUrl)
                && !com.example.anime.utils.ArtworkUrls.isUsable(posterUrl)) {
            pendingPosterRecoveryUrl = posterUrl;
            recoverDetailPoster(posterUrl);
        }
        String cleanUrl = artworkState.offerPoster(posterUrl);
        currentAnimePoster = cleanUrl;
        if (currentDetail != null) currentDetail.setPoster(cleanUrl);
        if (cleanUrl.isEmpty() || ivPosterSmall == null) return;

        // Anti-flicker: si ya tenemos la misma imagen en la tarjeta flotante, no reiniciar Glide
        if (cleanUrl.equals(lastLoadedPosterUrl) && ivPosterSmall.getDrawable() != null) {
            return;
        }

        lastLoadedPosterUrl = cleanUrl;

        com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> req = Glide.with(this)
                .load(cleanUrl)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .dontTransform() // Evitar que centerCrop oculte una imagen horizontal al listener.
                .placeholder(R.drawable.bg_poster_placeholder)
                .listener(new RequestListener<Drawable>() {
                    @Override public boolean onLoadFailed(@Nullable GlideException error, Object model,
                            Target<Drawable> target, boolean first) {
                        rejectPoster(cleanUrl);
                        return true;
                    }
                    @Override public boolean onResourceReady(Drawable image, Object model, Target<Drawable> target,
                            DataSource source, boolean first) {
                        if (!cleanUrl.equals(artworkState.poster())) return true;
                        if (!DetailArtworkState.isPortrait(image.getIntrinsicWidth(), image.getIntrinsicHeight())) {
                            rejectPoster(cleanUrl);
                            return true;
                        }
                        return false;
                    }
                });

        req.error(R.drawable.bg_poster_placeholder)
                .into(ivPosterSmall);
    }

    private void rejectPoster(String failedUrl) {
        if (isDestroyed() || isFinishing() || !failedUrl.equals(artworkState.poster())) return;
        final String next = artworkState.failPoster(failedUrl);
        currentAnimePoster = next;
        if (currentDetail != null) currentDetail.setPoster(next);
        lastLoadedPosterUrl = "";
        // Glide no permite iniciar otra carga dentro de su listener.
        ivPosterSmall.post(() -> {
            if (isDestroyed() || isFinishing() || !next.equals(artworkState.poster())) return;
            if (next.isEmpty()) ivPosterSmall.setImageResource(R.drawable.bg_poster_placeholder);
            else loadPosterCardImage(next);
            if (artworkState.banner().isEmpty()) {
                lastLoadedHeroUrl = "";
                if (artworkState.hero().isEmpty()) {
                    Glide.with(this).clear(ivAnimeImage);
                    ivAnimeImage.setImageResource(R.color.background_dark);
                } else loadHeroImage(artworkState.hero());
            }
            if (next.isEmpty()) recoverDetailPoster(failedUrl);
            if (currentDetail != null) persistDetailToCache(currentDetail);
        });
    }

    private void loadPosterImages(String posterUrl) {
        loadPosterImages(posterUrl, null);
    }

    private void loadPosterImages(String posterUrl, @Nullable String coverUrl) {
        loadPosterCardImage(posterUrl);
        artworkState.offerBanner(coverUrl);
        loadHeroImage(artworkState.hero());
    }

    private void recoverDetailPoster(String failedUrl) {
        if (currentDetail == null || artworkRecoveryRequested || isDestroyed() || isFinishing()) return;
        artworkRecoveryRequested = true;
        final AnimeDetail detail = currentDetail;
        final long request = artworkState.requestId();
        AnimeItem anime = new AnimeItem(currentAnimeTitle, "", failedUrl, detailUrl, 0);
        anime.setFuente(currentAnimeFuente);
        if (parentAnimeItem != null) anime.setKitsuAnimeId(parentAnimeItem.getKitsuAnimeId());
        executor.execute(() -> {
            List<String> candidates = com.example.anime.network.PosterRecovery.candidates(anime, failedUrl);
            runOnUiThread(() -> {
                if (!isCurrentDetailRequest(request, detail)) return;
                for (String candidate : candidates) artworkState.offerPoster(candidate);
                String poster = artworkState.poster();
                if (poster.isEmpty()) return;
                lastLoadedPosterUrl = "";
                loadPosterImages(poster, artworkState.banner());
                detail.setPoster(artworkState.poster());
                persistDetailToCache(detail);
            });
        });
    }

    // ═══════════════════════════════════════════════════════════════
    //  BIND DETAIL
    // ═══════════════════════════════════════════════════════════════

    private void bindDetail(AnimeDetail detail) {
        detailRecovery.reset();
        com.facebook.shimmer.ShimmerFrameLayout skeleton = detailView(R.id.detailSourcesSkeleton);
        skeleton.stopShimmer();
        skeleton.setVisibility(View.GONE);
        detailView(R.id.detailSourceRecoveryActions).setVisibility(View.GONE);
        tvDetailError.setVisibility(View.GONE);
        currentDetail = detail;
        if (btnDownloadSeason != null) btnDownloadSeason.setEnabled(detail.getSeasons() != null && !detail.getSeasons().isEmpty());
        artworkState.bind(detail);
        boolean migratedArtwork = false;
        if (detail.getPoster() != null && !detail.getPoster().isEmpty()
                && !DetailArtworkState.isPosterUrl(detail.getPoster())) {
            if (detail.getCover() == null || detail.getCover().isEmpty()) detail.setCover(detail.getPoster());
            detail.setPoster("");
            migratedArtwork = true;
        }

        String resolvedTitle = detail.getTitle() != null ? detail.getTitle().trim() : "";
        if (resolvedTitle.isEmpty() && parentAnimeItem != null && parentAnimeItem.getTitulo() != null) {
            resolvedTitle = parentAnimeItem.getTitulo().trim();
        }
        if (resolvedTitle.isEmpty()) {
            resolvedTitle = buildTitleFromDetailUrl(detailUrl);
        }

        String resolvedPoster = detail.getPoster() != null ? detail.getPoster().trim() : "";
        if (resolvedPoster.isEmpty()) resolvedPoster = DetailArtworkState.posterFor(parentAnimeItem);

        final String animeTitle  = resolvedTitle;
        final String animePoster = artworkState.offerPoster(resolvedPoster);
        detail.setPoster(animePoster);
        final String animeFuente = (currentAnimeFuente != null && !currentAnimeFuente.isEmpty())
                ? currentAnimeFuente : detectFuente();
        currentAnimeTitle = animeTitle;
        currentAnimePoster = animePoster;
        currentAnimeFuente = animeFuente;

        prepareEpisodesForDisplay(detail, animePoster, animeFuente);

        // ── Título ────────────────────────────────────────────────
        applyDynamicTitleStyling(animeTitle);
        tvAnimeTitle.setText(animeTitle);
        collapsingToolbar.setTitle(animeTitle);

        // ── Imágenes (hero + poster) ──────────────────────────────
        String resolvedCover = detail.getCover() != null ? detail.getCover().trim() : "";
        if (!animePoster.isEmpty() || !resolvedCover.isEmpty()) {
            loadPosterImages(animePoster, resolvedCover);
        }
        if (animePoster.isEmpty()) {
            if (com.example.anime.utils.ArtworkUrls.isTemporary(resolvedPoster)) {
                pendingPosterRecoveryUrl = resolvedPoster;
            }
            if (!pendingPosterRecoveryUrl.isEmpty()
                    || parentAnimeItem != null && !parentAnimeItem.getKitsuAnimeId().isEmpty()) {
                recoverDetailPoster(pendingPosterRecoveryUrl);
            }
        }
        if (migratedArtwork) persistDetailToCache(detail);

        // ── Sinopsis ──────────────────────────────────────────────
        String desc = detail.getDescription();
        if (desc != null && !desc.isEmpty() && !desc.equals("Sin sinopsis disponible")) {
            tvAnimeSynopsis.setText(desc);
            layoutSynopsisOuter.setVisibility(View.VISIBLE);
            // Ocultar "Ver más" si el texto es corto
            tvAnimeSynopsis.post(() -> {
                if (tvAnimeSynopsis.getLineCount() <= SYNOPSIS_MAX_LINES) {
                    tvSynopsisToggle.setVisibility(View.GONE);
                }
            });
        } else {
            layoutSynopsisOuter.setVisibility(View.GONE);
        }

        // ── Badge de Audio Real (Dob | Sub, Dob, Sub) ─────────────
        if (tvLatinoBadge != null) tvLatinoBadge.setVisibility(View.GONE);
        resolveAudioBadge(detail);

        // ── Metadatos Enriquecidos (AniList: Puntaje, Géneros) ──
        if (detail.getScore() != null && !detail.getScore().isEmpty()) {
            if (tvDetailScore != null) tvDetailScore.setText(detail.getScore());
        } else if (tvDetailScore != null) {
            tvDetailScore.setText("⭐ --");
        }
        // ── Estado (En emisión / Finalizado) ──────────────────────
        if (detail.getStatusText() != null && !detail.getStatusText().trim().isEmpty()) {
            applyStatus(detail.getStatusText());
        } else {
            applyStatus("--");
        }
        resolveCatalogMetadata(detail);
        if (detail.getGenres() != null && !detail.getGenres().isEmpty()) {
            renderGenreChips(detail.getGenres());
        }
        resolveAniListMetadata(detail);

        // ── Episodios y Estadísticas ──────────────────────────────
        List<Season> seasons = detail.getSeasons();
        int totalEps = 0;
        if (seasons != null) {
            for (Season s : seasons) {
                if (s != null && s.getEpisodes() != null) totalEps += s.getEpisodes().size();
            }
        }

        if (totalEps > 0) {
            if (tvEpisodeCount != null) tvEpisodeCount.setText(String.valueOf(totalEps));
        } else if (tvEpisodeCount != null) {
            tvEpisodeCount.setText("--");
        }
        if (layoutStats != null) layoutStats.setVisibility(View.VISIBLE);
        View recommend = detailView(R.id.detailRecommendCommunity);
        recommend.setVisibility(View.VISIBLE);
        recommend.setOnClickListener(view -> com.example.anime.community.CommunityRecommendation.show(
                this, animeTitle, detailUrl, animePoster));

        if (seasons == null || seasons.isEmpty()) {
            currentDetail = null;
            detailRecovery.failed();
            if (layoutPrimaryAction != null) layoutPrimaryAction.setVisibility(View.GONE);
            return;
        }

        refreshPrimaryAction(detail.getSeasons(), animeTitle, animePoster, animeFuente);
        maybeMarkCompleted(detail, animeTitle, animePoster, animeFuente);

        // ── FAB favorito y Botón favorito flotante ───────────────
        final AnimeItem favItem = new AnimeItem(animeTitle, "", animePoster, detailUrl, 0);
        favItem.setFuente(animeFuente);
        favItem.setAnime(true);
        currentFavItem = favItem;
        updateFabIcon(favItem);

        fabFavorite.setOnClickListener(v -> handleFavoriteToggle());
        if (btnFloatingFavorite != null) {
            btnFloatingFavorite.setOnClickListener(v -> handleFavoriteToggle());
        }

        // ── Adapter episodios ─────────────────────────────────────
        if (seasonAdapter != null) episodePageState = seasonAdapter.savePageState();
        Bundle scrollToRestore = pendingDetailScroll != null ? pendingDetailScroll
                : DetailScrollPosition.capture(rvSeasons, contentRows.getItemCount(), seasonAdapter);
        pendingDetailScroll = null;
        SeasonAdapter previousSeasons = seasonAdapter;
        if (previousSeasons != null) previousSeasons.close();
        seasonAdapter = new SeasonAdapter(this, seasons,
            // Click en episodio → abrir EpisodeDetailActivity
            episode -> {
                if (episode == null || episode.getDetailUrl() == null) return;
                AnimeItem epItem = itemForEpisode(episode, animeTitle, animePoster, animeFuente);
                ContinueWatchingManager.openEpisode(AnimeDetailActivity.this, epItem);
            },
            // Checker de episodio visto → WatchedManager
            episodeUrl -> WatchedManager.isWatched(this, episodeUrl, animeTitle),
            animeTitle,
            animePoster,
            (episode, markAsWatched) -> handleEpisodeWatchedToggle(episode, markAsWatched)
        );
        seasonAdapter.setDownloadActions(new com.example.anime.adapters.EpisodeAdapter.DownloadActions() {
            @Override public String status(Episode episode) {
                return com.example.anime.offline.OfflineDownloads.get(AnimeDetailActivity.this).statusForEpisode(episode.getDetailUrl());
            }
            @Override public boolean canPlay(Episode episode) {
                return com.example.anime.offline.OfflineDownloads.get(AnimeDetailActivity.this).findEpisode(episode.getDetailUrl(), null) != null;
            }
            @Override public void download(Episode episode) {
                chooseEpisodeDownloadLanguage(itemForEpisode(episode, animeTitle, animePoster, animeFuente));
            }
            @Override public void play(Episode episode) { playDownloadedEpisode(episode.getDetailUrl(), null); }
        });
        seasonAdapter.restorePageState(episodePageState);
        SeasonAdapter currentSeasons = seasonAdapter;
        seasonAdapter.setOnPageChangedListener(key -> rvSeasons.post(() -> {
            int position = currentSeasons.positionOf(key);
            if (position >= 0 && !isFinishing() && !isDestroyed() && seasonAdapter == currentSeasons) {
                rvSeasons.stopScroll();
                ((LinearLayoutManager) rvSeasons.getLayoutManager()).scrollToPositionWithOffset(contentRows.getItemCount() + position, dpToPx(12));
            }
        }));
        if (previousSeasons != null) detailRows.removeAdapter(previousSeasons.asAdapter());
        detailRows.addAdapter(seasonAdapter.asAdapter());
        DetailScrollPosition.restore(rvSeasons, contentRows.getItemCount(), seasonAdapter, scrollToRestore);

        // ── Relacionados (solo para AnimeAV1) ────────────────────
        if ("animeav1".equals(animeFuente)) {
            bindRelated(detail, animeFuente);
        }

        // ── Detectar siguiente episodio para Continuar viendo ────
        if (!continueWatchingCheckDone) {
            checkAndAddNextEpisodeToContinueWatching();
            continueWatchingCheckDone = true;
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  RELACIONADOS — precuela / secuela
    // ═══════════════════════════════════════════════════════════════

    private AnimeItem itemForEpisode(Episode episode, String title, String poster, String source) {
        AnimeItem item = new AnimeItem(title, episode.getTitle() != null ? episode.getTitle()
                : (episode.getEpisodeNumber() != null ? "Episodio " + episode.getEpisodeNumber() : "Episodio"),
                poster, episode.getDetailUrl(), 0);
        attachEpisodeArtwork(item, episode, poster);
        item.setFuente(source != null && !source.isEmpty() ? source
                : (parentAnimeItem != null && parentAnimeItem.getFuente() != null ? parentAnimeItem.getFuente() : "jkanime"));
        return item;
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void chooseEpisodeDownloadLanguage(AnimeItem item) {
        com.example.anime.offline.OfflineDownloads store = com.example.anime.offline.OfflineDownloads.get(this);
        com.example.anime.offline.OfflineSeasonPackages.Pack pack = findDownloadPackage(item.getDetailUrl());
        store.whenReady(() -> {
            if (isFinishing() || isDestroyed()) return;
            String[] codes = {"es", "ja"};
            String[] labels = {getString(R.string.offline_language_spanish), getString(R.string.offline_language_japanese)};
            for (int i = 0; i < codes.length; i++) {
                androidx.media3.exoplayer.offline.Download existing = store.findDownload(item.getDetailUrl(), codes[i]);
                if (existing != null) labels[i] += " · " + store.status(existing);
            }
            int preferred = new com.example.anime.player.PlayerLanguageManager(this).isSpanish() ? 0 : 1;
            com.example.anime.offline.OfflineDownloadLanguageDialog.show(this, labels, preferred, selected -> {
                        if (playDownloadedEpisode(item.getDetailUrl(), codes[selected])) return;
                        requestDownloadNotifications();
                        String key = pack == null ? com.example.anime.offline.OfflineSeasonPackages.fallbackKey(item) : pack.key;
                        store.enqueue(item, key, pack == null ? "" : pack.label, codes[selected], downloadHeight(), error -> {
                            if (isFinishing() || isDestroyed()) return;
                            Toast.makeText(this, error == null ? getString(R.string.offline_added) : error, Toast.LENGTH_LONG).show();
                            downloadsChanged.run();
                        });
                    });
        });
    }

    private int downloadHeight() {
        com.example.anime.video.VideoQualityManager.Quality quality = new com.example.anime.video.VideoQualityManager(this).getSelectedQuality();
        return quality == com.example.anime.video.VideoQualityManager.Quality.QUALITY_AUTO ? 720
                : quality == com.example.anime.video.VideoQualityManager.Quality.QUALITY_420P ? 480 : quality.height;
    }

    private void requestDownloadNotifications() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 2401);
    }

    private List<com.example.anime.offline.OfflineSeasonPackages.Pack> downloadPackages() {
        List<com.example.anime.offline.OfflineSeasonPackages.Pack> packs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (currentDetail == null || currentDetail.getSeasons() == null) return packs;
        for (Season season : currentDetail.getSeasons()) {
            for (com.example.anime.offline.OfflineSeasonPackages.Pack pack : com.example.anime.offline.OfflineSeasonPackages.split(season)) {
                if (seen.add(pack.key)) packs.add(pack);
            }
        }
        return packs;
    }

    private com.example.anime.offline.OfflineSeasonPackages.Pack findDownloadPackage(String episodeUrl) {
        String normalized = WatchedManager.normalize(episodeUrl);
        for (com.example.anime.offline.OfflineSeasonPackages.Pack pack : downloadPackages())
            for (Episode episode : pack.episodes)
                if (normalized.equals(WatchedManager.normalize(episode.getDetailUrl()))) return pack;
        return null;
    }

    private void chooseSeasonDownload() {
        if (!loadingSeasonUrls.isEmpty()) { Toast.makeText(this, R.string.offline_package_loading, Toast.LENGTH_SHORT).show(); return; }
        List<com.example.anime.offline.OfflineSeasonPackages.Pack> packs = downloadPackages();
        if (packs.isEmpty()) { Toast.makeText(this, R.string.offline_package_empty, Toast.LENGTH_SHORT).show(); return; }
        if (packs.size() == 1) { choosePackageDownloadLanguage(packs.get(0)); return; }
        String[] labels = new String[packs.size()];
        for (int i = 0; i < packs.size(); i++) labels[i] = getString(R.string.offline_package_choice, packs.get(i).label, packs.get(i).episodes.size());
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(R.string.offline_choose_package)
                .setItems(labels, (dialog, which) -> choosePackageDownloadLanguage(packs.get(which)))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void choosePackageDownloadLanguage(com.example.anime.offline.OfflineSeasonPackages.Pack pack) {
        List<AnimeItem> items = new ArrayList<>();
        for (Episode episode : pack.episodes) items.add(itemForEpisode(episode, currentAnimeTitle, currentAnimePoster, currentAnimeFuente));
        String[] codes = {"es", "ja"};
        String[] labels = {getString(R.string.offline_language_spanish), getString(R.string.offline_language_japanese)};
        int preferred = new com.example.anime.player.PlayerLanguageManager(this).isSpanish() ? 0 : 1;
        com.example.anime.offline.OfflineDownloadLanguageDialog.show(this,
                getString(R.string.offline_package_choice, pack.label, items.size()), labels, preferred, selected -> {
                    requestDownloadNotifications();
                    com.example.anime.offline.OfflineDownloads.get(this).enqueuePackage(items, pack.key, pack.label, codes[selected], downloadHeight(),
                            (added, skipped, failed, error) -> {
                                if (isFinishing() || isDestroyed()) return;
                                Toast.makeText(this, error == null ? getString(R.string.offline_batch_result, added, skipped, failed) : error, Toast.LENGTH_LONG).show();
                                downloadsChanged.run();
                            });
                });
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private boolean playDownloadedEpisode(String episodeUrl, String language) {
        com.example.anime.offline.OfflineDownloads store = com.example.anime.offline.OfflineDownloads.get(this);
        boolean anyLanguage = language == null;
        if (language == null) language = new com.example.anime.player.PlayerLanguageManager(this).getCurrentLanguage();
        androidx.media3.exoplayer.offline.Download download = store.findEpisode(episodeUrl, language);
        if (download == null && anyLanguage) download = store.findEpisode(episodeUrl, null);
        if (download == null) return false;
        startActivity(com.example.anime.offline.OfflineDownloads.playbackIntent(this, download));
        return true;
    }

    private void prepareEpisodesForDisplay(AnimeDetail detail, String animePoster, String animeFuente) {
        if (detail == null || detail.getSeasons() == null) return;

        String posterFallback = animePoster != null ? animePoster.trim() : "";
        if (posterFallback.isEmpty() && detail.getPoster() != null) {
            posterFallback = detail.getPoster().trim();
        }
        if (posterFallback.isEmpty() && detail.getCover() != null) {
            posterFallback = detail.getCover().trim();
        }

        boolean isJkAnimeSource = isFromJkAnimeSource(animeFuente);
        boolean isAnimeAV1 = "animeav1".equalsIgnoreCase(animeFuente)
                || (detailUrl != null && detailUrl.toLowerCase().contains("animeav1.com"));

        String av1MediaId = null;
        if (isAnimeAV1) {
            if (!posterFallback.isEmpty()) {
                Matcher m = Pattern.compile("/(?:covers|backdrops)/(\\d+)").matcher(posterFallback);
                if (m.find()) av1MediaId = m.group(1);
            }
            if (av1MediaId == null && detail.getCover() != null) {
                Matcher m = Pattern.compile("/(?:covers|backdrops)/(\\d+)").matcher(detail.getCover());
                if (m.find()) av1MediaId = m.group(1);
            }
        }

        for (Season season : detail.getSeasons()) {
            if (season == null || season.getEpisodes() == null) continue;

            for (Episode episode : season.getEpisodes()) {
                if (episode == null) continue;

                if ((episode.getTitle() == null || episode.getTitle().trim().isEmpty())
                        && episode.getEpisodeNumber() != null
                        && !episode.getEpisodeNumber().trim().isEmpty()) {
                    episode.setTitle("Episodio " + episode.getEpisodeNumber().trim());
                }

                String episodeThumbnail = episode.getThumbnail();

                // ── Reparar preview de JKAnime a URL real del CDN ────
                if (episodeThumbnail != null && episodeThumbnail.contains("jkvideo_") && !episodeThumbnail.contains("cdn.jkdesa.com")) {
                    int idx = episodeThumbnail.lastIndexOf("jkvideo_");
                    episodeThumbnail = "https://cdn.jkdesa.com/assets/images/animes/video/image_thumb/" + episodeThumbnail.substring(idx);
                    episode.setThumbnail(episodeThumbnail);
                }

                // ── Asignar screenshot para AnimeAV1 ────────────────
                if (isAnimeAV1 && av1MediaId != null && episode.getEpisodeNumberInt() > 0) {
                    if (episodeThumbnail == null || episodeThumbnail.trim().isEmpty() || episodeThumbnail.equals(posterFallback)) {
                        episodeThumbnail = "https://cdn.animeav1.com/screenshots/" + av1MediaId + "/" + episode.getEpisodeNumberInt() + ".jpg";
                        episode.setThumbnail(episodeThumbnail);
                    }
                }

                boolean missingThumbnail = episodeThumbnail == null || episodeThumbnail.trim().isEmpty();
                boolean brokenJkPreview = !missingThumbnail
                        && isJkAnimeSource
                        && isLikelyBrokenJkPreview(episodeThumbnail);

                if (missingThumbnail || brokenJkPreview) {
                    if (!posterFallback.isEmpty()) {
                        episode.setThumbnail(posterFallback);
                    }
                }
            }
        }
    }

    private void attachEpisodeArtwork(AnimeItem item, Episode episode, String poster) {
        if (item == null) return;
        item.setAnimePosterUrl(poster);
        if (episode == null) return;
        String preview = com.example.anime.utils.EpisodeImageUrls.normalize(
                episode.getThumbnail(), episode.getDetailUrl());
        String normalizedPoster = com.example.anime.utils.EpisodeImageUrls.normalize(
                poster, episode.getDetailUrl());
        if (!preview.isEmpty() && !preview.equals(normalizedPoster)) {
            item.setEpisodeThumbnailUrl(preview);
        }
        item.setImagenUrl(item.getEffectiveImageUrl());
    }

    private boolean isFromJkAnimeSource(String animeFuente) {
        if (animeFuente == null) return true;
        String source = animeFuente.trim().toLowerCase(Locale.ROOT);
        return source.isEmpty() || "jkanime".equals(source);
    }

    private boolean isLikelyBrokenJkPreview(String thumbnail) {
        if (thumbnail == null) return false;
        String value = thumbnail.trim();
        if (value.isEmpty()) return false;

        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("jkanime.net/jkvideo_") || lower.startsWith("jkvideo_") || lower.startsWith("/jkvideo_")) {
            return true;
        }

        if (lower.startsWith("http://")
                || lower.startsWith("https://")
                || lower.startsWith("content://")
                || lower.startsWith("android.resource://")
                || lower.startsWith("file://")
                || lower.startsWith("data:image/")) {
            return false;
        }

        int queryIndex = lower.indexOf('?');
        if (queryIndex >= 0) {
            lower = lower.substring(0, queryIndex);
        }

        return lower.endsWith(".jpg")
                || lower.endsWith(".jpeg")
                || lower.endsWith(".png")
                || lower.endsWith(".webp");
    }

    private void handleEpisodeWatchedToggle(Episode episode, boolean markAsWatched) {
        if (episode == null || episode.getDetailUrl() == null || episode.getDetailUrl().trim().isEmpty()) return;
        String epUrl = WatchedManager.cleanUrl(episode.getDetailUrl());
        if (epUrl.isEmpty()) return;

        AnimeItem epItem = new AnimeItem(
                currentAnimeTitle,
                episode.getTitle() != null && !episode.getTitle().trim().isEmpty()
                        ? episode.getTitle().trim()
                        : (episode.getEpisodeNumber() != null && !episode.getEpisodeNumber().trim().isEmpty()
                            ? "Episodio " + episode.getEpisodeNumber().trim()
                            : "Episodio"),
                currentAnimePoster,
                epUrl,
                0
        );
        attachEpisodeArtwork(epItem, episode, currentAnimePoster);
        epItem.setFuente(parentAnimeItem != null && parentAnimeItem.getFuente() != null
                ? parentAnimeItem.getFuente() : currentAnimeFuente);

        if (markAsWatched) {
            // 1. Marcar como visto y limpiar progreso guardado
            WatchedManager.markWatched(this, epUrl, currentAnimeTitle);
            ContinueWatchingManager.clearSavedProgress(this, epUrl);
            WatchedHistoryManager.addWatchedEpisode(this, epItem, 0L);

            // 2. Buscar el siguiente episodio no visto en el anime
            Episode nextUnwatched = null;
            if (currentDetail != null && currentDetail.getSeasons() != null) {
                for (Season s : currentDetail.getSeasons()) {
                    if (s == null || s.getEpisodes() == null) continue;
                    for (Episode e : s.getEpisodes()) {
                        if (e == null || e.getDetailUrl() == null || e.getDetailUrl().trim().isEmpty()) continue;
                        String cleanEUrl = WatchedManager.cleanUrl(e.getDetailUrl());
                        if (!WatchedManager.isWatched(this, cleanEUrl, currentAnimeTitle)) {
                            nextUnwatched = e;
                            break;
                        }
                    }
                    if (nextUnwatched != null) break;
                }
            }

            if (nextUnwatched != null) {
                String nextCleanUrl = WatchedManager.cleanUrl(nextUnwatched.getDetailUrl());
                String nextLabel = nextUnwatched.getTitle() != null && !nextUnwatched.getTitle().trim().isEmpty()
                        ? nextUnwatched.getTitle().trim()
                        : (nextUnwatched.getEpisodeNumber() != null && !nextUnwatched.getEpisodeNumber().trim().isEmpty()
                            ? "Episodio " + nextUnwatched.getEpisodeNumber().trim()
                            : "Episodio");
                AnimeItem nextItem = new AnimeItem(
                        currentAnimeTitle,
                        nextLabel,
                        currentAnimePoster,
                        nextCleanUrl,
                        0
                );
                attachEpisodeArtwork(nextItem, nextUnwatched, currentAnimePoster);
                nextItem.setFuente(parentAnimeItem != null && parentAnimeItem.getFuente() != null
                        ? parentAnimeItem.getFuente() : currentAnimeFuente);

                // Quitar el episodio actual del historial CW y guardar el nuevo siguiente episodio
                HomeFragment.removeFromHistory(this, epItem);
                HomeFragment.saveToHistory(this, nextItem);
            } else {
                // Si ya no hay episodios pendientes, quitar de Continuar Viendo y marcar completado si corresponde
                HomeFragment.removeFromHistory(this, epItem);
                if (currentDetail != null && currentDetail.getSeasons() != null) {
                    maybeMarkCompleted(currentDetail, currentAnimeTitle, currentAnimePoster, currentAnimeFuente);
                }
            }

            Toast.makeText(this, "✓ Marcado como visto", Toast.LENGTH_SHORT).show();
        } else {
            // 1. Desmarcar como visto
            WatchedManager.unmarkWatched(this, epUrl, currentAnimeTitle);

            // 2. Buscar el primer episodio no visto en orden para reanudar
            Episode firstUnwatched = null;
            if (currentDetail != null && currentDetail.getSeasons() != null) {
                for (Season s : currentDetail.getSeasons()) {
                    if (s == null || s.getEpisodes() == null) continue;
                    for (Episode e : s.getEpisodes()) {
                        if (e == null || e.getDetailUrl() == null || e.getDetailUrl().trim().isEmpty()) continue;
                        String cleanEUrl = WatchedManager.cleanUrl(e.getDetailUrl());
                        if (!WatchedManager.isWatched(this, cleanEUrl, currentAnimeTitle)) {
                            firstUnwatched = e;
                            break;
                        }
                    }
                    if (firstUnwatched != null) break;
                }
            }

            if (firstUnwatched != null) {
                String unwatchedCleanUrl = WatchedManager.cleanUrl(firstUnwatched.getDetailUrl());
                String unwatchedLabel = firstUnwatched.getTitle() != null && !firstUnwatched.getTitle().trim().isEmpty()
                        ? firstUnwatched.getTitle().trim()
                        : (firstUnwatched.getEpisodeNumber() != null && !firstUnwatched.getEpisodeNumber().trim().isEmpty()
                            ? "Episodio " + firstUnwatched.getEpisodeNumber().trim()
                            : "Episodio");
                AnimeItem resumeItem = new AnimeItem(
                        currentAnimeTitle,
                        unwatchedLabel,
                        currentAnimePoster,
                        unwatchedCleanUrl,
                        0
                );
                attachEpisodeArtwork(resumeItem, firstUnwatched, currentAnimePoster);
                resumeItem.setFuente(parentAnimeItem != null && parentAnimeItem.getFuente() != null
                        ? parentAnimeItem.getFuente() : currentAnimeFuente);
                HomeFragment.saveToHistory(this, resumeItem);
            }

            Toast.makeText(this, "Episodio desmarcado", Toast.LENGTH_SHORT).show();
        }

        // 3. Refrescar estado visual de los episodios
        if (seasonAdapter != null) {
            seasonAdapter.refreshEpisodeStatuses();
        }

        // 4. Refrescar botón principal de continuar viendo
        if (currentDetail != null && currentDetail.getSeasons() != null) {
            refreshPrimaryAction(currentDetail.getSeasons(), currentAnimeTitle, currentAnimePoster, currentAnimeFuente);
        }
    }

    private void refreshPrimaryAction(List<Season> seasons, String animeTitle, String animePoster, String animeFuente) {
        if (btnPrimaryAction == null || layoutPrimaryAction == null || detailUrl == null || detailUrl.isEmpty()) {
            return;
        }

        ContinueWatchingManager.ResumeTarget target = ContinueWatchingManager.resolveResumeTarget(
                this,
                detailUrl,
                animeTitle,
                animePoster,
                animeFuente,
                seasons
        );

        if (target == null || target.getEpisodeItem() == null) {
            layoutPrimaryAction.setVisibility(View.GONE);
            hideFloatingBar(false);
            return;
        }

        layoutPrimaryAction.setVisibility(View.VISIBLE);
        AnimeItem episodeItem = target.getEpisodeItem();
        String episodeLabel = ContinueWatchingManager.buildEpisodeShortLabel(episodeItem);

        String actionText;
        if (target.hasProgress()) {
            actionText = getString(R.string.detail_continue_watching_episode, episodeLabel);
            tvPrimaryActionHint.setText(getString(
                    R.string.detail_resume_exact_point,
                    ContinueWatchingManager.formatTime(target.getProgressMs())
            ));
        } else if (target.isFromHistory()) {
            actionText = getString(R.string.detail_continue_watching_episode, episodeLabel);
            tvPrimaryActionHint.setText(getString(R.string.detail_resume_pending_episode));
        } else {
            actionText = getString(R.string.detail_watch_now);
            tvPrimaryActionHint.setText(getString(R.string.detail_start_first_episode));
        }

        btnPrimaryAction.setText(actionText);
        btnPrimaryAction.setOnClickListener(v -> ContinueWatchingManager.openEpisode(this, episodeItem));

        if (btnFloatingPrimaryAction != null) {
            btnFloatingPrimaryAction.setText(actionText);
            btnFloatingPrimaryAction.setOnClickListener(v -> ContinueWatchingManager.openEpisode(this, episodeItem));
        }

        rvSeasons.post(this::checkFloatingBarVisibility);
    }

    private void maybeMarkCompleted(AnimeDetail currentDetail, String animeTitle, String animePoster, String animeFuente) {
        if (currentDetail == null) return;
        AnimeItem completed = new AnimeItem(animeTitle, "Completado", animePoster, detailUrl, 0);
        completed.setAnime(true);
        completed.setFuente(animeFuente);
        CompletedManager.requestValidation(this, completed, currentDetail);
    }

    private void checkAndAddNextEpisodeToContinueWatching() {
        // Only refresh the current projection. Network observations reconcile independently.
        if (currentDetail == null) return;
        refreshPrimaryAction(currentDetail.getSeasons(), currentAnimeTitle, currentAnimePoster, currentAnimeFuente);
    }

    private void bindRelated(AnimeDetail detail, String fuente) {
        List<AnimeDetail.RelatedAnime> related = detail.getRelated();
        if (related == null || related.isEmpty()) {
            layoutRelated.setVisibility(View.GONE);
            return;
        }

        llRelatedItems.removeAllViews();
        layoutRelated.setVisibility(View.VISIBLE);

        for (AnimeDetail.RelatedAnime rel : related) {
            android.view.View itemView = LayoutInflater.from(this)
                    .inflate(R.layout.item_related_anime, llRelatedItems, false);

            TextView tvType  = itemView.findViewById(R.id.tvRelatedType);
            TextView tvTitle = itemView.findViewById(R.id.tvRelatedTitle);
            ImageView ivPoster = itemView.findViewById(R.id.ivRelatedPoster);

            // Traducir tipo al español
            String typeLabel = translateRelationType(rel.getType());
            tvType.setText(typeLabel);
            tvTitle.setText(rel.getTitle());

            if (rel.getPoster() != null && !rel.getPoster().isEmpty()) {
                Glide.with(this)
                        .load(rel.getPoster())
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(R.drawable.bg_poster_placeholder)
                        .error(R.drawable.bg_poster_placeholder)
                        .transition(DrawableTransitionOptions.withCrossFade(300))
                        .into(ivPoster);
            }

            // Click → abrir detalle del relacionado
            itemView.setOnClickListener(v -> {
                if (rel.getUrl() == null || rel.getUrl().isEmpty()) return;
                Intent i = new Intent(this, AnimeDetailActivity.class);
                i.putExtra("detailUrl", rel.getUrl());
                AnimeItem relatedItem = new AnimeItem(rel.getTitle(), "", rel.getPoster(), rel.getUrl(), 0);
                relatedItem.setFuente("animeav1");
                i.putExtra("animeItem", relatedItem);
                startActivity(i);
            });

            // Animación de entrada escalonada
            itemView.setAlpha(0f);
            itemView.setTranslationX(30f);
            itemView.animate()
                    .alpha(1f).translationX(0f)
                    .setDuration(350)
                    .setStartDelay(related.indexOf(rel) * 80L)
                    .start();

            llRelatedItems.addView(itemView);
        }
    }

    private String translateRelationType(String type) {
        if (type == null) return "Relacionado";
        switch (type.toLowerCase()) {
            case "prequel":    return "Precuela";
            case "sequel":     return "Secuela";
            case "side_story": return "Historia alternativa";
            case "summary":    return "Resumen";
            case "other":      return "Otro";
            case "spin_off":   return "Spin-off";
            default:           return type;
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  TEMPORADAS ADICIONALES
    // ═══════════════════════════════════════════════════════════════

    private void loadAdditionalSeasons(AnimeDetail mainDetail) {
        if (seasonUrls == null || seasonUrls.isEmpty()) return;
        for (String seasonUrl : seasonUrls) {
            if (seasonUrl == null || seasonUrl.isEmpty()) continue;
            if (loadingSeasonUrls.contains(seasonUrl)) continue;
            loadingSeasonUrls.add(seasonUrl);
            executor.execute(() -> {
                try {
                    AnimeDetail seasonDetail;
                    String fuente = detectFuente();
                    if ("animev1".equals(fuente) || seasonUrl.toLowerCase().contains("animev1.com")) {
                        seasonDetail = AnimeV1Scraper.getAnimeDetail(seasonUrl);
                    } else if ("animeav1".equals(fuente) || seasonUrl.toLowerCase().contains("animeav1.com")) {
                        seasonDetail = AnimeAV1Scraper.getAnimeDetail(seasonUrl);
                    } else {
                        seasonDetail = AnimeDetailScraper.fetchSync(seasonUrl);
                    }
                    if (seasonDetail != null && seasonDetail.getSeasons() != null && !seasonDetail.getSeasons().isEmpty()) {
                        runOnUiThread(() -> {
                            if (isDestroyed() || isFinishing()) return;
                            for (Season season : seasonDetail.getSeasons()) {
                                if (!mainDetail.getSeasons().contains(season))
                                    mainDetail.getSeasons().add(season);
                            }
                            prepareEpisodesForDisplay(mainDetail, currentAnimePoster, currentAnimeFuente);
                            refreshEpisodeCatalog(mainDetail.getSeasons());
                            int totalEps = 0;
                            for (Season s : mainDetail.getSeasons()) {
                                if (s != null && s.getEpisodes() != null) totalEps += s.getEpisodes().size();
                            }
                            if (totalEps > 0) tvEpisodeCount.setText(String.valueOf(totalEps));
                            refreshPrimaryAction(mainDetail.getSeasons(), currentAnimeTitle, currentAnimePoster, currentAnimeFuente);
                            maybeMarkCompleted(mainDetail, currentAnimeTitle, currentAnimePoster, currentAnimeFuente);
                            if (!continueWatchingCheckDone) {
                                checkAndAddNextEpisodeToContinueWatching();
                                continueWatchingCheckDone = true;
                            }
                        });
                    }
                } catch (Exception e) {
                    android.util.Log.w("AnimeDetailActivity", "Error loading additional season: " + e.getMessage());
                } finally {
                    loadingSeasonUrls.remove(seasonUrl);
                }
            });
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  UTILS
    // ═══════════════════════════════════════════════════════════════

    private String buildTitleFromDetailUrl(String url) {
        if (url == null || url.isEmpty()) return "Anime";

        String clean = url;
        int queryIndex = clean.indexOf('?');
        if (queryIndex >= 0) clean = clean.substring(0, queryIndex);
        int hashIndex = clean.indexOf('#');
        if (hashIndex >= 0) clean = clean.substring(0, hashIndex);
        clean = clean.replaceAll("/$", "");

        String[] hostPrefixes = {
                "https://jkanime.net/", "http://jkanime.net/",
                "https://www.jkanime.net/", "http://www.jkanime.net/"
        };
        for (String prefix : hostPrefixes) {
            if (clean.startsWith(prefix)) {
                clean = clean.substring(prefix.length());
                break;
            }
        }

        if (clean.contains("/")) {
            clean = clean.substring(0, clean.indexOf('/'));
        }
        if (clean.isEmpty()) return "Anime";

        String[] parts = clean.split("-");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isEmpty()) continue;
            if (builder.length() > 0) builder.append(' ');
            builder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) builder.append(part.substring(1));
        }

        String result = builder.toString().trim();
        return result.isEmpty() ? "Anime" : result;
    }

    private void setupMangaButton(View button) {
        if (button == null) return;
        button.setTooltipText(getString(R.string.anime_manga_tooltip));
        button.setOnClickListener(v -> com.example.anime.manga.ui.AnimeMangaNavigator
                .open(this, currentAnimeTitle, false));
        button.setOnLongClickListener(v -> {
            com.example.anime.manga.ui.AnimeMangaNavigator.open(this, currentAnimeTitle, true);
            return true;
        });
    }

    private void handleFavoriteToggle() {
        if (currentFavItem == null) return;
        boolean wasFav = FavoritesManager.isFavorite(this, currentFavItem);
        if (wasFav) {
            FavoritesManager.removeFavorite(this, currentFavItem);
            Toast.makeText(this, "Eliminado de favoritos", Toast.LENGTH_SHORT).show();
        } else {
            FavoritesManager.addFavorite(this, currentFavItem);
            Toast.makeText(this, "❤️ Agregado a favoritos", Toast.LENGTH_SHORT).show();
        }

        animateFavoriteButton(fabFavorite);
        animateFavoriteButton(btnFloatingFavorite);
        updateFabIcon(currentFavItem);
    }

    private void animateFavoriteButton(@Nullable View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        view.animate()
                .scaleX(0.7f).scaleY(0.7f)
                .setDuration(90)
                .withEndAction(() -> {
                    view.animate()
                            .scaleX(1.35f).scaleY(1.35f)
                            .setDuration(180)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(2.8f))
                            .withEndAction(() -> view.animate()
                                    .scaleX(1.0f).scaleY(1.0f)
                                    .setDuration(110)
                                    .start())
                            .start();
                })
                .start();
    }

    private void updateFabIcon(AnimeItem item) {
        if (item == null) return;
        boolean isFav = FavoritesManager.isFavorite(this, item);
        int iconRes = isFav ? R.drawable.ic_favorite : R.drawable.ic_favorite_border;
        int tint = isFav ? android.graphics.Color.parseColor("#FF6584") : android.graphics.Color.WHITE;

        if (fabFavorite != null) {
            fabFavorite.setImageResource(iconRes);
            fabFavorite.setImageTintList(android.content.res.ColorStateList.valueOf(tint));
        }
        if (btnFloatingFavorite != null) {
            btnFloatingFavorite.setImageResource(iconRes);
            btnFloatingFavorite.setImageTintList(android.content.res.ColorStateList.valueOf(tint));
        }
    }

    private void refreshEpisodeCatalog(List<Season> seasons) {
        if (seasonAdapter == null) return;
        Bundle anchor = DetailScrollPosition.capture(rvSeasons, contentRows.getItemCount(), seasonAdapter);
        if (seasonAdapter.updateCatalog(seasons)) DetailScrollPosition.restore(rvSeasons, contentRows.getItemCount(), seasonAdapter, anchor);
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void checkFloatingBarVisibility() {
        if (layoutPrimaryAction == null || layoutPrimaryAction.getVisibility() != View.VISIBLE) {
            hideFloatingBar(false); return;
        }
        if (!layoutPrimaryAction.isAttachedToWindow()) {
            int first = ((LinearLayoutManager) rvSeasons.getLayoutManager()).findFirstVisibleItemPosition();
            if (first > contentRows.positionOfView(R.id.layoutPrimaryAction)) showFloatingBar(); else hideFloatingBar(true);
            return;
        }
        layoutPrimaryAction.getLocationOnScreen(actionScreenPosition);
        View toolbar = detailView(R.id.toolbar); toolbar.getLocationOnScreen(toolbarScreenPosition);
        int threshold = toolbarScreenPosition[1] + toolbar.getHeight();
        int bottom = actionScreenPosition[1] + layoutPrimaryAction.getHeight();
        if (!isFloatingBarVisible && bottom <= threshold) showFloatingBar();
        else if (isFloatingBarVisible && bottom > threshold + dpToPx(24)) hideFloatingBar(true);
    }

    private void showFloatingBar() {
        if (cardFloatingBottomBar == null || isFloatingBarVisible) return;
        isFloatingBarVisible = true;

        cardFloatingBottomBar.animate().cancel();
        if (cardFloatingBottomBar.getVisibility() != View.VISIBLE) {
            cardFloatingBottomBar.setVisibility(View.VISIBLE);
            cardFloatingBottomBar.setAlpha(0f);
            int startTranslation = cardFloatingBottomBar.getHeight() > 0
                    ? cardFloatingBottomBar.getHeight() + dpToPx(30)
                    : dpToPx(90);
            cardFloatingBottomBar.setTranslationY(startTranslation);
        }

        cardFloatingBottomBar.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(280)
                .setInterpolator(new DecelerateInterpolator())
                .setListener(null)
                .start();
    }

    private void hideFloatingBar(boolean animated) {
        if (cardFloatingBottomBar == null) return;
        if (!isFloatingBarVisible && cardFloatingBottomBar.getVisibility() != View.VISIBLE) return;

        isFloatingBarVisible = false;
        cardFloatingBottomBar.animate().cancel();

        if (!animated) {
            cardFloatingBottomBar.setVisibility(View.GONE);
            cardFloatingBottomBar.setAlpha(0f);
            return;
        }

        int targetTranslation = cardFloatingBottomBar.getHeight() > 0
                ? cardFloatingBottomBar.getHeight() + dpToPx(30)
                : dpToPx(90);

        cardFloatingBottomBar.animate()
                .translationY(targetTranslation)
                .alpha(0f)
                .setDuration(220)
                .setInterpolator(new AccelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (!isFloatingBarVisible && cardFloatingBottomBar != null) {
                            cardFloatingBottomBar.setVisibility(View.GONE);
                        }
                    }
                })
                .start();
    }

    private com.example.anime.data.local.entity.ContinueWatchingEntity displayedReplay;

    private void refreshReplayStatus() {
        if (currentDetail == null || currentDetail.getSeasons() == null) return;
        com.example.anime.data.local.entity.ContinueWatchingEntity replay =
                ContinueWatchingManager.findActiveReplay(this, currentAnimeTitle, detailUrl);
        if (displayedReplay == replay) return;
        displayedReplay = replay;
        if (seasonAdapter != null) seasonAdapter.refreshEpisodeStatuses();
        refreshPrimaryAction(currentDetail.getSeasons(), currentAnimeTitle, currentAnimePoster, currentAnimeFuente);
    }

    private final Runnable syncCompleteRefresh = () -> runOnUiThread(() -> {
        if (isDestroyed() || isFinishing()) return;
        if (currentFavItem != null) {
            updateFabIcon(currentFavItem);
        }
        if (seasonAdapter != null) {
            seasonAdapter.refreshEpisodeStatuses();
        }
        if (currentDetail != null && currentDetail.getSeasons() != null && !currentDetail.getSeasons().isEmpty()) {
            refreshPrimaryAction(
                    currentDetail.getSeasons(),
                    currentAnimeTitle,
                    currentAnimePoster,
                    currentAnimeFuente
            );
            maybeMarkCompleted(currentDetail, currentAnimeTitle, currentAnimePoster, currentAnimeFuente);
        }
    });

    private final com.example.anime.data.sync.SyncEngine.OnSyncCompleteListener syncEngineCompleteListener =
            syncCompleteRefresh::run;

    @Override
    protected void onResume() {
        super.onResume();
        com.example.anime.offline.OfflineDownloads.get(this).observe(downloadsChanged);
        com.example.anime.offline.OfflineDownloads.get(this).whenReady(downloadsChanged);
        if (detailRecovery != null) detailRecovery.setForeground(true);
        com.facebook.shimmer.ShimmerFrameLayout skeleton = detailView(R.id.detailSourcesSkeleton);
        if (skeleton.getVisibility() == View.VISIBLE) skeleton.startShimmer();

        if (syncManager != null) {
            syncManager.addSyncCompleteListener(syncCompleteRefresh);
        }
        com.example.anime.data.sync.SyncEngine.getInstance(this).addSyncCompleteListener(syncEngineCompleteListener);

        if (currentFavItem != null) {
            updateFabIcon(currentFavItem);
        } else if (parentAnimeItem != null) {
            currentFavItem = parentAnimeItem;
            updateFabIcon(currentFavItem);
        }

        // Refrescar badges de "Visto" al volver de un episodio
        if (seasonAdapter != null) {
            seasonAdapter.refreshEpisodeStatuses();
        }
        if (currentDetail != null && currentDetail.getSeasons() != null && !currentDetail.getSeasons().isEmpty()) {
            refreshPrimaryAction(
                    currentDetail.getSeasons(),
                    currentAnimeTitle,
                    currentAnimePoster,
                    currentAnimeFuente
            );
            maybeMarkCompleted(currentDetail, currentAnimeTitle, currentAnimePoster, currentAnimeFuente);
        }
        if (detailUrl != null && !detailUrl.isEmpty()
                && !artworkState.isRequestInFlight() && !detailRecovery.isWaiting()
                && (seasonAdapter == null || seasonAdapter.getItemCount() == 0)) {
            progress.setVisibility(View.VISIBLE);
            tvDetailError.setVisibility(View.GONE);
            fetchDetailForUrl(detailUrl, detectFuente());
        }

        // Revisar si hay nuevos episodios disponibles al regresar del reproductor
        checkAndAddNextEpisodeToContinueWatching();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        if (seasonAdapter != null) episodePageState = seasonAdapter.savePageState();
        if (episodePageState != null) outState.putBundle("episode_pages", episodePageState);
        Bundle anchor = pendingDetailScroll != null ? pendingDetailScroll
                : DetailScrollPosition.capture(rvSeasons, contentRows.getItemCount(), seasonAdapter);
        if (anchor != null) outState.putBundle("detail_scroll_anchor", anchor);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onPause() {
        com.example.anime.offline.OfflineDownloads.get(this).removeObserver(downloadsChanged);
        if (detailRecovery != null) detailRecovery.setForeground(false);
        com.facebook.shimmer.ShimmerFrameLayout skeleton = detailView(R.id.detailSourcesSkeleton);
        skeleton.stopShimmer();
        if (syncManager != null) {
            syncManager.removeSyncCompleteListener(syncCompleteRefresh);
        }
        com.example.anime.data.sync.SyncEngine.getInstance(this).removeSyncCompleteListener(syncEngineCompleteListener);
        super.onPause();
    }

    // ═══════════════════════════════════════════════════════════════
    //  RESOLUCIÓN DE AUDIO (DOB / SUB) & CATÁLOGO COLABORATIVO
    // ═══════════════════════════════════════════════════════════════

    private void resolveAudioBadge(AnimeDetail detail) {
        if (detail == null) return;

        // Cached/explicit dub paths also contribute usable cards; the service deduplicates writes.
        String cardTitle = detail.getTitle() != null ? detail.getTitle() : currentAnimeTitle;
        if (detail.isHasLatino() || "Dob".equalsIgnoreCase(detail.getAudioBadgeText())
                || "Dob | Sub".equalsIgnoreCase(detail.getAudioBadgeText())) {
            contributeDubbedCard(detail, cardTitle, detailUrl, currentAnimeFuente != null ? currentAnimeFuente : detectFuente());
        }

        // Nivel 1: Revisar si ya está resuelto en memoria / Room local
        if (detail.getAudioBadgeText() != null && !detail.getAudioBadgeText().trim().isEmpty()) {
            renderAudioBadge(detail.getAudioBadgeText());
            // Si ya está certificado como Dob o Dob | Sub, es definitivo y no requiere más consultas
            if ("Dob | Sub".equalsIgnoreCase(detail.getAudioBadgeText()) || "Dob".equalsIgnoreCase(detail.getAudioBadgeText())) {
                return;
            }
        }

        String animeTitle = detail.getTitle() != null ? detail.getTitle() : currentAnimeTitle;
        String currentUrl = detailUrl != null ? detailUrl : "";

        // Si el título o la URL explícitamente indican Latino / Doblaje (ej. JKAnime doblado)
        boolean isExplicitLatino = CanonicalAnimeUtil.hasExplicitLatinoAudioTag(animeTitle)
                || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(currentUrl);
        if (isExplicitLatino) {
            detail.setAudioBadgeText("Dob");
            detail.setHasLatino(true);
            renderAudioBadge("Dob");
            persistDetailToCache(detail);
            contributeDubbedCard(detail, animeTitle, currentUrl, currentAnimeFuente != null ? currentAnimeFuente : detectFuente());
            return;
        }

        // Obtener claves candidatas para la consulta en Firestore y unificación cross-source
        List<String> candidateKeys = new ArrayList<>();
        String canonId = CanonicalAnimeUtil.getCanonicalAnimeId(animeTitle, currentUrl);
        if (!canonId.isEmpty()) candidateKeys.add(canonId);

        String urlSlug = CanonicalAnimeUtil.extractSlugFromUrl(currentUrl);
        if (!urlSlug.isEmpty()) {
            if (!candidateKeys.contains(urlSlug)) candidateKeys.add(urlSlug);
            String canonSlug = "canon_" + urlSlug;
            if (!candidateKeys.contains(canonSlug)) candidateKeys.add(canonSlug);
        }

        String titleNorm = CanonicalAnimeUtil.normalizeAnimeTitle(animeTitle);
        if (!titleNorm.isEmpty()) {
            String titleSlug = CanonicalAnimeUtil.slugify(titleNorm);
            if (!titleSlug.isEmpty()) {
                if (!candidateKeys.contains(titleSlug)) candidateKeys.add(titleSlug);
                String canonTitleSlug = "canon_" + titleSlug;
                if (!candidateKeys.contains(canonTitleSlug)) candidateKeys.add(canonTitleSlug);
            }
        }

        // Mostrar un estado inicial sobrio mientras se resuelve
        if (detail.getAudioBadgeText() == null || detail.getAudioBadgeText().isEmpty()) {
            renderAudioBadge("Sub");
        }

        final List<String> finalCandidateKeys = new ArrayList<>(candidateKeys);
        final String finalTitle = animeTitle;
        final String finalUrl = currentUrl;
        final String finalFuente = currentAnimeFuente != null ? currentAnimeFuente : detectFuente();

        // Nivel 2: Consultar Firebase Firestore (catalogo_audio)
        FirestoreService.getInstance().getCatalogAudio(finalCandidateKeys, catalogInfo -> {
            if (isDestroyed() || isFinishing()) return;

            if (catalogInfo != null && (catalogInfo.isHasDub()
                    || "Dob | Sub".equalsIgnoreCase(catalogInfo.getAudioBadgeText())
                    || "Dob".equalsIgnoreCase(catalogInfo.getAudioBadgeText()))) {
                // Doblaje confirmado en Firestore: actualizar UI y persistir en Room local
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    boolean changed = !java.util.Objects.equals(detail.getAudioBadgeText(), catalogInfo.getAudioBadgeText())
                            || detail.isHasLatino() != catalogInfo.isHasDub()
                            || detail.isHasSub() != catalogInfo.isHasSub();
                    detail.setAudioBadgeText(catalogInfo.getAudioBadgeText());
                    detail.setHasLatino(catalogInfo.isHasDub());
                    detail.setHasSub(catalogInfo.isHasSub());
                    renderAudioBadge(catalogInfo.getAudioBadgeText());
                    if (changed) {
                        persistDetailToCache(detail);
                    }
                    contributeDubbedCard(detail, finalTitle, finalUrl, finalFuente);
                });
            } else {
                // Nivel 3: No está certificado con doblaje en Firestore -> Sonda inteligente cross-source
                executeAudioProbe(detail, finalCandidateKeys, finalTitle, finalUrl, finalFuente);
            }
        });
    }

    private void executeAudioProbe(AnimeDetail detail, List<String> candidateKeys, String title, String currentUrl, String fuente) {
        if (executor == null || executor.isShutdown()) return;
        executor.execute(() -> {
            if (isDestroyed() || isFinishing()) return;

            String epUrl = null;
            if (detail.getSeasons() != null && !detail.getSeasons().isEmpty()) {
                Season s = detail.getSeasons().get(0);
                if (s != null && s.getEpisodes() != null && !s.getEpisodes().isEmpty()) {
                    Episode ep = s.getEpisodes().get(0);
                    if (ep != null) epUrl = ep.getDetailUrl();
                }
            }

            if (epUrl == null || epUrl.trim().isEmpty()) {
                epUrl = currentUrl;
            }

            AnimeAV1Scraper.AudioProbeResult probe = null;

            if ("animeav1".equalsIgnoreCase(fuente) || (epUrl != null && epUrl.contains("animeav1.com"))) {
                probe = AnimeAV1Scraper.probeAudioForAnime(epUrl);
            } else {
                // La fuente no es AnimeAV1 (ej. JKAnime desde Calendario, Búsqueda, Perfil).
                // 1. Probar cross-source resolution contra AnimeAV1
                try {
                    AnimeSourceResolver resolver = new AnimeSourceResolver();
                    AnimeItem av1Match = resolver.resolveAnimeAV1Only(title);
                    if (av1Match != null && av1Match.getDetailUrl() != null && av1Match.getDetailUrl().contains("animeav1.com")) {
                        String av1Canon = CanonicalAnimeUtil.getCanonicalAnimeId(av1Match.getTitulo(), av1Match.getDetailUrl());
                        String av1Slug = CanonicalAnimeUtil.extractSlugFromUrl(av1Match.getDetailUrl());
                        if (!av1Canon.isEmpty() && !candidateKeys.contains(av1Canon)) candidateKeys.add(av1Canon);
                        if (!av1Slug.isEmpty() && !candidateKeys.contains(av1Slug)) candidateKeys.add(av1Slug);

                        probe = AnimeAV1Scraper.probeAudioForAnime(av1Match.getDetailUrl());
                    }
                } catch (Exception e) {
                    android.util.Log.w("AnimeDetailActivity", "Error en cross-probe AnimeAV1: " + e.getMessage());
                }

                // 2. Si no se encontró en AnimeAV1 o no tuvo doblaje, revisar si JKAnime tiene versión latino separada
                if (probe == null || !probe.hasDub) {
                    boolean hasJkLatino = CanonicalAnimeUtil.hasExplicitLatinoAudioTag(title)
                            || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(epUrl);
                    if (!hasJkLatino) {
                        try {
                            List<AnimeItem> jkLatino = JKAnimeScraper.searchAnime(title + " latino");
                            if (jkLatino != null) {
                                for (AnimeItem jkIt : jkLatino) {
                                    if (CanonicalAnimeUtil.hasExplicitLatinoAudioTag(jkIt.getTitulo())
                                            && CanonicalAnimeUtil.isSameAnime(title, currentUrl, jkIt.getTitulo(), jkIt.getDetailUrl())) {
                                        hasJkLatino = true;
                                        break;
                                    }
                                }
                            }
                        } catch (Exception ignored) {}
                    }

                    if (hasJkLatino) {
                        probe = new AnimeAV1Scraper.AudioProbeResult(true, true);
                    } else if (probe == null) {
                        probe = new AnimeAV1Scraper.AudioProbeResult(false, true);
                    }
                }
            }

            final AnimeAV1Scraper.AudioProbeResult finalProbe = probe != null ? probe : new AnimeAV1Scraper.AudioProbeResult(false, true);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                boolean changed = !java.util.Objects.equals(detail.getAudioBadgeText(), finalProbe.badgeText)
                        || detail.isHasLatino() != finalProbe.hasDub
                        || detail.isHasSub() != finalProbe.hasSub;
                detail.setAudioBadgeText(finalProbe.badgeText);
                detail.setHasLatino(finalProbe.hasDub);
                detail.setHasSub(finalProbe.hasSub);
                renderAudioBadge(finalProbe.badgeText);
                if (changed) {
                    persistDetailToCache(detail);
                }
            });

            // Subir a Firestore para toda la comunidad bajo todas las claves candidatas
            try {
                String primaryKey = !candidateKeys.isEmpty() ? candidateKeys.get(0) : CanonicalAnimeUtil.normalizeAnimeTitle(title);
                CatalogAudioInfo cloudInfo = new CatalogAudioInfo(
                        primaryKey,
                        title,
                        finalProbe.badgeText,
                        finalProbe.hasDub,
                        finalProbe.hasSub,
                        fuente
                );
                cloudInfo.setDetailUrl(currentUrl);
                cloudInfo.setPoster(detail.getPoster());
                FirestoreService.getInstance().saveCatalogAudioIfAbsent(cloudInfo, candidateKeys);
            } catch (Exception e) {
                android.util.Log.w("AnimeDetailActivity", "Error saving to cloud audio catalog: " + e.getMessage());
            }
        });
    }

    private void contributeDubbedCard(AnimeDetail detail, String title, String url, String source) {
        if (com.example.anime.home.DubbedCatalogCards.safeDetailUrl(url).isEmpty()) return;
        String id = CanonicalAnimeUtil.getCanonicalAnimeId(title, url);
        if (id.isEmpty()) return;
        boolean hasSub = detail.isHasSub() && !"Dob".equalsIgnoreCase(detail.getAudioBadgeText());
        CatalogAudioInfo info = new CatalogAudioInfo(id, title,
                hasSub ? "Dob | Sub" : "Dob", true, hasSub, source);
        info.setDetailUrl(url);
        info.setPoster(detail.getPoster());
        FirestoreService.getInstance().saveCatalogAudioIfAbsent(info);
    }

    private void renderAudioBadge(@Nullable String badgeText) {
        if (tvAudioBadgeDetail == null) return;
        if (badgeText == null || badgeText.trim().isEmpty()) {
            tvAudioBadgeDetail.setVisibility(View.GONE);
            return;
        }

        String text = badgeText.trim();
        tvAudioBadgeDetail.setText(text);

        if ("Dob | Sub".equalsIgnoreCase(text) || text.contains("|")) {
            tvAudioBadgeDetail.setBackgroundResource(R.drawable.badge_audio_dual_bg);
        } else if ("Dob".equalsIgnoreCase(text) || text.toLowerCase().contains("dob")) {
            tvAudioBadgeDetail.setBackgroundResource(R.drawable.badge_latino_bg);
        } else {
            tvAudioBadgeDetail.setBackgroundResource(R.drawable.badge_audio_sub_bg);
        }
        tvAudioBadgeDetail.setVisibility(View.VISIBLE);
    }

    private void persistDetailToCache(AnimeDetail detail) {
        if (detail == null) return;
        try {
            String activeFuente = currentAnimeFuente != null ? currentAnimeFuente : detectFuente();
            String activeUrl = detailUrl != null ? detailUrl : "";
            String cacheKey = buildDetailCacheKey(activeUrl, activeFuente);
            MemoryCachedAnimeDetail existingMem = getMemoryCachedAnimeDetail(cacheKey);
            long preservedTimestamp = lastNetworkFetchAtMs > 0
                    ? lastNetworkFetchAtMs
                    : (existingMem != null && existingMem.savedAtMs > 0 ? existingMem.savedAtMs : 0L);
            putCachedAnimeDetail(cacheKey, detail, preservedTimestamp > 0 ? preservedTimestamp : System.currentTimeMillis());
            if (cacheRepository != null && executor != null && !executor.isShutdown()) {
                final String normalizedUrl = normalizeDetailUrlForCache(activeUrl);
                final String title = detail.getTitle() != null ? detail.getTitle() : "";
                final String poster = detail.getPoster() != null ? detail.getPoster() : "";
                final String desc = detail.getDescription() != null ? detail.getDescription() : "";
                final String json = GsonInstance.getInstance().toJson(detail);
                final long tsHint = preservedTimestamp;
                executor.execute(() -> {
                    try {
                        long finalTs = tsHint;
                        if (finalTs <= 0) {
                            com.example.anime.database.entities.CachedAnimeDetail existingDisk =
                                    cacheRepository.peekAnimeDetail(normalizedUrl);
                            if (existingDisk != null && existingDisk.cachedAt > 0) {
                                finalTs = existingDisk.cachedAt;
                            }
                        }
                        if (finalTs <= 0) {
                            finalTs = System.currentTimeMillis();
                        }
                        cacheRepository.cacheAnimeDetail(
                                normalizedUrl,
                                title,
                                poster,
                                desc,
                                json,
                                activeFuente,
                                finalTs
                        );
                    } catch (Exception e) {
                        android.util.Log.w("AnimeDetailActivity", "Error persisting detail to disk cache: " + e.getMessage());
                    }
                });
            }
        } catch (Exception e) {
            android.util.Log.w("AnimeDetailActivity", "Error persisting detail to cache: " + e.getMessage());
        }
    }

    private void resolveAniListMetadata(AnimeDetail detail) {
        if (detail == null) return;
        final long request = artworkState.requestId();
        final boolean needsArtwork = artworkState.poster().isEmpty() || artworkState.banner().isEmpty()
                || com.example.anime.utils.ArtworkUrls.isProviderThumbnail(artworkState.poster());
        final String title = (detail.getTitle() != null && !detail.getTitle().trim().isEmpty())
                ? detail.getTitle()
                : currentAnimeTitle;
        if (title == null || title.trim().isEmpty()) return;

        executor.execute(() -> {
            if (!isCurrentDetailRequest(request, detail)) return;
            try {
                AniListApiClient.AniListAnimeMetadata meta = null;
                try {
                    meta = AniListApiClient.fetchAnimeMetadata(title);
                } catch (Exception eMeta) {
                    android.util.Log.w("AnimeDetailActivity", "Error resolviendo metadatos de AniList: " + eMeta.getMessage());
                }

                AniListApiClient.Artwork artwork = null;
                try {
                    if (needsArtwork && isCurrentDetailRequest(request, detail)) {
                        artwork = AniListApiClient.fetchArtwork(0, title);
                    }
                } catch (Exception eArt) {
                    android.util.Log.w("AnimeDetailActivity", "Error resolviendo arte AniList: " + eArt.getMessage());
                }

                final AniListApiClient.AniListAnimeMetadata finalMeta = meta;
                final AniListApiClient.Artwork finalArtwork = artwork;

                if (finalMeta == null && finalArtwork == null) return;

                runOnUiThread(() -> {
                    if (!isCurrentDetailRequest(request, detail)) return;
                    boolean updated = false;

                    if (finalMeta != null) {
                        if (finalMeta.scoreText != null && !finalMeta.scoreText.isEmpty()) {
                            if (!finalMeta.scoreText.equals(detail.getScore())) {
                                detail.setScore(finalMeta.scoreText);
                                updated = true;
                            }
                            if (tvDetailScore != null) tvDetailScore.setText(finalMeta.scoreText);
                        }
                        if (finalMeta.studio != null && !finalMeta.studio.isEmpty() && !finalMeta.studio.equals(detail.getStudio())) {
                            detail.setStudio(finalMeta.studio);
                            updated = true;
                        }
                        // Las webs oficiales (AnimeAV1, JKAnime) tienen prioridad absoluta para el estado.
                        // AniList solo se usa como fallback si la web no aportó ningún estado válido.
                        boolean hasValidStatus = detail.getStatusText() != null
                                && !detail.getStatusText().trim().isEmpty()
                                && !detail.getStatusText().trim().equals("--");

                        if (!hasValidStatus && finalMeta.status != null && !finalMeta.status.isEmpty()) {
                            detail.setStatusText(finalMeta.status);
                            applyStatus(finalMeta.status);
                            saveCatalogMetadataIfAppropriate(detail);
                            updated = true;
                        }
                        if (finalMeta.genres != null && !finalMeta.genres.isEmpty()) {
                            if (!finalMeta.genres.equals(detail.getGenres())) {
                                detail.setGenres(finalMeta.genres);
                                updated = true;
                            }
                            renderGenreChips(finalMeta.genres);
                        }
                    }

                    // Complete missing artwork and upgrade small source covers, keeping portrait and banner separate.
                    if (finalArtwork != null) {
                        String hdCover = finalArtwork.bannerImage != null ? finalArtwork.bannerImage.trim() : "";
                        String hdPoster = finalArtwork.coverExtraLarge != null ? finalArtwork.coverExtraLarge.trim() : "";

                        String previousPoster = detail.getPoster();
                        String previousCover = detail.getCover();
                        loadPosterImages(hdPoster, hdCover);
                        detail.setPoster(artworkState.poster());
                        detail.setCover(artworkState.banner());
                        if (!java.util.Objects.equals(previousPoster, detail.getPoster())
                                || !java.util.Objects.equals(previousCover, detail.getCover())) updated = true;
                    }

                    if (updated) {
                        persistDetailToCache(detail);
                        saveCatalogMetadataIfAppropriate(detail);
                    }
                });
            } catch (Exception e) {
                android.util.Log.w("AnimeDetailActivity", "Error en resolveAniListMetadata: " + e.getMessage());
            }
        });
    }

    private void resolveCatalogMetadata(AnimeDetail detail) {
        if (detail == null) return;
        final long request = artworkState.requestId();

        // Consultar en Firestore catalogo_metadata colaborativo para enriquecer datos, posters y previsualizaciones
        String animeTitle = detail.getTitle() != null ? detail.getTitle() : currentAnimeTitle;
        String currentUrl = detailUrl != null ? detailUrl : "";

        List<String> candidateKeys = new ArrayList<>();
        String canonId = CanonicalAnimeUtil.getCanonicalAnimeId(animeTitle, currentUrl);
        if (!canonId.isEmpty()) candidateKeys.add(canonId);

        String urlSlug = CanonicalAnimeUtil.extractSlugFromUrl(currentUrl);
        if (!urlSlug.isEmpty() && !candidateKeys.contains(urlSlug)) {
            candidateKeys.add(urlSlug);
        }

        FirestoreService.getInstance().getCatalogMetadata(candidateKeys, cloudMeta -> {
            if (!isCurrentDetailRequest(request, detail) || cloudMeta == null) return;
            boolean updated = false;

            if (cloudMeta.getStatus() != null && !cloudMeta.getStatus().isEmpty()) {
                boolean hasValidLocalStatus = detail.getStatusText() != null
                        && !detail.getStatusText().trim().isEmpty()
                        && !detail.getStatusText().trim().equals("--");

                // Si Firestore tiene "En emisión" y localmente estaba erróneamente en "Finalizado" (o no tenía estado):
                boolean hasProviderStatus = !com.example.anime.completion.CompletionEvidence.normalizeStatus(detail.getProviderStatus()).isEmpty();
                if (!hasProviderStatus && cloudMeta.isEnEmision() && (!hasValidLocalStatus || detail.isFinalizado())) {
                    detail.setStatusText("En emisión");
                    updated = true;
                } else if (!hasValidLocalStatus) {
                    detail.setStatusText(cloudMeta.getStatus());
                    updated = true;
                }
            }

            if (cloudMeta.getPoster() != null && !cloudMeta.getPoster().isEmpty()) {
                if (detail.getPoster() == null || detail.getPoster().trim().isEmpty()) {
                    detail.setPoster(cloudMeta.getPoster());
                    updated = true;
                }
            }

            if (cloudMeta.getCover() != null && !cloudMeta.getCover().isEmpty()) {
                if (detail.getCover() == null || detail.getCover().trim().isEmpty()) {
                    detail.setCover(cloudMeta.getCover());
                    updated = true;
                }
            }

            Map<String, String> previews = cloudMeta.getEpisodePreviews();
            String template = cloudMeta.getEpisodeThumbTemplate();
            if ((previews != null && !previews.isEmpty()) || (template != null && !template.isEmpty())) {
                if (detail.getSeasons() != null) {
                    for (Season s : detail.getSeasons()) {
                        if (s != null && s.getEpisodes() != null) {
                            for (Episode ep : s.getEpisodes()) {
                                if (ep != null) {
                                    String currentThumb = ep.getThumbnail();
                                    boolean hasRealThumb = currentThumb != null && !currentThumb.isEmpty()
                                            && !currentThumb.equals(detail.getPoster());
                                    if (!hasRealThumb) {
                                        int num = ep.getEpisodeNumberInt() > 0 ? ep.getEpisodeNumberInt()
                                                : WatchedManager.extractEpisodeNumber(ep.getDetailUrl());
                                        String thumb = (previews != null && num > 0) ? previews.get(String.valueOf(num)) : null;
                                        if (thumb == null && template != null && num > 0) {
                                            thumb = template.replace("{ep}", String.valueOf(num));
                                        }
                                        if (thumb != null && !thumb.isEmpty()) {
                                            ep.setThumbnail(thumb);
                                            updated = true;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Si Firestore reporta más episodios que la caché local y aún no refrescamos desde red, forzar revalidación
            int cloudMaxEp = Math.max(cloudMeta.getLastEpisodeNumber(), cloudMeta.getTotalEpisodes());
            int localMaxEp = getMaxEpisodeNumber(detail);
            if (cloudMaxEp > localMaxEp && localMaxEp > 0) {
                // Catalog totals are refresh hints, not evidence of playable releases.
                if (lastNetworkFetchAtMs == 0L) {
                    Runnable refresh = () -> {
                        if (!isCurrentDetailRequest(request, detail) || lastNetworkFetchAtMs != 0L) return;
                        lastNetworkFetchAtMs = -1L;
                        String activeFuente = currentAnimeFuente != null ? currentAnimeFuente : detectFuente();
                        android.util.Log.d("AnimeDetailActivity", "Firestore metadata reports newer episode ("
                                + cloudMaxEp + " > " + localMaxEp + "). Revalidating from network: " + currentUrl);
                        fetchDetailForUrl(currentUrl, activeFuente);
                    };
                    if (artworkState.isRequestInFlight()) pendingCatalogDetailRefresh = refresh;
                    else refresh.run();
                }
            }

            if (updated) {
                runOnUiThread(() -> {
                    if (!isCurrentDetailRequest(request, detail)) return;
                    if (detail.getStatusText() != null && !detail.getStatusText().isEmpty()) {
                        applyStatus(detail.getStatusText());
                    }
                    refreshEpisodeCatalog(detail.getSeasons());
                    loadPosterImages(detail.getPoster(), detail.getCover());
                    detail.setPoster(artworkState.poster());
                    detail.setCover(artworkState.banner());
                    persistDetailToCache(detail);
                });
            }

            if (isCurrentDetailRequest(request, detail)) saveCatalogMetadataIfAppropriate(detail);
        });
    }

    private void saveCatalogMetadataIfAppropriate(AnimeDetail detail) {
        if (detail == null) return;

        String animeTitle = detail.getTitle() != null ? detail.getTitle() : currentAnimeTitle;
        String currentUrl = detailUrl != null ? detailUrl : "";
        String canonId = CanonicalAnimeUtil.getCanonicalAnimeId(animeTitle, currentUrl);
        String urlSlug = CanonicalAnimeUtil.extractSlugFromUrl(currentUrl);
        String slug = !canonId.isEmpty() ? canonId : (!urlSlug.isEmpty() ? urlSlug : currentUrl);

        int totalEps = 0;
        int maxEpNum = 0;
        Map<String, String> episodePreviews = new HashMap<>();
        String thumbTemplate = null;

        if (detail.getSeasons() != null) {
            for (Season s : detail.getSeasons()) {
                if (s != null && s.getEpisodes() != null) {
                    totalEps += s.getEpisodes().size();
                    for (Episode ep : s.getEpisodes()) {
                        if (ep != null) {
                            int num = ep.getEpisodeNumberInt() > 0 ? ep.getEpisodeNumberInt()
                                    : WatchedManager.extractEpisodeNumber(ep.getDetailUrl());
                            if (num > maxEpNum) maxEpNum = num;
                            if (ep.getThumbnail() != null && !ep.getThumbnail().isEmpty()
                                    && !ep.getThumbnail().equals(detail.getPoster())
                                    && num > 0) {
                                episodePreviews.put(String.valueOf(num), ep.getThumbnail());
                            }
                        }
                    }
                }
            }
        }

        if ("animeav1".equalsIgnoreCase(currentAnimeFuente) && !episodePreviews.isEmpty()) {
            for (String thumbUrl : episodePreviews.values()) {
                Matcher m = Pattern.compile("(https://cdn\\.animeav1\\.com/screenshots/\\d+/)\\d+\\.jpg").matcher(thumbUrl);
                if (m.find()) {
                    thumbTemplate = m.group(1) + "{ep}.jpg";
                    break;
                }
            }
        }

        String status = detail.getStatusText() != null ? detail.getStatusText().trim() : "";
        CatalogAnimeMetadata meta = new CatalogAnimeMetadata(
                slug,
                animeTitle,
                status,
                totalEps,
                maxEpNum,
                detail.getPoster() != null ? detail.getPoster() : "",
                currentAnimeFuente != null ? currentAnimeFuente : ""
        );
        meta.setCover(detail.getCover());
        meta.setEpisodeThumbTemplate(thumbTemplate);
        meta.setEpisodePreviews(episodePreviews);

        // ── RESOLVER DÍA DE EMISIÓN ──
        String broadcastDay = getIntent().getStringExtra("broadcastDay");
        if (broadcastDay == null || broadcastDay.isEmpty()) {
            broadcastDay = BroadcastScheduleResolver.resolveBroadcastDayFast(this, slug, animeTitle, currentUrl);
            if (broadcastDay == null || broadcastDay.isEmpty()) {
                BroadcastScheduleResolver.resolveBroadcastDayFromRemoteAsync(this, slug, animeTitle, currentUrl);
            }
        }
        if (broadcastDay != null && !broadcastDay.isEmpty()) {
            meta.setBroadcastDay(broadcastDay);
            if (!canonId.isEmpty()) {
                LocalPersistenceManager.getInstance(this).updateContinueWatchingBroadcastDay(canonId, broadcastDay);
            }
        }

        List<String> additionalKeys = new ArrayList<>();
        if (!urlSlug.isEmpty() && !urlSlug.equals(slug)) additionalKeys.add(urlSlug);

        FirestoreService.getInstance().saveCatalogMetadataIfEligible(meta, additionalKeys);
    }

    private void applyDynamicTitleStyling(@Nullable String title) {
        if (tvAnimeTitle == null) return;
        if (title == null || title.trim().isEmpty()) {
            tvAnimeTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 21.0f);
            tvAnimeTitle.setMaxLines(3);
            return;
        }

        int length = title.trim().length();
        if (length > 75) {
            tvAnimeTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17.5f);
        } else if (length > 48) {
            tvAnimeTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 19.0f);
        } else {
            tvAnimeTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 21.0f);
        }
        tvAnimeTitle.setMaxLines(3);
        tvAnimeTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
    }

    private void renderGenreChips(@Nullable List<AniListApiClient.GenreTag> genres) {
        if (llGenreTags == null) return;
        llGenreTags.removeAllViews();
        if (genres == null || genres.isEmpty()) {
            return;
        }

        int dp4 = (int) (4 * getResources().getDisplayMetrics().density + 0.5f);
        int dp9 = (int) (9 * getResources().getDisplayMetrics().density + 0.5f);

        int limit = Math.min(genres.size(), 6);
        for (int i = 0; i < limit; i++) {
            AniListApiClient.GenreTag tag = genres.get(i);
            if (tag == null || tag.displayName == null || tag.displayName.trim().isEmpty()) continue;

            TextView chip = new TextView(this);
            chip.setText(tag.displayName.trim());
            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTextColor(android.graphics.Color.parseColor("#A78BFA"));
            chip.setBackgroundResource(R.drawable.chip_genre_bg);
            chip.setPadding(dp9, dp4, dp9, dp4);

            ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            chip.setLayoutParams(lp);

            final String genreSlug = (tag.slug != null && !tag.slug.isEmpty())
                    ? tag.slug
                    : tag.displayName.trim().toLowerCase().replaceAll("[^a-z0-9]+", "-");
            final String genreName = tag.displayName.trim();

            chip.setOnClickListener(v -> {
                Intent intent = new Intent(AnimeDetailActivity.this, GeneroAnimeActivity.class);
                intent.putExtra(GeneroAnimeActivity.EXTRA_GENERO_SLUG, genreSlug);
                intent.putExtra(GeneroAnimeActivity.EXTRA_GENERO_NOMBRE, genreName);
                startActivity(intent);
            });

            llGenreTags.addView(chip);
        }
    }

    private void applyStatus(@Nullable String statusText) {
        if (tvStatus == null || statusText == null || statusText.trim().isEmpty()) return;
        String clean = statusText.trim();
        tvStatus.setText(clean);
        if (viewStatusDot != null) {
            if ("En emisión".equalsIgnoreCase(clean) || "En emision".equalsIgnoreCase(clean)) {
                viewStatusDot.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF4CAF50));
            } else if ("Finalizado".equalsIgnoreCase(clean) || "Terminado".equalsIgnoreCase(clean) || "Concluido".equalsIgnoreCase(clean)) {
                viewStatusDot.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFA78BFA));
            } else if ("--".equals(clean)) {
                viewStatusDot.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF7B7A9B));
            } else {
                viewStatusDot.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFF9800));
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (detailRecovery != null) detailRecovery.release();
        artworkState.close();
        pendingCatalogDetailRefresh = null;
        if (stickyHeader != null) stickyHeader.close();
        if (seasonAdapter != null) seasonAdapter.close();
        super.onDestroy();
        if (executor != null && !executor.isShutdown()) executor.shutdown();
    }
}
