package com.example.anime.home;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.drawable.GradientDrawable;
import android.widget.LinearLayout;

import androidx.viewpager2.widget.CompositePageTransformer;
import androidx.viewpager2.widget.MarginPageTransformer;
import androidx.viewpager2.widget.ViewPager2;

import com.example.anime.adapters.CarouselBannerAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.PosterRecovery;
import com.facebook.shimmer.ShimmerFrameLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.IdentityHashMap;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/** Comportamiento visual del carrusel, ligado a una sola instancia de la vista de Inicio. */
public final class HomeCarouselController {
    private static final String TAG = "HomeCarousel";
    private final HomeCarouselRepository repository;
    private final Executor executor;
    private final HomeDataLoader<HomeCarouselRepository.CachedResult, List<AnimeItem>> loader;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<AnimeItem> carouselItems = new ArrayList<>();
    private List<HomeItemSnapshot> presented = new ArrayList<>();
    private final Map<AnimeItem, CarouselPosterState> posterStates = new IdentityHashMap<>();
    private final RequestState requests = new RequestState();
    private final AutoScroll autoScroll;
    private ViewPager2 vpCarousel;
    private LinearLayout dotsIndicator;
    private ShimmerFrameLayout shimmerCarouselHero;
    private CarouselBannerAdapter carouselAdapter;
    private ViewPager2.OnPageChangeCallback pageChangeCallback;
    private boolean resumed;
    private boolean inViewport;
    private final Runnable retryArtwork = () -> {
        if (!requests.isOpen() || !resumed) return;
        if (carouselItems.isEmpty() || HomeCarouselRepository.needsArtworkUpgrade(carouselItems)) load(false);
        scheduleArtworkRetry();
    };

    public HomeCarouselController(ViewPager2 pager, LinearLayout dots, ShimmerFrameLayout shimmer,
            HomeCarouselRepository repository, Executor executor,
            CarouselBannerAdapter.OnBannerClickListener onClick) {
        this.vpCarousel = pager;
        com.example.anime.ui.scroll.ScrollPhysics.configurePagerTouch(pager);
        this.dotsIndicator = dots;
        this.shimmerCarouselHero = shimmer;
        this.repository = repository;
        this.executor = executor;
        this.loader = new HomeDataLoader<>(HomeIo.cache(), executor, mainHandler::post);
        this.carouselAdapter = new CarouselBannerAdapter(pager.getContext(), carouselItems, onClick);
        this.carouselAdapter.setArtworkListener(new CarouselBannerAdapter.ArtworkListener() {
            @Override public void onFailed(AnimeItem item, String url) { recoverPoster(item, url); }
            @Override public void onReady(AnimeItem item, String url) {
                if (!requests.isOpen() || !carouselItems.contains(item) || !url.equals(item.getImagenUrl())) return;
                CarouselPosterState state = posterStates.get(item);
                if (state != null && state.confirm(url)) {
                    List<AnimeItem> snapshot = HomeCarouselRepository.copyItems(carouselItems);
                    HomeIo.cache().execute(() -> {
                        if (requests.isOpen()) repository.saveFresh(snapshot);
                    });
                }
            }
        });
        pager.setAdapter(carouselAdapter);
        autoScroll = new AutoScroll(new AutoScroll.Scheduler() {
            @Override public void postDelayed(Runnable task, long delayMs) {
                mainHandler.postDelayed(task, delayMs);
            }
            @Override public void remove(Runnable task) {
                mainHandler.removeCallbacks(task);
            }
        }, () -> requests.isOpen() && resumed && inViewport && vpCarousel != null && !carouselItems.isEmpty(),
                () -> vpCarousel.setCurrentItem(vpCarousel.getCurrentItem() + 1, true));
        setupCarouselInteractions();
    }

