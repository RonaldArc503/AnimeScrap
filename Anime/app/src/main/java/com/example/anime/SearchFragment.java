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
import com.example.anime.search.*;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CancellationException;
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
    private TextView chipYear, chipFormat, chipOrder;
    private int filterYear, filterFormatIndex, sortOrder;
    private static final String[] FORMAT_VALUES = {null, "TV", "MOVIE", "OVA", "ONA", "SPECIAL", "TV_SHORT"};
    private static final String[] FORMAT_NAMES = {"Todos", "Serie", "Película", "OVA", "ONA", "Especial", "Corto"};
    private static final String[] ORDER_NAMES = {"Relevancia", "Nombre A–Z", "Año más reciente", "Año más antiguo"};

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
    private volatile CacheRepository cacheRepository;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable debounceRunnable;
    private static final long DEBOUNCE_MS = 450;
    private final SearchRequestGate requests = new SearchRequestGate();
    private SearchMetadataCoordinator metadataCoordinator;
    private final Map<String, SearchMetadata> metadata = new HashMap<>();
    private final Set<String> metadataErrors = new HashSet<>();
    private TextView tvFilterInfo;
    private boolean metadataDone = true;
    private boolean searchLoading;
    private String loadedQuery = "";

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

        requests.open();
        Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> cacheRepository = CacheRepository.getInstance(appContext));
        metadataCoordinator = new SearchMetadataCoordinator(new SearchMetadataRepository(appContext), mainHandler::post);
        if (savedInstanceState != null) {
            filterOnlyLatino = savedInstanceState.getBoolean("search_latino", false);
            filterStatusIndex = savedInstanceState.getInt("search_status", 0);
            selectedGenreFilterSlug = savedInstanceState.getString("search_genre");
            selectedGenreFilterName = savedInstanceState.getString("search_genre_name", "Todos");
            filterYear = savedInstanceState.getInt("search_year", 0);
            filterFormatIndex = Math.max(0, Math.min(FORMAT_VALUES.length - 1, savedInstanceState.getInt("search_format", 0)));
            sortOrder = Math.max(0, Math.min(ORDER_NAMES.length - 1, savedInstanceState.getInt("search_order", 0)));
        }
        historyManager = SearchHistoryManager.getInstance(requireContext());

        // Bind views
        etQuery = view.findViewById(R.id.etQuery);
        ibClear = view.findViewById(R.id.ibClear);
        chipLatino = view.findViewById(R.id.chipLatino);
        chipStatus = view.findViewById(R.id.chipStatus);
        chipGenreFilter = view.findViewById(R.id.chipGenreFilter);
        chipYear = view.findViewById(R.id.chipYear); chipFormat = view.findViewById(R.id.chipFormat); chipOrder = view.findViewById(R.id.chipOrder);
        chipYear.setOnClickListener(v -> showYearFilter());
        chipFormat.setOnClickListener(v -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Formato").setSingleChoiceItems(FORMAT_NAMES, filterFormatIndex, (dialog, index) -> {
                    filterFormatIndex = index; updateFilterChips(); filtersChanged(); dialog.dismiss();
                }).setNegativeButton("Cancelar", null).show());
        chipOrder.setOnClickListener(v -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Ordenar resultados").setSingleChoiceItems(ORDER_NAMES, sortOrder, (dialog, index) -> {
                    sortOrder = index; updateFilterChips(); filtersChanged(); dialog.dismiss();
                }).setNegativeButton("Cancelar", null).show());

        llGenresContainer = view.findViewById(R.id.llGenresContainer);
        llHistoryContainer = view.findViewById(R.id.llHistoryContainer);
        flResultsContainer = view.findViewById(R.id.flResultsContainer);

        rvGenres = view.findViewById(R.id.rvGenres);
        rvHistory = view.findViewById(R.id.rvHistory);
        rvResults = view.findViewById(R.id.rvResults);

        progress = view.findViewById(R.id.progress);
        shimmerSearch = view.findViewById(R.id.shimmerSearch);
        tvEmpty = view.findViewById(R.id.tvEmpty);
        tvFilterInfo = view.findViewById(R.id.tvFilterInfo);
        tvFilterInfo.setOnClickListener(v -> { if (metadataDone) filtersChanged(); });
        tvClearHistory = view.findViewById(R.id.tvClearHistory);

        // Evitar que el teclado o cursor bloquee el renderizado al entrar
        etQuery.clearFocus();

        // Configurar RecyclerView de Resultados
        rvResults.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvResults.setHasFixedSize(true);
        rvResults.setItemAnimator(null); // Query replacements previously had no per-card insertion animation.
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
        updateFilterChips();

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
            resultsAdapter.submitItems(displayItems);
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
                invalidateRequests();
                loadedQuery = ""; metadata.clear(); metadataErrors.clear();
                rawItems.clear(); displayItems.clear(); resultsAdapter.submitItems(displayItems);
                tvFilterInfo.setVisibility(View.GONE);
                String text = s.toString().trim();
                ibClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);

                if (debounceRunnable != null) mainHandler.removeCallbacks(debounceRunnable);

                if (text.isEmpty()) {
                    rawItems.clear();
                    displayItems.clear();
                    resultsAdapter.submitItems(displayItems);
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
                    setSearchLoading(false);
                    tvEmpty.setText(R.string.search_waiting_query);
                    tvEmpty.setVisibility(View.VISIBLE);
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
            filtersChanged();
        });

        // Filtro 2: Estado (Todos / En emisión / Finalizado)
        chipStatus.setOnClickListener(v -> {
            filterStatusIndex = (filterStatusIndex + 1) % 4;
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
                case 3:
                    chipStatus.setText(R.string.search_status_upcoming);
                    chipStatus.setSelected(true);
                    chipStatus.setTextColor(Color.WHITE);
                    break;
                default:
                    chipStatus.setText("📅 Estado: Todos");
                    chipStatus.setSelected(false);
                    chipStatus.setTextColor(Color.parseColor("#D0D0FF"));
                    break;
            }
            filtersChanged();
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
                filtersChanged();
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
        searchLoading = loading;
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

    private int invalidateRequests() {
        int token = requests.invalidate();
        if (debounceRunnable != null) mainHandler.removeCallbacks(debounceRunnable);
        if (metadataCoordinator != null) metadataCoordinator.cancel();
        return token;
    }

    private void updateFilterChips() {
        chipYear.setText(filterYear == 0 ? "Año: Todos" : "Año: " + filterYear);
        chipYear.setSelected(filterYear > 0); chipFormat.setSelected(filterFormatIndex > 0); chipOrder.setSelected(sortOrder > 0);
        chipFormat.setText("Formato: " + FORMAT_NAMES[filterFormatIndex]); chipOrder.setText(ORDER_NAMES[sortOrder]);
        chipLatino.setSelected(filterOnlyLatino);
        chipLatino.setText(filterOnlyLatino ? "✓ 🎙️ Solo Latino" : "🎙️ Solo Latino");
        chipLatino.setTextColor(filterOnlyLatino ? Color.WHITE : Color.parseColor("#D0D0FF"));
        chipStatus.setSelected(filterStatusIndex != 0);
        chipStatus.setText(new String[]{"📅 Estado: Todos", "📅 En emisión", "📅 Finalizado", "📅 Próximo"}[filterStatusIndex]);
        chipStatus.setTextColor(filterStatusIndex != 0 ? Color.WHITE : Color.parseColor("#D0D0FF"));
        chipGenreFilter.setSelected(selectedGenreFilterSlug != null);
        chipGenreFilter.setText(selectedGenreFilterSlug == null ? "🏷️ Género: Todos" : "🏷️ " + selectedGenreFilterName);
        chipGenreFilter.setTextColor(selectedGenreFilterSlug != null ? Color.WHITE : Color.parseColor("#D0D0FF"));
    }

    private void showYearFilter() {
        EditText year = new EditText(requireContext()); year.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        year.setHint("Año de estreno, por ejemplo 2024"); year.setSingleLine(true);
        year.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        if (filterYear > 0) year.setText(String.valueOf(filterYear));
        androidx.appcompat.app.AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Año de estreno").setView(year).setNegativeButton("Cancelar", null)
                .setNeutralButton("Todos", (d, which) -> { filterYear = 0; updateFilterChips(); filtersChanged(); })
                .setPositiveButton("Aplicar", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            int value; try { value = Integer.parseInt(year.getText().toString()); } catch (NumberFormatException invalid) { value = 0; }
            int max = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + 2;
            if (value < 1900 || value > max) { year.setError("Introduce un año entre 1900 y " + max); return; }
            filterYear = value; updateFilterChips(); filtersChanged(); dialog.dismiss();
        })); dialog.show();
    }

    private void doSearch(String q) {
        final int token = invalidateRequests();
        if (q.isEmpty()) return;
        showResultsView();
        if (historyManager != null) historyManager.addQuery(q);
        String cacheKey = q.toLowerCase(Locale.ROOT);
        List<AnimeItem> cached = queryCache.get(cacheKey);
        if (cached != null) { publishResults(q, cached, token); return; }
        setSearchLoading(true); tvEmpty.setVisibility(View.GONE); tvFilterInfo.setVisibility(View.GONE);
        loadedQuery = ""; rawItems.clear(); displayItems.clear(); resultsAdapter.submitItems(displayItems);
        requests.track(token, executor.submit(() -> {
            try {
                SearchQueryEngine engine = new SearchQueryEngine((source, query) -> searchWithCache(source, query, token),
                        new SearchQueryEngine.Aliases() {
                            public List<String> initial(String query) { return SmartSearchQueryResolver.resolveSearchCandidates(query); }
                            public List<String> dynamic(String query) { return SmartSearchQueryResolver.resolveDynamicAniListAliases(query); }
                        });
                List<AnimeItem> results = engine.run(q, () -> requests.current(token));
                mainHandler.post(() -> {
                    if (!requests.current(token)) return;
                    queryCache.put(cacheKey, new ArrayList<>(results)); publishResults(q, results, token);
                });
            } catch (CancellationException obsolete) { /* Generation owns publication and provider traversal. */ }
        }));
    }

    private void publishResults(String query, List<AnimeItem> results, int token) {
        if (!requests.current(token)) return;
        setSearchLoading(false); loadedQuery = query;
        rawItems.clear(); rawItems.addAll(results);
        startMetadata(token);
    }

    private boolean passesAudio(AnimeItem item) {
        return SearchFilters.audioMatches(item, filterOnlyLatino);
    }

    private void filtersChanged() {
        int token = invalidateRequests();
        String query = etQuery.getText().toString().trim();
        if (query.isEmpty()) { tvFilterInfo.setVisibility(View.GONE); return; }
        if (!query.equals(loadedQuery)) { doSearch(query); return; }
        startMetadata(token);
    }

    private void startMetadata(int token) {
        metadataErrors.clear(); metadataDone = filterStatusIndex == 0 && selectedGenreFilterSlug == null
                && filterYear == 0 && filterFormatIndex == 0 && sortOrder < 2;
        applyFiltersAndRefreshUI();
        if (metadataDone) return;
        List<AnimeItem> candidates = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (AnimeItem item : rawItems) if (item != null && passesAudio(item) && seen.add(SearchMetadata.key(item))) candidates.add(item);
        metadataCoordinator.start(candidates, filterStatusIndex, selectedGenreFilterSlug, filterYear, FORMAT_VALUES[filterFormatIndex], sortOrder >= 2, () -> requests.current(token), update -> {
            if (!requests.current(token)) return;
            metadata.putAll(update.metadata); metadataErrors.clear(); metadataErrors.addAll(update.errors);
            metadataDone = update.done; applyFiltersAndRefreshUI();
        });
    }

    private List<AnimeItem> searchWithCache(String source, String query, int token) {
        try {
            if (!requests.current(token)) return null;
            CachedSearchResult cached = cacheRepository != null
                    ? cacheRepository.getSearchResults(query, source)
                    : null;

            if (cached != null && cached.isValid()) {
                return GsonInstance.getInstance().fromJson(
                        cached.jsonResults,
                        new TypeToken<List<AnimeItem>>() {}.getType()
                );
            }

            if (!requests.current(token) || Thread.currentThread().isInterrupted()) return null;
            List<AnimeItem> networkResults = null;
            if ("animeav1".equals(source)) {
                networkResults = AnimeAV1Scraper.searchAnime(query);
            } else if ("jkanime".equals(source)) {
                networkResults = JKAnimeScraper.searchAnime(query);
            }

            if (!requests.current(token)) return null;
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

    private void applyFiltersAndRefreshUI() {
        displayItems.clear(); int unknown = 0;
        boolean filtered = filterStatusIndex > 0 || selectedGenreFilterSlug != null || filterYear > 0 || filterFormatIndex > 0;
        for (AnimeItem item : rawItems) {
            if (item == null || !passesAudio(item)) continue;
            if (filtered) {
                SearchMetadata info = metadata.get(SearchMetadata.key(item));
                if (info != null && !info.fresh(System.currentTimeMillis())) info = null;
                SearchMetadata.Decision decision = SearchFilters.decide(item, info, filterOnlyLatino, filterStatusIndex, selectedGenreFilterSlug, filterYear, FORMAT_VALUES[filterFormatIndex]);
                if (decision == SearchMetadata.Decision.REJECT) continue;
                if (decision == SearchMetadata.Decision.UNKNOWN) { unknown++; continue; }
            }
            displayItems.add(item);
            if (sortOrder >= 2) { SearchMetadata info = metadata.get(SearchMetadata.key(item)); if (info == null || info.year == 0) unknown++; }
        }
        SearchFilters.sort(displayItems, metadata, sortOrder);
        resultsAdapter.submitItems(displayItems);
        boolean incomplete = (filtered || sortOrder >= 2) && (!metadataDone || unknown > 0);
        tvFilterInfo.setVisibility(incomplete ? View.VISIBLE : View.GONE);
        tvFilterInfo.setClickable(metadataDone && unknown > 0);
        tvFilterInfo.setFocusable(metadataDone && unknown > 0);
        if (incomplete) tvFilterInfo.setText(!metadataDone ? getString(R.string.search_filter_verifying)
                : metadataErrors.isEmpty() ? getString(R.string.search_filter_missing, unknown)
                : getString(R.string.search_filter_errors, unknown, metadataErrors.size()));
        tvEmpty.setText(filtered ? R.string.search_filter_no_matches : R.string.search_no_results);
        tvEmpty.setVisibility(!searchLoading && displayItems.isEmpty() && !incomplete
                && !etQuery.getText().toString().trim().isEmpty() ? View.VISIBLE : View.GONE);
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

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        state.putBoolean("search_latino", filterOnlyLatino); state.putInt("search_status", filterStatusIndex);
        state.putString("search_genre", selectedGenreFilterSlug); state.putString("search_genre_name", selectedGenreFilterName);
        state.putInt("search_year", filterYear); state.putInt("search_format", filterFormatIndex); state.putInt("search_order", sortOrder);
        super.onSaveInstanceState(state);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        requests.close();
        if (metadataCoordinator != null) { metadataCoordinator.close(); metadataCoordinator = null; }
        setSearchLoading(false);
        rvResults.setAdapter(null); rvHistory.setAdapter(null); rvGenres.setAdapter(null);
        loadedQuery = ""; rawItems.clear(); displayItems.clear(); metadata.clear();
        etQuery = null; ibClear = null; tvFilterInfo = null;
        chipLatino = null; chipStatus = null; chipGenreFilter = null;
        chipYear = null; chipFormat = null; chipOrder = null;
        llGenresContainer = null; llHistoryContainer = null; flResultsContainer = null;
        rvResults = null; rvHistory = null; rvGenres = null;
        resultsAdapter = null; historyAdapter = null; genreCardAdapter = null;
        progress = null; shimmerSearch = null; tvEmpty = null; tvClearHistory = null;
        mainHandler.removeCallbacksAndMessages(null);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
