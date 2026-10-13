package com.example.anime.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.AnimeDetailActivity;
import com.example.anime.R;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.managers.RecommendationManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JikanApiClient;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.android.material.appbar.MaterialToolbar;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GeneroAnimeActivity extends AppCompatActivity {

    public static final String EXTRA_GENERO_SLUG = "genero_slug";
    public static final String EXTRA_GENERO_NOMBRE = "genero_nombre";
    public static final String EXTRA_MODULE_TYPE = "module_type";

    public static final String MODULE_POPULAR = "home_popular";
    public static final String MODULE_RECOMMENDATIONS = "home_recommendations";

    private static final int POPULAR_PAGE_SIZE = 25;
    private static final int POPULAR_MAX_PAGES = 20;

    private RecyclerView rvAnimes;
    private ProgressBar progressBar;
    private ProgressBar progressPaging;
    private ShimmerFrameLayout shimmerGeneroGrid;
    private GeneroAdapter adapter;
    private final List<AnimeItem> animeList = new ArrayList<>();

    private String generoSlug;
    private String moduleType;
    private int currentPage = 1;
    private int totalPages = 1;
    private boolean isLoading = false;

    private RecommendationManager recommendationManager;
    private AnimeSourceResolver animeSourceResolver;

    private final Set<String> seenUrls = new HashSet<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_genero_anime);

        generoSlug = getIntent().getStringExtra(EXTRA_GENERO_SLUG);
        moduleType = getIntent().getStringExtra(EXTRA_MODULE_TYPE);

        String nombre = getIntent().getStringExtra(EXTRA_GENERO_NOMBRE);
        if (nombre == null || nombre.trim().isEmpty()) {
            nombre = "Anime";
        }

        if (isSpecialModule()) {
            recommendationManager = new RecommendationManager(this);
            animeSourceResolver = new AnimeSourceResolver();
        }

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(nombre);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        progressBar = findViewById(R.id.progressBar);
        progressPaging = findViewById(R.id.progressPaging);
        shimmerGeneroGrid = findViewById(R.id.shimmerGeneroGrid);
        rvAnimes = findViewById(R.id.rvAnimes);

        GridLayoutManager glm = new GridLayoutManager(this, 3);
        rvAnimes.setLayoutManager(glm);
        adapter = new GeneroAdapter(animeList, item -> {
            Intent intent = new Intent(this, AnimeDetailActivity.class);
            intent.putExtra("detailUrl", item.getDetailUrl());
            intent.putExtra("animeItem", item);
            if (item.getFuente() != null) intent.putExtra("fuente", item.getFuente());
            startActivity(intent);
        });
        rvAnimes.setAdapter(adapter);

        rvAnimes.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy <= 0 || isLoading || !canLoadNextPage()) return;
                GridLayoutManager lm = (GridLayoutManager) rv.getLayoutManager();
                if (lm == null) return;
                int total = lm.getItemCount();
                int lastVisible = lm.findLastVisibleItemPosition();
                if (lastVisible >= total - 6) {
                    currentPage++;
                    loadPage(currentPage);
                }
            }
        });

        loadInitial();
    }

    private boolean isSpecialModule() {
        return MODULE_POPULAR.equals(moduleType) || MODULE_RECOMMENDATIONS.equals(moduleType);
    }

    private boolean isModulePopular() {
        return MODULE_POPULAR.equals(moduleType);
    }

    private boolean isModuleRecommendations() {
        return MODULE_RECOMMENDATIONS.equals(moduleType);
    }

    private boolean canLoadNextPage() {
        if (isModuleRecommendations()) {
            return false;
        }
        return currentPage < totalPages;
    }

    private void setInitialLoading(boolean loading) {
        if (progressBar != null) progressBar.setVisibility(View.GONE);
        if (shimmerGeneroGrid != null) {
            if (loading) {
                shimmerGeneroGrid.setVisibility(View.VISIBLE);
                shimmerGeneroGrid.startShimmer();
                if (rvAnimes != null) rvAnimes.setVisibility(View.GONE);
            } else {
                shimmerGeneroGrid.stopShimmer();
                shimmerGeneroGrid.setVisibility(View.GONE);
                if (rvAnimes != null) rvAnimes.setVisibility(View.VISIBLE);
            }
        }
    }

    private void loadInitial() {
        setInitialLoading(true);
        executor.execute(() -> {
            try {
                if (isModulePopular()) {
                    totalPages = POPULAR_MAX_PAGES;
                    List<AnimeItem> pageItems = loadPopularItems(1);
                    mainHandler.post(() -> {
                        setInitialLoading(false);
                        int inserted = appendUnique(pageItems);
                        if (inserted == 0) {
                            totalPages = 1;
                            Toast.makeText(this, "No se encontraron animes populares", Toast.LENGTH_SHORT).show();
                        }
                    });
                    return;
                }

                if (isModuleRecommendations()) {
                    List<AnimeItem> items = recommendationManager != null
                            ? recommendationManager.getPersonalizedRecommendations(90)
                            : new ArrayList<>();
                    totalPages = 1;
                    mainHandler.post(() -> {
                        setInitialLoading(false);
                        int inserted = appendUnique(items);
                        if (inserted == 0) {
                            Toast.makeText(this, "Aun no hay recomendaciones suficientes", Toast.LENGTH_SHORT).show();
                        }
                    });
                    return;
                }

                int pages = AnimeAV1Scraper.getTotalPages(generoSlug);
                List<AnimeItem> items = AnimeAV1Scraper.fetchByGenre(generoSlug, 1, 30);
                for (AnimeItem item : items) item.setFuente("animeav1");

                mainHandler.post(() -> {
                    setInitialLoading(false);
                    totalPages = pages;
                    int inserted = appendUnique(items);
                    if (inserted == 0) {
                        Toast.makeText(this, "No se encontraron animes", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    setInitialLoading(false);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void loadPage(int page) {
        if (isLoading) return;
        isLoading = true;
        progressPaging.setVisibility(View.VISIBLE);

        executor.execute(() -> {
            try {
                if (isModulePopular()) {
                    List<AnimeItem> pageItems = loadPopularItems(page);
                    mainHandler.post(() -> {
                        progressPaging.setVisibility(View.GONE);
                        isLoading = false;
                        int inserted = appendUnique(pageItems);
                        if (inserted == 0) {
                            totalPages = Math.min(totalPages, page);
                        }
                    });
                    return;
                }

                List<AnimeItem> items = AnimeAV1Scraper.fetchByGenre(generoSlug, page, 30);
                for (AnimeItem item : items) item.setFuente("animeav1");

                mainHandler.post(() -> {
                    progressPaging.setVisibility(View.GONE);
                    isLoading = false;
                    appendUnique(items);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    progressPaging.setVisibility(View.GONE);
                    isLoading = false;
                    currentPage = Math.max(1, currentPage - 1);
                });
            }
        });
    }

    private List<AnimeItem> loadPopularItems(int page) throws Exception {
        List<String> titles = JikanApiClient.fetchTopAnimeTitles(POPULAR_PAGE_SIZE, page);
        List<AnimeItem> resolved = animeSourceResolver != null
                ? animeSourceResolver.resolvePreferAnimeAV1(titles, POPULAR_PAGE_SIZE)
                : new ArrayList<>();

        for (AnimeItem item : resolved) {
            if (item == null) continue;
            if (item.getFuente() == null || item.getFuente().trim().isEmpty()) {
                item.setFuente("animeav1");
            }
            item.setAnime(true);
        }

        return resolved;
    }

    private int appendUnique(List<AnimeItem> items) {
        if (items == null || items.isEmpty()) return 0;

        int inserted = 0;
        int start = animeList.size();

        for (AnimeItem item : items) {
            if (item == null || item.getDetailUrl() == null || item.getDetailUrl().trim().isEmpty()) continue;
            String key = item.getDetailUrl().trim().toLowerCase();
            if (seenUrls.contains(key)) continue;
            seenUrls.add(key);
            animeList.add(item);
            inserted++;
        }

        if (inserted > 0) {
            adapter.notifyItemRangeInserted(start, inserted);
        }

        return inserted;
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    interface OnItemClick {
        void onClick(AnimeItem item);
    }

    static class GeneroAdapter extends RecyclerView.Adapter<GeneroAdapter.VH> {
        private final List<AnimeItem> list;
        private final OnItemClick listener;

        GeneroAdapter(List<AnimeItem> list, OnItemClick listener) {
            this.list = list;
            this.listener = listener;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_anime_grid, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            AnimeItem item = list.get(position);
            holder.tvTitle.setText(item.getTitulo());
            Glide.with(holder.itemView.getContext())
                    .load(item.getImagenUrl())
                    .placeholder(R.drawable.ic_launcher_foreground)
                    .error(R.drawable.ic_launcher_foreground)
                    .into(holder.ivPoster);
            holder.itemView.setOnClickListener(v -> listener.onClick(item));
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            ImageView ivPoster;
            TextView tvTitle;

            VH(@NonNull View v) {
                super(v);
                ivPoster = v.findViewById(R.id.ivPoster);
                tvTitle = v.findViewById(R.id.tvTitle);
            }
        }
    }
}
