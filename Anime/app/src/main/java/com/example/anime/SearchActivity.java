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
    private final ExecutorService executor = Executors.newFixedThreadPool(4); // Múltiples hilos para búsquedas paralelas
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable debounceRunnable;
    private static final long DEBOUNCE_MS = 500;
    
    // Database cache
    private CacheRepository cacheRepository;
    private final Gson gson = new Gson();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);
        
        // Initialize cache repository
        cacheRepository = CacheRepository.getInstance(this);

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

            mainHandler.post(() -> {
                progress.setVisibility(View.GONE);
                if (allResults.isEmpty()) {
                    tvEmpty.setVisibility(View.VISIBLE);
                } else {
                    items.clear();
                    items.addAll(allResults);
                    adapter.notifyDataSetChanged();
                    android.util.Log.d("Search", "Total results: " + allResults.size());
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
                List<AnimeItem> result = gson.fromJson(cached.jsonResults,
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
                String jsonResults = gson.toJson(networkResults);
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