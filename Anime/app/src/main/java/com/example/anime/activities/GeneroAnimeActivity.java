package com.example.anime.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.util.Log;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.AnimeDetailActivity;
import com.example.anime.R;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.managers.RecommendationManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.home.HomeDiscoveryRepository;
import com.example.anime.home.DubbedCatalogRepository;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.LocalJsonCacheManager;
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
    public static final String EXTRA_CATEGORY_SLUG = "category_slug";

    public static final String MODULE_POPULAR = "home_popular";
    public static final String MODULE_RECOMMENDATIONS = "home_recommendations";
    public static final String MODULE_DUBBED = "home_dubbed";

    private static final int POPULAR_MAX_PAGES = HomeDiscoveryRepository.MAX_POPULAR_PAGES;

    private RecyclerView rvAnimes;
    private ProgressBar progressBar;
    private ProgressBar progressPaging;
    private ShimmerFrameLayout shimmerGeneroGrid;
    private GeneroAdapter adapter;
    private final List<AnimeItem> animeList = new ArrayList<>();

    private String generoSlug;
    private String categorySlug;
    private String moduleType;
    private int currentPage = 1;
    private int totalPages = 1;
    private boolean isLoading = false;

    private RecommendationManager recommendationManager;
    private AnimeSourceResolver animeSourceResolver;

    private HomeDiscoveryRepository discoveryRepository;
    private HomeDiscoveryRepository.Provider popularProvider = HomeDiscoveryRepository.Provider.AUTO;
    private TextView popularStatus;
    private int failedPopularPage = 1;
    private boolean popularRetryRequired;
    private DubbedCatalogRepository dubbedRepository;
    private String dubbedCursor = "", failedDubbedCursor = "";
    private boolean dubbedHasMore, dubbedRetryRequired;

    private final Set<String> seenUrls = new HashSet<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_genero_anime);
        applySystemBarInsets();

        generoSlug = getIntent().getStringExtra(EXTRA_GENERO_SLUG);
        categorySlug = getIntent().getStringExtra(EXTRA_CATEGORY_SLUG);
        moduleType = getIntent().getStringExtra(EXTRA_MODULE_TYPE);

        String nombre = getIntent().getStringExtra(EXTRA_GENERO_NOMBRE);
        if (nombre == null || nombre.trim().isEmpty()) {
            nombre = "Anime";
        }

        if (isSpecialModule()) {
            recommendationManager = new RecommendationManager(this);
            animeSourceResolver = new AnimeSourceResolver();
        }

        if (isModulePopular()) {
            discoveryRepository = new HomeDiscoveryRepository(LocalJsonCacheManager.getInstance(this), animeSourceResolver);
        }
        if (isModuleDubbed()) dubbedRepository = DubbedCatalogRepository.getInstance(LocalJsonCacheManager.getInstance(this));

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
        if (isModulePopular() || isModuleDubbed()) setupPopularStatus();

        rvAnimes.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy <= 0 || isLoading || !canLoadNextPage()) return;
                GridLayoutManager lm = (GridLayoutManager) rv.getLayoutManager();
                if (lm == null) return;
                int total = lm.getItemCount();
                int lastVisible = lm.findLastVisibleItemPosition();
                if (lastVisible >= total - 6) {
                    if (isModuleDubbed()) { loadDubbed(dubbedCursor, false); return; }
                    currentPage++;
                    loadPage(currentPage);
                }
            }
        });

        loadInitial();
    }

    private void applySystemBarInsets() {
        View root = findViewById(R.id.layoutGeneroRoot);
        final int baseLeft = root.getPaddingLeft();
        final int baseTop = root.getPaddingTop();
        final int baseRight = root.getPaddingRight();
        final int baseBottom = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets safe = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(baseLeft + safe.left, baseTop + safe.top,
                    baseRight + safe.right, baseBottom + safe.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);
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

    private boolean isModuleDubbed() { return MODULE_DUBBED.equals(moduleType); }

    private boolean canLoadNextPage() {
        if (isModuleDubbed()) return dubbedHasMore && !dubbedRetryRequired;
        if (isModulePopular() && popularRetryRequired) return false;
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
        if (isModuleDubbed()) { loadDubbed("", false); return; }
        if (isModulePopular()) {
            loadPopularInitial(false);
            return;
        }
        setInitialLoading(true);
        executor.execute(() -> {
            try {
                if (isModuleRecommendations()) {
                    List<AnimeItem> items = recommendationManager != null
                            ? recommendationManager.getPersonalizedRecommendations(90)
                            : new ArrayList<>();
                    totalPages = 1;
                    postIfAlive(() -> {
                        setInitialLoading(false);
                        int inserted = appendUnique(items);
                        if (inserted == 0) {
                            Toast.makeText(this, "Aun no hay recomendaciones suficientes", Toast.LENGTH_SHORT).show();
                        }
                    });
                    return;
                }

                int pages = categorySlug != null ? AnimeAV1Scraper.getCategoryTotalPages(categorySlug)
                        : AnimeAV1Scraper.getTotalPages(generoSlug);
                List<AnimeItem> items = fetchCatalogPage(1);
                for (AnimeItem item : items) item.setFuente("animeav1");

                postIfAlive(() -> {
                    setInitialLoading(false);
                    totalPages = pages;
                    int inserted = appendUnique(items);
                    if (inserted == 0) {
                        Toast.makeText(this, "No se encontraron animes", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                postIfAlive(() -> {
                    setInitialLoading(false);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void loadDubbed(String after, boolean force) {
        if (isLoading || isFinishing() || isDestroyed()) return;
        isLoading = true;
        failedDubbedCursor = after;
        dubbedRetryRequired = false;
        setInitialLoading(animeList.isEmpty());
        if (!after.isEmpty()) progressPaging.setVisibility(View.VISIBLE);
        popularStatus.setVisibility(View.GONE);
        executor.execute(() -> {
            try {
                DubbedCatalogRepository.Page cached = dubbedRepository.cachedPage(after);
                if (cached != null) postIfAlive(() -> {
                    applyDubbedPage(cached, after.isEmpty());
                    setInitialLoading(false);
                });
                DubbedCatalogRepository.Page page = dubbedRepository.loadPage(after, force);
                postIfAlive(() -> {
                    isLoading = false;
                    progressPaging.setVisibility(View.GONE);
                    setInitialLoading(false);
                    applyDubbedPage(page, after.isEmpty());
                    if (page.stale) {
                        dubbedRetryRequired = true;
                        showDubbedAction("No se pudo actualizar. Se conserva el contenido guardado.\nToca para reintentar más tarde.", after, true);
                    } else if (page.hasMore) {
                        // Also works when a legacy page contains only aliases or lacks usable detail links.
                        showDubbedAction("Ver más doblajes", dubbedCursor, false);
                    } else {
                        popularStatus.setText(animeList.isEmpty() ? "Aún no hay doblajes disponibles en el catálogo." : "");
                        popularStatus.setVisibility(animeList.isEmpty() ? View.VISIBLE : View.GONE);
                        popularStatus.setOnClickListener(null);
                    }
                });
            } catch (Exception failure) {
                Log.w("GeneroAnime", "No se pudo consultar Doblajes", failure);
                postIfAlive(() -> {
                    isLoading = false;
                    dubbedRetryRequired = true;
                    progressPaging.setVisibility(View.GONE);
                    setInitialLoading(false);
                    showDubbedAction("No se pudo cargar. Toca para reintentar más tarde.", failedDubbedCursor, true);
                });
            }
        });
    }

    private void applyDubbedPage(DubbedCatalogRepository.Page page, boolean replace) {
        if (replace) {
            int size = animeList.size(); animeList.clear(); seenUrls.clear();
            if (size > 0) adapter.notifyItemRangeRemoved(0, size);
        }
        appendUnique(page.items);
        dubbedCursor = page.nextCursor;
        dubbedHasMore = page.hasMore;
    }

    private void showDubbedAction(String text, String cursor, boolean force) {
        popularStatus.setText(text);
        popularStatus.setVisibility(View.VISIBLE);
        popularStatus.setOnClickListener(v -> loadDubbed(cursor, force));
    }

    private void loadPage(int page) {
        if (isModulePopular()) {
            loadPopularNextPage(page, false);
            return;
        }
        if (isLoading) return;
        isLoading = true;
        progressPaging.setVisibility(View.VISIBLE);

        executor.execute(() -> {
            try {
                List<AnimeItem> items = fetchCatalogPage(page);
                for (AnimeItem item : items) item.setFuente("animeav1");

                postIfAlive(() -> {
                    progressPaging.setVisibility(View.GONE);
                    isLoading = false;
                    appendUnique(items);
                });
            } catch (Exception e) {
                postIfAlive(() -> {
                    progressPaging.setVisibility(View.GONE);
                    isLoading = false;
                    currentPage = Math.max(1, currentPage - 1);
                });
            }
        });
    }

    private List<AnimeItem> fetchCatalogPage(int page) throws java.io.IOException {
        return categorySlug != null ? AnimeAV1Scraper.fetchByCategory(categorySlug, page, 30)
                : AnimeAV1Scraper.fetchByGenre(generoSlug, page, 30);
    }

    private void setupPopularStatus() {
        popularStatus = new TextView(this);
        popularStatus.setTextColor(0xFFFFB74D);
        popularStatus.setTextSize(13);
        int padding = (int) (16 * getResources().getDisplayMetrics().density + 0.5f);
        popularStatus.setPadding(padding, padding / 2, padding, padding / 2);
        popularStatus.setVisibility(View.GONE);
        LinearLayout parent = (LinearLayout) rvAnimes.getParent();
        parent.addView(popularStatus, parent.indexOfChild(rvAnimes),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void showPopularStatus(String message, boolean retry) {
        if (popularStatus == null) return;
        String text = retry ? message + "\nToca aqui para reintentar." : "";
        popularStatus.setText(text);
        popularStatus.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        popularStatus.setOnClickListener(retry ? v -> {
            if (isLoading) return;
            if (failedPopularPage > 1) loadPopularNextPage(failedPopularPage, true);
            else loadPopularInitial(true);
        } : null);
    }

    private void loadPopularInitial(boolean forceRefresh) {
        if (isLoading || isFinishing() || isDestroyed()) return;
        isLoading = true;
        failedPopularPage = 1;
        popularRetryRequired = false;
        HomeDiscoveryRepository.CachedPage cached =
                discoveryRepository.cachedPopularPage(1, HomeDiscoveryRepository.Provider.AUTO);
        if (cached != null && !cached.page.items.isEmpty()) applyPopularPage(cached.page, 1, true);
        setInitialLoading(animeList.isEmpty());
        showPopularStatus("", false);
        executor.execute(() -> {
            try {
                HomeDiscoveryRepository.Page page = discoveryRepository.loadPopularPage(
                        1, HomeDiscoveryRepository.Provider.AUTO, forceRefresh);
                postIfAlive(() -> {
                    isLoading = false;
                    setInitialLoading(false);
                    applyPopularPage(page, 1, true);
                    showPopularStatus("", false);
                });
            } catch (Exception error) {
                Log.e("GeneroAnime", "Error loading popular first page", error);
                postIfAlive(() -> {
                    isLoading = false;
                    setInitialLoading(false);
                    popularRetryRequired = true;
                    showPopularStatus(animeList.isEmpty() ? "No se pudo cargar el ranking."
                            : "No se pudo actualizar. Se conserva el contenido guardado.", true);
                });
            }
        });
    }

    private void loadPopularNextPage(int pageNumber, boolean forceRefresh) {
        if (isLoading || isFinishing() || isDestroyed()) return;
        if (popularProvider == HomeDiscoveryRepository.Provider.AUTO) {
            loadPopularInitial(true);
            return;
        }
        isLoading = true;
        progressPaging.setVisibility(View.VISIBLE);
        popularRetryRequired = false;
        HomeDiscoveryRepository.Provider provider = popularProvider;
        showPopularStatus("", false);
        executor.execute(() -> {
            try {
                HomeDiscoveryRepository.Page page = discoveryRepository.loadPopularPage(pageNumber, provider, forceRefresh);
                postIfAlive(() -> {
                    progressPaging.setVisibility(View.GONE);
                    isLoading = false;
                    applyPopularPage(page, pageNumber, false);
                    showPopularStatus("", false);
                });
            } catch (Exception error) {
                Log.e("GeneroAnime", "Error loading popular page " + pageNumber, error);
                postIfAlive(() -> {
                    progressPaging.setVisibility(View.GONE);
                    isLoading = false;
                    currentPage = Math.max(1, pageNumber - 1);
                    failedPopularPage = pageNumber;
                    popularRetryRequired = true;
                    showPopularStatus("No se pudo cargar la siguiente pagina. Se conserva la lista.", true);
                });
            }
        });
    }

    private void applyPopularPage(HomeDiscoveryRepository.Page page, int pageNumber, boolean replace) {
        if (replace) {
            int previousSize = animeList.size();
            animeList.clear();
            seenUrls.clear();
            if (previousSize > 0) adapter.notifyItemRangeRemoved(0, previousSize);
        }
        appendUnique(page.items);
        popularRetryRequired = false;
        popularProvider = page.provider;
        currentPage = pageNumber;
        totalPages = page.hasMore ? POPULAR_MAX_PAGES : pageNumber;
    }

    private void postIfAlive(Runnable action) {
        mainHandler.post(() -> {
            if (!isFinishing() && !isDestroyed()) action.run();
        });
    }

    private int appendUnique(List<AnimeItem> items) {
        if (items == null || items.isEmpty()) return 0;

        int inserted = 0;
        int start = animeList.size();

        for (AnimeItem item : items) {
            if (item == null || item.getDetailUrl() == null || item.getDetailUrl().trim().isEmpty()) continue;
            String key = isModuleDubbed() ? CanonicalAnimeUtil.getCanonicalAnimeId(item.getTitulo(), item.getDetailUrl())
                    : item.getDetailUrl().trim().toLowerCase();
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
        mainHandler.removeCallbacksAndMessages(null);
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
