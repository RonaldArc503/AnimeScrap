package com.example.anime;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.adapters.SearchListAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.LatinoYTScraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.utils.SearchDeduplicator;  // FIX #4: Deduplicador de búsquedas

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SearchFragment extends Fragment implements AnimeAdapter.OnAnimeClickListener {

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

    /** LRU Cache de últimas 10 búsquedas */
    private final Map<String, List<AnimeItem>> queryCache =
            new LinkedHashMap<String, List<AnimeItem>>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<AnimeItem>> eldest) {
                    return size() > 10;
                }
            };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_search, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        etQuery  = view.findViewById(R.id.etQuery);
        ibClear  = view.findViewById(R.id.ibClear);
        rv       = view.findViewById(R.id.rvResults);
        progress = view.findViewById(R.id.progress);
        tvEmpty  = view.findViewById(R.id.tvEmpty);

        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new SearchListAdapter(requireContext(), items, this);
        rv.setAdapter(adapter);

        // Botón X para limpiar
        ibClear.setOnClickListener(v -> {
            etQuery.setText("");
            items.clear();
            adapter.notifyDataSetChanged();
            tvEmpty.setVisibility(View.GONE);
            ibClear.setVisibility(View.GONE);
        });

        // Mostrar/ocultar X y disparar búsqueda con debounce
        etQuery.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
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
                    item.setDublado(true);
                }
                allResults.addAll(av1Results);
                android.util.Log.d("Search", "AnimeAV1: " + av1Results.size() + " results");
            } catch (Exception e) {
                android.util.Log.w("Search", "AnimeAV1 search failed: " + e.getMessage());
            }

            // FIX #4: Deduplicar resultados antes de mostrar
            List<AnimeItem> deduplicatedResults = SearchDeduplicator.deduplicate(allResults);
            android.util.Log.d("Search", "Antes: " + allResults.size() + " | Después: " + 
                    deduplicatedResults.size() + " | Removidos: " + (allResults.size() - deduplicatedResults.size()));

            mainHandler.post(() -> {
                if (!isAdded()) return;
                progress.setVisibility(View.GONE);
                if (deduplicatedResults.isEmpty()) {
                    tvEmpty.setVisibility(View.VISIBLE);
                } else {
                    queryCache.put(q.toLowerCase(), new ArrayList<>(deduplicatedResults));
                    items.clear();
                    items.addAll(deduplicatedResults);
                    adapter.notifyDataSetChanged();
                    android.util.Log.d("Search", "Total results shown: " + deduplicatedResults.size());
                }
            });
        });
    }

    @Override
    public void onAnimeClick(AnimeItem item) {
        Intent i = new Intent(requireContext(), AnimeDetailActivity.class);
        i.putExtra("detailUrl", item.getDetailUrl());
        i.putExtra("animeItem", item);
        i.putExtra("isAnime", true);
        startActivity(i);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        executor.shutdownNow();
    }
}