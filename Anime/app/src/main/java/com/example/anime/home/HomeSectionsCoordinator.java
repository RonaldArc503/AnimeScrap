package com.example.anime.home;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.example.anime.models.AnimeItem;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

/** Construye una seccion por turno de UI y descarta resultados de cargas anteriores. */
public final class HomeSectionsCoordinator {
    interface View {
        boolean isAvailable();
        void reset();
        void create(HomeSectionsRepository.Section section);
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
    private final Dispatcher dispatcher;
    private final BiConsumer<HomeSectionsRepository.Section, Exception> onError;
    private final LoadGeneration generation = new LoadGeneration();
    private View view;
    private final Set<String> inFlight = new HashSet<>();

    public HomeSectionsCoordinator(HomeSectionsRepository repository, HomeSectionRenderer renderer,
            Executor executor) {
        this(repository, renderer, executor, new MainThreadDispatcher(),
                (section, error) -> Log.e("HomeSections", "Error loading " + section.title, error));
        renderer.setRetryAction(this::retry);
    }

    HomeSectionsCoordinator(HomeSectionsRepository repository, View view, Executor executor,
            Dispatcher dispatcher, BiConsumer<HomeSectionsRepository.Section, Exception> onError) {
        this.repository = repository;
        this.view = view;
        this.executor = executor;
        this.dispatcher = dispatcher;
        this.onError = onError;
    }

    public void load(boolean forceRefresh) {
        long request = generation.next();
        if (request < 0L || view == null || !view.isAvailable()) return;
        dispatcher.clear();
        inFlight.clear();
        view.reset();
        renderNext(HomeSectionsRepository.activeSections(), 0, request, forceRefresh);
    }

    private void renderNext(List<HomeSectionsRepository.Section> sections, int index,
            long request, boolean forceRefresh) {
        if (!generation.isCurrent(request) || view == null || !view.isAvailable()
                || index >= sections.size()) return;
        HomeSectionsRepository.Section section = sections.get(index);
        view.create(section);
        loadSection(section, request, forceRefresh);
        dispatcher.post(() -> renderNext(sections, index + 1, request, forceRefresh));
    }

    private void loadSection(HomeSectionsRepository.Section section, long request, boolean forceRefresh) {
        if (!inFlight.add(section.cacheKey)) return;
        HomeSectionsRepository.CachedResult cached = repository.readCache(section, false, true);
        boolean hasCached = cached != null && !cached.items.isEmpty();
        if (hasCached) {
            view.showItems(section, cached.items);
            view.showNotice(section, cached.notice);
        } else view.showLoading(section);

        if (!forceRefresh && cached != null && cached.fresh) {
            // Una cache fresca vacia tampoco debe dejar un shimmer sin terminar.
            if (!hasCached) view.showItems(section, cached.items);
            inFlight.remove(section.cacheKey);
            return;
        }

        if (hasCached) view.showRefreshing(section);
        try {
            executor.execute(() -> {
                if (!generation.isCurrent(request)) return;
                try {
                    HomeSectionsRepository.Result result = repository.fetchResult(section, forceRefresh);
                    List<AnimeItem> items = result.items;
                    if (!generation.isCurrent(request)) return;
                    repository.saveFresh(section, result);
                    dispatcher.post(() -> {
                        if (generation.isCurrent(request) && view != null) {
                            inFlight.remove(section.cacheKey);
                            if (items.isEmpty() && hasCached) {
                                view.showError(section, true);
                            } else {
                                view.showItems(section, items);
                                view.showNotice(section, result.notice);
                            }
                        }
                    });
                } catch (Exception e) {
                    reportFailure(section, request, hasCached, e);
                }
            });
        } catch (RuntimeException e) {
            reportFailure(section, request, hasCached, e);
        }
    }

    private void reportFailure(HomeSectionsRepository.Section section, long request,
            boolean hasCached, Exception error) {
        onError.accept(section, error);
        dispatcher.post(() -> {
            if (generation.isCurrent(request) && view != null) {
                inFlight.remove(section.cacheKey);
                view.showError(section, hasCached);
            }
        });
    }

    public void retry(HomeSectionsRepository.Section section) {
        long request = generation.current();
        if (generation.isCurrent(request) && view != null && view.isAvailable()) loadSection(section, request, true);
    }

    public void refreshAdapters() {
        if (generation.isOpen() && view != null) view.refresh();
    }

    public void destroyView() {
        generation.close();
        inFlight.clear();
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
