package com.example.anime.manga.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.example.anime.R;
import com.example.anime.manga.adapters.ContinueReadingAdapter;
import com.example.anime.manga.adapters.MangaCardAdapter;
import com.example.anime.manga.managers.MangaFavoritesManager;
import com.example.anime.manga.managers.MangaProgressManager;
import com.example.anime.manga.models.MangaFavorite;
import com.example.anime.manga.models.MangaItem;
import com.example.anime.manga.models.MangaProgress;
import com.example.anime.manga.network.MangaCatalogData;
import com.example.anime.manga.network.MangaCatalogRepository;
import com.facebook.shimmer.ShimmerFrameLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MangaFragment extends Fragment implements MangaCardAdapter.OnMangaClickListener,
        ContinueReadingAdapter.OnContinueClickListener {
    private final MangaLoadSession loads = new MangaLoadSession();
    private com.bumptech.glide.RequestManager mangaImages;
    private SwipeRefreshLayout swipeRefresh;
    private LinearLayout catalog, layoutContinueReading, layoutMangaFavorites;
    private RecyclerView rvContinueReading, rvMangaFavorites;
    private ContinueReadingAdapter continueAdapter;
    private MangaCardAdapter favoritesAdapter;
    private MangaProgressManager progressManager;
    private MangaFavoritesManager favoritesManager;
    private MangaCatalogRepository repository;
    private final Map<String, Section> sections = new LinkedHashMap<>();
    private TextView genreMessage;
    private int pendingLoads;
    private boolean refreshInProgress;
    private boolean currentView(int token) { return loads.current(token) && isAdded() && getView() != null; }
    private final class Section {
        String key, genre;
        View root;
        RecyclerView list;
        ShimmerFrameLayout shimmer;
        TextView message;
        MangaCardAdapter adapter;
        List<MangaItem> items = new ArrayList<>();
        boolean loading;
    }
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle saved) {
        return inflater.inflate(R.layout.fragment_manga, container, false);
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        super.onViewCreated(view, saved);
        loads.open();
        mangaImages = com.bumptech.glide.Glide.with(this);
        // ── Ajuste de margen superior seguro (Status Bar / Recorte de cámara) ──
        View layoutMangaHeader = view.findViewById(R.id.layoutMangaHeader);
        if (layoutMangaHeader != null) {
            final int basePaddingTop = layoutMangaHeader.getPaddingTop();
            final int basePaddingStart = layoutMangaHeader.getPaddingStart();
            final int basePaddingEnd = layoutMangaHeader.getPaddingEnd();
            final int basePaddingBottom = layoutMangaHeader.getPaddingBottom();

            ViewCompat.setOnApplyWindowInsetsListener(layoutMangaHeader, (v, windowInsets) -> {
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
            ViewCompat.requestApplyInsets(layoutMangaHeader);
        }

        repository = MangaCatalogRepository.getInstance(requireContext());
        progressManager = MangaProgressManager.getInstance(requireContext());
        favoritesManager = MangaFavoritesManager.getInstance(requireContext());
        swipeRefresh = view.findViewById(R.id.swipeRefreshManga);
        catalog = view.findViewById(R.id.mangaCatalogSections);
        layoutContinueReading = view.findViewById(R.id.layoutContinueReading);
        layoutMangaFavorites = view.findViewById(R.id.layoutMangaFavorites);
        rvContinueReading = view.findViewById(R.id.rvContinueReading);
        rvMangaFavorites = view.findViewById(R.id.rvMangaFavorites);
        setupHorizontalRecycler(rvContinueReading);
        setupHorizontalRecycler(rvMangaFavorites);
        continueAdapter = new ContinueReadingAdapter(this, mangaImages);
        favoritesAdapter = new MangaCardAdapter(this, mangaImages);
        rvContinueReading.setAdapter(continueAdapter);
        rvMangaFavorites.setAdapter(favoritesAdapter);
        view.findViewById(R.id.btnOpenMangaSearch).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), MangaSearchActivity.class)));
        addSection("popular", getString(R.string.manga_catalog_popular), null);
        addSection("ongoing", getString(R.string.manga_catalog_ongoing), null);
        addSection("rated", getString(R.string.manga_catalog_rated), null);
        genreMessage = new TextView(requireContext());
        genreMessage.setPadding(dp(16), dp(12), dp(16), dp(12));
        genreMessage.setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.text_secondary));
        genreMessage.setVisibility(View.GONE);
        catalog.addView(genreMessage);
        swipeRefresh.setOnRefreshListener(() -> loadCatalog(true));
        loadCatalog(false);
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void setupHorizontalRecycler(RecyclerView recycler) {
        recycler.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        recycler.setItemAnimator(null);
    }
    private Section addSection(String key, String title, String genre) {
        Section section = new Section();
        section.key = key; section.genre = genre;
        section.root = getLayoutInflater().inflate(R.layout.manga_catalog_section, catalog, false);
        ((TextView) section.root.findViewById(R.id.mangaSectionTitle)).setText(title);
        section.list = section.root.findViewById(R.id.mangaSectionItems);
        section.shimmer = section.root.findViewById(R.id.mangaSectionShimmer);
        section.message = section.root.findViewById(R.id.mangaSectionMessage);
        setupHorizontalRecycler(section.list);
        section.adapter = new MangaCardAdapter(this, mangaImages);
        section.list.setAdapter(section.adapter);
        sections.put(key, section); catalog.addView(section.root);
        return section;
    }
    private void loadCatalog(boolean force) {
        final int token = loads.begin();
        List<Section> existingGenres = new ArrayList<>();
        for (Section section : sections.values()) if (section.genre != null) existingGenres.add(section);
        pendingLoads = 3 + (existingGenres.isEmpty() ? 1 : existingGenres.size());
        refreshInProgress = force;
        if (swipeRefresh != null) swipeRefresh.setRefreshing(force);
        genreMessage.setVisibility(View.GONE);
        // Keep the five genre identities stable for this view, including across pull-to-refresh.
        for (Section section : sections.values()) {
            if (section.genre == null) loadSection(section, token, force);
        }
        if (!existingGenres.isEmpty()) {
            for (Section section : existingGenres) loadSection(section, token, force);
            updateContinueReading(); updateFavorites();
            return;
        }
        repository.genres(false, new MangaCatalogRepository.Callback<List<MangaCatalogData.Genre>>() {
            @Override public void onSuccess(List<MangaCatalogData.Genre> genres, boolean stale) {
                if (!currentView(token)) return;
                loads.publish(token, "genres", () -> {
                    List<Section> genreSections = new ArrayList<>();
                    for (Section section : sections.values()) if (section.genre != null) genreSections.add(section);
                    if (genreSections.isEmpty()) for (MangaCatalogData.Genre genre : genres) {
                        genreSections.add(addSection("genre_" + genre.id, genre.name, genre.id));
                    }
                    pendingLoads += genreSections.size();
                    for (Section section : genreSections) loadSection(section, token, force);
                    completeLoad();
                });
            }
            @Override public void onError(Exception error) {
                if (!currentView(token)) return;
                loads.publish(token, "genres", () -> {
                    genreMessage.setText(R.string.manga_catalog_genres_error);
                    genreMessage.setVisibility(View.VISIBLE);
                    genreMessage.setOnClickListener(v -> loadCatalog(true));
                    completeLoad();
                });
            }
        });
        updateContinueReading(); updateFavorites();
    }
    private void loadSection(Section section, int token, boolean force) {
        section.loading = true;
        section.message.setVisibility(View.GONE);
        if (section.items.isEmpty()) {
            section.shimmer.setVisibility(View.VISIBLE);
            if (loads.isVisible()) section.shimmer.startShimmer();
        }
        repository.list(section.key, section.genre, 0, force,
                new MangaCatalogRepository.Callback<List<MangaItem>>() {
            @Override public void onSuccess(List<MangaItem> data, boolean stale) {
                if (!currentView(token)) return;
                loads.publish(token, section.key, () -> {
                    boolean preserve = data.isEmpty() && !section.items.isEmpty();
                    if (!preserve) {
                        section.items = MangaCatalogData.unique(data);
                        section.adapter.setItems(section.items);
                    }
                    stopLoading(section);
                    if (preserve || stale) showRetry(section, R.string.manga_catalog_stale, token);
                    else if (section.items.isEmpty()) showRetry(section, R.string.manga_catalog_empty, token);
                    completeLoad();
                });
            }
            @Override public void onError(Exception error) {
                if (!currentView(token)) return;
                loads.publish(token, section.key, () -> {
                    stopLoading(section);
                    showRetry(section, R.string.manga_catalog_error, token);
                    completeLoad();
                });
            }
        });
    }
    private void stopLoading(Section section) {
        section.loading = false; section.shimmer.stopShimmer(); section.shimmer.setVisibility(View.GONE);
        section.list.setVisibility(section.items.isEmpty() ? View.GONE : View.VISIBLE);
    }
    private void showRetry(Section section, int message, int token) {
        section.message.setText(message); section.message.setVisibility(View.VISIBLE);
        section.message.setOnClickListener(v -> {
            if (!currentView(token) || section.loading) return;
            pendingLoads++; loadSection(section, token, true);
        });
    }
    private void completeLoad() {
        pendingLoads = Math.max(0, pendingLoads - 1);
        if (pendingLoads == 0) {
            refreshInProgress = false;
            if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
        }
    }
    @Override public void onResume() { super.onResume(); updatePresentationVisibility(); }
    @Override public void onPause() { suspendPresentation(); super.onPause(); }
    @Override public void onHiddenChanged(boolean hidden) { super.onHiddenChanged(hidden); updatePresentationVisibility(); }
    private void suspendPresentation() {
        loads.visible(false);
        if (mangaImages != null) mangaImages.pauseRequests();
        for (Section section : sections.values()) section.shimmer.stopShimmer();
        if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
    }
    private void updatePresentationVisibility() {
        if (!isAdded() || getView() == null || !isResumed() || isHidden()) { suspendPresentation(); return; }
        boolean entering = !loads.isVisible();
        if (mangaImages != null) mangaImages.resumeRequests();
        loads.visible(true);
        for (Section section : sections.values()) {
            if (section.loading && section.items.isEmpty()) section.shimmer.startShimmer();
        }
        if (swipeRefresh != null) swipeRefresh.setRefreshing(refreshInProgress);
        if (entering) {
            updateContinueReading(); updateFavorites();
            progressManager.syncFromFirestore(this::updateContinueReading);
            favoritesManager.syncFromFirestore(this::updateFavorites);
        }
    }
    private void updateContinueReading() {
        if (progressManager == null || !loads.isVisible()) return;
        List<MangaProgress> list = progressManager.getAllProgress();
        layoutContinueReading.setVisibility(list == null || list.isEmpty() ? View.GONE : View.VISIBLE);
        continueAdapter.setItems(list);
    }
    private void updateFavorites() {
        if (favoritesManager == null || !loads.isVisible()) return;
        List<MangaItem> items = new ArrayList<>();
        for (MangaFavorite favorite : favoritesManager.getAllFavorites()) items.add(favorite.toMangaItem());
        layoutMangaFavorites.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        favoritesAdapter.setItems(items);
    }
    @Override public void onDestroyView() {
        loads.close(); suspendPresentation();
        for (Section section : sections.values()) section.list.setAdapter(null);
        sections.clear(); rvContinueReading.setAdapter(null); rvMangaFavorites.setAdapter(null);
        mangaImages = null; catalog = null; swipeRefresh = null; genreMessage = null;
        rvContinueReading = null; rvMangaFavorites = null; continueAdapter = null; favoritesAdapter = null;
        layoutContinueReading = null; layoutMangaFavorites = null;
        super.onDestroyView();
    }
    @Override
    public void onMangaClick(MangaItem item) {
        if (item == null || item.getId() == null) return;
        Intent intent = new Intent(requireContext(), MangaDetailActivity.class);
        intent.putExtra("manga_id", item.getId());
        intent.putExtra("manga_title", item.getTitle());
        intent.putExtra("manga_cover", item.getCoverUrl());
        startActivity(intent);
    }

    @Override
    public void onContinueClick(MangaProgress progress) {
        if (progress == null) return;
        Intent intent = new Intent(requireContext(), MangaDetailActivity.class);
        intent.putExtra("manga_id", progress.getMangaId());
        intent.putExtra("manga_title", progress.getMangaTitle());
        intent.putExtra("manga_cover", progress.getCoverUrl());
        intent.putExtra("resume_reading", true);
        startActivity(intent);
    }
}
