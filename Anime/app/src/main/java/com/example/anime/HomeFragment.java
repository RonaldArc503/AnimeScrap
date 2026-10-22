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
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import com.facebook.shimmer.ShimmerFrameLayout;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.home.HomeCarouselController;
import com.example.anime.home.HomeCarouselRepository;
import com.example.anime.home.HomeSectionsRepository;
import com.example.anime.home.HomeSectionsCoordinator;
import com.example.anime.home.HomeSectionRenderer;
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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HomeFragment extends Fragment implements AnimeAdapter.OnAnimeClickListener {

    private static final String PREFS_HISTORY = ContinueWatchingHistoryManager.PREFS_HISTORY;
    private static final String KEY_HISTORY = ContinueWatchingHistoryManager.KEY_HISTORY;
    private static final String PREFS_NEW_EPISODES = ContinueWatchingHistoryManager.PREFS_NEW_EPISODES;
    private static final String KEY_NEW_EPISODE_URLS = ContinueWatchingHistoryManager.KEY_NEW_EPISODE_URLS;
    private static final String KEY_RECENT_CACHE = "home_cache_recent";
    private static final String KEY_RECENT_CACHE_TS = "home_cache_recent_ts";
    private static final int MAX_HISTORY = ContinueWatchingHistoryManager.MAX_HISTORY;
    private static final long CONTINUE_NOOP_PROGRESS_DELTA_MS = ContinueWatchingHistoryManager.CONTINUE_NOOP_PROGRESS_DELTA_MS;

    private static final long HOME_RECENT_CACHE_TTL_MS = 20 * 60 * 1000L;
    private static final int CONTINUE_PREWARM_MAX_ITEMS = 6;
    private static final long PENDING_CHECK_INTERVAL_MS = 60_000L; // 60s
    private static final long WATCHED_SCAN_COOLDOWN_MS = 60_000L; // 1 min

    // Cache en memoria thread-safe para evitar requests cada vez que se recrea HomeFragment.
    private static final List<AnimeItem> HOME_RECENT_MEM_CACHE = new CopyOnWriteArrayList<>();
    private static volatile long HOME_RECENT_MEM_CACHE_AT = 0L;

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
    private boolean initialLoadJustTriggered = false;
    private final RecyclerView.RecycledViewPool sharedSectionPool = new RecyclerView.RecycledViewPool();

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

        carouselController = new HomeCarouselController(
                view.findViewById(R.id.vpCarousel),
                view.findViewById(R.id.dotsIndicator),
                view.findViewById(R.id.shimmerCarouselHero),
                carouselRepository,
                executor,
                this::openAnimeDetail);

        sectionsCoordinator = new HomeSectionsCoordinator(sectionsRepository,
                new HomeSectionRenderer(view.findViewById(R.id.genreContainer),
                        this, this::openSectionMore, sharedSectionPool), executor);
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
                            LocalPersistenceManager.getInstance(requireContext()).getContinueWatchingAsync(snapshot ->
                                    mainHandler.post(() -> { if (isAdded() && getView() != null) loadContinueWatching(); }));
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
        if (carouselController != null) carouselController.load(forceRefresh);
        loadContinueWatching();
        if (forceRefresh) {
            lastWatchedScanMs = 0L;
        }
        checkPendingEpisodesAvailability();
        boolean freshRecentCache = !forceRefresh && loadCachedRecents();
        loadRecentEpisodes(forceRefresh, freshRecentCache);
        if (sectionsCoordinator != null) sectionsCoordinator.load(forceRefresh);
    }

    private void openSectionMore(HomeSectionsRepository.Section section) {
        if (!isAdded()) return;
        Intent intent = new Intent(requireContext(), com.example.anime.activities.GeneroAnimeActivity.class);
        if (section.moduleType != null) {
            intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_MODULE_TYPE, section.moduleType);
        } else {
            intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_GENERO_SLUG, section.genreSlug);
        }
        intent.putExtra(com.example.anime.activities.GeneroAnimeActivity.EXTRA_GENERO_NOMBRE, section.title);
        startActivity(intent);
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
                item.setNewEpisode(com.example.anime.tracking.WatchTrackingRepository.get(requireContext()).isNew(titulo, url, ContinueWatchingManager.getSavedProgressMs(requireContext(), url)));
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
            // Ordenamiento unificado estilo Netflix: la actividad más reciente siempre va al frente
            long timeA = Math.max(a.getLastWatchedAt(), a.getNewEpisodeDetectedAt());
            long timeB = Math.max(b.getLastWatchedAt(), b.getNewEpisodeDetectedAt());
            int timeCmp = Long.compare(timeB, timeA);
            if (timeCmp != 0) {
                return timeCmp;
            }
            return Long.compare(b.getLastWatchedAt(), a.getLastWatchedAt());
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
                String img = entity.getEffectiveImageUrl();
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
                item.setPreviewUrl(entity.getPreviewUrl());
                item.setPosterUrl(entity.getPosterUrl());
                item.setNewEpisodeDetectedAt(entity.getNewEpisodeDetectedAt());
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
                item.setNewEpisode(com.example.anime.tracking.WatchTrackingRepository.get(requireContext()).isNew(title, episodeUrl, progressMs));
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
        return ContinueWatchingHistoryManager.isValidContinueItem(item);
    }

    private void addSequentialContinueCandidate(Map<String, AnimeItem> pendingByAnime, AnimeItem item) {
        if (pendingByAnime == null || item == null) return;
        if (!isValidContinueItem(item)) return;
        String cleanUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        if (cleanUrl.isEmpty()) return;
        int episodeNumber = WatchedManager.extractEpisodeNumber(cleanUrl);
        if (episodeNumber <= 0) return;
        boolean isEntryNew = com.example.anime.tracking.WatchTrackingRepository.get(requireContext()).isNew(item.getTitulo(), cleanUrl, item.getProgressMs());
        if (WatchedManager.isWatched(requireContext(), cleanUrl)) {
            clearNewEpisodeFlag(requireContext(), cleanUrl);
            return;
        }

        boolean isNew = isEntryNew;

        String animeBase = com.example.anime.tracking.WatchTrackingRepository.get(requireContext()).identity(item.getTitulo(), cleanUrl);
        if (animeBase.isEmpty()) animeBase = cleanUrl;
        AnimeItem existing = pendingByAnime.get(animeBase);
        if (existing == null) {
            item.setDetailUrl(cleanUrl);
            item.setNewEpisode(isNew);
            if (isNew && item.getNewEpisodeDetectedAt() <= 0) {
                item.setNewEpisodeDetectedAt(System.currentTimeMillis());
            }
            pendingByAnime.put(animeBase, item);
            return;
        }

        int existingEpisode = WatchedManager.extractEpisodeNumber(existing.getDetailUrl());
        boolean shouldReplace = false;
        boolean partial = item.getProgressMs() >= ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS;
        boolean existingPartial = existing.getProgressMs() >= ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS;
        if (partial != existingPartial) {
            shouldReplace = partial;
        } else if (episodeNumber != existingEpisode) {
            shouldReplace = item.getLastWatchedAt() != existing.getLastWatchedAt()
                    ? item.getLastWatchedAt() > existing.getLastWatchedAt()
                    : episodeNumber > existingEpisode;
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
            boolean finalIsNew = isNew;
            item.setNewEpisode(finalIsNew);
            if (item.getPreviewUrl() == null || item.getPreviewUrl().isEmpty()) {
                item.setPreviewUrl(existing.getPreviewUrl());
            }
            if (item.getPosterUrl() == null || item.getPosterUrl().isEmpty()) {
                item.setPosterUrl(existing.getPosterUrl());
            }
            if (item.getNewEpisodeDetectedAt() <= 0) {
                item.setNewEpisodeDetectedAt(existing.getNewEpisodeDetectedAt());
            }
            if (finalIsNew && item.getNewEpisodeDetectedAt() <= 0) {
                item.setNewEpisodeDetectedAt(System.currentTimeMillis());
            }
            if (item.getLastWatchedAt() <= 0) {
                item.setLastWatchedAt(existing.getLastWatchedAt());
            }
            if (item.getProgressMs() <= 0 && episodeNumber == existingEpisode) {
                item.setProgressMs(existing.getProgressMs());
            }
            if (item.getDurationMs() <= 0 && episodeNumber == existingEpisode) {
                item.setDurationMs(existing.getDurationMs());
            }
            item.setImagenUrl(item.getEffectiveImageUrl());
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
        return ContinueWatchingHistoryManager.normalizeEpisodeUrlForFlag(detailUrl);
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
            if (!listRecent.isEmpty() && isAdded()) {
                syncRecentEpisodesToContinueWatching(new ArrayList<>(listRecent));
            }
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

        if (carouselRepository != null) carouselRepository.clearCache();

        if (sectionsRepository != null) sectionsRepository.clearCache();

        if (isAdded()) {
            requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_RECENT_CACHE)
                    .remove(KEY_RECENT_CACHE_TS)
                    .apply();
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
        ContinueWatchingTracker.syncRecentEpisodes(ctx, recentItems);
    }

    private void refreshContinueWatchingSection() {
        if (!isAdded()) return;
        loadContinueWatching();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (carouselController != null) {
            if (hidden) carouselController.pause();
            else carouselController.resume();
        }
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
        if (carouselController != null && !isHidden()) carouselController.resume();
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

        // Si la caché de recientes expiró (TTL > 20 min), refrescar silenciosamente en background
        if (!isCacheFresh(HOME_RECENT_MEM_CACHE_AT, HOME_RECENT_CACHE_TTL_MS)) {
            Log.d("HomeFragment", "Recent cache expired on resume, triggering silent background refresh...");
            loadRecentEpisodes(false, false);
        } else if (adapterRecent != null) {
            adapterRecent.notifyDataSetChanged();
        }
        if (sectionsCoordinator != null) sectionsCoordinator.refreshAdapters();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (carouselController != null) carouselController.pause();
        homeTrackingActive = false;
        com.example.anime.data.sync.SyncManager.getInstance(requireContext())
                .removeSyncCompleteListener(syncCompleteListener);
        com.example.anime.data.sync.SyncEngine.getInstance(requireContext())
                .removeSyncCompleteListener(syncEngineCompleteListener);
        pendingCheckHandler.removeCallbacksAndMessages(null);
    }

    @Override public void onDestroyView() {
        super.onDestroyView();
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


