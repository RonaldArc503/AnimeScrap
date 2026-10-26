package com.example.anime.manga.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewpager2.widget.ViewPager2;

import com.example.anime.R;
import com.example.anime.manga.adapters.ContinueReadingAdapter;
import com.example.anime.manga.adapters.MangaBannerAdapter;
import com.example.anime.manga.adapters.MangaCardAdapter;
import com.example.anime.manga.managers.MangaFavoritesManager;
import com.example.anime.manga.managers.MangaProgressManager;
import com.example.anime.manga.models.MangaFavorite;
import com.example.anime.manga.models.MangaItem;
import com.example.anime.manga.models.MangaProgress;
import com.example.anime.manga.network.MangaDexRepository;
import com.facebook.shimmer.ShimmerFrameLayout;

import java.util.ArrayList;
import java.util.List;

public class MangaFragment extends Fragment implements
        MangaCardAdapter.OnMangaClickListener,
        MangaBannerAdapter.OnBannerClickListener,
        ContinueReadingAdapter.OnContinueClickListener {

    private final MangaLoadSession loads = new MangaLoadSession();
    private com.bumptech.glide.RequestManager mangaImages;
    private final java.util.Map<ShimmerFrameLayout, Boolean> sectionLoading = new java.util.LinkedHashMap<>();
    private boolean refreshInProgress;
    private boolean currentView(int token) { return loads.current(token) && isAdded() && getView() != null; }
    private SwipeRefreshLayout swipeRefresh;
    private ProgressBar pbLoading;
    private ImageButton btnSearch;

    // Continuar leyendo
    private LinearLayout layoutContinueReading;
    private RecyclerView rvContinueReading;
    private ContinueReadingAdapter continueAdapter;
    private MangaProgressManager progressManager;

    // Favoritos
    private LinearLayout layoutMangaFavorites;
    private RecyclerView rvMangaFavorites;
    private MangaCardAdapter favoritesAdapter;
    private MangaFavoritesManager favoritesManager;

    // Banner destacado
    private ViewPager2 vpBanner;
    private ShimmerFrameLayout shimmerBanner;
    private MangaBannerAdapter bannerAdapter;

    // Carruseles y sus Shimmers independientes
    private RecyclerView rvPopular;
    private RecyclerView rvOngoing;
    private RecyclerView rvTopRated;
    private RecyclerView rvRecent;

    private ShimmerFrameLayout shimmerPopular;
    private ShimmerFrameLayout shimmerOngoing;
    private ShimmerFrameLayout shimmerTopRated;
    private ShimmerFrameLayout shimmerRecent;

    private MangaCardAdapter popularAdapter;
    private MangaCardAdapter ongoingAdapter;
    private MangaCardAdapter topRatedAdapter;
    private MangaCardAdapter recentAdapter;

    private MangaDexRepository repository;
    private com.example.anime.manga.network.LectorTmoRepository lectorTmoRepository;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_manga, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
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

        repository = MangaDexRepository.getInstance();
        lectorTmoRepository = com.example.anime.manga.network.LectorTmoRepository.getInstance();
        progressManager = MangaProgressManager.getInstance(requireContext());
        favoritesManager = MangaFavoritesManager.getInstance(requireContext());

        swipeRefresh = view.findViewById(R.id.swipeRefreshManga);
        pbLoading = view.findViewById(R.id.pbMangaLoading);
        btnSearch = view.findViewById(R.id.btnOpenMangaSearch);
        layoutContinueReading = view.findViewById(R.id.layoutContinueReading);
        rvContinueReading = view.findViewById(R.id.rvContinueReading);
        layoutMangaFavorites = view.findViewById(R.id.layoutMangaFavorites);
        rvMangaFavorites = view.findViewById(R.id.rvMangaFavorites);
        vpBanner = view.findViewById(R.id.vpMangaBanner);
        com.example.anime.ui.scroll.ScrollPhysics.configurePagerTouch(vpBanner);
        shimmerBanner = view.findViewById(R.id.shimmerMangaBanner);

        rvPopular = view.findViewById(R.id.rvPopularManga);
        rvOngoing = view.findViewById(R.id.rvOngoingManga);
        rvTopRated = view.findViewById(R.id.rvTopRatedManga);
        rvRecent = view.findViewById(R.id.rvRecentManga);

        shimmerPopular = view.findViewById(R.id.shimmerPopularManga);
        shimmerOngoing = view.findViewById(R.id.shimmerOngoingManga);
        shimmerTopRated = view.findViewById(R.id.shimmerTopRatedManga);
        shimmerRecent = view.findViewById(R.id.shimmerRecentManga);

        // Configuración de layouts horizontales
        setupHorizontalRecycler(rvContinueReading);
        setupHorizontalRecycler(rvMangaFavorites);
        setupHorizontalRecycler(rvPopular);
        setupHorizontalRecycler(rvOngoing);
        setupHorizontalRecycler(rvTopRated);
        setupHorizontalRecycler(rvRecent);

        // Adapters
        continueAdapter = new ContinueReadingAdapter(this, mangaImages);
        rvContinueReading.setAdapter(continueAdapter);

        favoritesAdapter = new MangaCardAdapter(this, mangaImages);
        rvMangaFavorites.setAdapter(favoritesAdapter);

        bannerAdapter = new MangaBannerAdapter(this, mangaImages);
        vpBanner.setAdapter(bannerAdapter);

        popularAdapter = new MangaCardAdapter(this, mangaImages);
        rvPopular.setAdapter(popularAdapter);

        ongoingAdapter = new MangaCardAdapter(this, mangaImages);
        rvOngoing.setAdapter(ongoingAdapter);

        topRatedAdapter = new MangaCardAdapter(this, mangaImages);
        rvTopRated.setAdapter(topRatedAdapter);

        recentAdapter = new MangaCardAdapter(this, mangaImages);
        rvRecent.setAdapter(recentAdapter);

        // Botón buscar
        btnSearch.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), MangaSearchActivity.class);
            startActivity(intent);
        });

        swipeRefresh.setOnRefreshListener(this::loadAllCarousels);

        loadAllCarousels();
    }

    @Override public void onResume() { super.onResume(); updatePresentationVisibility(); }
    @Override public void onPause() { suspendPresentation(); super.onPause(); }
    @Override public void onHiddenChanged(boolean hidden) { super.onHiddenChanged(hidden); updatePresentationVisibility(); }
    private void suspendPresentation() {
        loads.visible(false);
        if (mangaImages != null) mangaImages.pauseRequests();
        for (ShimmerFrameLayout shimmer : sectionLoading.keySet()) shimmer.stopShimmer();
        if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
    }
    private void updatePresentationVisibility() {
        if (!isAdded() || getView() == null || !isResumed() || isHidden()) { suspendPresentation(); return; }
        boolean entering = !loads.isVisible();
        if (mangaImages != null) mangaImages.resumeRequests();
        loads.visible(true);
        for (java.util.Map.Entry<ShimmerFrameLayout,Boolean> entry : sectionLoading.entrySet()) {
            if (entry.getValue()) entry.getKey().startShimmer(); else entry.getKey().stopShimmer();
        }
        if (swipeRefresh != null) swipeRefresh.setRefreshing(refreshInProgress);
        if (entering) {
            updateContinueReading(); updateFavorites();
            if (progressManager != null) progressManager.syncFromFirestore(this::updateContinueReading);
            if (favoritesManager != null) favoritesManager.syncFromFirestore(this::updateFavorites);
        }
    }

    private void setupHorizontalRecycler(RecyclerView rv) {
        rv.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        rv.setHasFixedSize(false);
        rv.setItemAnimator(null);
    }

    private void setCarouselSectionLoading(ShimmerFrameLayout shimmer, View contentView, boolean loading) {
        if (shimmer != null) {
            sectionLoading.put(shimmer, loading);
            if (loading) {
                shimmer.setVisibility(View.VISIBLE);
                if (loads.isVisible()) shimmer.startShimmer(); else shimmer.stopShimmer();
            } else {
                shimmer.stopShimmer();
                shimmer.setVisibility(View.GONE);
            }
        }
        if (contentView != null) {
            contentView.setVisibility(loading ? View.GONE : View.VISIBLE);
        }
    }

    private void updateContinueReading() {
        if (progressManager == null || !loads.isVisible()) return;
        List<MangaProgress> list = progressManager.getAllProgress();
        if (list != null && !list.isEmpty()) {
            layoutContinueReading.setVisibility(View.VISIBLE);
            continueAdapter.setItems(list);
        } else {
            layoutContinueReading.setVisibility(View.GONE);
        }
    }

    private void updateFavorites() {
        if (favoritesManager == null || !loads.isVisible()) return;
        List<MangaFavorite> favs = favoritesManager.getAllFavorites();
        if (favs != null && !favs.isEmpty()) {
            List<MangaItem> items = new ArrayList<>();
            for (MangaFavorite f : favs) {
                items.add(f.toMangaItem());
            }
            layoutMangaFavorites.setVisibility(View.VISIBLE);
            favoritesAdapter.setItems(items);
        } else {
            layoutMangaFavorites.setVisibility(View.GONE);
        }
    }

    private void loadAllCarousels() {
        final int generation = loads.begin();
        refreshInProgress = swipeRefresh != null && swipeRefresh.isRefreshing();
        if (pbLoading != null) {
            pbLoading.setVisibility(View.GONE);
        }

        // Mostrar Skeleton Loading individualmente si la sección aún no tiene datos cargados
        if (bannerAdapter == null || bannerAdapter.getItemCount() == 0) {
            setCarouselSectionLoading(shimmerBanner, vpBanner, true);
        }
        if (popularAdapter == null || popularAdapter.getItemCount() == 0) {
            setCarouselSectionLoading(shimmerPopular, rvPopular, true);
        }
        if (ongoingAdapter == null || ongoingAdapter.getItemCount() == 0) {
            setCarouselSectionLoading(shimmerOngoing, rvOngoing, true);
        }
        if (topRatedAdapter == null || topRatedAdapter.getItemCount() == 0) {
            setCarouselSectionLoading(shimmerTopRated, rvTopRated, true);
        }
        if (recentAdapter == null || recentAdapter.getItemCount() == 0) {
            setCarouselSectionLoading(shimmerRecent, rvRecent, true);
        }

        updateContinueReading();
        updateFavorites();


        // 1. Populares (LectorTmo como fuente primaria + Banner destacado)
        lectorTmoRepository.getPopularManga(new com.example.anime.manga.network.LectorTmoRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> result) {
                if (!currentView(generation)) return;
                loads.publish(generation, "popular", () -> {
                if (!isAdded()) return;
                if (result != null && !result.isEmpty()) {
                    popularAdapter.setItems(result);
                    if (result.size() >= 3) {
                        bannerAdapter.setItems(result.subList(0, Math.min(5, result.size())));
                    }
                    setCarouselSectionLoading(shimmerBanner, vpBanner, false);
                    setCarouselSectionLoading(shimmerPopular, rvPopular, false);
                    finishLoading();
                } else {
                    fallbackPopularToMangaDex(generation);
                }

                });
            }

            @Override
            public void onError(Exception error) {
                if (!currentView(generation)) return;
                loads.publish(generation, "popular", () -> {
                fallbackPopularToMangaDex(generation);

                });
            }
        });

        // 2. En emisión (MangaDex)
        repository.getOngoingManga(15, 0, new MangaDexRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> result) {
                if (!currentView(generation)) return;
                loads.publish(generation, "ongoing", () -> {
                if (!isAdded()) return;
                ongoingAdapter.setItems(result);
                setCarouselSectionLoading(shimmerOngoing, rvOngoing, false);

                });
            }

            @Override
            public void onError(Exception error) {
                if (!currentView(generation)) return;
                loads.publish(generation, "ongoing", () -> {
                if (!isAdded()) return;
                setCarouselSectionLoading(shimmerOngoing, rvOngoing, false);

                });
            }
        });

        // 3. Mejor valorados (MangaDex)
        repository.getTopRatedManga(15, 0, new MangaDexRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> result) {
                if (!currentView(generation)) return;
                loads.publish(generation, "topRated", () -> {
                if (!isAdded()) return;
                topRatedAdapter.setItems(result);
                setCarouselSectionLoading(shimmerTopRated, rvTopRated, false);

                });
            }

            @Override
            public void onError(Exception error) {
                if (!currentView(generation)) return;
                loads.publish(generation, "topRated", () -> {
                if (!isAdded()) return;
                setCarouselSectionLoading(shimmerTopRated, rvTopRated, false);

                });
            }
        });

        // 4. Recién añadidos / Capítulos recientes (LectorTmo)
        lectorTmoRepository.getRecentManga(new com.example.anime.manga.network.LectorTmoRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> result) {
                if (!currentView(generation)) return;
                loads.publish(generation, "recent", () -> {
                if (!isAdded()) return;
                if (result != null && !result.isEmpty()) {
                    recentAdapter.setItems(result);
                    setCarouselSectionLoading(shimmerRecent, rvRecent, false);
                } else {
                    fallbackRecentToMangaDex(generation);
                }

                });
            }

            @Override
            public void onError(Exception error) {
                if (!currentView(generation)) return;
                loads.publish(generation, "recent", () -> {
                fallbackRecentToMangaDex(generation);

                });
            }
        });
    }

    private void fallbackPopularToMangaDex(int generation) {
        if (!currentView(generation)) return;
        repository.getPopularManga(15, 0, new MangaDexRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> result) {
                if (!currentView(generation)) return;
                loads.publish(generation, "popular", () -> {
                if (!isAdded()) return;
                popularAdapter.setItems(result);
                if (result != null && result.size() >= 3) {
                    bannerAdapter.setItems(result.subList(0, Math.min(5, result.size())));
                }
                setCarouselSectionLoading(shimmerBanner, vpBanner, false);
                setCarouselSectionLoading(shimmerPopular, rvPopular, false);
                finishLoading();

                });
            }

            @Override
            public void onError(Exception error) {
                if (!currentView(generation)) return;
                loads.publish(generation, "popular", () -> {
                if (!isAdded()) return;
                setCarouselSectionLoading(shimmerBanner, vpBanner, false);
                setCarouselSectionLoading(shimmerPopular, rvPopular, false);
                finishLoading();

                });
            }
        });
    }

    private void fallbackRecentToMangaDex(int generation) {
        if (!currentView(generation)) return;
        repository.getRecentManga(15, 0, new MangaDexRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> result) {
                if (!currentView(generation)) return;
                loads.publish(generation, "recent", () -> {
                if (!isAdded()) return;
                recentAdapter.setItems(result);
                setCarouselSectionLoading(shimmerRecent, rvRecent, false);

                });
            }

            @Override
            public void onError(Exception error) {
                if (!currentView(generation)) return;
                loads.publish(generation, "recent", () -> {
                if (!isAdded()) return;
                setCarouselSectionLoading(shimmerRecent, rvRecent, false);

                });
            }
        });
    }

    private void finishLoading() {
        refreshInProgress = false;
        if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
        if (pbLoading != null) pbLoading.setVisibility(View.GONE);
    }

    @Override public void onDestroyView() {
        loads.close(); suspendPresentation();
        for (RecyclerView recycler : new RecyclerView[]{rvContinueReading, rvMangaFavorites, rvPopular, rvOngoing, rvTopRated, rvRecent}) if (recycler != null) recycler.setAdapter(null);
        if (vpBanner != null) vpBanner.setAdapter(null);
        sectionLoading.clear(); mangaImages = null;
        rvContinueReading=null;rvMangaFavorites=null;rvPopular=null;rvOngoing=null;rvTopRated=null;rvRecent=null;vpBanner=null;
        continueAdapter=null;favoritesAdapter=null;bannerAdapter=null;popularAdapter=null;ongoingAdapter=null;topRatedAdapter=null;recentAdapter=null;
        layoutContinueReading=null;layoutMangaFavorites=null;swipeRefresh=null;pbLoading=null;btnSearch=null;
        shimmerBanner=null;shimmerPopular=null;shimmerOngoing=null;shimmerTopRated=null;shimmerRecent=null;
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
    public void onBannerClick(MangaItem item) {
        onMangaClick(item);
    }

    @Override
    public void onContinueClick(MangaProgress progress) {
        if (progress == null) return;
        Intent intent = new Intent(requireContext(), MangaReaderActivity.class);
        intent.putExtra("manga_id", progress.getMangaId());
        intent.putExtra("manga_title", progress.getMangaTitle());
        intent.putExtra("manga_cover", progress.getCoverUrl());
        intent.putExtra("chapter_id", progress.getChapterId());
        intent.putExtra("chapter_number", progress.getChapterNumber());
        intent.putExtra("initial_page", progress.getCurrentPage());
        intent.putExtra("initial_page_offset", progress.getVerticalPageOffset());
        startActivity(intent);
    }
}
