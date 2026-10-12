package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import android.view.MotionEvent;
import android.graphics.drawable.GradientDrawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewpager2.widget.CompositePageTransformer;
import androidx.viewpager2.widget.MarginPageTransformer;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import com.facebook.shimmer.ShimmerFrameLayout;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.adapters.CarouselBannerAdapter;
import com.example.anime.adapters.ContinueWatchingAdapter;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.managers.RecommendationManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JikanApiClient;
import com.example.anime.network.AniListApiClient;
import com.example.anime.utils.LocalJsonCacheManager;
import com.example.anime.utils.NextEpisodeValidator;
import com.example.anime.ContinueWatchingTracker;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HomeFragment extends Fragment implements AnimeAdapter.OnAnimeClickListener {

    private static final String PREFS_HISTORY  = "watch_history";
    private static final String KEY_HISTORY    = "history_urls";
    private static final String PREFS_NEW_EPISODES = "continue_watching_new_episodes";
    private static final String KEY_NEW_EPISODE_URLS = "new_episode_urls";
    private static final String KEY_RECENT_CACHE = "home_cache_recent";
    private static final String KEY_RECENT_CACHE_TS = "home_cache_recent_ts";
    private static final int    MAX_HISTORY    = 30;
    private static final long CONTINUE_NOOP_PROGRESS_DELTA_MS = 2_000L;

    private static final long HOME_RECENT_CACHE_TTL_MS = 20 * 60 * 1000L;
    private static final long HOME_CAROUSEL_CACHE_TTL_MS = 60 * 60 * 1000L;
    private static final long HOME_GENRE_CACHE_TTL_MS = 6 * 60 * 60 * 1000L;
    private static final long HOME_RECOMMENDATIONS_CACHE_TTL_MS = 45 * 60 * 1000L;
    private static final long HOME_POPULAR_CACHE_TTL_MS = 2 * 60 * 60 * 1000L;
    private static final long HOME_JIKAN_SEASON_CACHE_TTL_MS = 2 * 60 * 60 * 1000L;
    private static final int HOME_MODULE_ITEMS = 16;
    private static final int CONTINUE_PREWARM_MAX_ITEMS = 6;
    private static final long PENDING_CHECK_INTERVAL_MS = 60_000L; // 60s
    private static final long WATCHED_SCAN_COOLDOWN_MS = 60_000L; // 1 min
    private static final String CACHE_KEY_HOME_RECOMMENDATIONS = "home:recommendations";
    private static final String CACHE_KEY_HOME_POPULAR = "home:popular";
    private static final String CACHE_KEY_HOME_SEASON_NOW = "home:season_now";
    private static final String CACHE_KEY_HOME_SEASON_SPRING_2024 = "home:season_spring_2024";

    // Cache en memoria thread-safe para evitar requests cada vez que se recrea HomeFragment.
    private static final List<AnimeItem> HOME_RECENT_MEM_CACHE = new CopyOnWriteArrayList<>();
    private static volatile long HOME_RECENT_MEM_CACHE_AT = 0L;

    private static final List<AnimeItem> HOME_CAROUSEL_MEM_CACHE = new CopyOnWriteArrayList<>();
    private static volatile long HOME_CAROUSEL_MEM_CACHE_AT = 0L;

    private static final Map<String, List<AnimeItem>> HOME_GENRE_MEM_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Long> HOME_GENRE_MEM_CACHE_AT = new ConcurrentHashMap<>();
    private static final Set<String> HOME_GENRE_DISK_KEYS = ConcurrentHashMap.newKeySet();
    private static final Set<String> IN_FLIGHT_GENRE_FETCHES = ConcurrentHashMap.newKeySet();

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
    private NestedScrollView nestedScrollView;
    private LinearLayout errorView;
    private TextView tvErrorMessage;
    private MaterialButton btnRetry;
    private ShimmerFrameLayout shimmerRecent;

    // Secciones existentes
    private LinearLayout sectionContinueWatching;
    private LinearLayout sectionRecent;

    // Géneros
    private LinearLayout genreContainer;

    // RecyclerViews existentes
    private RecyclerView rvContinueWatching;
    private RecyclerView rvRecent;

    // Carousel
    private ViewPager2 vpCarousel;
    private CarouselBannerAdapter carouselAdapter;
    private List<AnimeItem> carouselItems = new ArrayList<>();
    private LinearLayout dotsIndicator;
    private final Handler carouselHandler = new Handler(Looper.getMainLooper());
    private static final long CAROUSEL_AUTO_SCROLL_INTERVAL_MS = 7000L;
    private final Runnable carouselRunnable = new Runnable() {
        @Override
        public void run() {
            if (vpCarousel != null && carouselItems != null && !carouselItems.isEmpty() && isResumed()) {
                vpCarousel.setCurrentItem(vpCarousel.getCurrentItem() + 1, true);
                carouselHandler.postDelayed(this, CAROUSEL_AUTO_SCROLL_INTERVAL_MS);
            }
        }
    };

    private TextView tvClearHistory;

    // Adapters y listas existentes
    private ContinueWatchingAdapter adapterContinue;
    private AnimeAdapter adapterRecent;
    private final List<AnimeAdapter> activeSectionAdapters = new ArrayList<>();
    private LocalJsonCacheManager localJsonCache;
    private RecommendationManager recommendationManager;
    private AnimeSourceResolver animeSourceResolver;

    private List<AnimeItem> listContinue          = new ArrayList<>();
    private List<AnimeItem> listRecent            = new ArrayList<>();
    private List<AnimeItem> allRecentItems        = new ArrayList<>();
    private final Set<String> newEpisodeUrls      = new HashSet<>();
    private final Set<String> prewarmQueuedUrls   = new HashSet<>();
    private boolean continueWatchingEntranceAnimated = false;

        private final ExecutorService executor    = Executors.newFixedThreadPool(2);
    // Sequential executor for genre sections to avoid GC pressure from parallel scrapes
    private final ExecutorService genreExecutor = Executors.newSingleThreadExecutor();
    // Executor para verificaciones en background (pendientes, etc.)
    private final ExecutorService bgExecutor  = Executors.newSingleThreadExecutor();
    private final ExecutorService prewarmExecutor = Executors.newSingleThreadExecutor();
    private final Handler        mainHandler  = new Handler(Looper.getMainLooper());
    private final Handler        pendingCheckHandler = new Handler(Looper.getMainLooper());
    private long lastWatchedScanMs = 0L;
    private volatile boolean homeTrackingActive = false;
    private int secondaryModulesGeneration = 0;

    // Géneros de AnimeAV1 y AnimeV1
    private static final String[][] V1_GENEROS = {
            {"Romance", "3"},
            {"Acción", "1"},
            {"Aventura", "23"},
            {"Comedia", "5"},
            {"Fantasía", "13"},
            {"Drama", "6"},
    };

    private static final String[][] AV1_GENEROS = {
            {"Romance", "romance"},
            {"Acción", "accion"},
            {"Aventura", "aventura"},
            {"Comedia", "comedia"},
            {"Fantasía", "fantasia"},
            {"Drama", "drama"},
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        localJsonCache = LocalJsonCacheManager.getInstance(requireContext());
        recommendationManager = new RecommendationManager(requireContext());
        animeSourceResolver = new AnimeSourceResolver();
        bindViews(view);
        setupAdapters();
        setupListeners();
        setupRoomObservers();
        loadContent();
    }

    private void bindViews(View view) {
        progressBar             = view.findViewById(R.id.progressBar);
        swipeRefresh            = view.findViewById(R.id.swipeRefresh);
        fabScrollTop            = view.findViewById(R.id.fabScrollTop);
        nestedScrollView        = view.findViewById(R.id.nestedScrollView);
        errorView               = view.findViewById(R.id.errorView);
        tvErrorMessage          = view.findViewById(R.id.tvErrorMessage);
        btnRetry                = view.findViewById(R.id.btnRetry);
        shimmerRecent           = view.findViewById(R.id.shimmerRecent);

        sectionContinueWatching = view.findViewById(R.id.sectionContinueWatching);
        sectionRecent           = view.findViewById(R.id.sectionRecent);

        rvContinueWatching = view.findViewById(R.id.rvContinueWatching);
        rvRecent           = view.findViewById(R.id.rvRecent);

        tvClearHistory = view.findViewById(R.id.tvClearHistory);
        tvClearHistory.setVisibility(View.GONE);

        // Carousel
        vpCarousel = view.findViewById(R.id.vpCarousel);
        dotsIndicator = view.findViewById(R.id.dotsIndicator);
        carouselAdapter = new CarouselBannerAdapter(
            requireContext(),
            carouselItems,
            anime -> openAnimeDetail(anime)   // always open anime detail
        );
        vpCarousel.setAdapter(carouselAdapter);
        setupCarouselInteractions();

        // Contenedor de géneros
        genreContainer = view.findViewById(R.id.genreContainer);
    }

    private void setupAdapters() {
        // Continuar viendo — adapter Netflix
        adapterContinue = new ContinueWatchingAdapter(requireContext(), listContinue, item -> {
            // Click en la card ? abrir episodio directamente
            ContinueWatchingManager.openEpisode(requireContext(), item);
        });
        adapterContinue.setOnWatchedListener(item -> {
            loadContinueWatching();
            // After marking as watched, immediately trigger next-episode detection
            // so the next pending episode shows up without waiting 60s
            lastWatchedScanMs = 0L;
            bgExecutor.execute(() -> {
                Context ctx = getContext();
                if (ctx == null) return;
                String currentUrl = WatchedManager.cleanUrl(item.getDetailUrl());
                if (currentUrl.isEmpty()) return;
                String nextUrl = WatchedManager.buildNextEpisodeUrl(currentUrl);
                if (nextUrl == null || nextUrl.isEmpty()) return;
                String cleanNextUrl = WatchedManager.cleanUrl(nextUrl);
                if (cleanNextUrl.isEmpty()) return;
                int nextEpNum = WatchedManager.extractEpisodeNumber(cleanNextUrl);
                if (nextEpNum <= 0) return;
                // Skip if already watched
                if (WatchedManager.isWatched(ctx, cleanNextUrl)) return;
                boolean exists = NextEpisodeValidator.checkEpisodeExists(cleanNextUrl);
                if (exists) {
                    // Next episode available — build an AnimeItem and add to CW
                    String baseUrl = WatchedManager.getAnimeBaseUrl(currentUrl);
                    String titulo = item.getTitulo() != null ? item.getTitulo() : "";
                    String fuente = item.getFuente() != null ? item.getFuente() : "";
                    String imagen = item.getImagenUrl() != null ? item.getImagenUrl() : "";
                    com.example.anime.models.AnimeItem nextItem =
                            new com.example.anime.models.AnimeItem(titulo, "Episodio " + nextEpNum, imagen, cleanNextUrl, 0);
                    if (!fuente.isEmpty()) nextItem.setFuente(fuente);
                    nextItem.setNewEpisode(true);
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            if (!isAdded()) return;
                            markNewEpisodeFlag(ctx, cleanNextUrl);
                            saveToHistory(ctx, nextItem);
                            refreshContinueWatchingSection();
                        });
                    }
                } else {
                    // Next episode not yet available — save pending for future monitoring
                    NextEpisodeValidator.createPendingFromWatched(ctx, item, cleanNextUrl, nextEpNum);
                }
            });
        });
        adapterContinue.setOnRemoveListener(item -> {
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

        nestedScrollView.setOnScrollChangeListener(
                (NestedScrollView.OnScrollChangeListener) (v, scrollX, scrollY, oldX, oldY) ->
                        fabScrollTop.setVisibility(scrollY > 600 ? View.VISIBLE : View.GONE));
        fabScrollTop.setOnClickListener(v -> nestedScrollView.smoothScrollTo(0, 0));
        btnRetry.setOnClickListener(v -> { errorView.setVisibility(View.GONE); loadContent(true); });
    }

    private void setupRoomObservers() {
        try {
            com.example.anime.data.local.LocalPersistenceManager.getInstance(requireContext())
                    .getContinueWatchingLive()
                    .observe(getViewLifecycleOwner(), entities -> {
                        if (isAdded()) {
                            loadContinueWatching();
                        }
                    });
        } catch (Exception e) {
            Log.w("HomeFragment", "Failed to observe Room ContinueWatching: " + e.getMessage());
        }
    }

    private void loadContent() {
        loadContent(false);
    }

    private void loadContent(boolean forceRefresh) {
        loadCarouselBanners(forceRefresh);
        startCarouselAutoScroll();
        loadContinueWatching();
        if (forceRefresh) {
            lastWatchedScanMs = 0L;
        }
        checkPendingEpisodesAvailability();
        if (genreContainer != null) {
            genreContainer.removeAllViews();
        }
        boolean freshRecentCache = !forceRefresh && loadCachedRecents();
        loadRecentEpisodes(forceRefresh, freshRecentCache);
        scheduleSecondaryModules(forceRefresh);
    }

    /**
     * Construir todas las secciones anidadas de una vez bloqueaba el primer layout
     * de Home. Se conserva el orden, pero se entrega una sección por turno del loop
     * de UI para que el carrusel y los datos locales puedan dibujarse primero.
     */
    private void scheduleSecondaryModules(boolean forceRefresh) {
        final int generation = ++secondaryModulesGeneration;
        final List<Runnable> modules = new ArrayList<>();
        modules.add(() -> loadMostPopular(forceRefresh));
        modules.add(() -> loadSmartRecommendations(forceRefresh));
        modules.add(() -> loadCurrentSeasonModule(forceRefresh));
        modules.add(() -> loadMostSearchedSeasonModule(forceRefresh));
        for (String[] genero : AV1_GENEROS) {
            final String nombre = genero[0];
            final String slug = genero[1];
            modules.add(() -> addAV1GeneroSection(nombre, slug, forceRefresh));
        }
        renderNextSecondaryModule(modules, 0, generation);
    }

    private void renderNextSecondaryModule(List<Runnable> modules, int index, int generation) {
        if (!isAdded() || genreContainer == null || generation != secondaryModulesGeneration
                || index >= modules.size()) return;
        modules.get(index).run();
        mainHandler.post(() -> renderNextSecondaryModule(modules, index + 1, generation));
    }

    @FunctionalInterface
    private interface SectionItemsLoader {
        List<AnimeItem> load() throws Exception;
    }

    private static final class HomeSectionBinding {
        final LinearLayout section;
        final List<AnimeItem> sectionItems;
        final AnimeAdapter adapter;

        HomeSectionBinding(LinearLayout section, List<AnimeItem> sectionItems, AnimeAdapter adapter) {
            this.section = section;
            this.sectionItems = sectionItems;
            this.adapter = adapter;
        }
    }

    private static final class CacheSnapshot {
        final List<AnimeItem> items;
        final boolean fresh;

        CacheSnapshot(List<AnimeItem> items, boolean fresh) {
            this.items = items;
            this.fresh = fresh;
        }
    }

    private void loadSmartRecommendations(boolean forceRefresh) {
        loadDynamicModuleSection(
                "Nuestras recomendaciones",
                0xFF00ACC1,
                CACHE_KEY_HOME_RECOMMENDATIONS,
                HOME_RECOMMENDATIONS_CACHE_TTL_MS,
                forceRefresh,
                () -> openModuleSeeMore(com.example.anime.activities.GeneroAnimeActivity.MODULE_RECOMMENDATIONS, "Nuestras recomendaciones"),
                () -> recommendationManager != null
                        ? recommendationManager.getPersonalizedRecommendations(HOME_MODULE_ITEMS)
                        : new ArrayList<>()
        );
    }

    private void loadMostPopular(boolean forceRefresh) {
        loadDynamicModuleSection(
                "Lo mas popular",
                0xFFFF9800,
                CACHE_KEY_HOME_POPULAR,
                HOME_POPULAR_CACHE_TTL_MS,
                forceRefresh,
                () -> openModuleSeeMore(com.example.anime.activities.GeneroAnimeActivity.MODULE_POPULAR, "Lo mas popular"),
                () -> {
                    List<AnimeItem> resolved = new ArrayList<>();

                    try {
                        List<String> topTitles = JikanApiClient.fetchTopAnimeTitles(24);
                        if (animeSourceResolver != null) {
                            resolved.addAll(animeSourceResolver.resolvePreferAnimeAV1(topTitles, HOME_MODULE_ITEMS));
                        }
                    } catch (Exception e) {
                        Log.w("HomeFragment", "Popular module Jikan fetch failed, using AV1 fallback", e);
                    }

                    if (resolved.size() < HOME_MODULE_ITEMS) {
                        List<AnimeItem> av1Fallback = AnimeAV1Scraper.fetchByGenre("accion", 1, HOME_MODULE_ITEMS);
                        for (AnimeItem item : av1Fallback) {
                            if (item == null) continue;
                            item.setAnime(true);
                            item.setFuente("animeav1");
                            item.setDublado(false);
                        }
                        appendUniqueItems(resolved, av1Fallback, HOME_MODULE_ITEMS);
                    }
                    return resolved;
                }
        );
    }

    private void loadCurrentSeasonModule(boolean forceRefresh) {
        loadDynamicModuleSection(
                "Animes de Temporada",
                0xFF26A69A,
                CACHE_KEY_HOME_SEASON_NOW,
                HOME_JIKAN_SEASON_CACHE_TTL_MS,
                forceRefresh,
                null,
                () -> resolveJikanSeasonTitles(
                        JikanApiClient.fetchCurrentSeasonAnimeTitles(16),
                        "romance"
                )
        );
    }

    private void loadMostSearchedSeasonModule(boolean forceRefresh) {
        loadDynamicModuleSection(
                "Lo que muchos buscan",
                0xFFEF5350,
                CACHE_KEY_HOME_SEASON_SPRING_2024,
                HOME_JIKAN_SEASON_CACHE_TTL_MS,
                forceRefresh,
                null,
                () -> resolveJikanSeasonTitles(
                        JikanApiClient.fetchSeasonAnimeTitles(2024, "spring", 16),
                        "accion"
                )
        );
    }

    private List<AnimeItem> resolveJikanSeasonTitles(List<String> titles, String fallbackGenreSlug) throws Exception {
        List<AnimeItem> resolved = new ArrayList<>();
        try {
            if (animeSourceResolver != null) {
                resolved.addAll(animeSourceResolver.resolvePreferAnimeAV1(titles, HOME_MODULE_ITEMS));
            }
        } catch (Exception e) {
            Log.w("HomeFragment", "Season module resolve failed, using AV1 fallback", e);
        }

        if (resolved.size() < HOME_MODULE_ITEMS) {
            List<AnimeItem> fallback = AnimeAV1Scraper.fetchByGenre(fallbackGenreSlug, 1, HOME_MODULE_ITEMS);
            for (AnimeItem item : fallback) {
                if (item == null) continue;
                item.setAnime(true);
                item.setFuente("animeav1");
                item.setDublado(false);
            }
            appendUniqueItems(resolved, fallback, HOME_MODULE_ITEMS);
        }
        return resolved;
    }

    private void loadDynamicModuleSection(
            String title,
            int accentColor,
            String cacheKey,
            long ttlMs,
            boolean forceRefresh,
            Runnable onSeeMore,
            SectionItemsLoader loader
    ) {
        if (!isAdded() || genreContainer == null) return;

        HomeSectionBinding binding = createHomeSection(title, accentColor, onSeeMore);
        genreContainer.addView(binding.section);

        CacheSnapshot cacheSnapshot = getGenreCacheSnapshot(cacheKey, ttlMs, forceRefresh, true);
        if (cacheSnapshot != null && cacheSnapshot.items != null) {
            replaceAdapterItems(binding.sectionItems, binding.adapter, cacheSnapshot.items);
            binding.section.setVisibility(cacheSnapshot.items.isEmpty() ? View.GONE : View.VISIBLE);
        }

        // Stale-while-revalidate: si hay cache (aunque esté vencido), mostrar primero y refrescar en fondo.
        boolean shouldFetch = forceRefresh || cacheSnapshot == null || !cacheSnapshot.fresh;
        if (!shouldFetch) {
            return;
        }

        executor.execute(() -> {
            try {
                List<AnimeItem> items = loader.load();
                List<AnimeItem> normalized = normalizeHomeModuleItems(items);
                putGenreCache(cacheKey, normalized, ttlMs);
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    replaceAdapterItems(binding.sectionItems, binding.adapter, normalized);
                    binding.section.setVisibility(normalized.isEmpty() ? View.GONE : View.VISIBLE);
                });
            } catch (Exception e) {
                Log.e("HomeFragment", "Error loading dynamic module " + title, e);
                mainHandler.post(() -> {
                    // Si no hay cache visible, ocultar. Si ya mostramos cache, mantenerla.
                    if (isAdded() && (cacheSnapshot == null || cacheSnapshot.items == null || cacheSnapshot.items.isEmpty())) {
                        binding.section.setVisibility(View.GONE);
                    }
                });
            }
        });
    }

    private HomeSectionBinding createHomeSection(String title, int accentColor, @Nullable Runnable onSeeMore) {
        Context ctx = requireContext();

        LinearLayout section = new LinearLayout(ctx);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dpToPx(16), dpToPx(14), dpToPx(16), dpToPx(10));

        View bar = new View(ctx);
        LinearLayout.LayoutParams barP = new LinearLayout.LayoutParams(dpToPx(4), dpToPx(20));
        barP.setMarginEnd(dpToPx(10));
        bar.setLayoutParams(barP);
        bar.setBackgroundColor(accentColor);
        header.addView(bar);

        TextView tvNombre = new TextView(ctx);
        LinearLayout.LayoutParams tvP = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvNombre.setLayoutParams(tvP);
        tvNombre.setText(title);
        tvNombre.setTextColor(0xFFFFFFFF);
        tvNombre.setTextSize(16);
        tvNombre.setTypeface(tvNombre.getTypeface(), Typeface.BOLD);
        header.addView(tvNombre);

        if (onSeeMore != null) {
            TextView tvVerMas = new TextView(ctx);
            tvVerMas.setText("Ver más ▶");
            tvVerMas.setTextColor(accentColor);
            tvVerMas.setTextSize(13);
            tvVerMas.setPadding(dpToPx(8), dpToPx(4), 0, dpToPx(4));
            tvVerMas.setOnClickListener(v -> onSeeMore.run());
            header.addView(tvVerMas);
        }

        section.addView(header);

        RecyclerView rv = new RecyclerView(ctx);
        rv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        rv.setPadding(dpToPx(12), 0, dpToPx(12), 0);
        rv.setClipToPadding(false);
        rv.setItemAnimator(null);

        List<AnimeItem> sectionList = new ArrayList<>();
        AnimeAdapter sectionAdapter = new AnimeAdapter(ctx, sectionList, this);
        LinearLayoutManager llm = new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false);
        rv.setLayoutManager(llm);
        rv.setAdapter(sectionAdapter);
        section.addView(rv);

        View divider = new View(ctx);
        LinearLayout.LayoutParams divP = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(1));
        divP.setMargins(dpToPx(16), dpToPx(12), dpToPx(16), 0);
        divider.setLayoutParams(divP);
        divider.setBackgroundColor(0xFF2A2A45);
        section.addView(divider);

        activeSectionAdapters.add(sectionAdapter);
        return new HomeSectionBinding(section, sectionList, sectionAdapter);
    }

    private void openModuleSeeMore(String moduleType, String title) {
        if (!isAdded()) return;
        Intent intent = new Intent(requireContext(), com.example.anime.activities.GeneroAnimeActivity.class);
        intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_MODULE_TYPE, moduleType);
        intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_GENERO_NOMBRE, title);
        startActivity(intent);
    }

    private List<AnimeItem> normalizeHomeModuleItems(List<AnimeItem> source) {
        List<AnimeItem> normalized = new ArrayList<>();
        if (source == null || source.isEmpty()) return normalized;

        Set<String> seen = new LinkedHashSet<>();
        for (AnimeItem item : source) {
            if (item == null || item.getTitulo() == null || item.getDetailUrl() == null) continue;
            String key = item.getDetailUrl().trim().toLowerCase();
            if (key.isEmpty() || seen.contains(key)) continue;
            seen.add(key);

            AnimeItem clean = copyAnimeItem(item);
            clean.setAnime(true);
            if (clean.getFuente() == null || clean.getFuente().trim().isEmpty()) {
                clean.setFuente("animeav1");
            }
            normalized.add(clean);
            if (normalized.size() >= HOME_MODULE_ITEMS) break;
        }
        return normalized;
    }

    private void appendUniqueItems(List<AnimeItem> target, List<AnimeItem> source, int limit) {
        if (target == null || source == null || target.size() >= limit) return;
        Set<String> seen = new HashSet<>();
        for (AnimeItem item : target) {
            if (item != null && item.getDetailUrl() != null) {
                seen.add(item.getDetailUrl().trim().toLowerCase());
            }
        }
        for (AnimeItem item : source) {
            if (target.size() >= limit) break;
            if (item == null || item.getDetailUrl() == null) continue;
            String key = item.getDetailUrl().trim().toLowerCase();
            if (key.isEmpty() || seen.contains(key)) continue;
            seen.add(key);
            target.add(copyAnimeItem(item));
        }
    }

    /**
     * Initial cache population does not need a full adapter invalidation. Network
     * refreshes retain the existing adapter and only fall back to a full refresh
     * when its visible items actually need replacement.
     */
    private void replaceAdapterItems(List<AnimeItem> target, RecyclerView.Adapter<?> adapter,
                                     List<AnimeItem> incoming) {
        int oldSize = target.size();
        List<AnimeItem> safeIncoming = incoming == null ? java.util.Collections.emptyList() : incoming;
        target.clear();
        target.addAll(safeIncoming);
        if (oldSize == 0) {
            if (!safeIncoming.isEmpty()) adapter.notifyItemRangeInserted(0, safeIncoming.size());
        } else if (safeIncoming.isEmpty()) {
            adapter.notifyItemRangeRemoved(0, oldSize);
        } else {
            adapter.notifyDataSetChanged();
        }
    }

    private AnimeItem copyAnimeItem(AnimeItem source) {
        AnimeItem copy = new AnimeItem(
                source.getTitulo(),
                source.getEpisodio(),
                source.getImagenUrl(),
                source.getDetailUrl(),
                source.getDayOfWeek()
        );
        copy.setAnime(source.isAnime());
        copy.setHasLatino(false);
        copy.setDublado(false);
        copy.setFuente(source.getFuente());
        copy.setSinopsis(source.getSinopsis());
        copy.setSeasonUrls(source.getSeasonUrls());
        return copy;
    }

    // --------------------------------------
    // AnimeAV1 Sections
    // --------------------------------------

    private void loadAnimeAV1Generos(boolean forceRefresh) {
        if (genreContainer == null) return;
        for (String[] genero : AV1_GENEROS) {
            String nombre = genero[0];
            String slug = genero[1];
            addAV1GeneroSection(nombre, slug, forceRefresh);
        }
    }

    private void addAV1GeneroSection(String nombre, String slug, boolean forceRefresh) {
        if (!isAdded() || genreContainer == null) return;
        Context ctx = requireContext();

        LinearLayout section = new LinearLayout(ctx);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Header con título y "Ver más"
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dpToPx(16), dpToPx(14), dpToPx(16), dpToPx(10));

        View bar = new View(ctx);
        LinearLayout.LayoutParams barP = new LinearLayout.LayoutParams(dpToPx(4), dpToPx(20));
        barP.setMarginEnd(dpToPx(10));
        bar.setLayoutParams(barP);
        bar.setBackgroundColor(0xFF4CAF50); // Color verde para AnimeAV1
        header.addView(bar);

        TextView tvNombre = new TextView(ctx);
        LinearLayout.LayoutParams tvP = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvNombre.setLayoutParams(tvP);
        tvNombre.setText(nombre);
        tvNombre.setTextColor(0xFFFFFFFF);
        tvNombre.setTextSize(16);
        tvNombre.setTypeface(tvNombre.getTypeface(), Typeface.BOLD);
        header.addView(tvNombre);

        TextView tvVerMas = new TextView(ctx);
        tvVerMas.setText("Ver más ▶");
        tvVerMas.setTextColor(0xFF4CAF50);
        tvVerMas.setTextSize(13);
        tvVerMas.setPadding(dpToPx(8), dpToPx(4), 0, dpToPx(4));
        tvVerMas.setOnClickListener(v -> {
            Intent intent = new Intent(ctx, com.example.anime.activities.GeneroAnimeActivity.class);
            intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_GENERO_SLUG, slug);
            intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_GENERO_NOMBRE, nombre);
            startActivity(intent);
        });
        header.addView(tvVerMas);
        section.addView(header);

        // RecyclerView horizontal
        RecyclerView rv = new RecyclerView(ctx);
        rv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        rv.setPadding(dpToPx(12), 0, dpToPx(12), 0);
        rv.setClipToPadding(false);
        rv.setItemAnimator(null);
        List<AnimeItem> sectionList = new ArrayList<>();
        AnimeAdapter sectionAdapter = new AnimeAdapter(ctx, sectionList, this);
        LinearLayoutManager llm = new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false);
        rv.setLayoutManager(llm);
        rv.setAdapter(sectionAdapter);
        activeSectionAdapters.add(sectionAdapter);
        section.addView(rv);

        View divider = new View(ctx);
        LinearLayout.LayoutParams divP = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(1));
        divP.setMargins(dpToPx(16), dpToPx(12), dpToPx(16), 0);
        divider.setLayoutParams(divP);
        divider.setBackgroundColor(0xFF2A2A45);
        section.addView(divider);

        genreContainer.addView(section);

        // Cargar 16 items con cache por género.
        String cacheKey = "animeav1:" + slug;
        CacheSnapshot cacheSnapshot = getGenreCacheSnapshot(cacheKey, HOME_GENRE_CACHE_TTL_MS, forceRefresh, true);
        if (cacheSnapshot != null && cacheSnapshot.items != null) {
            replaceAdapterItems(sectionList, sectionAdapter, cacheSnapshot.items);
            section.setVisibility(cacheSnapshot.items.isEmpty() ? View.GONE : View.VISIBLE);
            Log.d("HomeFragment", "AV1 cache hit " + slug + " -> " + cacheSnapshot.items.size() + " fresh=" + cacheSnapshot.fresh);
        }

        if (!forceRefresh && cacheSnapshot != null && cacheSnapshot.fresh) {
            return;
        }

        executor.execute(() -> {
            try {
                List<AnimeItem> items = AnimeAV1Scraper.fetchByGenre(slug, 1, 16);
                for (AnimeItem item : items) {
                    item.setFuente("animeav1");
                    item.setDublado(false);
                }
                putGenreCache(cacheKey, items, HOME_GENRE_CACHE_TTL_MS);
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    replaceAdapterItems(sectionList, sectionAdapter, items);
                    section.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
                });
            } catch (Exception e) {
                Log.e("HomeFragment", "Error loading AnimeAV1 " + nombre, e);
                mainHandler.post(() -> {
                    if (isAdded()) section.setVisibility(View.GONE);
                });
            }
        });
    }

    // --------------------------------------
    // AnimeV1 Sections
    // --------------------------------------

    private void loadAnimeV1Generos(boolean forceRefresh) {
        if (genreContainer == null) return;
        for (String[] genero : V1_GENEROS) {
            String nombre = genero[0];
            String slug   = genero[1];
            addV1GeneroSection(nombre, slug, forceRefresh);
        }
    }

    private void addV1GeneroSection(String nombre, String slug, boolean forceRefresh) {
        if (!isAdded() || genreContainer == null) return;
        Context ctx = requireContext();

        LinearLayout section = new LinearLayout(ctx);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Header con título y "Ver más"
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dpToPx(16), dpToPx(14), dpToPx(16), dpToPx(10));

        View bar = new View(ctx);
        LinearLayout.LayoutParams barP = new LinearLayout.LayoutParams(dpToPx(4), dpToPx(20));
        barP.setMarginEnd(dpToPx(10));
        bar.setLayoutParams(barP);
        bar.setBackgroundColor(0xFFFF4500);
        header.addView(bar);

        TextView tvNombre = new TextView(ctx);
        LinearLayout.LayoutParams tvP = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvNombre.setLayoutParams(tvP);
        tvNombre.setText(nombre);
        tvNombre.setTextColor(0xFFFFFFFF);
        tvNombre.setTextSize(16);
        tvNombre.setTypeface(tvNombre.getTypeface(), Typeface.BOLD);
        header.addView(tvNombre);

        TextView tvVerMas = new TextView(ctx);
        tvVerMas.setText("Ver más ▶");
        tvVerMas.setTextColor(0xFFFF4500);
        tvVerMas.setTextSize(13);
        tvVerMas.setPadding(dpToPx(8), dpToPx(4), 0, dpToPx(4));
        tvVerMas.setOnClickListener(v -> {
            Intent intent = new Intent(ctx, com.example.anime.activities.GeneroAnimeActivity.class);
            intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_GENERO_SLUG, slug);
            intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_GENERO_NOMBRE, nombre);
            startActivity(intent);
        });
        header.addView(tvVerMas);
        section.addView(header);

        // RecyclerView horizontal
        RecyclerView rv = new RecyclerView(ctx);
        rv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        rv.setPadding(dpToPx(12), 0, dpToPx(12), 0);
        rv.setClipToPadding(false);
        rv.setItemAnimator(null);
        List<AnimeItem> sectionList = new ArrayList<>();
        AnimeAdapter sectionAdapter = new AnimeAdapter(ctx, sectionList, this);
        LinearLayoutManager llm = new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false);
        rv.setLayoutManager(llm);
        rv.setAdapter(sectionAdapter);
        activeSectionAdapters.add(sectionAdapter);
        section.addView(rv);

        View divider = new View(ctx);
        LinearLayout.LayoutParams divP = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(1));
        divP.setMargins(dpToPx(16), dpToPx(12), dpToPx(16), 0);
        divider.setLayoutParams(divP);
        divider.setBackgroundColor(0xFF2A2A45);
        section.addView(divider);

        genreContainer.addView(section);

        // Cargar 16 items con cache por género.
        String cacheKey = "animev1:" + slug;
        CacheSnapshot cacheSnapshot = getGenreCacheSnapshot(cacheKey, HOME_GENRE_CACHE_TTL_MS, forceRefresh, true);
        if (cacheSnapshot != null && cacheSnapshot.items != null) {
            replaceAdapterItems(sectionList, sectionAdapter, cacheSnapshot.items);
            section.setVisibility(cacheSnapshot.items.isEmpty() ? View.GONE : View.VISIBLE);
            Log.d("HomeFragment", "V1 cache hit " + slug + " -> " + cacheSnapshot.items.size() + " fresh=" + cacheSnapshot.fresh);
        }

        if (!forceRefresh && cacheSnapshot != null && cacheSnapshot.fresh) {
            return;
        }

        executor.execute(() -> {
            try {
                List<AnimeItem> items = AnimeV1Scraper.fetchByGenreSlug(slug, 1, 16);
                for (AnimeItem item : items) item.setFuente("animev1");
                putGenreCache(cacheKey, items, HOME_GENRE_CACHE_TTL_MS);
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    replaceAdapterItems(sectionList, sectionAdapter, items);
                    section.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
                });
            } catch (Exception e) {
                mainHandler.post(() -> { if (isAdded()) section.setVisibility(View.GONE); });
            }
        });
    }

    // --------------------------------------
    // Existing Methods
    // --------------------------------------

    private boolean isHighDefinitionUrl(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        if (url.contains("pandrama.online") || url.contains("animev1.com")) return false;
        return url.startsWith("http://") || url.startsWith("https://");
    }

    private void loadCarouselBanners(boolean forceRefresh) {
        // Purgar cache en memoria si contiene URLs muertas o de baja resolución (no-HD)
        boolean hasStaleOrLowResInMem = false;
        for (AnimeItem it : HOME_CAROUSEL_MEM_CACHE) {
            if (it == null || it.getImagenUrl() == null || !isHighDefinitionUrl(it.getImagenUrl())
                    || it.getImagenUrl().contains("pandrama.online") || it.getImagenUrl().contains("animev1.com")) {
                hasStaleOrLowResInMem = true;
                break;
            }
        }
        if (hasStaleOrLowResInMem) {
            HOME_CAROUSEL_MEM_CACHE.clear();
            HOME_CAROUSEL_MEM_CACHE_AT = 0L;
        }

        if (!forceRefresh && isCacheFresh(HOME_CAROUSEL_MEM_CACHE_AT, HOME_CAROUSEL_CACHE_TTL_MS)
                && !HOME_CAROUSEL_MEM_CACHE.isEmpty()) {
            carouselItems.clear();
            carouselItems.addAll(copyAnimeItems(HOME_CAROUSEL_MEM_CACHE));
            if (carouselAdapter != null) carouselAdapter.notifyDataSetChanged();
            initCarouselPosition();
            Log.d("HomeFragment", "Carousel cache hit: " + carouselItems.size());
            return;
        }

        LocalJsonCacheManager.CacheEntry diskCarouselEntry =
                !forceRefresh && localJsonCache != null
                        ? localJsonCache.getEntry(LocalJsonCacheManager.KEY_HOME_CAROUSEL)
                        : null;
        boolean shouldRefreshFromNetwork = true;
        if (diskCarouselEntry != null) {
            List<AnimeItem> cachedItems = localJsonCache.parseAnimeItemList(diskCarouselEntry);
            boolean hasCorruptOrLowResImages = false;
            if (cachedItems != null) {
                for (AnimeItem item : cachedItems) {
                    if (item == null || item.getImagenUrl() == null
                            || !isHighDefinitionUrl(item.getImagenUrl())
                            || item.getImagenUrl().contains("pandrama.online")
                            || item.getImagenUrl().contains("animev1.com")) {
                        hasCorruptOrLowResImages = true;
                        break;
                    }
                }
            }

            if (hasCorruptOrLowResImages) {
                Log.w("HomeFragment", "Stale low-res carousel disk cache detected, purging to force HD refresh...");
                if (localJsonCache != null) localJsonCache.invalidate(LocalJsonCacheManager.KEY_HOME_CAROUSEL);
                HOME_CAROUSEL_MEM_CACHE.clear();
                cachedItems = null;
            }

            if (cachedItems != null && !cachedItems.isEmpty()) {
                HOME_CAROUSEL_MEM_CACHE.clear();
                HOME_CAROUSEL_MEM_CACHE.addAll(copyAnimeItems(cachedItems));
                HOME_CAROUSEL_MEM_CACHE_AT = diskCarouselEntry.savedAtMs > 0L
                        ? diskCarouselEntry.savedAtMs
                        : System.currentTimeMillis();

                carouselItems.clear();
                carouselItems.addAll(copyAnimeItems(cachedItems));
                if (carouselAdapter != null) carouselAdapter.notifyDataSetChanged();
                initCarouselPosition();
                Log.d("HomeFragment", "Carousel cache hit (disk): " + cachedItems.size()
                        + " fresh=" + diskCarouselEntry.isFresh());

                if (diskCarouselEntry.isFresh()) {
                    shouldRefreshFromNetwork = false;
                }
            }
        }

        if (!shouldRefreshFromNetwork) {
            return;
        }

        executor.execute(() -> {
            try {
                // 1. Obtener animes populares directamente de AniList (Ultra HD 1000x1500 px garantizado)
                List<AnimeItem> featured = new ArrayList<>();
                try {
                    List<AniListApiClient.AniListMedia> trending = AniListApiClient.fetchTrending(12);
                    if (trending != null && !trending.isEmpty()) {
                        for (AniListApiClient.AniListMedia media : trending) {
                            if (featured.size() >= 10) break;
                            try {
                                AnimeItem resolved = animeSourceResolver != null
                                        ? animeSourceResolver.resolveAniListToAnimeAV1(media)
                                        : null;
                                if (resolved != null) {
                                    featured.add(resolved);
                                }
                            } catch (Exception e) {
                                Log.w("HomeFragment", "Error resolviendo anime de AniList: " + media.getPreferredTitle(), e);
                            }
                        }
                    }
                } catch (Exception e) {
                    Log.w("HomeFragment", "Error consultando trending en AniList", e);
                }

                // 2. Si AniList no completó al menos 4, complementar con Jikan API v4
                if (featured.size() < 4) {
                    try {
                        List<JikanApiClient.JikanSeasonAnime> seasonPopular = JikanApiClient.fetchCurrentSeasonPopular(15);
                        if (seasonPopular != null && !seasonPopular.isEmpty()) {
                            for (JikanApiClient.JikanSeasonAnime jikanAnime : seasonPopular) {
                                if (featured.size() >= 10) break;
                                try {
                                    AnimeItem resolved = animeSourceResolver != null
                                            ? animeSourceResolver.resolveJikanToAnimeAV1(jikanAnime)
                                            : null;
                                    if (resolved != null) {
                                        boolean alreadyAdded = false;
                                        for (AnimeItem existing : featured) {
                                            if (existing != null && existing.getDetailUrl() != null
                                                    && existing.getDetailUrl().equalsIgnoreCase(resolved.getDetailUrl())) {
                                                alreadyAdded = true;
                                                break;
                                            }
                                        }
                                        if (!alreadyAdded) featured.add(resolved);
                                    }
                                } catch (Exception e) {
                                    Log.w("HomeFragment", "Error resolviendo anime para carrusel: " + jikanAnime.title, e);
                                }
                            }
                        }
                    } catch (Exception e) {
                        Log.w("HomeFragment", "Error consultando temporada actual en Jikan", e);
                    }
                }

                // 3. Fallback a AnimeAV1 enriquecido con AniList / Kitsu HD
                if (featured.size() < 4) {
                    try {
                        List<AnimeItem> av1Fallback = AnimeAV1Scraper.fetchByGenre("accion", 1, 8);
                        for (AnimeItem item : av1Fallback) {
                            if (item == null) continue;
                            item.setAnime(true);
                            item.setFuente("animeav1");
                            if (item.getEpisodio() == null || item.getEpisodio().isEmpty()) {
                                item.setEpisodio("DESTACADO");
                            }
                            // Enriquecer fallback con arte HD de AniList o Kitsu
                            try {
                                AniListApiClient.Artwork art = AniListApiClient.fetchArtwork(0, item.getTitulo());
                                if (art != null && !art.getBestCarouselImage().isEmpty()) {
                                    item.setImagenUrl(art.getBestCarouselImage());
                                }
                            } catch (Exception e) {
                                Log.w("HomeFragment", "Error enriqueciendo fallback con AniList HD", e);
                            }

                            boolean alreadyAdded = false;
                            for (AnimeItem existing : featured) {
                                if (existing != null && existing.getDetailUrl() != null
                                        && existing.getDetailUrl().equalsIgnoreCase(item.getDetailUrl())) {
                                    alreadyAdded = true;
                                    break;
                                }
                            }
                            if (!alreadyAdded) {
                                featured.add(item);
                            }
                            if (featured.size() >= 8) break;
                        }
                    } catch (Exception e) {
                        Log.w("HomeFragment", "Fallback de AnimeAV1 para carrusel fallo", e);
                    }
                }

                if (!featured.isEmpty()) {
                    HOME_CAROUSEL_MEM_CACHE.clear();
                    HOME_CAROUSEL_MEM_CACHE.addAll(copyAnimeItems(featured));
                    HOME_CAROUSEL_MEM_CACHE_AT = System.currentTimeMillis();
                    if (localJsonCache != null) {
                        localJsonCache.putAnimeItemList(
                                LocalJsonCacheManager.KEY_HOME_CAROUSEL,
                                featured,
                                HOME_CAROUSEL_CACHE_TTL_MS
                        );
                    }

                    int currentReal = (carouselItems != null && !carouselItems.isEmpty() && vpCarousel != null)
                            ? (vpCarousel.getCurrentItem() % carouselItems.size()) : 0;
                    carouselItems.clear();
                    carouselItems.addAll(featured);
                    mainHandler.post(() -> {
                        if (carouselAdapter != null) carouselAdapter.notifyDataSetChanged();
                        if (vpCarousel != null && !featured.isEmpty()) {
                            int count = featured.size();
                            int center = (Integer.MAX_VALUE / 2) - ((Integer.MAX_VALUE / 2) % count) + (currentReal % count);
                            vpCarousel.setCurrentItem(center, false);
                            setupDots(count, currentReal % count);
                        }
                        startCarouselAutoScroll();
                    });
                    Log.d("HomeFragment", "Carousel cargado: " + featured.size() + " animes de Jikan + AnimeAV1");
                } else {
                    Log.w("HomeFragment", "No se pudieron obtener animes para el carrusel");
                }
            } catch (Exception e) {
                Log.e("HomeFragment", "Error general cargando carrusel", e);
            }
        });
    }

    private void setupCarouselInteractions() {
        if (vpCarousel == null) return;

        // 1. Pausa táctil al mantener el dedo presionado
        View rvInternal = vpCarousel.getChildAt(0);
        if (rvInternal != null) {
            rvInternal.setOnTouchListener((v, event) -> {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        stopCarouselAutoScroll();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        startCarouselAutoScroll();
                        break;
                }
                return false;
            });
        }

        // 2. Control de estado de arrastre y sincronización de dots fijos
        vpCarousel.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrollStateChanged(int state) {
                if (state == ViewPager2.SCROLL_STATE_DRAGGING) {
                    stopCarouselAutoScroll();
                } else if (state == ViewPager2.SCROLL_STATE_IDLE) {
                    startCarouselAutoScroll();
                }
            }

            @Override
            public void onPageSelected(int position) {
                if (carouselItems != null && !carouselItems.isEmpty()) {
                    int realIndex = position % carouselItems.size();
                    updateDots(realIndex);
                }
            }
        });

        // 3. Transición suave y cinematográfica (PageTransformer)
        CompositePageTransformer transformer = new CompositePageTransformer();
        float density = getResources().getDisplayMetrics().density;
        transformer.addTransformer(new MarginPageTransformer((int) (8 * density)));
        transformer.addTransformer((page, position) -> {
            float factor = 1 - Math.abs(position);
            page.setScaleY(0.95f + factor * 0.05f);
            page.setAlpha(0.6f + factor * 0.4f);
        });
        vpCarousel.setPageTransformer(transformer);
    }

    private void setupDots(int totalItems, int activeIndex) {
        if (dotsIndicator == null || getContext() == null) return;
        dotsIndicator.removeAllViews();
        if (totalItems <= 1) return;

        int total = Math.min(totalItems, 8);
        float density = getResources().getDisplayMetrics().density;
        int dotH = (int) (4 * density);
        int margin = (int) (3 * density);

        for (int i = 0; i < total; i++) {
            boolean isActive = (i == (activeIndex % total));
            int dotW = (int) ((isActive ? 24 : 7) * density);

            View dot = new View(requireContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dotW, dotH);
            lp.setMargins(margin, 0, margin, 0);
            dot.setLayoutParams(lp);

            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.RECTANGLE);
            shape.setCornerRadius(dotH / 2f);
            shape.setColor(isActive ? 0xFFFF6600 : 0x55FFFFFF);
            dot.setBackground(shape);

            dotsIndicator.addView(dot);
        }
    }

    private void updateDots(int activeIndex) {
        if (dotsIndicator == null || dotsIndicator.getChildCount() == 0 || getContext() == null) return;
        int total = dotsIndicator.getChildCount();
        int active = activeIndex % total;
        float density = getResources().getDisplayMetrics().density;
        int dotH = (int) (4 * density);

        for (int i = 0; i < total; i++) {
            View dot = dotsIndicator.getChildAt(i);
            if (dot == null) continue;
            boolean isActive = (i == active);
            int dotW = (int) ((isActive ? 24 : 7) * density);
            ViewGroup.LayoutParams lp = dot.getLayoutParams();
            if (lp.width != dotW) {
                lp.width = dotW;
                dot.setLayoutParams(lp);
            }
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.RECTANGLE);
            shape.setCornerRadius(dotH / 2f);
            shape.setColor(isActive ? 0xFFFF6600 : 0x55FFFFFF);
            dot.setBackground(shape);
        }
    }

    private void initCarouselPosition() {
        if (vpCarousel == null || carouselItems == null || carouselItems.isEmpty()) return;
        int count = carouselItems.size();
        int center = (Integer.MAX_VALUE / 2) - ((Integer.MAX_VALUE / 2) % count);
        vpCarousel.setCurrentItem(center, false);
        setupDots(count, 0);
    }

    private void startCarouselAutoScroll() {
        stopCarouselAutoScroll();
        if (vpCarousel != null && carouselItems != null && !carouselItems.isEmpty() && isResumed()) {
            carouselHandler.postDelayed(carouselRunnable, CAROUSEL_AUTO_SCROLL_INTERVAL_MS);
        }
    }

    private void stopCarouselAutoScroll() {
        carouselHandler.removeCallbacks(carouselRunnable);
    }

    private void loadContinueWatching() {
        hydrateNewEpisodeUrlsFromStorage();
        java.util.LinkedHashMap<String, AnimeItem> pendingByAnime = new java.util.LinkedHashMap<>();

        // 1. Leer primero de Room (fuente de verdad sincronizada con cloud)
        hydrateContinueWatchingFromRoom(pendingByAnime);

        // 2. Complementar con SharedPreferences para datos legacy no migrados
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        if (!raw.isEmpty()) {
            java.util.Set<String> seenEpisodeUrls = new java.util.HashSet<>();
            String[] entries = raw.split("\\|\\|");
            for (int entryIndex = entries.length - 1; entryIndex >= 0; entryIndex--) {
                String entry = entries[entryIndex];
                String[] parts = entry.split("\\|", 4);
                if (parts.length < 4) continue;

                String titulo   = parts[0];
                String episodio = parts[1];
                String imagen   = parts[2];
                String urlRaw   = parts[3];

                String url;
                String fuente;
                if (urlRaw.contains("@@")) {
                    int sep = urlRaw.indexOf("@@");
                    url    = WatchedManager.cleanUrl(urlRaw.substring(0, sep));
                    fuente = urlRaw.substring(sep + 2);
                } else {
                    url    = WatchedManager.cleanUrl(urlRaw);
                    fuente = "";
                }

                if (url.isEmpty()) continue;
                if (WatchedManager.extractEpisodeNumber(url) <= 0) continue;
                if (DismissedContinueWatchingManager.isDismissed(requireContext(), titulo, url)) continue;
                boolean isEntryNew = newEpisodeUrls.contains(normalizeEpisodeUrlForFlag(url));
                if (WatchedManager.isWatched(requireContext(), url)) {
                    clearNewEpisodeFlag(requireContext(), url);
                    continue;
                }
                String episodeKey = WatchedManager.cleanUrl(url);
                if (episodeKey.isEmpty() || !seenEpisodeUrls.add(episodeKey)) continue;

                AnimeItem item = new AnimeItem(titulo, episodio, imagen, url, 0);
                if (!fuente.isEmpty()) item.setFuente(fuente);
                item.setNewEpisode(newEpisodeUrls.contains(normalizeEpisodeUrlForFlag(url)));
                long pMs = ContinueWatchingManager.getSavedProgressMs(requireContext(), url);
                if (pMs > 0) item.setProgressMs(pMs);
                long dMs = ContinueWatchingManager.getSavedDurationMs(requireContext(), url);
                if (dMs > 0) item.setDurationMs(dMs);
                addSequentialContinueCandidate(pendingByAnime, item);
            }
        }

        // 3. Si SharedPreferences está vacío pero Room tiene datos, restaurar SP desde Room
        if (raw.isEmpty() && !pendingByAnime.isEmpty()) {
            restoreSharedPreferencesFromRoom(pendingByAnime);
        }

        List<AnimeItem> nextList = new ArrayList<>(pendingByAnime.values());
        nextList.sort((a, b) -> {
            // Prioridad 1: Episodios nuevos recién descubiertos van al frente del carrusel
            if (a.isNewEpisode() && !b.isNewEpisode()) return -1;
            if (!a.isNewEpisode() && b.isNewEpisode()) return 1;

            // Prioridad 2: Fecha de visualización más reciente
            int timeCmp = Long.compare(b.getLastWatchedAt(), a.getLastWatchedAt());
            if (timeCmp != 0) {
                return timeCmp;
            }
            return 0;
        });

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
                adapterContinue.updateItems(nextList);
                animateContinueWatchingEntranceIfNeeded();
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

        String leftImage = left.getImagenUrl() != null ? left.getImagenUrl().trim() : "";
        String rightImage = right.getImagenUrl() != null ? right.getImagenUrl().trim() : "";
        if (!leftImage.equals(rightImage)) return false;

        String leftFuente = left.getFuente() != null ? left.getFuente().trim() : "";
        String rightFuente = right.getFuente() != null ? right.getFuente().trim() : "";
        if (!leftFuente.equals(rightFuente)) return false;

        if (left.isNewEpisode() != right.isNewEpisode()) return false;
        if (Math.abs(left.getProgressMs() - right.getProgressMs()) > 2000L) return false;
        return left.getDurationMs() == right.getDurationMs();
    }

    private void restoreSharedPreferencesFromRoom(java.util.LinkedHashMap<String, AnimeItem> pendingByAnime) {
        try {
            StringBuilder raw = new StringBuilder();
            for (AnimeItem item : pendingByAnime.values()) {
                if (item == null || item.getDetailUrl() == null) continue;
                if (raw.length() > 0) raw.append("||");
                String url = item.getDetailUrl();
                String fuente = item.getFuente();
                if (fuente != null && !fuente.isEmpty()) {
                    url = url + "@@" + fuente;
                }
                raw.append(item.getTitulo() != null ? item.getTitulo() : "").append("|")
                        .append(item.getEpisodio() != null ? item.getEpisodio() : "").append("|")
                        .append(item.getImagenUrl() != null ? item.getImagenUrl() : "").append("|")
                        .append(url);
            }
            requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_HISTORY, raw.toString())
                    .apply();
            android.util.Log.d("HomeFragment", "SharedPreferences restored from Room: " + pendingByAnime.size() + " items");
        } catch (Exception e) {
            android.util.Log.w("HomeFragment", "Failed to restore SharedPreferences from Room: " + e.getMessage());
        }
    }

    private void hydrateNewEpisodeUrlsFromStorage() {
        if (!isAdded()) return;
        newEpisodeUrls.clear();
        newEpisodeUrls.addAll(readNewEpisodeUrls(requireContext()));
    }

    private void hydrateContinueWatchingFromRoom(java.util.LinkedHashMap<String, AnimeItem> pendingByAnime) {
        if (!isAdded() || pendingByAnime == null) return;
        try {
            List<com.example.anime.data.local.entity.ContinueWatchingEntity> entries =
                    com.example.anime.data.local.LocalPersistenceManager
                            .getInstance(requireContext())
                            .getContinueWatching();
            if (entries == null) return;
            for (com.example.anime.data.local.entity.ContinueWatchingEntity entity : entries) {
                if (entity == null) continue;
                String title = entity.getTitulo();
                String img = entity.getImagenUrl();
                if (title == null || title.trim().isEmpty() || img == null || img.trim().isEmpty()
                        || img.trim().equalsIgnoreCase("null") || img.trim().equalsIgnoreCase("undefined")) continue;
                String lowerTitle = title.trim().toLowerCase();
                if (lowerTitle.equals("animeav1") || lowerTitle.equals("animev1") || lowerTitle.equals("jkanime") || lowerTitle.equals("latinoyt")) continue;
                String episodeUrl = WatchedManager.cleanUrl(entity.getEpisodeUrl());
                if (episodeUrl.isEmpty()) episodeUrl = WatchedManager.cleanUrl(entity.getDetailUrl());
                if (episodeUrl.isEmpty()) continue;
                if (DismissedContinueWatchingManager.isDismissed(requireContext(), title, episodeUrl)) continue;
                int episodeNumber = entity.getEpisodeNumber() > 0
                        ? entity.getEpisodeNumber()
                        : WatchedManager.extractEpisodeNumber(episodeUrl);
                AnimeItem item = new AnimeItem(
                        title,
                        episodeNumber > 0 ? "Episodio " + episodeNumber : "",
                        img,
                        episodeUrl,
                        0
                );
                if (entity.getFuente() != null && !entity.getFuente().isEmpty()) {
                    item.setFuente(entity.getFuente());
                }
                long progressMs = entity.getProgressMs();
                if (progressMs <= 0) {
                    progressMs = ContinueWatchingManager.getSavedProgressMs(requireContext(), episodeUrl);
                }
                item.setProgressMs(progressMs);

                long durationMs = entity.getDurationMs();
                if (durationMs <= 0) {
                    durationMs = ContinueWatchingManager.getSavedDurationMs(requireContext(), episodeUrl);
                }
                item.setDurationMs(durationMs);

                item.setLastWatchedAt(entity.getLastWatchedAt());
                item.setNewEpisode(entity.isHasNewEpisode()
                        || newEpisodeUrls.contains(normalizeEpisodeUrlForFlag(episodeUrl)));
                if (progressMs > 0) {
                    ContinueWatchingManager.saveProgressMs(requireContext(), episodeUrl, progressMs);
                }
                if (durationMs > 0) {
                    ContinueWatchingManager.saveDurationMs(requireContext(), episodeUrl, durationMs);
                }
                addSequentialContinueCandidate(pendingByAnime, item);
            }
        } catch (Exception e) {
            Log.w("HomeFragment", "Room hydrate ContinueWatching failed: " + e.getMessage());
        }
    }

    private static boolean isValidContinueItem(AnimeItem item) {
        if (item == null) return false;
        String title = item.getTitulo();
        if (title == null || title.trim().isEmpty()) return false;
        String lower = title.trim().toLowerCase();
        if (lower.equals("animeav1") || lower.equals("animev1") || lower.equals("jkanime") || lower.equals("latinoyt")) return false;
        if (lower.startsWith("http")) return false;
        if (title.contains(".") && !title.contains(" ")) return false;
        String img = item.getImagenUrl();
        if (img == null || img.trim().isEmpty() || img.trim().equalsIgnoreCase("null") || img.trim().equalsIgnoreCase("undefined")) return false;
        String url = item.getDetailUrl();
        return url != null && !url.trim().isEmpty();
    }

    private void addSequentialContinueCandidate(Map<String, AnimeItem> pendingByAnime, AnimeItem item) {
        if (pendingByAnime == null || item == null) return;
        if (!isValidContinueItem(item)) return;
        String cleanUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        if (cleanUrl.isEmpty()) return;
        int episodeNumber = WatchedManager.extractEpisodeNumber(cleanUrl);
        if (episodeNumber <= 0) return;
        boolean isEntryNew = item.isNewEpisode()
                || newEpisodeUrls.contains(normalizeEpisodeUrlForFlag(cleanUrl));
        if (WatchedManager.isWatched(requireContext(), cleanUrl)) {
            clearNewEpisodeFlag(requireContext(), cleanUrl);
            return;
        }

        boolean isNew = isEntryNew;

        String animeBase = WatchedManager.getAnimeBaseUrl(cleanUrl);
        if (animeBase.isEmpty()) animeBase = cleanUrl;
        AnimeItem existing = pendingByAnime.get(animeBase);
        if (existing == null) {
            item.setDetailUrl(cleanUrl);
            item.setNewEpisode(isNew);
            pendingByAnime.put(animeBase, item);
            return;
        }

        int existingEpisode = WatchedManager.extractEpisodeNumber(existing.getDetailUrl());
        boolean shouldReplace = false;
        if (isNew && !existing.isNewEpisode()) {
            shouldReplace = (episodeNumber >= existingEpisode);
        } else if (!isNew && existing.isNewEpisode()) {
            shouldReplace = (episodeNumber > existingEpisode);
        } else if (episodeNumber > existingEpisode) {
            shouldReplace = true;
        } else if (episodeNumber == existingEpisode) {
            if (item.getProgressMs() > existing.getProgressMs()) {
                shouldReplace = true;
            } else if (item.getLastWatchedAt() > existing.getLastWatchedAt()) {
                shouldReplace = true;
            }
        } else if (item.getLastWatchedAt() > 0 && existing.getLastWatchedAt() > 0
                && item.getLastWatchedAt() > existing.getLastWatchedAt()) {
            shouldReplace = true;
        }

        if (shouldReplace) {
            item.setDetailUrl(cleanUrl);
            boolean finalIsNew = isNew || (existing.isNewEpisode() && newEpisodeUrls.contains(normalizeEpisodeUrlForFlag(cleanUrl)));
            item.setNewEpisode(finalIsNew);
            if (item.getLastWatchedAt() <= 0) {
                item.setLastWatchedAt(existing.getLastWatchedAt());
            }
            if (item.getProgressMs() <= 0 && episodeNumber == existingEpisode) {
                item.setProgressMs(existing.getProgressMs());
            }
            if (item.getDurationMs() <= 0) {
                item.setDurationMs(existing.getDurationMs());
            }
            pendingByAnime.put(animeBase, item);
        }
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

    private static String normalizeEpisodeUrlForFlag(String detailUrl) {
        return WatchedManager.cleanUrl(detailUrl);
    }

    public static final long NEW_EPISODE_BADGE_TTL_MS = 24 * 60 * 60 * 1000L; // 24 horas

    public static Set<String> readNewEpisodeUrls(Context context) {
        Set<String> result = new HashSet<>();
        if (context == null) return result;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_NEW_EPISODE_URLS, "");
        if (raw == null || raw.isEmpty()) return result;
        long now = System.currentTimeMillis();
        boolean needsCleanup = false;
        Set<String> activeUrls = new HashSet<>();

        for (String url : raw.split("\\|\\|")) {
            String clean = normalizeEpisodeUrlForFlag(url);
            if (clean.isEmpty()) continue;
            long flaggedAt = prefs.getLong("ts_" + clean, 0L);
            if (flaggedAt > 0L && (now - flaggedAt) > NEW_EPISODE_BADGE_TTL_MS) {
                needsCleanup = true;
                continue;
            }
            activeUrls.add(clean);
            result.add(clean);
        }
        if (needsCleanup) {
            writeNewEpisodeUrls(context, activeUrls);
        }
        return result;
    }

    private static void writeNewEpisodeUrls(Context context, Set<String> urls) {
        if (context == null) return;
        String joined = urls == null || urls.isEmpty() ? "" : String.join("||", urls);
        context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_NEW_EPISODE_URLS, joined)
                .apply();
    }

    public static void markNewEpisodeFlag(Context context, String detailUrl) {
        if (context == null) return;
        String clean = normalizeEpisodeUrlForFlag(detailUrl);
        if (clean.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE);
        Set<String> urls = readNewEpisodeUrls(context);
        if (urls.add(clean)) {
            writeNewEpisodeUrls(context, urls);
        }
        if (!prefs.contains("ts_" + clean)) {
            prefs.edit().putLong("ts_" + clean, System.currentTimeMillis()).apply();
        }
    }

    public static void clearNewEpisodeFlag(Context context, String detailUrl) {
        if (context == null) return;
        String clean = normalizeEpisodeUrlForFlag(detailUrl);
        if (clean.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE);
        Set<String> urls = readNewEpisodeUrls(context);
        if (urls.remove(clean)) {
            writeNewEpisodeUrls(context, urls);
        }
        prefs.edit().remove("ts_" + clean).apply();
    }

    private static void clearAllNewEpisodeFlags(Context context) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_NEW_EPISODE_URLS)
                .apply();
    }

    private void clearHistory() {
        requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE).edit().remove(KEY_HISTORY).apply();
        clearAllNewEpisodeFlags(requireContext());
        newEpisodeUrls.clear();
        prewarmQueuedUrls.clear();
        listContinue.clear();
        adapterContinue.notifyDataSetChanged();
        sectionContinueWatching.setVisibility(View.GONE);
        Toast.makeText(requireContext(), "Historial limpiado", Toast.LENGTH_SHORT).show();
    }

    public static void dismissFromHistory(Context context, AnimeItem item) {
        if (item == null || context == null) return;
        DismissedContinueWatchingManager.dismissAnime(context, item.getTitulo(), item.getDetailUrl());
        com.example.anime.utils.NextEpisodeValidator.removePendingForAnime(context, item.getDetailUrl());
        com.example.anime.utils.NextEpisodeValidator.removePendingForEpisodeUrl(context, item.getDetailUrl());
        removeFromHistory(context, item);
    }

    public static void removeFromHistory(Context context, AnimeItem item) {
        if (item == null || item.getDetailUrl() == null) return;
        String cleanUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        clearNewEpisodeFlag(context, cleanUrl);

        SharedPreferences prefs = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        List<String> entries = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String e : raw.split("\\|\\|")) {
                if (e.trim().isEmpty()) continue;
                String[] parts = e.split("\\|", 4);
                if (parts.length >= 4) {
                    String urlRaw = parts[3];
                    String existingUrl = urlRaw.contains("@@")
                            ? urlRaw.substring(0, urlRaw.indexOf("@@")) : urlRaw;
                    existingUrl = WatchedManager.cleanUrl(existingUrl);
                    String existingTitle = parts[0];
                    if (!existingUrl.equals(cleanUrl)
                            && !com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(existingTitle, existingUrl, item.getTitulo(), cleanUrl))
                        entries.add(e);
                }
            }
        }
        prefs.edit().putString(KEY_HISTORY, String.join("||", entries)).commit();

        // BRIDGE: Eliminar tambien de Room para evitar data drift
        bridgeRemoveContinueWatchingFromRoom(context, cleanUrl, item.getTitulo());
    }

    public static void saveToHistory(Context context, AnimeItem item) {
        if (item == null || item.getDetailUrl() == null || context == null) return;
        if (DismissedContinueWatchingManager.isDismissed(context, item.getTitulo(), item.getDetailUrl())) {
            android.util.Log.d("HomeFragment", "saveToHistory: skipping permanently dismissed anime " + item.getTitulo());
            return;
        }

        // -- Limpiar URL antes de guardar (evita " animeav1" concatenado) --
        String cleanDetailUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        if (cleanDetailUrl.isEmpty()) return;
        if (WatchedManager.extractEpisodeNumber(cleanDetailUrl) <= 0) return;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        String animeBaseUrl = getAnimeBaseUrl(cleanDetailUrl);
        String fuente = item.getFuente() != null ? item.getFuente() : "";
        long progressMs = ContinueWatchingManager.getSavedProgressMs(context, cleanDetailUrl);
        boolean hasNewEpisodeFlag = item.isNewEpisode()
                || readNewEpisodeUrls(context).contains(normalizeEpisodeUrlForFlag(cleanDetailUrl));

        if (shouldSkipNoOpContinueUpdate(context, item, cleanDetailUrl, animeBaseUrl, progressMs, hasNewEpisodeFlag, raw)) {
            return;
        }

        if (WatchedManager.isWatched(context, cleanDetailUrl) && !hasNewEpisodeFlag) {
            removeFromHistory(context, item);
            return;
        }
        int epNum = WatchedManager.extractEpisodeNumber(cleanDetailUrl);
        int maxWatched = WatchedManager.getMaxWatchedEpisodeForAnime(context, animeBaseUrl);
        boolean isSequentialContinue = (epNum > 0 && maxWatched > 0 && epNum == maxWatched + 1);

        boolean isEligible = hasNewEpisodeFlag
                || progressMs >= ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS
                || isSequentialContinue;

        if (!isEligible) {
            return;
        }

        // Prefer existing CW metadata over URL-derived fallbacks from background scans
        String bestTitle = null;
        String bestImagen = null;
        String bestFuente = null;
        if (!raw.isEmpty()) {
            for (String e : raw.split("\\|\\|")) {
                if (e.trim().isEmpty()) continue;
                String[] p = e.split("\\|", 4);
                if (p.length < 4) continue;
                String euRaw = p[3];
                String eu = euRaw.contains("@@") ? euRaw.substring(0, euRaw.indexOf("@@")) : euRaw;
                String euClean = WatchedManager.cleanUrl(eu);
                if (euClean.isEmpty()) continue;
                if (!animeBaseUrl.equals(getAnimeBaseUrl(euClean))
                        && !com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(p[0], euClean, item.getTitulo(), cleanDetailUrl)) continue;
                if (bestTitle == null) {
                    String t = p[0];
                    if (t != null && !t.isEmpty() && !t.contains(".") && !t.startsWith("http")) {
                        bestTitle = t;
                    }
                }
                if (bestImagen == null) {
                    String img = p[2];
                    if (img != null && !img.isEmpty()) bestImagen = img;
                }
                if (bestFuente == null) {
                    String f = euRaw.contains("@@") ? euRaw.substring(euRaw.indexOf("@@") + 2) : "";
                    if (!f.isEmpty()) bestFuente = f;
                }
            }
        }
        String finalTitle = item.getTitulo();
        if (bestTitle != null && (finalTitle == null || finalTitle.contains(".") || finalTitle.startsWith("http") || finalTitle.length() < bestTitle.length())) {
            finalTitle = bestTitle;
        }
        String finalImagen = item.getImagenUrl();
        if (finalImagen != null) {
            String trimmed = finalImagen.trim();
            if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null") || trimmed.equalsIgnoreCase("undefined")) {
                finalImagen = null;
            }
        }
        if (bestImagen != null && (finalImagen == null || finalImagen.isEmpty())) {
            String trimmedBest = bestImagen.trim();
            if (!trimmedBest.equalsIgnoreCase("null") && !trimmedBest.equalsIgnoreCase("undefined")) {
                finalImagen = trimmedBest;
            }
        }

        if (finalImagen == null || finalImagen.isEmpty() || finalImagen.startsWith("/")) {
            try {
                com.example.anime.database.entities.CachedAnimeDetail cached = com.example.anime.repository.CacheRepository.getInstance(context)
                        .peekAnimeDetail(animeBaseUrl);
                if (cached != null && cached.posterUrl != null && !cached.posterUrl.trim().isEmpty()) {
                    String p = cached.posterUrl.trim();
                    if (!p.equalsIgnoreCase("null") && !p.equalsIgnoreCase("undefined")) {
                        finalImagen = p;
                    }
                }
            } catch (Exception ignored) {}
        }

        if (finalImagen == null || finalImagen.isEmpty() || finalImagen.startsWith("/")) {
            try {
                com.example.anime.data.local.LocalPersistenceManager lpm =
                        com.example.anime.data.local.LocalPersistenceManager.getInstance(context);
                List<com.example.anime.data.local.entity.ContinueWatchingEntity> cwList = lpm.getContinueWatching();
                if (cwList != null) {
                    for (com.example.anime.data.local.entity.ContinueWatchingEntity cw : cwList) {
                        if (cw != null && com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(cw.getTitulo(), cw.getEpisodeUrl(), finalTitle, cleanDetailUrl)) {
                            if (cw.getImagenUrl() != null && !cw.getImagenUrl().trim().isEmpty() && !cw.getImagenUrl().equalsIgnoreCase("null")) {
                                finalImagen = cw.getImagenUrl().trim();
                                break;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        if (finalImagen != null && !finalImagen.isEmpty()) {
            finalImagen = finalImagen.trim();
            if (finalImagen.startsWith("//")) {
                finalImagen = "https:" + finalImagen;
            } else if (finalImagen.startsWith("/")) {
                if ("animeav1".equalsIgnoreCase(fuente) || cleanDetailUrl.contains("animeav1.com")) {
                    finalImagen = "https://animeav1.com" + finalImagen;
                } else {
                    finalImagen = "https://jkanime.net" + finalImagen;
                }
            }
            item.setImagenUrl(finalImagen);
        }

        if (bestFuente != null && (fuente == null || fuente.isEmpty())) {
            fuente = bestFuente;
        }

        // Validar que tengamos título e imagen válidos antes de persistir
        boolean hasValidTitle = finalTitle != null && !finalTitle.trim().isEmpty()
            && !finalTitle.trim().equalsIgnoreCase("animeav1")
            && !finalTitle.trim().equalsIgnoreCase("animev1")
            && !finalTitle.trim().equalsIgnoreCase("jkanime")
            && !finalTitle.trim().equalsIgnoreCase("latinoyt")
            && !finalTitle.trim().startsWith("http");
        boolean hasValidImage = finalImagen != null && !finalImagen.trim().isEmpty()
            && !finalImagen.trim().equalsIgnoreCase("null")
            && !finalImagen.trim().equalsIgnoreCase("undefined");
        if (!hasValidTitle || !hasValidImage) return;

        // Formato: titulo|episodio|imagen|url@@fuente
        // Usar @@ como separador fuente para evitar conflicto con | en textos
        String urlWithFuente = fuente.isEmpty() ? cleanDetailUrl : (cleanDetailUrl + "@@" + fuente);
        String newEntry = (finalTitle               != null ? finalTitle               : "") + "|"
                        + (item.getEpisodio()       != null ? item.getEpisodio()       : "") + "|"
                        + (finalImagen              != null ? finalImagen              : "") + "|"
                        + urlWithFuente;

        List<String> entries = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String e : raw.split("\\|\\|")) {
                if (e.trim().isEmpty()) continue;
                String[] parts = e.split("\\|", 4);
                if (parts.length >= 4) {
                    // Extraer solo la URL (sin la fuente que puede ir después de @@)
                    String existingUrlRaw = parts[3];
                    String existingUrl = existingUrlRaw.contains("@@")
                            ? existingUrlRaw.substring(0, existingUrlRaw.indexOf("@@"))
                            : existingUrlRaw;
                    existingUrl = WatchedManager.cleanUrl(existingUrl);
                    String existingBaseUrl = getAnimeBaseUrl(existingUrl);
                    String existingTitle = parts[0];
                    if (!existingUrl.equals(cleanDetailUrl)
                            && !animeBaseUrl.equals(existingBaseUrl)
                            && !com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(existingTitle, existingUrl, finalTitle, cleanDetailUrl)) {
                        entries.add(e);
                    }
                }
            }
        }
        entries.add(newEntry);
        while (entries.size() > MAX_HISTORY) entries.remove(0);
        prefs.edit().putString(KEY_HISTORY, String.join("||", entries)).commit();

        // BRIDGE: Guardar en Room como ContinueWatchingEntity
        bridgeContinueWatchingToRoom(context, item, cleanDetailUrl, animeBaseUrl);
    }

    /**
     * Guarda/actualiza ContinueWatching en Room para que SyncManager pueda subirlo a Firestore.
     */
    private static void bridgeContinueWatchingToRoom(Context context, AnimeItem item, String cleanUrl, String animeBaseUrl) {
        if (!isValidContinueItem(item)) {
            Log.d("HomeFragment", "Bridge skipped: invalid item (no title/image) for: " + cleanUrl);
            return;
        }
        try {
            com.example.anime.data.local.LocalPersistenceManager lpm =
                    com.example.anime.data.local.LocalPersistenceManager.getInstance(context);
            String canonicalAnimeId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(item.getTitulo(), cleanUrl);
            String animeId = !canonicalAnimeId.isEmpty() ? canonicalAnimeId
                    : com.example.anime.data.local.LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);

            com.example.anime.data.local.entity.ContinueWatchingEntity entity = new com.example.anime.data.local.entity.ContinueWatchingEntity(
                    animeId,
                    item.getTitulo(),
                    item.getImagenUrl(),
                    cleanUrl,
                    item.getFuente()
            );
            entity.setEpisodeUrl(cleanUrl);
            int epNumber = WatchedManager.extractEpisodeNumber(cleanUrl);
            if (epNumber > 0) entity.setEpisodeNumber(epNumber);
            if (item.isNewEpisode()) {
                entity.setHasNewEpisode(true);
            }
            long progressMs = item.getProgressMs() > 0 ? item.getProgressMs() : ContinueWatchingManager.getSavedProgressMs(context, cleanUrl);
            entity.setProgressMs(progressMs);
            long durationMs = item.getDurationMs() > 0 ? item.getDurationMs() : ContinueWatchingManager.getSavedDurationMs(context, cleanUrl);
            entity.setDurationMs(durationMs);
            if (durationMs > 0 && progressMs > 0) {
                entity.setProgressPercent((int) Math.min(100L, (progressMs * 100L) / durationMs));
            }
            long lastWatched = item.getLastWatchedAt() > 0 ? item.getLastWatchedAt() : System.currentTimeMillis();
            entity.setLastWatchedAt(lastWatched);
            if (!entity.isHasNewEpisode()
                    && readNewEpisodeUrls(context).contains(normalizeEpisodeUrlForFlag(cleanUrl))) {
                entity.setHasNewEpisode(true);
            }
            lpm.executeAsync(() -> lpm.saveContinueWatching(entity));
            android.util.Log.d("HomeFragment", "Bridge ContinueWatching to Room: " + cleanUrl);
        } catch (Exception e) {
            android.util.Log.w("HomeFragment", "Bridge ContinueWatching to Room failed: " + e.getMessage());
        }
    }

    private static void bridgeRemoveContinueWatchingFromRoom(Context context, String cleanUrl, @Nullable String animeTitle) {
        try {
            String animeBaseUrl = getAnimeBaseUrl(cleanUrl);
            String canonicalId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(animeTitle, cleanUrl);
            String legacyId = animeBaseUrl.isEmpty() ? "" : com.example.anime.data.local.LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);
            com.example.anime.data.local.LocalPersistenceManager lpm =
                    com.example.anime.data.local.LocalPersistenceManager.getInstance(context);
            lpm.executeAsync(() -> {
                if (!canonicalId.isEmpty()) lpm.removeContinueWatching(canonicalId);
                if (!legacyId.isEmpty() && !legacyId.equals(canonicalId)) lpm.removeContinueWatching(legacyId);
            });
            android.util.Log.d("HomeFragment", "Bridge remove ContinueWatching from Room: " + cleanUrl);
        } catch (Exception e) {
            android.util.Log.w("HomeFragment", "Bridge remove ContinueWatching from Room failed: " + e.getMessage());
        }
    }

    private static boolean shouldSkipNoOpContinueUpdate(Context context,
                                                        AnimeItem item,
                                                        String cleanDetailUrl,
                                                        String animeBaseUrl,
                                                        long progressMs,
                                                        boolean hasNewEpisodeFlag,
                                                        String rawHistory) {
        if (context == null || item == null) return false;
        boolean sameEpisodeInHistory = false;
        if (rawHistory != null && !rawHistory.isEmpty()) {
            for (String entry : rawHistory.split("\\|\\|")) {
                if (entry == null || entry.trim().isEmpty()) continue;
                String[] parts = entry.split("\\|", 4);
                if (parts.length < 4) continue;
                String urlRaw = parts[3];
                String existingUrl = urlRaw.contains("@@")
                        ? urlRaw.substring(0, urlRaw.indexOf("@@"))
                        : urlRaw;
                existingUrl = WatchedManager.cleanUrl(existingUrl);
                if (cleanDetailUrl.equals(existingUrl)) {
                    sameEpisodeInHistory = true;
                    break;
                }
            }
        }

        com.example.anime.data.local.entity.ContinueWatchingEntity existing = null;
        try {
            String animeId = com.example.anime.data.local.LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);
            existing = com.example.anime.data.local.LocalPersistenceManager
                    .getInstance(context)
                    .getContinueWatchingEntry(animeId);
        } catch (Exception ignored) {
            // If Room is unavailable for any reason, fall back to history-only signal.
        }

        if (!sameEpisodeInHistory && existing == null) return false;

        String existingEpisodeUrl = "";
        if (existing != null) {
            existingEpisodeUrl = WatchedManager.cleanUrl(existing.getEpisodeUrl());
            if (existingEpisodeUrl.isEmpty()) {
                existingEpisodeUrl = WatchedManager.cleanUrl(existing.getDetailUrl());
            }
        }

        if (!existingEpisodeUrl.isEmpty() && !cleanDetailUrl.equals(existingEpisodeUrl)) {
            return false;
        }

        long existingProgressMs = existing != null ? Math.max(0L, existing.getProgressMs()) : progressMs;
        boolean progressChanged = Math.abs(progressMs - existingProgressMs) >= CONTINUE_NOOP_PROGRESS_DELTA_MS;

        boolean storedNewFlag = readNewEpisodeUrls(context).contains(normalizeEpisodeUrlForFlag(cleanDetailUrl));
        boolean existingHasNew = storedNewFlag || (existing != null && existing.isHasNewEpisode());
        boolean newFlagChanged = hasNewEpisodeFlag && !existingHasNew;

        boolean metadataMissing = false;
        if (existing != null) {
            metadataMissing = isBlank(existing.getTitulo()) || isBlank(existing.getImagenUrl());
        }

        return !progressChanged && !newFlagChanged && !metadataMissing;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String getAnimeBaseUrl(String url) {
        return WatchedManager.getAnimeBaseUrl(url);
    }

    private boolean loadCachedRecents() {
        if (isCacheFresh(HOME_RECENT_MEM_CACHE_AT, HOME_RECENT_CACHE_TTL_MS)
                && !HOME_RECENT_MEM_CACHE.isEmpty()) {
            listRecent.clear();
            listRecent.addAll(copyAnimeItems(HOME_RECENT_MEM_CACHE.subList(0, Math.min(30, HOME_RECENT_MEM_CACHE.size()))));
            adapterRecent.notifyDataSetChanged();
            sectionRecent.setVisibility(View.VISIBLE);
            setRecentLoading(false);
            Log.d("HomeFragment", "Recent cache hit (memory): " + listRecent.size());
            return true;
        }

        if (localJsonCache != null) {
            LocalJsonCacheManager.CacheEntry recentEntry = localJsonCache.getEntry(LocalJsonCacheManager.KEY_HOME_RECENTS);
            if (recentEntry != null) {
                List<AnimeItem> cachedItems = localJsonCache.parseAnimeItemList(recentEntry);
                if (cachedItems != null && !cachedItems.isEmpty()) {
                    HOME_RECENT_MEM_CACHE.clear();
                    HOME_RECENT_MEM_CACHE.addAll(copyAnimeItems(cachedItems));
                    HOME_RECENT_MEM_CACHE_AT = recentEntry.savedAtMs > 0L
                            ? recentEntry.savedAtMs
                            : System.currentTimeMillis();

                    listRecent.clear();
                    listRecent.addAll(copyAnimeItems(cachedItems.subList(0, Math.min(30, cachedItems.size()))));
                    adapterRecent.notifyDataSetChanged();
                    sectionRecent.setVisibility(View.VISIBLE);
                    setRecentLoading(false);
                    boolean fresh = recentEntry.isFresh();
                    Log.d("HomeFragment", "Recent cache hit (disk-json): " + listRecent.size() + " fresh=" + fresh);
                    return fresh;
                }
            }
        }

        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_RECENT_CACHE, "");
        long savedAt = prefs.getLong(KEY_RECENT_CACHE_TS, 0L);
        if (raw.isEmpty()) return false;

        List<AnimeItem> cached = new ArrayList<>();
        for (String entry : raw.split("\\|\\|")) {
            String[] p = entry.split("\\|");
            if (p.length >= 4) {
                AnimeItem ai = new AnimeItem(p[0], p[1], p[2], p[3], 0);
                // Parse fuente from @@ suffix in URL
                String urlRaw = p[3];
                if (urlRaw.contains("@@")) {
                    int sep = urlRaw.indexOf("@@");
                    ai.setDetailUrl(urlRaw.substring(0, sep));
                    ai.setFuente(urlRaw.substring(sep + 2));
                }
                cached.add(ai);
            }
        }
        if (!cached.isEmpty()) {
            HOME_RECENT_MEM_CACHE.clear();
            HOME_RECENT_MEM_CACHE.addAll(copyAnimeItems(cached));
            HOME_RECENT_MEM_CACHE_AT = savedAt > 0L ? savedAt : System.currentTimeMillis();

            listRecent.clear();
            listRecent.addAll(cached.subList(0, Math.min(30, cached.size())));
            adapterRecent.notifyDataSetChanged();
            sectionRecent.setVisibility(View.VISIBLE);
            setRecentLoading(false);
            preloadRecentImages(cached);
            boolean fresh = isCacheFresh(savedAt, HOME_RECENT_CACHE_TTL_MS);
            Log.d("HomeFragment", "Recent cache hit (disk): " + listRecent.size() + " fresh=" + fresh);
            return fresh;
        }
        return false;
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
                            .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
                            .preload(180, 260);
                    preloaded++;
                    if (preloaded >= 20) break;
                } catch (Exception ignored) {}
            }
        });
    }

    private void saveRecentCache(List<AnimeItem> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(30, items.size()); i++) {
            AnimeItem it = items.get(i);
            if (i > 0) sb.append("||");
            sb.append(it.getTitulo()    != null ? it.getTitulo()    : "").append("|");
            sb.append(it.getEpisodio()  != null ? it.getEpisodio()  : "").append("|");
            sb.append(it.getImagenUrl() != null ? it.getImagenUrl() : "").append("|");
            String detailUrl = it.getDetailUrl() != null ? it.getDetailUrl() : "";
            String fuente = it.getFuente();
            if (fuente != null && !fuente.isEmpty()) {
                detailUrl = detailUrl + "@@" + fuente;
            }
            sb.append(detailUrl);
        }
        List<AnimeItem> toCache = copyAnimeItems(items.subList(0, Math.min(30, items.size())));
        if (localJsonCache != null) {
            localJsonCache.putAnimeItemList(
                    LocalJsonCacheManager.KEY_HOME_RECENTS,
                    toCache,
                    HOME_RECENT_CACHE_TTL_MS
            );
        }
        requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RECENT_CACHE, sb.toString())
                .putLong(KEY_RECENT_CACHE_TS, System.currentTimeMillis())
                .apply();

        bgExecutor.execute(() -> {
            try {
                Context ctx = getContext();
                if (ctx == null) return;
                com.example.anime.data.remote.FirebaseCatalogService.HomeCatalogData cat =
                        new com.example.anime.data.remote.FirebaseCatalogService.HomeCatalogData();
                cat.recents = toCache;
                if (localJsonCache != null) {
                    cat.carousel = localJsonCache.getAnimeItemList(LocalJsonCacheManager.KEY_HOME_CAROUSEL);
                    cat.popular = localJsonCache.getAnimeItemList("home:popular");
                }
                com.example.anime.data.remote.FirebaseCatalogService.getInstance().saveHomeCatalogIfEligible(ctx, cat);
            } catch (Exception ignored) {}
        });
    }

    private void loadRecentEpisodes(boolean forceRefresh, boolean hasFreshCachedUi) {
        if (!forceRefresh && hasFreshCachedUi) {
            Log.d("HomeFragment", "Skipping recent network fetch: cache is fresh");
            setRecentLoading(false);
            return;
        }

        boolean hasUiData = !listRecent.isEmpty();
        if (!hasUiData) {
            setRecentLoading(true);
        } else {
            setRecentLoading(false);
        }

        executor.execute(() -> {
            try {
                List<AnimeItem> items = JKAnimeScraper.fetchLatestEpisodes();
                mainHandler.post(() -> {
                    setRecentLoading(false);
                    HOME_RECENT_MEM_CACHE.clear();
                    HOME_RECENT_MEM_CACHE.addAll(copyAnimeItems(items));
                    HOME_RECENT_MEM_CACHE_AT = System.currentTimeMillis();

                    allRecentItems.clear(); allRecentItems.addAll(items);
                    if (isAdded()) saveRecentCache(items);
                    listRecent.clear();
                    int count = Math.min(30, items.size());
                    if (count > 0) listRecent.addAll(items.subList(0, count));
                    adapterRecent.notifyDataSetChanged();
                    sectionRecent.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
                    preloadRecentImages(items);

                    if (!items.isEmpty() && isAdded()) {
                        syncRecentEpisodesToContinueWatching(items);
                        lastWatchedScanMs = 0L;
                        // Background tracker handles watched-scan, pending checks, and monitoring
                        ContinueWatchingTracker.runTracking(requireContext(), () -> {
                            if (isAdded()) refreshContinueWatchingSection();
                        });
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    setRecentLoading(false);
                    handleError(e);
                });
            }
        });
    }

    private void setRecentLoading(boolean loading) {
        showLoading(loading);
        if (shimmerRecent != null) {
            if (loading) {
                shimmerRecent.setVisibility(View.VISIBLE);
                shimmerRecent.startShimmer();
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
        HOME_RECENT_MEM_CACHE.clear();
        HOME_RECENT_MEM_CACHE_AT = 0L;
        if (localJsonCache != null) {
            localJsonCache.invalidate(LocalJsonCacheManager.KEY_HOME_RECENTS);
        }

        HOME_CAROUSEL_MEM_CACHE.clear();
        HOME_CAROUSEL_MEM_CACHE_AT = 0L;
        if (localJsonCache != null) {
            localJsonCache.invalidate(LocalJsonCacheManager.KEY_HOME_CAROUSEL);
        }

        HOME_GENRE_MEM_CACHE.clear();
        HOME_GENRE_MEM_CACHE_AT.clear();
        if (localJsonCache != null) {
            for (String diskKey : HOME_GENRE_DISK_KEYS) {
                localJsonCache.invalidate(diskKey);
            }
        }
        HOME_GENRE_DISK_KEYS.clear();

        if (isAdded()) {
            requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_RECENT_CACHE)
                    .remove(KEY_RECENT_CACHE_TS)
                    .apply();
        }
    }

    @Nullable
    private List<AnimeItem> getGenreCache(String key, long ttlMs, boolean forceRefresh) {
        CacheSnapshot snapshot = getGenreCacheSnapshot(key, ttlMs, forceRefresh, false);
        return snapshot != null ? snapshot.items : null;
    }

    @Nullable
    private CacheSnapshot getGenreCacheSnapshot(String key, long ttlMs, boolean forceRefresh, boolean allowStale) {
        if (forceRefresh) return null;

        Long savedAt = HOME_GENRE_MEM_CACHE_AT.get(key);
        List<AnimeItem> cached = HOME_GENRE_MEM_CACHE.get(key);
        if (savedAt != null && cached != null) {
            boolean fresh = isCacheFresh(savedAt, ttlMs);
            if (fresh || allowStale) {
                return new CacheSnapshot(copyAnimeItems(cached), fresh);
            }
        }

        if (localJsonCache == null) return null;
        String diskKey = LocalJsonCacheManager.homeGenreKey(key);
        HOME_GENRE_DISK_KEYS.add(diskKey);
        LocalJsonCacheManager.CacheEntry entry = localJsonCache.getEntry(diskKey);
        if (entry == null) {
            return null;
        }

        List<AnimeItem> diskItems = localJsonCache.parseAnimeItemList(entry);
        if (diskItems == null || diskItems.isEmpty()) {
            return null;
        }

        HOME_GENRE_MEM_CACHE.put(key, copyAnimeItems(diskItems));
        HOME_GENRE_MEM_CACHE_AT.put(key, entry.savedAtMs > 0L ? entry.savedAtMs : System.currentTimeMillis());
        boolean fresh = isCacheFresh(entry.savedAtMs, ttlMs);
        if (!fresh && !allowStale) return null;
        return new CacheSnapshot(copyAnimeItems(diskItems), fresh);
    }

    private void putGenreCache(String key, List<AnimeItem> items, long ttlMs) {
        List<AnimeItem> safeItems = copyAnimeItems(items);
        long now = System.currentTimeMillis();

        HOME_GENRE_MEM_CACHE.put(key, safeItems);
        HOME_GENRE_MEM_CACHE_AT.put(key, now);

        if (localJsonCache != null) {
            String diskKey = LocalJsonCacheManager.homeGenreKey(key);
            localJsonCache.putAnimeItemList(diskKey, safeItems, ttlMs);
            HOME_GENRE_DISK_KEYS.add(diskKey);
        }
    }

    private static boolean isCacheFresh(long savedAt, long ttlMs) {
        return savedAt > 0L && (System.currentTimeMillis() - savedAt) <= ttlMs;
    }

    private List<AnimeItem> copyAnimeItems(List<AnimeItem> source) {
        List<AnimeItem> copy = new ArrayList<>();
        if (source == null) return copy;
        for (AnimeItem item : source) {
            if (item == null) continue;
            AnimeItem clone = new AnimeItem(
                    item.getTitulo(),
                    item.getEpisodio(),
                    item.getImagenUrl(),
                    item.getDetailUrl(),
                    item.getDayOfWeek()
            );
            clone.setAnime(item.isAnime());
            clone.setHasLatino(false);
            clone.setDublado(false);
            clone.setFuente(item.getFuente());
            clone.setSinopsis(item.getSinopsis());
            clone.setSeasonUrls(item.getSeasonUrls());
            copy.add(clone);
        }
        return copy;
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
        progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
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
        ContinueWatchingTracker.syncRecentEpisodes(ctx, recentItems);
    }

    private void refreshContinueWatchingSection() {
        if (!isAdded()) return;
        loadContinueWatching();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        homeTrackingActive = !hidden;
        if (!hidden && isAdded()) {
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
        startCarouselAutoScroll();
        homeTrackingActive = true;
        com.example.anime.data.sync.SyncManager.getInstance(requireContext())
                .addSyncCompleteListener(syncCompleteListener);
        com.example.anime.data.sync.SyncEngine.getInstance(requireContext())
                .addSyncCompleteListener(syncEngineCompleteListener);
        try {
            com.example.anime.data.sync.SyncEngine.getInstance(requireContext())
                    .syncContinueWatchingFromCloud(() -> {
                        if (isAdded()) mainHandler.post(this::loadContinueWatching);
                    });
        } catch (Exception ignored) {}
        loadContinueWatching();
        lastWatchedScanMs = 0L;
        if (ContinueWatchingTracker.isSyncExpired()) {
            ContinueWatchingTracker.runTracking(requireContext(), false, () -> {
                if (isAdded()) refreshContinueWatchingSection();
            });
        }
        checkPendingEpisodesAvailability();

        // Si la caché de recientes expiró (TTL > 20 min), refrescar silenciosamente en background
        if (!isCacheFresh(HOME_RECENT_MEM_CACHE_AT, HOME_RECENT_CACHE_TTL_MS)) {
            Log.d("HomeFragment", "Recent cache expired on resume, triggering silent background refresh...");
            loadRecentEpisodes(false, false);
        } else if (adapterRecent != null) {
            adapterRecent.notifyDataSetChanged();
        }
        for (AnimeAdapter adapter : activeSectionAdapters) {
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        stopCarouselAutoScroll();
        homeTrackingActive = false;
        com.example.anime.data.sync.SyncManager.getInstance(requireContext())
                .removeSyncCompleteListener(syncCompleteListener);
        com.example.anime.data.sync.SyncEngine.getInstance(requireContext())
                .removeSyncCompleteListener(syncEngineCompleteListener);
        pendingCheckHandler.removeCallbacksAndMessages(null);
    }

    @Override public void onDestroyView() {
        super.onDestroyView();
        stopCarouselAutoScroll();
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


