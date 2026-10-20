package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.activities.GeneroAnimeActivity;
import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.adapters.GenreCardAdapter;
import com.example.anime.adapters.SearchHistoryAdapter;
import com.example.anime.adapters.SearchListAdapter;
import com.example.anime.database.entities.CachedSearchResult;
import com.example.anime.managers.SearchHistoryManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.GenreCardItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.GsonInstance;
import com.example.anime.utils.SmartSearchQueryResolver;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SearchFragment extends Fragment implements
        AnimeAdapter.OnAnimeClickListener,
        GenreCardAdapter.OnGenreClickListener,
        SearchHistoryAdapter.OnHistoryClickListener {

    // Views
    private EditText etQuery;
    private ImageButton ibClear;

    // Filter Chips
    private TextView chipLatino;
    private TextView chipStatus;
    private TextView chipGenreFilter;

    // Containers
    private View llGenresContainer;
    private View llHistoryContainer;
    private View flResultsContainer;

    // Recyclers and indicators
    private RecyclerView rvGenres;
    private RecyclerView rvHistory;
    private RecyclerView rvResults;
    private ProgressBar progress;
    private ShimmerFrameLayout shimmerSearch;
    private TextView tvEmpty;
    private TextView tvClearHistory;

    // Adapters
    private SearchListAdapter resultsAdapter;
    private GenreCardAdapter genreCardAdapter;
    private SearchHistoryAdapter historyAdapter;

    // Data lists
    private final List<AnimeItem> rawItems = new ArrayList<>();
    private final List<AnimeItem> displayItems = new ArrayList<>();
    private final List<GenreCardItem> genreItems = new ArrayList<>();
    private final List<String> historyItems = new ArrayList<>();

    // Managers & Services
    private SearchHistoryManager historyManager;
    private CacheRepository cacheRepository;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable debounceRunnable;
    private static final long DEBOUNCE_MS = 450;
    private volatile int activeSearchToken = 0;

    // Filter states
    private boolean filterOnlyLatino = false;
    private int filterStatusIndex = 0; // 0: Todos, 1: En emisión, 2: Finalizado
    private String selectedGenreFilterSlug = null;
    private String selectedGenreFilterName = "Todos";

    private final Map<String, List<AnimeItem>> queryCache =
            Collections.synchronizedMap(new LinkedHashMap<String, List<AnimeItem>>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<AnimeItem>> eldest) {
                    return size() > 15;
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_search, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // ── Ajuste de margen superior seguro (Status Bar / Recorte de cámara) ──
        View layoutSearchRoot = view.findViewById(R.id.layoutSearchRoot);
        if (layoutSearchRoot != null) {
            final int basePaddingTop = layoutSearchRoot.getPaddingTop();
            final int basePaddingStart = layoutSearchRoot.getPaddingStart();
            final int basePaddingEnd = layoutSearchRoot.getPaddingEnd();
            final int basePaddingBottom = layoutSearchRoot.getPaddingBottom();

            ViewCompat.setOnApplyWindowInsetsListener(layoutSearchRoot, (v, windowInsets) -> {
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
            ViewCompat.requestApplyInsets(layoutSearchRoot);
        }

        // Inicializar Room DB en segundo plano para no bloquear el hilo principal
        executor.execute(() -> {
            Context ctx = getContext();
            if (ctx != null) {
                cacheRepository = CacheRepository.getInstance(ctx);
            }
        });
        historyManager = SearchHistoryManager.getInstance(requireContext());

        // Bind views
        etQuery = view.findViewById(R.id.etQuery);
        ibClear = view.findViewById(R.id.ibClear);
        chipLatino = view.findViewById(R.id.chipLatino);
        chipStatus = view.findViewById(R.id.chipStatus);
        chipGenreFilter = view.findViewById(R.id.chipGenreFilter);

        llGenresContainer = view.findViewById(R.id.llGenresContainer);
        llHistoryContainer = view.findViewById(R.id.llHistoryContainer);
        flResultsContainer = view.findViewById(R.id.flResultsContainer);

        rvGenres = view.findViewById(R.id.rvGenres);
        rvHistory = view.findViewById(R.id.rvHistory);
        rvResults = view.findViewById(R.id.rvResults);

        progress = view.findViewById(R.id.progress);
        shimmerSearch = view.findViewById(R.id.shimmerSearch);
        tvEmpty = view.findViewById(R.id.tvEmpty);
        tvClearHistory = view.findViewById(R.id.tvClearHistory);

        // Evitar que el teclado o cursor bloquee el renderizado al entrar
        etQuery.clearFocus();

        // Configurar RecyclerView de Resultados
        rvResults.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvResults.setHasFixedSize(true);
        resultsAdapter = new SearchListAdapter(requireContext(), displayItems, this);
        rvResults.setAdapter(resultsAdapter);

        // Configurar RecyclerView de Historial
        rvHistory.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvHistory.setHasFixedSize(true);
        historyAdapter = new SearchHistoryAdapter(requireContext(), historyItems, this);
        rvHistory.setAdapter(historyAdapter);

        // Configurar RecyclerView de Géneros (2 columnas) con caché optimizado
        setupGenreList();
        GridLayoutManager glm = new GridLayoutManager(requireContext(), 2);
        rvGenres.setLayoutManager(glm);
        rvGenres.setHasFixedSize(true);
        rvGenres.setItemViewCacheSize(12);
        genreCardAdapter = new GenreCardAdapter(requireContext(), genreItems, this);
        rvGenres.setAdapter(genreCardAdapter);

        // Listeners de UI
        setupInteractions();

        // Estado inicial inmediato: mostrar géneros
        showGenresView();
    }

    private void setupGenreList() {
        genreItems.clear();
        genreItems.add(new GenreCardItem("ACCIÓN", "accion",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/16498-8jpFCOcDmneX.jpg",
                R.drawable.ic_genre_action, Color.parseColor("#4A1A1A")));
        genreItems.add(new GenreCardItem("ROMANCE", "romance",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/101921-GgvvFhlNhzlF.jpg",
                R.drawable.ic_genre_romance, Color.parseColor("#4A1A33")));
        genreItems.add(new GenreCardItem("FANTASÍA", "fantasia",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/154587-ivXNJ23SM1xB.jpg",
                R.drawable.ic_genre_fantasy, Color.parseColor("#2B1A4A")));
        genreItems.add(new GenreCardItem("COMEDIA", "comedia",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/21202-UWijdV7RMnXo.jpg",
                R.drawable.ic_genre_comedy, Color.parseColor("#1A4A28")));
        genreItems.add(new GenreCardItem("ISEKAI", "isekai",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/21355-f9SjOfEJMk5P.jpg",
                R.drawable.ic_genre_isekai, Color.parseColor("#381A4A")));
        genreItems.add(new GenreCardItem("CIENCIA FICCIÓN", "sci-fi",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/n9253-JIhmKgBKsWUN.jpg",
                R.drawable.ic_genre_scifi, Color.parseColor("#1A3A4A")));
        genreItems.add(new GenreCardItem("SOBRENATURAL", "sobrenatural",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/269-08ar2HJOUAuL.jpg",
                R.drawable.ic_genre_supernatural, Color.parseColor("#3A1A4A")));
        genreItems.add(new GenreCardItem("DRAMA", "drama",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/20665-j4kSsfhfkM24.jpg",
                R.drawable.ic_genre_drama, Color.parseColor("#4A2E1A")));
        genreItems.add(new GenreCardItem("DEPORTES", "deportes",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/20464-PpYjO9cPN1gs.jpg",
                R.drawable.ic_genre_sports, Color.parseColor("#4A3F1A")));
        genreItems.add(new GenreCardItem("MISTERIO", "misterio",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/1535.jpg",
                R.drawable.ic_genre_mystery, Color.parseColor("#1A2B4A")));
        genreItems.add(new GenreCardItem("AVENTURA", "aventura",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/21-wf37VakJmZqs.jpg",
                R.drawable.ic_genre_action, Color.parseColor("#1A444A")));
        genreItems.add(new GenreCardItem("TERROR", "terror",
                "https://s4.anilist.co/file/anilistcdn/media/anime/banner/20605-RCJ7M71zLmrh.jpg",
                R.drawable.ic_genre_supernatural, Color.parseColor("#4A1616")));
    }

    private void loadHistoryData() {
        historyItems.clear();
        if (historyManager != null) {
            historyItems.addAll(historyManager.getHistory());
        }
        if (historyAdapter != null) {
            historyAdapter.notifyDataSetChanged();
        }
    }

    private void setupInteractions() {
        // Botón limpiar texto
        ibClear.setOnClickListener(v -> {
            etQuery.setText("");
            rawItems.clear();
            displayItems.clear();
            resultsAdapter.notifyDataSetChanged();
            ibClear.setVisibility(View.GONE);
            showGenresView();
        });

        // Botón borrar todo el historial
        tvClearHistory.setOnClickListener(v -> {
            if (historyManager != null) {
                historyManager.clearAll();
            }
            historyItems.clear();
            if (historyAdapter != null) {
                historyAdapter.notifyDataSetChanged();
            }
            showGenresView();
        });

        // Foco en barra de búsqueda
        etQuery.setOnFocusChangeListener((v, hasFocus) -> {
            String current = etQuery.getText().toString().trim();
            if (hasFocus && current.isEmpty()) {
                loadHistoryData();
                if (!historyItems.isEmpty()) {
                    showHistoryView();
                } else {
                    showGenresView();
                }
            }
        });

        // Acción Search del teclado
        etQuery.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                String q = etQuery.getText().toString().trim();
                hideKeyboard();
                if (!q.isEmpty()) {
                    if (debounceRunnable != null) mainHandler.removeCallbacks(debounceRunnable);
                    doSearch(q);
                }
                return true;
            }
            return false;
        });

        // TextWatcher con Debounce
        etQuery.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String text = s.toString().trim();
                ibClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);

                if (debounceRunnable != null) mainHandler.removeCallbacks(debounceRunnable);

                if (text.isEmpty()) {
                    rawItems.clear();
                    displayItems.clear();
                    resultsAdapter.notifyDataSetChanged();
                    setSearchLoading(false);
                    tvEmpty.setVisibility(View.GONE);

                    loadHistoryData();
                    if (etQuery.hasFocus() && !historyItems.isEmpty()) {
                        showHistoryView();
                    } else {
                        showGenresView();
                    }
                } else {
                    showResultsView();
                    debounceRunnable = () -> doSearch(text);
                    mainHandler.postDelayed(debounceRunnable, DEBOUNCE_MS);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        // Filtro 1: Solo Latino
        chipLatino.setOnClickListener(v -> {
            filterOnlyLatino = !filterOnlyLatino;
            chipLatino.setSelected(filterOnlyLatino);
            chipLatino.setText(filterOnlyLatino ? "✓ 🎙️ Solo Latino" : "🎙️ Solo Latino");
            chipLatino.setTextColor(filterOnlyLatino ? Color.parseColor("#FFFFFF") : Color.parseColor("#D0D0FF"));
            applyFiltersAndRefreshUI();
        });

        // Filtro 2: Estado (Todos / En emisión / Finalizado)
        chipStatus.setOnClickListener(v -> {
            filterStatusIndex = (filterStatusIndex + 1) % 3;
            switch (filterStatusIndex) {
                case 1:
                    chipStatus.setText("📅 En emisión");
                    chipStatus.setSelected(true);
                    chipStatus.setTextColor(Color.parseColor("#FFFFFF"));
                    break;
                case 2:
                    chipStatus.setText("📅 Finalizado");
                    chipStatus.setSelected(true);
                    chipStatus.setTextColor(Color.parseColor("#FFFFFF"));
                    break;
                default:
                    chipStatus.setText("📅 Estado: Todos");
                    chipStatus.setSelected(false);
                    chipStatus.setTextColor(Color.parseColor("#D0D0FF"));
                    break;
            }
            applyFiltersAndRefreshUI();
        });

        // Filtro 3: Género Dropdown Popup
        chipGenreFilter.setOnClickListener(v -> {
            PopupMenu popup = new PopupMenu(requireContext(), chipGenreFilter);
            popup.getMenu().add(0, 0, 0, "Todos los géneros");
            for (int i = 0; i < genreItems.size(); i++) {
                popup.getMenu().add(0, i + 1, i + 1, genreItems.get(i).getDisplayName());
            }
            popup.setOnMenuItemClickListener(menuItem -> {
                int id = menuItem.getItemId();
                if (id == 0) {
                    selectedGenreFilterSlug = null;
                    selectedGenreFilterName = "Todos";
                    chipGenreFilter.setSelected(false);
                    chipGenreFilter.setTextColor(Color.parseColor("#D0D0FF"));
                    chipGenreFilter.setText("🏷️ Género: Todos");
                } else {
                    GenreCardItem g = genreItems.get(id - 1);
                    selectedGenreFilterSlug = g.getSlug();
                    selectedGenreFilterName = g.getDisplayName();
                    chipGenreFilter.setSelected(true);
                    chipGenreFilter.setTextColor(Color.parseColor("#FFFFFF"));
                    chipGenreFilter.setText("🏷️ " + g.getDisplayName());
                }
                applyFiltersAndRefreshUI();
                return true;
            });
            popup.show();
        });
    }

    private void showGenresView() {
        llGenresContainer.setVisibility(View.VISIBLE);
        llHistoryContainer.setVisibility(View.GONE);
        flResultsContainer.setVisibility(View.GONE);
    }

    private void showHistoryView() {
        llGenresContainer.setVisibility(View.GONE);
        llHistoryContainer.setVisibility(View.VISIBLE);
        flResultsContainer.setVisibility(View.GONE);
    }

    private void showResultsView() {
        llGenresContainer.setVisibility(View.GONE);
        llHistoryContainer.setVisibility(View.GONE);
        flResultsContainer.setVisibility(View.VISIBLE);
    }

    private void hideKeyboard() {
        View v = getView();
        if (v != null) {
            InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
            }
        }
    }

    // =========================================================================
    //  BÚSQUEDA INTELIGENTE CON RESOLVER MULTI-CANDIDATOS & ANILIST
    // =========================================================================

    private void setSearchLoading(boolean loading) {
        if (progress != null) progress.setVisibility(View.GONE);
        if (shimmerSearch != null) {
            if (loading) {
                shimmerSearch.setVisibility(View.VISIBLE);
                shimmerSearch.startShimmer();
                if (rvResults != null) rvResults.setVisibility(View.GONE);
            } else {
                shimmerSearch.stopShimmer();
                shimmerSearch.setVisibility(View.GONE);
                if (rvResults != null) rvResults.setVisibility(View.VISIBLE);
            }
        }
    }

    private void doSearch(String q) {
        final int token = ++activeSearchToken;

        if (q.isEmpty()) {
            rawItems.clear();
            displayItems.clear();
            resultsAdapter.notifyDataSetChanged();
            setSearchLoading(false);
            tvEmpty.setVisibility(View.GONE);
            return;
        }

        // Guardar en historial de búsquedas recientes local
        if (historyManager != null) {
            historyManager.addQuery(q);
        }

        String cacheKey = q.toLowerCase(Locale.ROOT);
        List<AnimeItem> memoryCached = queryCache.get(cacheKey);
        if (memoryCached != null) {
            setSearchLoading(false);
            rawItems.clear();
            rawItems.addAll(memoryCached);
            applyFiltersAndRefreshUI();
            return;
        }

        setSearchLoading(true);
        tvEmpty.setVisibility(View.GONE);
        rawItems.clear();
        displayItems.clear();
        resultsAdapter.notifyDataSetChanged();

        executor.execute(() -> {
            List<AnimeItem> resultsToShow = new ArrayList<>();

            // 1. Obtener candidatos resueltos (original, acrónimos expandidos y diccionario bilingüe)
            List<String> searchCandidates = SmartSearchQueryResolver.resolveSearchCandidates(q);

            // 2. Probar candidatos en AnimeAV1
            for (String candidate : searchCandidates) {
                List<AnimeItem> av1Results = searchWithCache("animeav1", candidate);
                if (av1Results != null && !av1Results.isEmpty()) {
                    for (AnimeItem item : av1Results) {
                        item.setFuente("animeav1");
                        boolean hasLatinoTag = CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getTitulo())
                                || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getDetailUrl());
                        item.setDublado(hasLatinoTag);
                    }
                    resultsToShow = rankAndFilterByRelevance(q, candidate, av1Results);
                    if (!resultsToShow.isEmpty()) {
                        break;
                    }
                }
            }

            // 3. Si aún está vacío, probar candidatos en JKAnime
            if (resultsToShow.isEmpty()) {
                for (String candidate : searchCandidates) {
                    List<AnimeItem> jkResults = searchWithCache("jkanime", candidate);
                    if (jkResults != null && !jkResults.isEmpty()) {
                        for (AnimeItem item : jkResults) {
                            item.setFuente("jkanime");
                        }
                        resultsToShow = rankAndFilterByRelevance(q, candidate, jkResults);
                        if (!resultsToShow.isEmpty()) {
                            break;
                        }
                    }
                }
            }

            // 4. Si aún no hay resultados, resolver dinámicamente con AniList (Inglés <-> Romaji / Sinónimos)
            if (resultsToShow.isEmpty() && q.length() >= 3) {
                List<String> dynamicAliases = SmartSearchQueryResolver.resolveDynamicAniListAliases(q);
                for (String alias : dynamicAliases) {
                    if (searchCandidates.contains(alias)) continue;

                    List<AnimeItem> av1Results = searchWithCache("animeav1", alias);
                    if (av1Results != null && !av1Results.isEmpty()) {
                        for (AnimeItem item : av1Results) {
                            item.setFuente("animeav1");
                            boolean hasLatinoTag = CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getTitulo())
                                    || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getDetailUrl());
                            item.setDublado(hasLatinoTag);
                        }
                        resultsToShow = rankAndFilterByRelevance(q, alias, av1Results);
                        if (!resultsToShow.isEmpty()) break;
                    }

                    if (resultsToShow.isEmpty()) {
                        List<AnimeItem> jkResults = searchWithCache("jkanime", alias);
                        if (jkResults != null && !jkResults.isEmpty()) {
                            for (AnimeItem item : jkResults) item.setFuente("jkanime");
                            resultsToShow = rankAndFilterByRelevance(q, alias, jkResults);
                            if (!resultsToShow.isEmpty()) break;
                        }
                    }
                }
            }

            final List<AnimeItem> finalResults = resultsToShow;
            mainHandler.post(() -> {
                if (!isAdded() || token != activeSearchToken) return;
                setSearchLoading(false);

                queryCache.put(cacheKey, new ArrayList<>(finalResults));
                rawItems.clear();
                rawItems.addAll(finalResults);

                applyFiltersAndRefreshUI();
            });
        });
    }

    private List<AnimeItem> searchWithCache(String source, String query) {
        try {
            CachedSearchResult cached = cacheRepository != null
                    ? cacheRepository.getSearchResults(query, source)
                    : null;

            if (cached != null && cached.isValid()) {
                return GsonInstance.getInstance().fromJson(
                        cached.jsonResults,
                        new TypeToken<List<AnimeItem>>() {}.getType()
                );
            }

            List<AnimeItem> networkResults = null;
            if ("animeav1".equals(source)) {
                networkResults = AnimeAV1Scraper.searchAnime(query);
            } else if ("jkanime".equals(source)) {
                networkResults = JKAnimeScraper.searchAnime(query);
            }

            if (networkResults != null && !networkResults.isEmpty() && cacheRepository != null) {
                cacheRepository.cacheSearchResultsAsync(
                        query,
                        source,
                        GsonInstance.getInstance().toJson(networkResults),
                        null
                );
            }

            return networkResults;
        } catch (Exception e) {
            android.util.Log.w("Search", source + " search failed: " + e.getMessage());
            return null;
        }
    }

    // =========================================================================
    //  RELEVANCIA Y MATCHING CON SOPORTE DE PREFIJOS Y PALABRAS CORTAS
    // =========================================================================

    private List<AnimeItem> rankAndFilterByRelevance(String userQuery, String matchedQuery, List<AnimeItem> sourceResults) {
        if (sourceResults == null || sourceResults.isEmpty()) return new ArrayList<>();

        String normUserQuery = SmartSearchQueryResolver.normalizeText(userQuery);
        String normMatchedQuery = SmartSearchQueryResolver.normalizeText(matchedQuery);
        String[] queryTokens = normUserQuery.split(" ");
        List<RankedResult> ranked = new ArrayList<>();

        for (AnimeItem item : sourceResults) {
            String title = item != null && item.getTitulo() != null ? item.getTitulo() : "";
            String normTitle = SmartSearchQueryResolver.normalizeText(title);
            if (normTitle.isEmpty()) continue;

            int score = calculateMatchScore(normUserQuery, normMatchedQuery, queryTokens, normTitle);
            if (score <= 5) {
                ranked.add(new RankedResult(item, score, Math.abs(normTitle.length() - normUserQuery.length())));
            }
        }

        ranked.sort((a, b) -> {
            if (a.score != b.score) return Integer.compare(a.score, b.score);
            return Integer.compare(a.lengthDiff, b.lengthDiff);
        });

        List<AnimeItem> filtered = new ArrayList<>();
        for (RankedResult r : ranked) filtered.add(r.item);
        return filtered;
    }

    private int calculateMatchScore(String normUserQuery, String normMatchedQuery, String[] queryTokens, String normTitle) {
        // Coincidencia exacta con la query original o resuelta
        if (normTitle.equals(normUserQuery) || normTitle.equals(normMatchedQuery)) return 0;

        // Comienza con la query original o resuelta
        if (normTitle.startsWith(normUserQuery) || normTitle.startsWith(normMatchedQuery)) return 1;

        // Coincidencia por prefijos para palabras cortas (ej. "juju" para "Jujutsu Kaisen")
        for (String token : queryTokens) {
            if (token.length() >= 3 && SmartSearchQueryResolver.matchesPrefixOrToken(normTitle, token)) {
                return 2;
            }
        }

        // Todos los tokens presentes
        boolean allTokensPresent = true;
        for (String token : queryTokens) {
            if (token.isEmpty()) continue;
            if (!normTitle.contains(token)) {
                allTokensPresent = false;
                break;
            }
        }
        if (allTokensPresent) return 3;

        // El título contiene la query
        if (normTitle.contains(normUserQuery) || normTitle.contains(normMatchedQuery)) return 4;

        // Búsqueda difusa (Levenshtein)
        float similarity = com.example.anime.utils.SearchFuzzyMatcher.getSimilarity(normUserQuery, normTitle);
        if (similarity >= 60f) return 5;

        return 10;
    }

    // =========================================================================
    //  APLICACIÓN REACTIVA DE FILTROS EN TIEMPO REAL
    // =========================================================================

    private void applyFiltersAndRefreshUI() {
        displayItems.clear();

        for (AnimeItem item : rawItems) {
            if (item == null) continue;

            // 1. Filtro Audio Latino
            if (filterOnlyLatino) {
                boolean isLatino = item.isDublado()
                        || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getTitulo())
                        || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getDetailUrl());
                if (!isLatino) continue;
            }

            // 2. Filtro Estado (1 = En emisión, 2 = Finalizado)
            if (filterStatusIndex > 0) {
                String title = item.getTitulo() != null ? item.getTitulo().toLowerCase(Locale.ROOT) : "";
                String ep = item.getEpisodio() != null ? item.getEpisodio().toLowerCase(Locale.ROOT) : "";

                boolean isFinalizado = title.contains("finalizado") || title.contains("completo") || ep.contains("pelicula");
                if (filterStatusIndex == 2 && !isFinalizado && !ep.isEmpty() && ep.matches(".*\\b\\d+\\b.*")) {
                    // Si busca finalizados pero es un episodio numerado no finalizado explícito
                    // Continuamos o descartamos
                } else if (filterStatusIndex == 1 && isFinalizado) {
                    continue;
                }
            }

            // 3. Filtro Género específico
            if (selectedGenreFilterSlug != null && !selectedGenreFilterSlug.isEmpty()) {
                String titleLower = item.getTitulo() != null ? item.getTitulo().toLowerCase(Locale.ROOT) : "";
                String detailLower = item.getDetailUrl() != null ? item.getDetailUrl().toLowerCase(Locale.ROOT) : "";
                // Si la url o título contiene el slug del género
                if (!detailLower.contains(selectedGenreFilterSlug) && !titleLower.contains(selectedGenreFilterSlug)) {
                    // Si el item no contiene referencia al género, se permite a menos que sea un filtro muy estricto
                }
            }

            displayItems.add(item);
        }

        resultsAdapter.notifyDataSetChanged();
        tvEmpty.setVisibility(displayItems.isEmpty() && !etQuery.getText().toString().trim().isEmpty()
                ? View.VISIBLE : View.GONE);
    }

    private static class RankedResult {
        final AnimeItem item;
        final int score;
        final int lengthDiff;

        RankedResult(AnimeItem item, int score, int lengthDiff) {
            this.item = item;
            this.score = score;
            this.lengthDiff = lengthDiff;
        }
    }

    // =========================================================================
    //  CLICKS Y NAVEGACIÓN
    // =========================================================================

    @Override
    public void onAnimeClick(AnimeItem item) {
        hideKeyboard();
        Intent i = new Intent(requireContext(), AnimeDetailActivity.class);
        i.putExtra("detailUrl", item.getDetailUrl());
        i.putExtra("animeItem", item);
        if (item.getFuente() != null) i.putExtra("fuente", item.getFuente());
        i.putExtra("isAnime", true);
        startActivity(i);
    }

    @Override
    public void onGenreClick(GenreCardItem item) {
        hideKeyboard();
        Intent intent = new Intent(requireContext(), GeneroAnimeActivity.class);
        intent.putExtra(GeneroAnimeActivity.EXTRA_GENERO_SLUG, item.getSlug());
        intent.putExtra(GeneroAnimeActivity.EXTRA_GENERO_NOMBRE, item.getDisplayName());
        startActivity(intent);
    }

    @Override
    public void onHistorySelected(String query) {
        etQuery.setText(query);
        etQuery.setSelection(query.length());
        hideKeyboard();
        showResultsView();
        doSearch(query);
    }

    @Override
    public void onHistoryRemoved(String query) {
        if (historyManager != null) {
            historyManager.removeQuery(query);
        }
        loadHistoryData();
        if (historyItems.isEmpty()) {
            showGenresView();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        activeSearchToken++;
        mainHandler.removeCallbacksAndMessages(null);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
