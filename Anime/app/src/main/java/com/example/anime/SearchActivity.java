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

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.adapters.SearchListAdapter;
import com.example.anime.database.entities.CachedSearchResult;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.GsonInstance;
import com.example.anime.utils.SearchPaginator;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable debounceRunnable;
    private static final long DEBOUNCE_MS = 500;
    private volatile int activeSearchToken = 0;

    private CacheRepository cacheRepository;

    private SearchPaginator paginator;
    private List<AnimeItem> allSearchResults;
    private static final int PAGE_SIZE = 20;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);

        cacheRepository = CacheRepository.getInstance(this);
        paginator = new SearchPaginator(PAGE_SIZE);
        allSearchResults = new ArrayList<>();

        etQuery = findViewById(R.id.etQuery);
        ibClear = findViewById(R.id.ibClear);
        rv = findViewById(R.id.rvResults);
        progress = findViewById(R.id.progress);
        tvEmpty = findViewById(R.id.tvEmpty);

        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new SearchListAdapter(this, items, this);
        rv.setAdapter(adapter);

        if (ibClear != null) {
            ibClear.setOnClickListener(v -> {
                etQuery.setText("");
                items.clear();
                adapter.notifyDataSetChanged();
                tvEmpty.setVisibility(View.GONE);
                ibClear.setVisibility(View.GONE);
            });
        }

        etQuery.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                if (ibClear != null) {
                    ibClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                }
                if (debounceRunnable != null) {
                    mainHandler.removeCallbacks(debounceRunnable);
                }
                debounceRunnable = () -> doSearch(s.toString().trim());
                mainHandler.postDelayed(debounceRunnable, DEBOUNCE_MS);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    private void doSearch(String q) {
        final int token = ++activeSearchToken;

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

        executor.execute(() -> {
            List<AnimeItem> resultsToShow = new ArrayList<>();

            // 1) Prioridad: AnimeAV1
            List<AnimeItem> av1Results = searchWithCache("animeav1", q);
            if (av1Results != null && !av1Results.isEmpty()) {
                for (AnimeItem item : av1Results) {
                    item.setFuente("animeav1");
                    item.setDublado(true);
                }
                resultsToShow = rankAndFilterByRelevance(q, av1Results);
                android.util.Log.d("Search", "AnimeAV1 prioridad: " + resultsToShow.size() + " resultados");
            }

            // 2) Fallback: solo si no hay resultados en AnimeAV1
            if (resultsToShow.isEmpty()) {
                List<AnimeItem> jkResults = searchWithCache("jkanime", q);
                if (jkResults != null && !jkResults.isEmpty()) {
                    for (AnimeItem item : jkResults) {
                        item.setFuente("jkanime");
                    }
                    resultsToShow = rankAndFilterByRelevance(q, jkResults);
                    android.util.Log.d("Search", "JKAnime fallback: " + resultsToShow.size() + " resultados");
                }
            }

            final List<AnimeItem> finalResults = resultsToShow;

            mainHandler.post(() -> {
                if (token != activeSearchToken || isFinishing()) return;
                progress.setVisibility(View.GONE);
                if (finalResults.isEmpty()) {
                    tvEmpty.setVisibility(View.VISIBLE);
                } else {
                    allSearchResults = new ArrayList<>(finalResults);
                    paginator.initialize(finalResults.size());
                    showPage(0);
                    android.util.Log.d("Search", "Total results: " + finalResults.size() +
                            " | Paginas: " + paginator.getTotalPages());
                }
            });
        });
    }

    private List<AnimeItem> searchWithCache(String source, String query) {
        try {
            CachedSearchResult cached = cacheRepository.getSearchResults(query, source);
            if (cached != null && cached.isValid()) {
                List<AnimeItem> result = GsonInstance.getInstance().fromJson(
                        cached.jsonResults,
                        new TypeToken<List<AnimeItem>>() {}.getType()
                );
                android.util.Log.d("Search", "Cache HIT for " + source + ": " + query);
                return result;
            }

            List<AnimeItem> networkResults = null;
            switch (source) {
                case "jkanime":
                    networkResults = JKAnimeScraper.searchAnime(query);
                    break;
                case "animeav1":
                    networkResults = AnimeAV1Scraper.searchAnime(query);
                    break;
                default:
                    break;
            }

            if (networkResults != null && !networkResults.isEmpty()) {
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

    private List<AnimeItem> rankAndFilterByRelevance(String query, List<AnimeItem> sourceResults) {
        if (sourceResults == null || sourceResults.isEmpty()) {
            return new ArrayList<>();
        }

        String normalizedQuery = normalizeSearchText(query);
        String[] queryTokens = normalizedQuery.split(" ");
        List<RankedResult> ranked = new ArrayList<>();

        for (AnimeItem item : sourceResults) {
            String title = item != null && item.getTitulo() != null ? item.getTitulo() : "";
            String normalizedTitle = normalizeSearchText(title);
            if (normalizedTitle.isEmpty()) continue;

            int score = calculateMatchScore(normalizedQuery, queryTokens, normalizedTitle);
            if (score <= 4) {
                ranked.add(new RankedResult(item, score, Math.abs(normalizedTitle.length() - normalizedQuery.length())));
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

    private int calculateMatchScore(String normalizedQuery, String[] queryTokens, String normalizedTitle) {
        if (normalizedTitle.equals(normalizedQuery)) return 0;
        if (normalizedTitle.startsWith(normalizedQuery)) return 1;

        boolean allTokensPresent = true;
        for (String token : queryTokens) {
            if (token.isEmpty()) continue;
            if (!normalizedTitle.contains(token)) {
                allTokensPresent = false;
                break;
            }
        }
        if (allTokensPresent) return 2;
        if (normalizedTitle.contains(normalizedQuery)) return 3;

        float similarity = com.example.anime.utils.SearchFuzzyMatcher.getSimilarity(normalizedQuery, normalizedTitle);
        if (similarity >= 65f) return 4;
        return 10;
    }

    private String normalizeSearchText(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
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
        activeSearchToken++;
        mainHandler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
    }
}
