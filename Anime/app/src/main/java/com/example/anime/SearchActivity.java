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

    /** LRU Cache de últimas 10 búsquedas */
    private final Map<String, List<AnimeItem>> queryCache =
            new LinkedHashMap<String, List<AnimeItem>>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<AnimeItem>> eldest) {
                    return size() > 10;
                }
            };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);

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

        // Servir desde cache si existe
        List<AnimeItem> cached = queryCache.get(q.toLowerCase());
        if (cached != null) {
            items.clear();
            items.addAll(cached);
            adapter.notifyDataSetChanged();
            tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            return;
        }

        progress.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);
        items.clear();
        adapter.notifyDataSetChanged();

        // Búsqueda en paralelo en los 3 scrapers
        executor.execute(() -> {
            List<AnimeItem> allResults = new ArrayList<>();

            // 1. Búsqueda JKAnime
            try {
                List<AnimeItem> jkResults = JKAnimeScraper.searchAnime(q);
                for (AnimeItem item : jkResults) {
                    item.setFuente("jkanime");
                }
                allResults.addAll(jkResults);
                android.util.Log.d("Search", "JKAnime: " + jkResults.size() + " results");
            } catch (Exception e) {
                android.util.Log.w("Search", "JKAnime search failed: " + e.getMessage());
            }

            // 2. Búsqueda AnimeV1
            try {
                List<AnimeItem> v1Results = AnimeV1Scraper.searchAnime(q);
                for (AnimeItem item : v1Results) {
                    item.setFuente("animev1");
                }
                allResults.addAll(v1Results);
                android.util.Log.d("Search", "AnimeV1: " + v1Results.size() + " results");
            } catch (Exception e) {
                android.util.Log.w("Search", "AnimeV1 search failed: " + e.getMessage());
            }

            // 3. Búsqueda AnimeAV1 (NUEVO)
            try {
                List<AnimeItem> av1Results = AnimeAV1Scraper.searchAnime(q);
                for (AnimeItem item : av1Results) {
                    item.setFuente("animeav1");
                    item.setDublado(true); // AnimeAV1 tiene doblaje latino
                }
                allResults.addAll(av1Results);
                android.util.Log.d("Search", "AnimeAV1: " + av1Results.size() + " results");
            } catch (Exception e) {
                android.util.Log.w("Search", "AnimeAV1 search failed: " + e.getMessage());
            }

            mainHandler.post(() -> {
                progress.setVisibility(View.GONE);
                if (allResults.isEmpty()) {
                    tvEmpty.setVisibility(View.VISIBLE);
                } else {
                    queryCache.put(q.toLowerCase(), new ArrayList<>(allResults));
                    items.clear();
                    items.addAll(allResults);
                    adapter.notifyDataSetChanged();
                    android.util.Log.d("Search", "Total results: " + allResults.size());
                }
            });
        });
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