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
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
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
            try {
                List<AnimeItem> results = new ArrayList<>();
                
                // Intentar primero en latinoyt.com (TODOS los resultados - todas las temporadas)
                try {
                    List<AnimeItem> latinoResults = com.example.anime.network.LatinoYTScraper.searchAnimeAllResults(q);
                    if (!latinoResults.isEmpty()) {
                        for (AnimeItem item : latinoResults) {
                            item.setDublado(true);
                            item.setFuente("latinoyt");
                        }
                        results.addAll(latinoResults);
                        android.util.Log.d("SearchFragment", "Found " + latinoResults.size() + " latinoyt results");
                    }
                } catch (Exception e) {
                    android.util.Log.w("SearchFragment", "LatinoYT search failed: " + e.getMessage());
                }
                
                // Buscar en jkanime también (no solo como fallback) — estos también se muestran
                try {
                    List<AnimeItem> jkanimeResults = JKAnimeScraper.searchAnime(q);
                    if (!jkanimeResults.isEmpty()) {
                        for (AnimeItem item : jkanimeResults) {
                            item.setDublado(false);
                            item.setFuente("jkanime");
                        }
                        results.addAll(jkanimeResults);
                        android.util.Log.d("SearchFragment", "Found " + jkanimeResults.size() + " jkanime results");
                    }
                } catch (Exception e) {
                    android.util.Log.w("SearchFragment", "JKAnime search failed: " + e.getMessage());
                }
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    progress.setVisibility(View.GONE);
                    if (results.isEmpty()) {
                        tvEmpty.setVisibility(View.VISIBLE);
                    } else {
                        queryCache.put(q.toLowerCase(), new ArrayList<>(results));
                        items.clear();
                        items.addAll(results);
                        adapter.notifyDataSetChanged();
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    progress.setVisibility(View.GONE);
                    Toast.makeText(requireContext(), "Error: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    @Override
    public void onAnimeClick(AnimeItem item) {
        Intent i = new Intent(requireContext(), AnimeDetailActivity.class);
        i.putExtra("detailUrl", item.getDetailUrl());
        i.putExtra("animeItem", item);  // Pasar el item completo con seasonUrls
        i.putExtra("isAnime", true);
        startActivity(i);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        executor.shutdownNow();
    }
}
