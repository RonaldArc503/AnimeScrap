package com.example.anime.manga.network;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.anime.manga.models.MangaChapter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Repositorio con soporte de caché y multihilo para interactuar con ManhuaTop.
 */
public class ManhuaTopRepository {

    private static final String TAG = "ManhuaTopRepository";
    private static volatile ManhuaTopRepository instance;

    private final ExecutorService executor;
    private final Handler mainHandler;

    // Caché en memoria
    private final Map<String, String> slugCache = new ConcurrentHashMap<>();
    private final Map<String, List<MangaChapter>> chapterCache = new ConcurrentHashMap<>();
    private final Map<String, List<String>> pageCache = new ConcurrentHashMap<>();

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
    }

    private ManhuaTopRepository() {
        this.executor = Executors.newFixedThreadPool(2);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static ManhuaTopRepository getInstance() {
        if (instance == null) {
            synchronized (ManhuaTopRepository.class) {
                if (instance == null) {
                    instance = new ManhuaTopRepository();
                }
            }
        }
        return instance;
    }

    /**
     * Localiza o recupera de caché el slug de ManhuaTop para un manga dado.
     */
    public void getSlugForManga(String mangaKey, String mainTitle, List<String> altTitles, Callback<String> callback) {
        String cacheKey = (mangaKey != null && !mangaKey.isEmpty()) ? mangaKey : mainTitle;
        if (cacheKey != null && slugCache.containsKey(cacheKey)) {
            postSuccess(callback, slugCache.get(cacheKey));
            return;
        }

        executor.execute(() -> {
            try {
                String slug = ManhuaTopClient.findMangaSlug(mainTitle, altTitles);
                if (slug != null && !slug.isEmpty()) {
                    if (cacheKey != null) {
                        slugCache.put(cacheKey, slug);
                    }
                    postSuccess(callback, slug);
                } else {
                    postSuccess(callback, null);
                }
            } catch (Exception e) {
                Log.w(TAG, "No se pudo obtener slug de ManhuaTop para: " + mainTitle, e);
                postError(callback, e);
            }
        });
    }

    /**
     * Obtiene los capítulos de ManhuaTop para un slug determinado.
     */
    public void getChapters(String slug, Callback<List<MangaChapter>> callback) {
        if (slug == null || slug.trim().isEmpty()) {
            postSuccess(callback, null);
            return;
        }

        if (chapterCache.containsKey(slug)) {
            postSuccess(callback, chapterCache.get(slug));
            return;
        }

        executor.execute(() -> {
            try {
                List<MangaChapter> chapters = ManhuaTopClient.fetchChapters(slug);
                if (chapters != null) {
                    chapterCache.put(slug, chapters);
                }
                postSuccess(callback, chapters);
            } catch (Exception e) {
                Log.e(TAG, "Error obteniendo capítulos de ManhuaTop para slug: " + slug, e);
                postError(callback, e);
            }
        });
    }

    /**
     * Obtiene las URLs de imágenes de un capítulo en ManhuaTop.
     */
    public void getChapterPages(String chapterUrl, Callback<List<String>> callback) {
        if (chapterUrl == null || chapterUrl.trim().isEmpty()) {
            postError(callback, new IllegalArgumentException("URL de capítulo vacía"));
            return;
        }

        if (pageCache.containsKey(chapterUrl)) {
            postSuccess(callback, pageCache.get(chapterUrl));
            return;
        }

        executor.execute(() -> {
            try {
                List<String> pages = ManhuaTopClient.fetchChapterPages(chapterUrl);
                if (pages != null && !pages.isEmpty()) {
                    pageCache.put(chapterUrl, pages);
                }
                postSuccess(callback, pages);
            } catch (Exception e) {
                Log.e(TAG, "Error obteniendo páginas de ManhuaTop: " + chapterUrl, e);
                postError(callback, e);
            }
        });
    }

    private <T> void postSuccess(Callback<T> callback, T result) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onSuccess(result));
    }

    private <T> void postError(Callback<T> callback, Exception error) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onError(error));
    }
}