    public void load(boolean forceRefresh) {
        if (!requests.isOpen()) return;
        loader.load(forceRefresh, new HomeDataLoader.Source<HomeCarouselRepository.CachedResult, List<AnimeItem>>() {
            @Override public HomeCarouselRepository.CachedResult readCache() { return repository.readCache(false); }
            @Override public boolean shouldRefresh(HomeCarouselRepository.CachedResult cached) { return cached.shouldRefresh; }
            @Override public List<AnimeItem> fetch(boolean force) { return repository.fetchFresh(); }
            @Override public void save(List<AnimeItem> value) { repository.saveFresh(value); }
        }, new HomeDataLoader.View<HomeCarouselRepository.CachedResult, List<AnimeItem>>() {
            @Override public void cached(HomeCarouselRepository.CachedResult cached) {
                if (!cached.items.isEmpty()) renderItems(cached.items, !carouselItems.isEmpty());
                else setCarouselLoading(true);
            }
            @Override public void fresh(List<AnimeItem> featured) {
                if (!featured.isEmpty()) renderItems(featured, true);
                else setCarouselLoading(false);
            }
            @Override public void failed(Exception error) {
                Log.e(TAG, "Error cargando carrusel", error);
                setCarouselLoading(false);
            }
        });
    }

    private void renderItems(List<AnimeItem> incoming, boolean preservePosition) {
        if (!requests.isOpen() || vpCarousel == null || incoming.isEmpty()) return;
        List<HomeItemSnapshot> next = HomeItemSnapshot.capture(incoming);
        if (presented.equals(next)) { setCarouselLoading(false); return; }
        int currentReal = preservePosition && !carouselItems.isEmpty()
                ? vpCarousel.getCurrentItem() % carouselItems.size() : 0;
        if (preservePosition && !carouselItems.isEmpty()) {
            String identity = HomeItemSnapshot.capture(carouselItems).get(currentReal).identity;
            for (int i = 0; i < next.size(); i++) {
                if (identity.equals(next.get(i).identity)) { currentReal = i; break; }
            }
        }
        // El adapter y su lista se modifican juntos, siempre en el hilo principal.
        carouselItems.clear();
        posterStates.clear();
        carouselItems.addAll(incoming);
        presented = next;
        carouselAdapter.notifyDataSetChanged();
        setCarouselLoading(false);
        vpCarousel.setCurrentItem(centeredPosition(incoming.size(), currentReal), false);
        setupDots(incoming.size(), currentReal % incoming.size());
        startCarouselAutoScroll();
    }

