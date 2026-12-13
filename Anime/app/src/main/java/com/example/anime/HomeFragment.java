package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;


import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import com.facebook.shimmer.ShimmerFrameLayout;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.community.CommunitySheet;
import com.example.anime.home.HomeTopAppBar;
import com.example.anime.home.HomeCarouselController;
import com.example.anime.home.HomeCarouselRepository;
import com.example.anime.home.HomeSectionsRepository;
import com.example.anime.home.HomeSectionsCoordinator;
import com.example.anime.home.HomeSectionRenderer;
import com.example.anime.home.HomeDataLoader;
import com.example.anime.home.HomeIo;
import com.example.anime.home.HomeRecentsRepository;
import com.example.anime.home.HomeRecentsPolicy;
import com.example.anime.home.HomeListUpdates;
import com.example.anime.home.HomeSnapshotLoader;
import com.example.anime.home.HomeContinueWatchingRepository;
import com.example.anime.home.HomePrimaryRowsAdapter;
import com.example.anime.adapters.ContinueWatchingAdapter;
import com.example.anime.data.ContinueWatchingHistoryManager;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.managers.RecommendationManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.utils.EpisodeAvailabilityChecker;
import com.example.anime.utils.LocalJsonCacheManager;
import com.example.anime.utils.NextEpisodeValidator;
import com.example.anime.ContinueWatchingTracker;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HomeFragment extends Fragment implements AnimeAdapter.OnAnimeClickListener {

    private static final String PREFS_HISTORY = ContinueWatchingHistoryManager.PREFS_HISTORY;
    private static final String KEY_HISTORY = ContinueWatchingHistoryManager.KEY_HISTORY;
    private static final String PREFS_NEW_EPISODES = ContinueWatchingHistoryManager.PREFS_NEW_EPISODES;
    private static final String KEY_NEW_EPISODE_URLS = ContinueWatchingHistoryManager.KEY_NEW_EPISODE_URLS;
    private static final int MAX_HISTORY = ContinueWatchingHistoryManager.MAX_HISTORY;
    private static final long CONTINUE_NOOP_PROGRESS_DELTA_MS = ContinueWatchingHistoryManager.CONTINUE_NOOP_PROGRESS_DELTA_MS;

    private static final int CONTINUE_PREWARM_MAX_ITEMS = 6;
    private static final long PENDING_CHECK_INTERVAL_MS = 60_000L; // 60s
    private static final long WATCHED_SCAN_COOLDOWN_MS = 60_000L; // 1 min


    private static final String[][] GENRES = {
            {"Acción", "accion"}, {"Romance", "romance"}, {"Aventura", "aventura"},
            {"Fantasía", "fantasia"}, {"Comedia", "comedia"}, {"Drama", "drama"},
            {"Sci-Fi", "sci-fi"}, {"Sobrenatural", "sobrenatural"}, {"Isekai", "isekai"},
            {"Shounen", "shounen"}, {"Seinen", "seinen"}, {"Misterio", "misterio"},
            {"Terror", "terror"}, {"Magia", "magia"}, {"Mecha", "mecha"},
            {"Deportes", "deportes"}, {"Militar", "militar"}, {"Psicológico", "psicologico"},
            {"Thriller", "thriller"}, {"Harem", "harem"}, {"Ecchi", "ecchi"},
            {"Colegial", "colegial"}, {"Histórico", "historico"}, {"Demonios", "demonios"},
            {"Vampiros", "vampiros"}, {"Super Poderes", "super-poderes"}, {"Música", "musica"},
            {"Parodia", "parodia"}, {"Shoujo", "shoujo"}, {"Josei", "josei"},
            {"Space", "space"}, {"Samurai", "samurai"}, {"Artes Marciales", "artes-marciales"},
            {"Policial", "policial"}, {"Dementia", "dementia"}, {"Autos", "autos"},
            {"Juegos", "juegos"}, {"Niños", "nios"}, {"Shoujo Ai", "shoujo-ai"},
            {"Shounen Ai", "shounen-ai"}, {"Yaoi", "yaoi"}, {"Yuri", "yuri"},
            {"Cosas de la vida", "cosas-de-la-vida"}, {"Español Latino", "latino"},
    };

    private static final int[] GENRE_COLORS = {
            0xFFFF4444, 0xFFFF69B4, 0xFF2196F3, 0xFFFF9800, 0xFF4CAF50,
            0xFF9C27B0, 0xFFE91E63, 0xFF00BCD4, 0xFF8BC34A, 0xFFFFEB3B,
            0xFF3F51B5, 0xFFFF5722, 0xFF009688, 0xFF673AB7, 0xFF795548,
            0xFFCDDC39, 0xFF03A9F4, 0xFFFFC107, 0xFF607D8B, 0xFFAA66CC,
    };

    // Vistas generales
    private ProgressBar progressBar;
    private SwipeRefreshLayout swipeRefresh;
    private FloatingActionButton fabScrollTop;
    private RecyclerView homeRows;
    private LinearLayout errorView;
    private TextView tvErrorMessage;
    private MaterialButton btnRetry;
    private ShimmerFrameLayout shimmerRecent;

    // Secciones existentes
    private LinearLayout sectionContinueWatching;
    private LinearLayout sectionRecent;

    // RecyclerViews existentes
    private RecyclerView rvContinueWatching;
    private RecyclerView rvRecent;

    private HomeCarouselRepository carouselRepository;
    private HomeCarouselController carouselController;

    private TextView tvClearHistory;


    // Adapters y listas existentes
    private ContinueWatchingAdapter adapterContinue;
    private AnimeAdapter adapterRecent;
    private LocalJsonCacheManager localJsonCache;
    private HomeSectionsRepository sectionsRepository;
    private HomeSectionsCoordinator sectionsCoordinator;
    private HomeRecentsRepository recentsRepository;
    private HomeDataLoader<HomeRecentsRepository.Cached, List<AnimeItem>> recentsLoader;
    private HomeSnapshotLoader<HomeRecentsRepository.Cached> recentRefresh;
    private boolean startupReported;
    private HomeSnapshotLoader<HomeContinueWatchingRepository.Snapshot> continueRefresh;
    private HomeSectionRenderer sectionRenderer;
    private HomeListUpdates recentUpdates;
    private List<AnimeItem> deferredRecents;

    private List<AnimeItem> listContinue          = new ArrayList<>();
    private List<AnimeItem> listRecent            = new ArrayList<>();
    private final Set<String> prewarmQueuedUrls   = new HashSet<>();
    private boolean continueWatchingEntranceAnimated = false;

        private final ExecutorService executor    = Executors.newFixedThreadPool(2);
    // Sequential executor for genre sections to avoid GC pressure from parallel scrapes
    private final ExecutorService genreExecutor = Executors.newSingleThreadExecutor();
    // Executor para verificaciones en background (pendientes, etc.)
    private final ExecutorService bgExecutor  = Executors.newSingleThreadExecutor();
    private final ExecutorService prewarmExecutor = Executors.newSingleThreadExecutor();
    private final Handler        mainHandler  = new Handler(Looper.getMainLooper());
    private final Runnable recentsRefreshCheck = new Runnable() {
        @Override public void run() {
            if (!homeTrackingActive) return;
            if (recentsRepository != null && !recentsRepository.hasFreshMemory()) {
                loadRecentEpisodes(false);
            }
            mainHandler.postDelayed(this, HomeRecentsPolicy.CHECK_INTERVAL_MS);
        }
    };
    private final Handler        pendingCheckHandler = new Handler(Looper.getMainLooper());
    private long lastWatchedScanMs = 0L;
    private volatile boolean homeTrackingActive = false;
    private boolean initialLoadJustTriggered = false;
    private final RecyclerView.RecycledViewPool sharedSectionPool = new RecyclerView.RecycledViewPool();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    private com.example.anime.ui.notifications.HomeNotificationsButton notificationsButton;
    private HomeTopAppBar topAppBar;

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        localJsonCache = LocalJsonCacheManager.getInstance(requireContext());
        recentsRepository = new HomeRecentsRepository(requireContext(), localJsonCache);
        recentsLoader = new HomeDataLoader<>(HomeIo.cache(), executor, mainHandler::post);
        HomeRecentsRepository recentRepository = recentsRepository;
        recentRefresh = new HomeSnapshotLoader<>(HomeIo.cache(), mainHandler::post, recentRepository::readCache,
                new HomeSnapshotLoader.View<HomeRecentsRepository.Cached>() {
                    @Override public void apply(HomeRecentsRepository.Cached snapshot) { applyRecents(snapshot.items); }
                    @Override public void failed(Exception error) {
                        Log.w("HomeFragment", "Recent episodes preparation failed", error);
                    }
                });
        HomeRecentsRepository.changes().observe(getViewLifecycleOwner(), ignored -> refreshRecentCache());
        startupReported = false;
        recentUpdates = new HomeListUpdates();
        Context app = requireContext().getApplicationContext();
        HomeContinueWatchingRepository continueRepository = new HomeContinueWatchingRepository(app);
        continueRefresh = new HomeSnapshotLoader<>(HomeIo.continueWatching(), mainHandler::post,
                () -> {
                    com.example.anime.ui.notifications.EpisodePushInbox.applyPending(app);
                    return continueRepository.prepare();
                }, new HomeSnapshotLoader.View<HomeContinueWatchingRepository.Snapshot>() {
                    @Override public void apply(HomeContinueWatchingRepository.Snapshot snapshot) {
                        applyContinueWatching(snapshot);
                    }
                    @Override public void failed(Exception error) {
                        Log.w("HomeContinuePerf", "Continue watching preparation failed", error);
                    }
                });
        RecommendationManager recommendationManager = new RecommendationManager(requireContext());
        AnimeSourceResolver animeSourceResolver = new AnimeSourceResolver();
        carouselRepository = new HomeCarouselRepository(localJsonCache, animeSourceResolver);
        sectionsRepository = new HomeSectionsRepository(localJsonCache, recommendationManager, animeSourceResolver);
        bindViews(view);
        setupAdapters();
        setupListeners();
        setupRoomObservers();
        initialLoadJustTriggered = true;
        loadContent();
    }

    private void bindViews(View view) {
        homeRows = view.findViewById(R.id.rvHomeRows);
        homeRows.setLayoutManager(new LinearLayoutManager(requireContext()));
        homeRows.setItemAnimator(null);
        ViewGroup primary = (ViewGroup) getLayoutInflater().inflate(R.layout.home_primary_rows, homeRows, false);
        notificationsButton = new com.example.anime.ui.notifications.HomeNotificationsButton(view);
        topAppBar = new HomeTopAppBar(view, homeRows, primary.findViewById(R.id.homeHero),
                () -> CommunitySheet.show(getParentFragmentManager(), false));
        progressBar             = primary.findViewById(R.id.progressBar);
        swipeRefresh            = view.findViewById(R.id.swipeRefresh);
        fabScrollTop            = view.findViewById(R.id.fabScrollTop);
        errorView               = primary.findViewById(R.id.errorView);
        tvErrorMessage          = primary.findViewById(R.id.tvErrorMessage);
        btnRetry                = primary.findViewById(R.id.btnRetry);
        shimmerRecent           = primary.findViewById(R.id.shimmerRecent);

        sectionContinueWatching = primary.findViewById(R.id.sectionContinueWatching);
        sectionRecent           = primary.findViewById(R.id.sectionRecent);

        rvContinueWatching = primary.findViewById(R.id.rvContinueWatching);
        rvRecent           = primary.findViewById(R.id.rvRecent);

        tvClearHistory = primary.findViewById(R.id.tvClearHistory);
        tvClearHistory.setVisibility(View.GONE);

        carouselController = new HomeCarouselController(
                primary.findViewById(R.id.vpCarousel),
                primary.findViewById(R.id.dotsIndicator),
                primary.findViewById(R.id.shimmerCarouselHero),
                carouselRepository,
                executor,
                this::openAnimeDetail);

        sectionRenderer = new HomeSectionRenderer(homeRows,
                        this, this::openSectionMore, sharedSectionPool);
        sectionsCoordinator = new HomeSectionsCoordinator(sectionsRepository, sectionRenderer, executor);
        homeRows.setAdapter(new ConcatAdapter(new HomePrimaryRowsAdapter(primary, (row, visible) -> {
            if (row.findViewById(R.id.vpCarousel) != null && carouselController != null) carouselController.setInViewport(visible);
            if (row == sectionRecent && shimmerRecent != null) {
                if (visible && homeTrackingActive && shimmerRecent.getVisibility() == View.VISIBLE) shimmerRecent.startShimmer();
                else shimmerRecent.stopShimmer();
            }
        }), sectionRenderer));
    }

    private void setupAdapters() {
        // Continuar viendo — adapter Netflix
        adapterContinue = new ContinueWatchingAdapter(requireContext(), listContinue, item -> {
            // Click en la card ? abrir episodio directamente
            ContinueWatchingManager.openEpisode(requireContext(), item);
        });
        adapterContinue.setOnWatchedListener(item -> {
            if (continueRefresh != null) continueRefresh.invalidate();
            loadContinueWatching();
            // After marking as watched, immediately trigger next-episode detection
            // so the next pending episode shows up without waiting 60s
            lastWatchedScanMs = 0L;
            bgExecutor.execute(() -> {
                Context ctx = getContext();
                if (ctx == null) return;
                EpisodeAvailabilityChecker.checkNextEpisodeAvailability(ctx, item, (nextItem, cleanNextUrl) -> {
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            if (!isAdded()) return;
                            markNewEpisodeFlag(ctx, cleanNextUrl);
                            saveToHistory(ctx, nextItem);
                            refreshContinueWatchingSection();
                        });
                    }
                });
            });
        });
        adapterContinue.setOnRemoveListener(item -> {
            if (continueRefresh != null) continueRefresh.invalidate();
            refreshContinueWatchingSection();
        });

        LinearLayoutManager llmContinue = new LinearLayoutManager(
                requireContext(), LinearLayoutManager.HORIZONTAL, false);
        llmContinue.setInitialPrefetchItemCount(3);
        rvContinueWatching.setLayoutManager(llmContinue);
        rvContinueWatching.setAdapter(adapterContinue);
        rvContinueWatching.setHasFixedSize(false); // false porque las cards tienen altura fija
        rvContinueWatching.setItemAnimator(null);

        // Recientes
        adapterRecent = new AnimeAdapter(requireContext(), listRecent, this);
        LinearLayoutManager llmRecent = new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false);
        llmRecent.setInitialPrefetchItemCount(4);
        rvRecent.setLayoutManager(llmRecent);
        rvRecent.setAdapter(adapterRecent);
        rvRecent.setHasFixedSize(false);
        rvRecent.setItemAnimator(null);
    }

    private void setupListeners() {
        tvClearHistory.setOnClickListener(v -> clearHistory());

        // Desactivado pull-to-refresh para evitar recargas accidentales al interactuar
        // con el carrusel y prevenir llamadas masivas a APIs y scrapers web.
        swipeRefresh.setEnabled(false);

        homeRows.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recycler, int dx, int dy) {
                if (topAppBar != null) topAppBar.updateScroll();
                fabScrollTop.setVisibility(((LinearLayoutManager) recycler.getLayoutManager())
                        .findFirstVisibleItemPosition() > 2 ? View.VISIBLE : View.GONE);
            }
        });
        fabScrollTop.setOnClickListener(v -> homeRows.scrollToPosition(0));
        btnRetry.setOnClickListener(v -> { errorView.setVisibility(View.GONE); loadContent(true); });
    }

    private void setupRoomObservers() {
        try {
            com.example.anime.data.local.LocalPersistenceManager.getInstance(requireContext())
                    .getContinueWatchingLive()
                    .observe(getViewLifecycleOwner(), entities -> {
                        loadContinueWatching();
                    });
        } catch (Exception e) {
            Log.w("HomeFragment", "Failed to observe Room ContinueWatching: " + e.getMessage());
        }
    }

    private void loadContent() {
        loadContent(false);
    }

    private void loadContent(boolean forceRefresh) {
        loadContinueWatching();
        if (carouselController != null) carouselController.load(forceRefresh);
        if (forceRefresh) {
            lastWatchedScanMs = 0L;
        }
        checkPendingEpisodesAvailability();
        loadRecentEpisodes(forceRefresh);
        if (sectionsCoordinator != null) sectionsCoordinator.load(forceRefresh);
    }

    private void openSectionMore(HomeSectionsRepository.Section section) {
        if (!isAdded()) return;
        Intent intent = new Intent(requireContext(), com.example.anime.activities.GeneroAnimeActivity.class);
        if (section.moduleType != null) {
            intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_MODULE_TYPE, section.moduleType);
        } else if (section.categorySlug != null) {
            intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_CATEGORY_SLUG, section.categorySlug);
        } else {
            intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_GENERO_SLUG, section.genreSlug);
        }
        intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_GENERO_NOMBRE, section.title);
        startActivity(intent);
    }

    private void loadContinueWatching() {
        if (continueRefresh != null) continueRefresh.request();
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void applyContinueWatching(HomeContinueWatchingRepository.Snapshot snapshot) {
        if (!isAdded() || getView() == null || !homeTrackingActive
                || !java.util.Objects.equals(snapshot.uid, com.google.firebase.auth.FirebaseAuth.getInstance().getUid())) return;
        long startedAt = android.os.SystemClock.uptimeMillis();
        android.os.Trace.beginSection("Home.continue.apply");
        try {
            List<AnimeItem> nextList = snapshot.items;
            int prewarmQueued = 0;
            for (AnimeItem item : nextList) {
                if (prewarmQueued >= CONTINUE_PREWARM_MAX_ITEMS) break;
                String fuente = item.getFuente() != null ? item.getFuente().toLowerCase() : "";
                boolean isAV1 = "animeav1".equals(fuente)
                        || (item.getDetailUrl() != null
                        && item.getDetailUrl().contains("animeav1.com"));
                if (isAV1) {
                    String key = WatchedManager.normalize(item.getDetailUrl());
                    if (key.isEmpty() || !prewarmQueuedUrls.add(key)) continue;
                    EpisodeDetailActivity.prewarmAV1EpisodeCache(
                            requireContext(), item.getDetailUrl(), prewarmExecutor);
                    prewarmQueued++;
                }
            }

            boolean changed = !areContinueListsEquivalent(listContinue, nextList);

            if (!nextList.isEmpty()) {
                sectionContinueWatching.setVisibility(View.VISIBLE);
                if (changed) {
                    String oldFirstUrl = !listContinue.isEmpty() ? WatchedManager.cleanUrl(listContinue.get(0).getDetailUrl()) : null;
                    String newFirstUrl = !nextList.isEmpty() ? WatchedManager.cleanUrl(nextList.get(0).getDetailUrl()) : null;
                    boolean firstItemChanged = oldFirstUrl == null || !oldFirstUrl.equals(newFirstUrl);

                    adapterContinue.updateItems(nextList);
                    animateContinueWatchingEntranceIfNeeded();

                    if (firstItemChanged && rvContinueWatching != null) {
                        rvContinueWatching.post(() -> {
                            if (rvContinueWatching != null) {
                                rvContinueWatching.scrollToPosition(0);
                            }
                        });
                    }
                }
            } else {
                if (!listContinue.isEmpty()) {
                    adapterContinue.updateItems(java.util.Collections.emptyList());
                }
                if (sectionContinueWatching.getVisibility() != View.GONE) {
                    sectionContinueWatching.setVisibility(View.GONE);
                }
                continueWatchingEntranceAnimated = false;
            }
        } finally {
            android.os.Trace.endSection();
            Log.d("HomeContinuePerf", "prepare=" + snapshot.prepareMs + "ms apply="
                    + (android.os.SystemClock.uptimeMillis() - startedAt) + "ms items=" + snapshot.items.size());
        }
    }

    private boolean areContinueListsEquivalent(List<AnimeItem> current, List<AnimeItem> incoming) {
        if (current == incoming) return true;
        if (current == null || incoming == null) return false;
        if (current.size() != incoming.size()) return false;

        for (int i = 0; i < current.size(); i++) {
            AnimeItem left = current.get(i);
            AnimeItem right = incoming.get(i);
            if (!isSameContinueItem(left, right)) return false;
        }
        return true;
    }

    private boolean isSameContinueItem(AnimeItem left, AnimeItem right) {
        if (left == right) return true;
        if (left == null || right == null) return false;

        String leftUrl = WatchedManager.cleanUrl(left.getDetailUrl());
        String rightUrl = WatchedManager.cleanUrl(right.getDetailUrl());
        if (!leftUrl.equals(rightUrl)) return false;

        String leftTitle = left.getTitulo() != null ? left.getTitulo().trim() : "";
        String rightTitle = right.getTitulo() != null ? right.getTitulo().trim() : "";
        if (!leftTitle.equals(rightTitle)) return false;

        String leftEpisode = left.getEpisodio() != null ? left.getEpisodio().trim() : "";
        String rightEpisode = right.getEpisodio() != null ? right.getEpisodio().trim() : "";
        if (!leftEpisode.equals(rightEpisode)) return false;

        String leftImage = left.getEffectiveImageUrl();
        String rightImage = right.getEffectiveImageUrl();
        if (!leftImage.equals(rightImage)) return false;

        String leftFuente = left.getFuente() != null ? left.getFuente().trim() : "";
        String rightFuente = right.getFuente() != null ? right.getFuente().trim() : "";
        if (!leftFuente.equals(rightFuente)) return false;

        if (left.isNewEpisode() != right.isNewEpisode()) return false;
        if (Math.abs(left.getProgressMs() - right.getProgressMs()) > 2000L) return false;
        return left.getDurationMs() == right.getDurationMs();
    }

    private void animateContinueWatchingEntranceIfNeeded() {
        if (continueWatchingEntranceAnimated || rvContinueWatching == null || sectionContinueWatching == null) return;
        continueWatchingEntranceAnimated = true;

        sectionContinueWatching.setAlpha(0f);
        sectionContinueWatching.setTranslationY(dpToPx(10));
        sectionContinueWatching.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(260L)
                .start();

        rvContinueWatching.post(rvContinueWatching::scheduleLayoutAnimation);
    }

public static final long NEW_EPISODE_BADGE_TTL_MS = ContinueWatchingHistoryManager.NEW_EPISODE_BADGE_TTL_MS;

    public static Set<String> readNewEpisodeUrls(Context context) {
        return ContinueWatchingHistoryManager.readNewEpisodeUrls(context);
    }

    public static void markNewEpisodeFlag(Context context, String detailUrl) {
        ContinueWatchingHistoryManager.markNewEpisodeFlag(context, detailUrl);
    }

    public static void clearNewEpisodeFlag(Context context, String detailUrl) {
        ContinueWatchingHistoryManager.clearNewEpisodeFlag(context, detailUrl);
    }

    private static void clearAllNewEpisodeFlags(Context context) {
        ContinueWatchingHistoryManager.clearAllNewEpisodeFlags(context);
    }

    private void clearHistory() {
        if (continueRefresh != null) continueRefresh.invalidate();
        requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE).edit().remove(KEY_HISTORY).apply();
        clearAllNewEpisodeFlags(requireContext());
        prewarmQueuedUrls.clear();
        listContinue.clear();
        adapterContinue.notifyDataSetChanged();
        sectionContinueWatching.setVisibility(View.GONE);
        Toast.makeText(requireContext(), "Historial limpiado", Toast.LENGTH_SHORT).show();
    }

    public static void dismissFromHistory(Context context, AnimeItem item) {
        ContinueWatchingHistoryManager.dismissFromHistory(context, item);
    }

    public static void removeFromHistory(Context context, AnimeItem item) {
        ContinueWatchingHistoryManager.removeFromHistory(context, item);
    }

    public static void saveToHistory(Context context, AnimeItem item) {
        ContinueWatchingHistoryManager.saveToHistory(context, item);
    }

    private static String getAnimeBaseUrl(String url) {
        return WatchedManager.getAnimeBaseUrl(url);
    }

    private void loadRecentEpisodes(boolean forceRefresh) {
        if (recentsLoader == null || recentsRepository == null) return;
        HomeRecentsRepository repository = recentsRepository;
        recentsLoader.load(forceRefresh, new HomeDataLoader.Source<HomeRecentsRepository.Cached, List<AnimeItem>>() {
            @Override public HomeRecentsRepository.Cached readCache() { return repository.readCache(); }
            @Override public boolean shouldRefresh(HomeRecentsRepository.Cached cached) { return !cached.fresh(); }
            @Override public List<AnimeItem> fetch(boolean force) throws Exception { return repository.fetch(); }
            @Override public void save(List<AnimeItem> value) { repository.save(value); }
        }, new HomeDataLoader.View<HomeRecentsRepository.Cached, List<AnimeItem>>() {
            @Override public void cached(HomeRecentsRepository.Cached cached) {
                if (!isAdded() || getView() == null) return;
                if (!cached.items.isEmpty() || cached.fresh()) refreshRecentCache();
                else setRecentLoading(true);
            }
            @Override public void fresh(List<AnimeItem> items) {
                if (!isAdded() || getView() == null) return;
                if (!items.isEmpty() || listRecent.isEmpty()) refreshRecentCache();
                else setRecentLoading(false);
                if (!items.isEmpty()) {
                    preloadRecentImages(items);
                    lastWatchedScanMs = 0L;
                    if (homeTrackingActive) ContinueWatchingTracker.runTracking(requireContext(), () -> {
                        if (isAdded()) refreshContinueWatchingSection();
                    });
                }
            }
            @Override public void failed(Exception error) {
                if (!isAdded() || getView() == null) return;
                setRecentLoading(false);
                if (listRecent.isEmpty()) handleError(error);
                reportHomeReady();
            }
        });
    }

    private void applyRecents(List<AnimeItem> items) {
        if (!homeTrackingActive) { deferredRecents = new ArrayList<>(items); return; }
        setRecentLoading(false);
        boolean showNewest = HomeRecentsPolicy.shouldShowNewest(listRecent, items);
        boolean changed = recentUpdates.apply(listRecent, adapterRecent, items);
        if (changed && showNewest) {
            rvRecent.stopScroll();
            ((LinearLayoutManager) rvRecent.getLayoutManager()).scrollToPositionWithOffset(0, 0);
        }
        sectionRecent.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        if (changed && !items.isEmpty()) syncRecentEpisodesToContinueWatching(items);
        reportHomeReady();
    }

    private void reportHomeReady() {
        if (!startupReported && getView() != null && homeTrackingActive) {
            startupReported = true;
            getView().postOnAnimation(() -> {
                if (isAdded() && getActivity() != null && !isHidden()) getActivity().reportFullyDrawn();
            });
        }
    }

    private void preloadRecentImages(List<AnimeItem> items) {
        if (items == null || items.isEmpty() || getContext() == null) return;
        Context appContext = requireContext().getApplicationContext();
        bgExecutor.execute(() -> {
            int preloaded = 0;
            for (AnimeItem item : items) {
                if (item == null || item.getImagenUrl() == null || item.getImagenUrl().isEmpty()) continue;
                try {
                    com.bumptech.glide.Glide.with(appContext)
                            .load(item.getImagenUrl())
                            .apply(AnimeAdapter.posterOptions(appContext))
                            .preload();
                    preloaded++;
                    if (preloaded >= 6) break;
                } catch (Exception ignored) {}
            }
        });
    }

    private void setRecentLoading(boolean loading) {
        showLoading(loading);
        if (shimmerRecent != null) {
            if (loading) {
                shimmerRecent.setVisibility(View.VISIBLE);
                if (homeTrackingActive) shimmerRecent.startShimmer();
            } else {
                shimmerRecent.stopShimmer();
                shimmerRecent.setVisibility(View.GONE);
            }
        }
        if (rvRecent != null) {
            rvRecent.setVisibility(loading ? View.GONE : View.VISIBLE);
        }
    }

    private void clearHomeCaches() {
        HomeRecentsRepository recents = recentsRepository;
        HomeCarouselRepository carousel = carouselRepository;
        HomeSectionsRepository sections = sectionsRepository;
        HomeIo.cache().execute(() -> {
            if (recents != null) recents.clear();
            if (carousel != null) carousel.clearCache();
            if (sections != null) sections.clearCache();
        });
    }

    @Override
    public void onAnimeClick(AnimeItem item) {
        if (item.isAnime()) {
            Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
            intent.putExtra("detailUrl", item.getDetailUrl());
            intent.putExtra("animeItem", item);
            if (item.getFuente() != null) intent.putExtra("fuente", item.getFuente());
            startActivity(intent);
        } else {
            ContinueWatchingManager.openEpisode(requireContext(), item);
        }
    }

    // Abre siempre AnimeDetailActivity independientemente del item
    private void openAnimeDetail(AnimeItem item) {
        if (item == null || item.getDetailUrl() == null) return;
        item.setAnime(true);
        Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
        intent.putExtra("detailUrl", item.getDetailUrl());
        intent.putExtra("animeItem", item);
        // Pasar la fuente explícitamente para que AnimeDetailActivity sepa qué scraper usar
        intent.putExtra("fuente", item.getFuente() != null ? item.getFuente() : "jkanime");
        startActivity(intent);
    }

    private int dpToPx(int dp) { return (int)(dp * getResources().getDisplayMetrics().density + 0.5f); }

    private void showLoading(boolean show) {
        if (!show && swipeRefresh != null) swipeRefresh.setRefreshing(false);
        if (progressBar != null) progressBar.setVisibility(View.GONE);
    }

    private void handleError(Exception e) {
        if (!isAdded()) return;
        String message = e.getMessage();
        String userMsg;
        if (message != null && message.contains("403")) userMsg = getString(R.string.error_cloudflare);
        else if (message != null && (message.contains("connect") || message.contains("timeout"))) userMsg = getString(R.string.error_connection);
        else userMsg = getString(R.string.error_parsing) + (message != null ? ": " + message : "");
        if (errorView != null) { tvErrorMessage.setText(userMsg); errorView.setVisibility(View.VISIBLE); }
        else Toast.makeText(requireContext(), userMsg, Toast.LENGTH_LONG).show();
    }

    private void checkPendingEpisodesAvailability() {
        if (getContext() == null || !isAdded()) return;
        if (!homeTrackingActive || ContinueWatchingTracker.isPlaybackSessionActive()) return;

        pendingCheckHandler.removeCallbacksAndMessages(null);

        if (ContinueWatchingTracker.isSyncExpired()) {
            ContinueWatchingTracker.runTracking(requireContext(), false, () -> {
                if (isAdded()) refreshContinueWatchingSection();
            });
        }

        // Re-agendar para el próximo ciclo
        pendingCheckHandler.postDelayed(this::checkPendingEpisodesAvailability, PENDING_CHECK_INTERVAL_MS);
    }

    private void syncRecentEpisodesToContinueWatching(List<AnimeItem> recentItems) {
        Context ctx = getContext();
        if (ctx == null || recentItems == null || recentItems.isEmpty()) return;
        List<AnimeItem> observations = new ArrayList<>();
        for (AnimeItem item : recentItems) if (item.getNewEpisodeDetectedAt() <= 0) observations.add(item);
        ContinueWatchingTracker.syncRecentEpisodes(ctx, observations);
    }

    private void refreshRecentCache() {
        if (recentRefresh == null) return;
        recentRefresh.invalidate();
        recentRefresh.request();
    }

    private void refreshContinueWatchingSection() {
        if (!isAdded()) return;
        loadContinueWatching();
    }

    void refreshContinueWatchingFromNotification() {
        if (continueRefresh != null) continueRefresh.invalidate();
        loadContinueWatching();
        refreshRecentCache();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        updateHomeVisibility();
        if (homeTrackingActive) {
            loadContinueWatching();
            if (ContinueWatchingTracker.isSyncExpired()) {
                ContinueWatchingTracker.runTracking(requireContext(), false, () -> {
                    if (isAdded()) refreshContinueWatchingSection();
                });
            }
        }
    }

    private final Runnable syncCompleteListener = () -> {
        if (isAdded() && !isDetached() && homeTrackingActive && !ContinueWatchingTracker.isPlaybackSessionActive()) {
            new Handler(Looper.getMainLooper()).post(() -> {
                refreshContinueWatchingSection();
            });
        }
    };

    private final com.example.anime.data.sync.SyncEngine.OnSyncCompleteListener syncEngineCompleteListener = () -> {
        if (isAdded() && !isDetached() && homeTrackingActive && !ContinueWatchingTracker.isPlaybackSessionActive()) {
            mainHandler.post(() -> {
                refreshContinueWatchingSection();
            });
        }
    };

    @Override
    public void onResume() {
        super.onResume();
        updateHomeVisibility();
        if (!homeTrackingActive) return;
        if (initialLoadJustTriggered) {
            initialLoadJustTriggered = false;
            return;
        }

        loadContinueWatching();
        lastWatchedScanMs = 0L;
        if (ContinueWatchingTracker.isSyncExpired()) {
            ContinueWatchingTracker.runTracking(requireContext(), false, () -> {
                if (isAdded()) refreshContinueWatchingSection();
            });
        }
        checkPendingEpisodesAvailability();

        if (adapterRecent != null) adapterRecent.refreshVisibleFavorites(rvRecent);
        if (sectionsCoordinator != null) sectionsCoordinator.refreshAdapters();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (notificationsButton != null) notificationsButton.setVisible(false);
        if (carouselController != null) carouselController.pause();
        homeTrackingActive = false;
        mainHandler.removeCallbacks(recentsRefreshCheck);
        if (continueRefresh != null) continueRefresh.setVisible(false);
        if (recentRefresh != null) recentRefresh.setVisible(false);
        if (sectionRenderer != null) sectionRenderer.setActive(false);
        if (shimmerRecent != null) shimmerRecent.stopShimmer();
        com.example.anime.data.sync.SyncManager.getInstance(requireContext())
                .removeSyncCompleteListener(syncCompleteListener);
        com.example.anime.data.sync.SyncEngine.getInstance(requireContext())
                .removeSyncCompleteListener(syncEngineCompleteListener);
        pendingCheckHandler.removeCallbacksAndMessages(null);
    }

    @Override public void onDestroyView() {
        super.onDestroyView();
        topAppBar = null;
        if (notificationsButton != null) {
            notificationsButton.setVisible(false);
            notificationsButton = null;
        }
        homeTrackingActive = false;
        if (continueRefresh != null) continueRefresh.close();
        if (recentRefresh != null) recentRefresh.close();
        deferredRecents = null;
        if (recentsLoader != null) recentsLoader.close();
        if (carouselController != null) {
            carouselController.destroyView();
            carouselController = null;
        }
        mainHandler.removeCallbacksAndMessages(null);
        pendingCheckHandler.removeCallbacksAndMessages(null);
        if (shimmerRecent != null) shimmerRecent.stopShimmer();
        if (sectionsCoordinator != null) {
            sectionsCoordinator.destroyView();
            sectionsCoordinator = null;
        }
        if (homeRows != null) homeRows.setAdapter(null);
    }

    private void updateHomeVisibility() {
        boolean wasActive = homeTrackingActive;
        homeTrackingActive = isResumed() && !isHidden() && getView() != null;
        if (notificationsButton != null) notificationsButton.setVisible(homeTrackingActive);
        if (wasActive != homeTrackingActive && isAdded()) {
            if (homeTrackingActive) {
                loadContinueWatching();
                if (continueRefresh != null) continueRefresh.setVisible(true);
                com.example.anime.data.sync.SyncManager.getInstance(requireContext()).addSyncCompleteListener(syncCompleteListener);
                com.example.anime.data.sync.SyncEngine.getInstance(requireContext()).addSyncCompleteListener(syncEngineCompleteListener);
                com.example.anime.data.sync.SyncEngine.getInstance(requireContext()).syncContinueWatchingFromCloud(() -> {
                    if (isAdded()) mainHandler.post(this::loadContinueWatching);
                });
                if (adapterRecent != null) adapterRecent.refreshVisibleFavorites(rvRecent);
                if (sectionsCoordinator != null) sectionsCoordinator.refreshAdapters();
            } else {
                com.example.anime.data.sync.SyncManager.getInstance(requireContext()).removeSyncCompleteListener(syncCompleteListener);
                com.example.anime.data.sync.SyncEngine.getInstance(requireContext()).removeSyncCompleteListener(syncEngineCompleteListener);
            }
        }
        if (continueRefresh != null) continueRefresh.setVisible(homeTrackingActive);
        if (recentRefresh != null) {
            if (homeTrackingActive && !wasActive) refreshRecentCache();
            recentRefresh.setVisible(homeTrackingActive);
        }
        if (sectionRenderer != null) sectionRenderer.setActive(homeTrackingActive);
        if (carouselController != null) {
            if (homeTrackingActive) carouselController.resume(); else carouselController.pause();
        }
        if (homeTrackingActive && deferredRecents != null) {
            List<AnimeItem> snapshot = deferredRecents; deferredRecents = null; applyRecents(snapshot);
        }
        // hide/show keeps the Fragment resumed, so freshness belongs to visibility too.
        mainHandler.removeCallbacks(recentsRefreshCheck);
        if (homeTrackingActive) recentsRefreshCheck.run();
        if (!homeTrackingActive) {
            pendingCheckHandler.removeCallbacksAndMessages(null);
            if (shimmerRecent != null) shimmerRecent.stopShimmer();
        } else {
            if (shimmerRecent != null && shimmerRecent.getVisibility() == View.VISIBLE) shimmerRecent.startShimmer();
            checkPendingEpisodesAvailability();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (!prewarmExecutor.isShutdown()) {
            prewarmExecutor.shutdown();
        }
        if (!bgExecutor.isShutdown()) {
            bgExecutor.shutdown();
        }
        if (!executor.isShutdown()) executor.shutdownNow();
        if (!genreExecutor.isShutdown()) genreExecutor.shutdown();
    }

    private static class HistoryEntryInfo {
        final String titulo;
        final String episodio;
        final String imagen;
        final String url;
        final String fuente;
        final int episodeNumber;

        HistoryEntryInfo(String titulo, String episodio, String imagen, String url, String fuente, int episodeNumber) {
            this.titulo = titulo;
            this.episodio = episodio;
            this.imagen = imagen;
            this.url = url;
            this.fuente = fuente;
            this.episodeNumber = episodeNumber;
        }
    }
}


