package com.example.anime.home;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.example.anime.models.AnimeItem;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

/** Construye una seccion por turno de UI y descarta resultados de cargas anteriores. */
public final class HomeSectionsCoordinator {
    interface View {
        boolean isAvailable();
        void reset();
        void create(HomeSectionsRepository.Section section);
        default boolean loadsOnDemand() { return false; }
        void showLoading(HomeSectionsRepository.Section section);
        void showItems(HomeSectionsRepository.Section section, List<AnimeItem> items);
        default void showRefreshing(HomeSectionsRepository.Section section) { }
        default void showNotice(HomeSectionsRepository.Section section, String notice) { }
        void showError(HomeSectionsRepository.Section section, boolean keepCached);
        void refresh();
        void destroy();
    }

    interface Dispatcher {
        void post(Runnable task);
        void clear();
    }

    private final HomeSectionsRepository repository;
    private final Executor executor;
    private final Executor cacheIo;
    private final Dispatcher dispatcher;
    private final BiConsumer<HomeSectionsRepository.Section, Exception> onError;
    private final LoadGeneration generation = new LoadGeneration();
    private boolean forceRefresh;
    private View view;
    private final Map<String, HomeDataLoader<HomeSectionsRepository.CachedResult,
            HomeSectionsRepository.Result>> loads = new HashMap<>();

    public HomeSectionsCoordinator(HomeSectionsRepository repository, HomeSectionRenderer renderer,
            Executor executor) {
        this(repository, renderer, HomeIo.cache(), executor, new MainThreadDispatcher(),
                (section, error) -> Log.e("HomeSections", "Error loading " + section.title, error));
        renderer.setRetryAction(this::retry);
        renderer.setLoadAction(this::ensureLoaded);
    }

    HomeSectionsCoordinator(HomeSectionsRepository repository, View view, Executor executor,
            Dispatcher dispatcher, BiConsumer<HomeSectionsRepository.Section, Exception> onError) {
        this(repository, view, executor, executor, dispatcher, onError);
    }

    HomeSectionsCoordinator(HomeSectionsRepository repository, View view, Executor cacheIo, Executor executor,
            Dispatcher dispatcher, BiConsumer<HomeSectionsRepository.Section, Exception> onError) {
        this.repository = repository;
        this.view = view;
        this.cacheIo = cacheIo;
        this.executor = executor;
        this.dispatcher = dispatcher;
        this.onError = onError;
    }

    public void load(boolean forceRefresh) {
        long request = generation.next();
        if (request < 0L || view == null || !view.isAvailable()) return;
        dispatcher.clear();
        this.forceRefresh = forceRefresh;
        closeLoads();
        view.reset();
        renderNext(HomeSectionsRepository.activeSections(), 0, request, forceRefresh);
    }

    private void renderNext(List<HomeSectionsRepository.Section> sections, int index,
            long request, boolean forceRefresh) {
        if (!generation.isCurrent(request) || view == null || !view.isAvailable()
                || index >= sections.size()) return;
        HomeSectionsRepository.Section section = sections.get(index);
        view.create(section);
        if (!view.loadsOnDemand()) loadSection(section, request, forceRefresh);
        dispatcher.post(() -> renderNext(sections, index + 1, request, forceRefresh));
    }

    private void loadSection(HomeSectionsRepository.Section section, long request, boolean forceRefresh) {
        HomeDataLoader<HomeSectionsRepository.CachedResult, HomeSectionsRepository.Result> loader =
                loads.computeIfAbsent(section.cacheKey, key -> new HomeDataLoader<>(cacheIo, executor, dispatcher::post));
        if (loader.isRunning()) return;
        final boolean[] hasCached = {false};
        loader.load(forceRefresh, new HomeDataLoader.Source<HomeSectionsRepository.CachedResult, HomeSectionsRepository.Result>() {
            @Override public HomeSectionsRepository.CachedResult readCache() {
                return repository.readCache(section, false, true);
            }
            @Override public boolean shouldRefresh(HomeSectionsRepository.CachedResult cached) {
                return cached == null || !cached.fresh;
            }
            @Override public HomeSectionsRepository.Result fetch(boolean force) throws Exception {
                return repository.fetchResult(section, force);
            }
            @Override public HomeSectionsRepository.Result fetch(boolean force,
                    java.util.function.Consumer<HomeSectionsRepository.Result> partial) throws Exception {
                return repository.fetchResult(section, force, partial);
            }
            @Override public void save(HomeSectionsRepository.Result value) { repository.saveFresh(section, value); }
        }, new HomeDataLoader.View<HomeSectionsRepository.CachedResult, HomeSectionsRepository.Result>() {
            private boolean alive() { return generation.isCurrent(request) && view != null && view.isAvailable(); }
            @Override public void cached(HomeSectionsRepository.CachedResult cached) {
                if (!alive()) return;
                hasCached[0] = cached != null && !cached.items.isEmpty();
                if (hasCached[0]) {
                    view.showItems(section, cached.items);
                    view.showNotice(section, cached.notice);
                    if (forceRefresh || !cached.fresh) view.showRefreshing(section);
                } else if (cached != null && cached.fresh && !forceRefresh) view.showItems(section, cached.items);
                else view.showLoading(section);
            }
            @Override public void fresh(HomeSectionsRepository.Result result) {
                if (!alive()) return;
                if (result.items.isEmpty() && hasCached[0]) view.showError(section, true);
                else {
                    view.showItems(section, result.items);
                    view.showNotice(section, result.notice);
                }
            }
            @Override public void partial(HomeSectionsRepository.Result result) {
                if (!alive() || result.items.isEmpty()) return;
                hasCached[0] = true;
                fresh(result);
            }
            @Override public void failed(Exception error) {
                if (!alive()) return;
                onError.accept(section, error);
                view.showError(section, hasCached[0]);
            }
        });
    }
    private void closeLoads() {
        for (HomeDataLoader<?, ?> loader : loads.values()) loader.close();
        loads.clear();
    }

    public void retry(HomeSectionsRepository.Section section) {
        long request = generation.current();
        if (generation.isCurrent(request) && view != null && view.isAvailable()) loadSection(section, request, true);
    }

    public void ensureLoaded(HomeSectionsRepository.Section section) {
        long request = generation.current();
        if (!loads.containsKey(section.cacheKey) && generation.isCurrent(request)
                && view != null && view.isAvailable()) loadSection(section, request, forceRefresh);
    }

    public void refreshAdapters() {
        if (generation.isOpen() && view != null) view.refresh();
    }

    public void destroyView() {
        generation.close();
        closeLoads();
        dispatcher.clear();
        if (view != null) view.destroy();
        view = null;
    }

    static final class LoadGeneration {
        private long value;
        private boolean open = true;
        synchronized long next() { return open ? ++value : -1L; }
        synchronized long current() { return value; }
        synchronized boolean isCurrent(long request) { return open && request > 0L && value == request; }
        synchronized boolean isOpen() { return open; }
        synchronized void close() { open = false; value++; }
    }

    private static final class MainThreadDispatcher implements Dispatcher {
        private final Handler handler = new Handler(Looper.getMainLooper());
        @Override public void post(Runnable task) { handler.post(task); }
        @Override public void clear() { handler.removeCallbacksAndMessages(null); }
    }
}