    private void recoverPoster(AnimeItem item, String failedUrl) {
        if (!requests.isOpen() || !carouselItems.contains(item)
                || !failedUrl.equals(item.getImagenUrl() == null ? "" : item.getImagenUrl())) return;
        CarouselPosterState state = posterStates.get(item);
        if (state == null) {
            state = new CarouselPosterState();
            state.offer(item.getImagenUrl());
            state.offer(item.getAnimePosterUrl());
            posterStates.put(item, state);
        }
        state.reject(failedUrl);
        String next = state.next(System.currentTimeMillis());
        if (!next.isEmpty()) { showRecoveredPoster(item, next); return; }
        if (!state.beginRecovery()) return;
        if (item.getKitsuAnimeId().isEmpty()) {
            item.setKitsuAnimeId(com.example.anime.utils.ArtworkUrls.kitsuAnimeId(failedUrl));
        }
        final CarouselPosterState recovery = state;
        try {
            executor.execute(() -> {
                List<String> alternatives = PosterRecovery.candidates(item, failedUrl);
                mainHandler.post(() -> {
                    if (!requests.isOpen() || posterStates.get(item) != recovery || !carouselItems.contains(item)) return;
                    for (String url : alternatives) recovery.offer(url);
                    String poster = recovery.next(System.currentTimeMillis());
                    if (!poster.isEmpty()) showRecoveredPoster(item, poster);
                });
            });
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "No se pudo renovar el poster del carrusel", unavailable);
        }
    }

    private void showRecoveredPoster(AnimeItem item, String url) {
        item.setImagenUrl(url);
        item.setAnimePosterUrl(url);
        presented = HomeItemSnapshot.capture(carouselItems);
        if (vpCarousel == null || carouselItems.isEmpty()) return;
        int index = carouselItems.indexOf(item);
        int current = vpCarousel.getCurrentItem();
        int radius = Math.max(1, vpCarousel.getOffscreenPageLimit());
        for (int position = Math.max(0, current - radius); position <= current + radius; position++) {
            if (position % carouselItems.size() == index) {
                carouselAdapter.notifyItemChanged(position, CarouselBannerAdapter.ARTWORK_PAYLOAD);
            }
        }
    }

    public void resume() {
        if (!requests.isOpen()) return;
        resumed = true;
        startCarouselAutoScroll();
        load(false);
        scheduleArtworkRetry();
    }

    public void pause() {
        resumed = false;
        autoScroll.stop();
        mainHandler.removeCallbacks(retryArtwork);
        if (shimmerCarouselHero != null) shimmerCarouselHero.stopShimmer();
    }

    public void setInViewport(boolean visible) {
        inViewport = visible;
        if (resumed && inViewport) {
            startCarouselAutoScroll();
            if (shimmerCarouselHero != null && shimmerCarouselHero.getVisibility() == View.VISIBLE) shimmerCarouselHero.startShimmer();
        } else {
            autoScroll.stop();
            if (shimmerCarouselHero != null) shimmerCarouselHero.stopShimmer();
        }
    }

    private void scheduleArtworkRetry() {
        mainHandler.removeCallbacks(retryArtwork);
        if (requests.isOpen() && resumed) mainHandler.postDelayed(retryArtwork, HomeCarouselRepository.FALLBACK_RETRY_MS);
    }

    public void destroyView() {
        loader.close();
        requests.close();
        if (carouselAdapter != null) carouselAdapter.setArtworkListener(null);
        pause();
        mainHandler.removeCallbacksAndMessages(null);
        if (shimmerCarouselHero != null) shimmerCarouselHero.stopShimmer();
        if (vpCarousel != null) {
            if (pageChangeCallback != null) vpCarousel.unregisterOnPageChangeCallback(pageChangeCallback);
            View internal = vpCarousel.getChildAt(0);
            if (internal != null) internal.setOnTouchListener(null);
            vpCarousel.setPageTransformer(null);
            vpCarousel.setAdapter(null);
        }
        carouselItems.clear();
        posterStates.clear();
        pageChangeCallback = null;
        carouselAdapter = null;
        vpCarousel = null;
        dotsIndicator = null;
        shimmerCarouselHero = null;
    }

    static int centeredPosition(int count, int realIndex) {
        int center = Integer.MAX_VALUE / 2;
        return center - center % count + realIndex % count;
    }

    private void setCarouselLoading(boolean loading) {
        if (shimmerCarouselHero != null) {
            if (loading) {
                shimmerCarouselHero.setVisibility(View.VISIBLE);
                if (resumed && inViewport) shimmerCarouselHero.startShimmer();
                else shimmerCarouselHero.stopShimmer();
            } else {
                shimmerCarouselHero.stopShimmer();
                shimmerCarouselHero.setVisibility(View.GONE);
            }
        }
        if (vpCarousel != null) {
            vpCarousel.setVisibility(loading ? View.INVISIBLE : View.VISIBLE);
        }
    }

    private void setupCarouselInteractions() {
        if (vpCarousel == null) return;

        // 1. Pausa táctil al mantener el dedo presionado
        View rvInternal = vpCarousel.getChildAt(0);
        if (rvInternal != null) {
            rvInternal.setOnTouchListener((v, event) -> {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        stopCarouselAutoScroll();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        startCarouselAutoScroll();
                        break;
                }
                return false;
            });
        }

        // 2. Control de estado de arrastre y sincronización de dots fijos
        pageChangeCallback = new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrollStateChanged(int state) {
                if (state == ViewPager2.SCROLL_STATE_DRAGGING) {
                    stopCarouselAutoScroll();
                } else if (state == ViewPager2.SCROLL_STATE_IDLE) {
                    startCarouselAutoScroll();
                }
            }

            @Override
            public void onPageSelected(int position) {
                if (carouselItems != null && !carouselItems.isEmpty()) {
                    int realIndex = position % carouselItems.size();
                    updateDots(realIndex);
                }
            }
        };
        vpCarousel.registerOnPageChangeCallback(pageChangeCallback);

        // 3. Transición suave y cinematográfica (PageTransformer)
        CompositePageTransformer transformer = new CompositePageTransformer();
        float density = vpCarousel.getResources().getDisplayMetrics().density;
        transformer.addTransformer(new MarginPageTransformer((int) (8 * density)));
        transformer.addTransformer((page, position) -> {
            float factor = 1 - Math.abs(position);
            page.setScaleY(0.95f + factor * 0.05f);
            page.setAlpha(0.6f + factor * 0.4f);
        });
        vpCarousel.setPageTransformer(transformer);
    }

    private void setupDots(int totalItems, int activeIndex) {
        if (dotsIndicator == null || vpCarousel == null) return;
        dotsIndicator.removeAllViews();
        if (totalItems <= 1) return;

        int total = Math.min(totalItems, 8);
        float density = vpCarousel.getResources().getDisplayMetrics().density;
        int dotH = (int) (4 * density);
        int margin = (int) (3 * density);

        for (int i = 0; i < total; i++) {
            boolean isActive = (i == (activeIndex % total));
            int dotW = (int) ((isActive ? 24 : 7) * density);

            View dot = new View(vpCarousel.getContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dotW, dotH);
            lp.setMargins(margin, 0, margin, 0);
            dot.setLayoutParams(lp);

            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.RECTANGLE);
            shape.setCornerRadius(dotH / 2f);
            shape.setColor(isActive ? 0xFFFF6600 : 0x55FFFFFF);
            dot.setBackground(shape);

            dotsIndicator.addView(dot);
        }
    }

    private void updateDots(int activeIndex) {
        if (dotsIndicator == null || dotsIndicator.getChildCount() == 0 || vpCarousel == null) return;
        int total = dotsIndicator.getChildCount();
        int active = activeIndex % total;
        float density = vpCarousel.getResources().getDisplayMetrics().density;
        int dotH = (int) (4 * density);

        for (int i = 0; i < total; i++) {
            View dot = dotsIndicator.getChildAt(i);
            if (dot == null) continue;
            boolean isActive = (i == active);
            int dotW = (int) ((isActive ? 24 : 7) * density);
            ViewGroup.LayoutParams lp = dot.getLayoutParams();
            if (lp.width != dotW) {
                lp.width = dotW;
                dot.setLayoutParams(lp);
            }
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.RECTANGLE);
            shape.setCornerRadius(dotH / 2f);
            shape.setColor(isActive ? 0xFFFF6600 : 0x55FFFFFF);
            dot.setBackground(shape);
        }
    }

    private void startCarouselAutoScroll() {
        autoScroll.start();
    }

    private void stopCarouselAutoScroll() {
        autoScroll.stop();
    }

    /** Token de carga: una vista destruida o una solicitud vieja no pueden renderizar. */
    static final class RequestState {
        private long generation;
        private boolean open = true;

        synchronized long next() { return open ? ++generation : -1L; }
        synchronized boolean isCurrent(long request) { return open && generation == request; }
        synchronized boolean isOpen() { return open; }
        synchronized void close() { open = false; generation++; }
    }

    /** Temporizador testeable; start repetido nunca deja dos avances pendientes. */
    static final class AutoScroll {
        static final long INTERVAL_MS = 7000L;

        interface Scheduler {
            void postDelayed(Runnable task, long delayMs);
            void remove(Runnable task);
        }

        private final Scheduler scheduler;
        private final BooleanSupplier canAdvance;
        private final Runnable advance;
        private final Runnable tick = this::onTick;
        private boolean running;

        AutoScroll(Scheduler scheduler, BooleanSupplier canAdvance, Runnable advance) {
            this.scheduler = scheduler;
            this.canAdvance = canAdvance;
            this.advance = advance;
        }

        void start() {
            stop();
            if (!canAdvance.getAsBoolean()) return;
            running = true;
            scheduler.postDelayed(tick, INTERVAL_MS);
        }

        void stop() {
            running = false;
            scheduler.remove(tick);
        }

        private void onTick() {
            if (!running || !canAdvance.getAsBoolean()) {
                stop();
                return;
            }
            advance.run();
            // Un callback del ViewPager puede haber reiniciado o detenido el temporizador.
            scheduler.remove(tick);
            if (running && canAdvance.getAsBoolean()) {
                scheduler.postDelayed(tick, INTERVAL_MS);
            }
        }
    }
}
