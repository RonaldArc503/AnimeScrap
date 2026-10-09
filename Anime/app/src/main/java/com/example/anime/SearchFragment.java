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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.adapters.SearchListAdapter;
import com.example.anime.database.entities.CachedSearchResult;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.GsonInstance;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable debounceRunnable;
    private static final long DEBOUNCE_MS = 500;
    private volatile int activeSearchToken = 0;

    private CacheRepository cacheRepository;

    private final Map<String, List<AnimeItem>> queryCache =
            Collections.synchronizedMap(new LinkedHashMap<String, List<AnimeItem>>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<AnimeItem>> eldest) {
                    return size() > 10;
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

        cacheRepository = CacheRepository.getInstance(requireContext());

        etQuery = view.findViewById(R.id.etQuery);
        ibClear = view.findViewById(R.id.ibClear);
        rv = view.findViewById(R.id.rvResults);
        progress = view.findViewById(R.id.progress);
        tvEmpty = view.findViewById(R.id.tvEmpty);

        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new SearchListAdapter(requireContext(), items, this);
        rv.setAdapter(adapter);

        ibClear.setOnClickListener(v -> {
            etQuery.setText("");
            items.clear();
            adapter.notifyDataSetChanged();
            tvEmpty.setVisibility(View.GONE);
            ibClear.setVisibility(View.GONE);
        });

        etQuery.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                ibClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                if (debounceRunnable != null) mainHandler.removeCallbacks(debounceRunnable);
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

        String cacheKey = q.toLowerCase(Locale.ROOT);
        List<AnimeItem> memoryCached = queryCache.get(cacheKey);
        if (memoryCached != null) {
            items.clear();
            items.addAll(memoryCached);
            adapter.notifyDataSetChanged();
            tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            return;
        }

        progress.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);
        items.clear();
        adapter.notifyDataSetChanged();

        executor.execute(() -> {
            List<AnimeItem> resultsToShow = new ArrayList<>();

            List<AnimeItem> av1Results = searchWithCache("animeav1", q);
            if (av1Results != null && !av1Results.isEmpty()) {
                for (AnimeItem item : av1Results) {
                    item.setFuente("animeav1");
                    boolean hasLatinoTag = CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getTitulo())
                            || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getDetailUrl());
                    item.setDublado(hasLatinoTag);
                }
                resultsToShow = rankAndFilterByRelevance(q, av1Results);
            }

            if (resultsToShow.isEmpty()) {
                List<AnimeItem> jkResults = searchWithCache("jkanime", q);
                if (jkResults != null && !jkResults.isEmpty()) {
                    for (AnimeItem item : jkResults) {
                        item.setFuente("jkanime");
                    }
                    resultsToShow = rankAndFilterByRelevance(q, jkResults);
                }
            }

            final List<AnimeItem> finalResults = resultsToShow;
            mainHandler.post(() -> {
                if (!isAdded() || token != activeSearchToken) return;
                progress.setVisibility(View.GONE);
                if (finalResults.isEmpty()) {
                    tvEmpty.setVisibility(View.VISIBLE);
                } else {
                    queryCache.put(cacheKey, new ArrayList<>(finalResults));
                    items.clear();
                    items.addAll(finalResults);
                    adapter.notifyDataSetChanged();
                }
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

    private List<AnimeItem> rankAndFilterByRelevance(String query, List<AnimeItem> sourceResults) {
        if (sourceResults == null || sourceResults.isEmpty()) return new ArrayList<>();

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

    @Override
    public void onAnimeClick(AnimeItem item) {
        Intent i = new Intent(requireContext(), AnimeDetailActivity.class);
        i.putExtra("detailUrl", item.getDetailUrl());
        i.putExtra("animeItem", item);
        if (item.getFuente() != null) i.putExtra("fuente", item.getFuente());
        i.putExtra("isAnime", true);
        startActivity(i);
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
