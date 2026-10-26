package com.example.anime.manga.ui;

import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.Target;
import com.example.anime.manga.adapters.MangaImageRequests;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** One encoded-file target, zero speculative decoded bitmaps. Owned and stopped by the reader. */
public final class ReaderPagePreloader implements AutoCloseable {
    private final RequestManager images;
    private List<String> pages = new ArrayList<>();
    private Target<File> target;
    private String requestedUrl;
    private int current = -1, direction = 1;
    private boolean active;
    public ReaderPagePreloader(RequestManager images) { this.images = images; }
    public void setPages(List<String> pages) {
        if (this.pages.equals(pages)) return;
        clearTarget(); this.pages = new ArrayList<>(pages); current = -1; direction = 1;
    }
    public void onPageVisible(int index) {
        if (current >= 0 && index != current) direction = index < current ? -1 : 1;
        current = index; update();
    }
    public void setActive(boolean active) { this.active = active; update(); }
    private void update() {
        int next = ReaderPreloadPolicy.nextIndex(pages.size(), current, direction);
        String url = active && next >= 0 ? pages.get(next) : null;
        if (url == null) { clearTarget(); return; }
        if (url.equals(requestedUrl)) return;
        clearTarget(); requestedUrl = url;
        target = images.downloadOnly().load(MangaImageRequests.model(url))
                .diskCacheStrategy(DiskCacheStrategy.DATA).skipMemoryCache(true).preload();
    }
    private void clearTarget() { if (target != null) images.clear(target); target = null; requestedUrl = null; }
    @Override public void close() { active = false; clearTarget(); pages.clear(); current = -1; }
}
