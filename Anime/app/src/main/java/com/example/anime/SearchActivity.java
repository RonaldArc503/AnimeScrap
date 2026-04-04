package com.example.anime;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.adapters.SearchListAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.LatinoYTScraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.repository.CacheRepository;
import com.example.anime.database.entities.CachedSearchResult;
import com.example.anime.utils.SearchDeduplicator;  // FIX #4: Deduplicador de búsquedas
import com.example.anime.utils.GsonInstance;  // FIX FASE 2: Singleton Gson
import com.example.anime.utils.SearchPaginator;  // FIX FASE 2: Paginación de búsquedas
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SearchActivity extends AppCompatActivity implements AnimeAdapter.OnAnimeClickListener {

    private EditText etQuery;
    private ImageButton ibClear;
    private RecyclerView rv;
    private ProgressBar progress;
    private TextView tvEmpty;
    private SearchListAdapter adapter;
    private final List<AnimeItem> items = new ArrayList<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable debounceRunnable;
    private static final long DEBOUNCE_MS = 500;
    
    // Database cache
    private CacheRepository cacheRepository;
    
    // Pagination
    private SearchPaginator paginator;  // FIX FASE 2: Paginador
    private List<AnimeItem> allSearchResults;  // Almacena TODOS los resultados sin paginar (en memory)
    private static final int PAGE_SIZE = 20;  // Mostrar 20 items a la vez

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);
        
        // Initialize cache repository
        cacheRepository = CacheRepository.getInstance(this);
        
        // Initialize paginator
        paginator = new SearchPaginator(PAGE_SIZE);
        allSearchResults = new ArrayList<>();

        etQuery  = findViewById(R.id.etQuery);
        ibClear  = findViewById(R.id.ibClear);
        rv       = findViewById(R.id.rvResults);
        progress = findViewById(R.id.progress);
        tvEmpty  = findViewById(R.id.tvEmpty);

        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new SearchListAdapter(this, items, this);
        rv.setAdapter(adapter);

        // Botón X para limpiar
        if (ibClear != null) {
            ibClear.setOnClickListener(v -> {
                etQuery.setText("");
                items.clear();
                adapter.notifyDataSetChanged();
                tvEmpty.setVisibility(View.GONE);
                ibClear.setVisibility(View.GONE);
            });
        }

        // Live search with debounce
        etQuery.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                if (ibClear != null)
                    ibClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                if (debounceRunnable != null) mainHandler.removeCallbacks(debounceRunnable);
                debounceRunnable = () -> doSearch(s.toString().trim());
                mainHandler.postDelayed(debounceRunnable, DEBOUNCE_MS);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void doSearch(String q) {
        if (q.isEmpty()) {
            items.clear();
            adapter.notifyDataSetChanged();
            tvEmpty.setVisibility(View.GONE);
            return;
        }

        progress.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);
        items.clear();
        adapter.notifyDataSetChanged();

        // Parallel search with database cache integration
        executor.execute(() -> {
            List<AnimeItem> allResults = new ArrayList<>();

            // 1. JKAnime Search
            List<AnimeItem> jkResults = searchWithCache("jkanime", q);
            if (jkResults != null) {
                for (AnimeItem item : jkResults) {
                    item.setFuente("jkanime");
                }
                allResults.addAll(jkResults);
                android.util.Log.d("Search", "JKAnime: " + jkResults.size() + " results (cache)");
            }

            // 2. AnimeV1 Search
            List<AnimeItem> v1Results = searchWithCache("animev1", q);
            if (v1Results != null) {
                for (AnimeItem item : v1Results) {
                    item.setFuente("animev1");
                }
                allResults.addAll(v1Results);
                android.util.Log.d("Search", "AnimeV1: " + v1Results.size() + " results (cache)");
            }

            // 3. AnimeAV1 Search
            List<AnimeItem> av1Results = searchWithCache("animeav1", q);
            if (av1Results != null) {
                for (AnimeItem item : av1Results) {
                    item.setFuente("animeav1");
                    item.setDublado(true);
                }
                allResults.addAll(av1Results);
                android.util.Log.d("Search", "AnimeAV1: " + av1Results.size() + " results (cache)");
            }

            // FIX #4: Deduplicar resultados antes de mostrar
            // Evita mostrar el mismo anime varias veces de diferentes fuentes
            List<AnimeItem> deduplicatedResults = SearchDeduplicator.deduplicate(allResults);
            android.util.Log.d("Search", "Antes de deduplicar: " + allResults.size() + 
                    " | Después: " + deduplicatedResults.size() + 
                    " | Duplicados removidos: " + (allResults.size() - deduplicatedResults.size()));

            // NUEVA MEJORA: Búsqueda difusa (typo tolerance)
            // Si no hay resultados exactos, intentar con búsqueda fuzzy
            List<AnimeItem> resultsToShow = deduplicatedResults;
            if (deduplicatedResults.isEmpty() && !q.isEmpty()) {
                // Buscar en todos los títulos disponibles con tolerance
                android.util.Log.d("Search", "No hay resultados exactos para '" + q + "', intentando búsqueda difusa...");
                // Nota: Aquí necesitarías tener acceso a una lista de todos los animes
                // Por ahora, los usuarios tendrán que corregir el typo manualmente
            } else if (!deduplicatedResults.isEmpty()) {
                // Ordenar por relevancia de título (fuzzy score)
                resultsToShow = com.example.anime.utils.SearchFuzzyMatcher.fuzzySearch(q, deduplicatedResults, 2);
                android.util.Log.d("Search", "Búsqueda difusa aplicada: " + resultsToShow.size() + " resultados ordenados por relevancia");
            }
            
            // Crear referencia final para la lambda
            final List<AnimeItem> finalResults = resultsToShow;

            mainHandler.post(() -> {
                progress.setVisibility(View.GONE);
                if (finalResults.isEmpty()) {
                    tvEmpty.setVisibility(View.VISIBLE);
                    // Mostrar sugerencia si hay un typo probable
                    String suggestion = com.example.anime.utils.SearchFuzzyMatcher.getSuggestion(q, deduplicatedResults);
                    if (suggestion != null) {
                        android.widget.Toast.makeText(SearchActivity.this, 
                            "¿Quisiste decir: " + suggestion + "?", 
                            android.widget.Toast.LENGTH_LONG).show();
                    }
                } else {
                    // FIX FASE 2: Implementar paginación
                    allSearchResults = new ArrayList<>(finalResults);  // Guardar todos los resultados (ya ordenados)
                    paginator.initialize(finalResults.size());  // Inicializar paginador
                    
                    // Mostrar primera página
                    showPage(0);
                    
                    android.util.Log.d("Search", "Total results: " + finalResults.size() + 
                            " | Páginas: " + paginator.getTotalPages());
                }
            });
        });
    }

    /**
     * Search with persistent cache fallback
     * Returns cached results if available and valid, otherwise performs network search and caches
     */
    private List<AnimeItem> searchWithCache(String source, String query) {
        try {
            // Try to get from persistent cache first
            CachedSearchResult cached = cacheRepository.getSearchResults(query, source);
            if (cached != null && cached.isValid()) {
                List<AnimeItem> result = GsonInstance.getInstance().fromJson(cached.jsonResults,
                        new TypeToken<List<AnimeItem>>(){}.getType());
                android.util.Log.d("Search", "Cache HIT for " + source + ": " + query);
                return result;
            }

            // If cache miss, perform network search
            List<AnimeItem> networkResults = null;
            switch (source) {
                case "jkanime":
                    networkResults = JKAnimeScraper.searchAnime(query);
                    break;
                case "animev1":
                    networkResults = AnimeV1Scraper.searchAnime(query);
                    break;
                case "animeav1":
                    networkResults = AnimeAV1Scraper.searchAnime(query);
                    break;
            }

            if (networkResults != null && !networkResults.isEmpty()) {
                // Cache the results asynchronously
                String jsonResults = GsonInstance.getInstance().toJson(networkResults);
                cacheRepository.cacheSearchResultsAsync(query, source, jsonResults, null);
                android.util.Log.d("Search", "Cache MISS for " + source + ": " + query + " (saved)");
                return networkResults;
            }

            return null;
        } catch (Exception e) {
            android.util.Log.w("Search", source + " search failed: " + e.getMessage());
            return null;
        }
    }

    /**
     * FIX FASE 2: Muestra una página específica de resultados
     * Carga items desde allSearchResults usando el paginador
     */
    private void showPage(int pageIndex) {
        paginator.reset();
        for (int i = 0; i < pageIndex; i++) {
            paginator.nextPage();
        }
        
        int start = paginator.getStartIndex();
        int end = paginator.getEndIndex();
        
        List<AnimeItem> pageItems = allSearchResults.subList(start, end);
        
        items.clear();
        items.addAll(pageItems);
        adapter.notifyDataSetChanged();
        
        android.util.Log.d("Search", "Showing page " + (pageIndex + 1) + " of " + 
                paginator.getTotalPages() + " (" + pageItems.size() + " items)");
    }

    /**
     * FIX FASE 2: Carga la siguiente página (para load more button)
     */
    public void loadNextPage() {
        if (paginator.hasNextPage()) {
            paginator.nextPage();
            int start = paginator.getStartIndex();
            int end = paginator.getEndIndex();
            
            List<AnimeItem> pageItems = allSearchResults.subList(start, end);
            items.addAll(pageItems);
            adapter.notifyItemRangeInserted(items.size() - pageItems.size(), pageItems.size());
            
            android.util.Log.d("Search", "Loaded page " + (paginator.getCurrentPage() + 1));
        }
    }

    @Override
    public void onAnimeClick(AnimeItem item) {
        Intent i = new Intent(this, AnimeDetailActivity.class);
        i.putExtra("detailUrl", item.getDetailUrl());
        i.putExtra("animeItem", item);
        i.putExtra("isAnime", true);
        startActivity(i);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}