package com.example.anime.manga.network;

import android.os.Handler;
import android.os.Looper;
import com.example.anime.manga.models.MangaChapter;
import java.util.List;
import java.util.concurrent.*;

/** The English complement fails independently of all Spanish providers. */
public final class MangaFireRepository {
    private static volatile MangaFireRepository instance;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MangaSourceCache<MangaFireClient.Title> titles = new MangaSourceCache<>(60 * 60 * 1000L);
    private final MangaSourceCache<List<MangaChapter>> chapters = new MangaSourceCache<>(5 * 60 * 1000L);
    private final MangaSourceCache<List<String>> pages = new MangaSourceCache<>(15 * 60 * 1000L);
    public static MangaFireRepository getInstance() {
        if (instance == null) synchronized (MangaFireRepository.class) {
            if (instance == null) instance = new MangaFireRepository();
        }
        return instance;
    }
    public void complement(String mangaId, String name, List<String> aliases, HybridMangaRepository.Callback<List<MangaChapter>> callback) {
        executor.execute(() -> {
            if (!callback.isCurrent()) return;
            try {
                String key = mangaId == null ? "title:" + name : mangaId;
                MangaFireClient.Title title = titles.get(key);
                if (title == null) title = MangaFireClient.findTitle(mangaId, name, aliases, callback::isCurrent);
                if (title == null) { main.post(() -> { if (callback.isCurrent()) callback.onSuccess(java.util.Collections.emptyList()); }); return; }
                if (!callback.isCurrent()) return;
                titles.put(key, title);
                List<MangaChapter> result = chapters.get(title.hid);
                if (result == null) { result = MangaFireClient.chapters(title.hid, callback::isCurrent); if (!result.isEmpty()) chapters.put(title.hid, result); }
                List<MangaChapter> delivered = new java.util.ArrayList<>(result);
                main.post(() -> { if (callback.isCurrent()) callback.onSuccess(delivered); });
            } catch (Exception error) { main.post(() -> { if (callback.isCurrent()) callback.onError(error); }); }
        });
    }
    public void pages(String chapterId, HybridMangaRepository.Callback<List<String>> callback) {
        executor.execute(() -> {
            if (!callback.isCurrent()) return;
            try {
                List<String> result = pages.get(chapterId);
                if (result == null) { result = MangaFireClient.pages(chapterId); pages.put(chapterId, result); }
                List<String> delivered = new java.util.ArrayList<>(result);
                main.post(() -> { if (callback.isCurrent()) callback.onSuccess(delivered); });
            } catch (Exception error) { main.post(() -> { if (callback.isCurrent()) callback.onError(error); }); }
        });
    }
}
