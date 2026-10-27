package com.example.anime.manga.network;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaDetail;
import com.example.anime.manga.models.MangaItem;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Repositorio con soporte de caché en memoria y ejecución asíncrona para lector-mangas.lat.
 * Fuente primaria de manga en español con soporte amplio de títulos.
 */
public class LectorMangasLatRepository {

    private static final String TAG = "LectorMangasLatRepo";
    private static volatile LectorMangasLatRepository instance;

    private final ExecutorService executor;
    private final Handler mainHandler;

    // Cachés en memoria
    private final Map<String, String> slugCache = new ConcurrentHashMap<>();
    private final Map<String, MangaDetail> detailCache = new ConcurrentHashMap<>();
    private final MangaSourceCache<List<MangaChapter>> chapterCache = new MangaSourceCache<>(5 * 60 * 1000L);
    private final Map<String, List<String>> pageCache = new ConcurrentHashMap<>();
    private volatile List<MangaItem> popularCache = null;

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
    }

    private LectorMangasLatRepository() {
        this.executor = Executors.newFixedThreadPool(2);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static LectorMangasLatRepository getInstance() {
        if (instance == null) {
            synchronized (LectorMangasLatRepository.class) {
                if (instance == null) {
                    instance = new LectorMangasLatRepository();
                }
            }
        }
        return instance;
    }

    public void searchManga(String query, Callback<List<MangaItem>> callback) {
        executor.execute(() -> {
            try {
                List<MangaItem> results = LectorMangasLatClient.searchManga(query);
                postSuccess(callback, results);
            } catch (Exception e) {
                Log.e(TAG, "Error buscando en lector-mangas.lat: " + query, e);
                postError(callback, e);
            }
        });
    }

    public void getPopularManga(Callback<List<MangaItem>> callback) {
        if (popularCache != null && !popularCache.isEmpty()) {
            postSuccess(callback, popularCache);
            return;
        }

        executor.execute(() -> {
            try {
                List<MangaItem> items = LectorMangasLatClient.getPopularManga();
                popularCache = items;
                postSuccess(callback, items);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando populares de lector-mangas.lat", e);
                postError(callback, e);
            }
        });
    }

    public void getMangaDetail(String slug, Callback<MangaDetail> callback) {
        String cleanSlug = slug.startsWith("lat_") ? slug.substring(4) : slug;
        if (detailCache.containsKey(cleanSlug)) {
            postSuccess(callback, detailCache.get(cleanSlug));
            return;
        }

        executor.execute(() -> {
            try {
                MangaDetail detail = LectorMangasLatClient.getMangaDetail(cleanSlug);
                if (detail != null) {
                    detailCache.put(cleanSlug, detail);
                }
                postSuccess(callback, detail);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando detalle lector-mangas.lat: " + cleanSlug, e);
                postError(callback, e);
            }
        });
    }

    public void getChapters(String slug, Callback<List<MangaChapter>> callback) {
        String cleanSlug = slug.startsWith("lat_") ? slug.substring(4) : slug;
        List<MangaChapter> cachedChapters = chapterCache.get(cleanSlug);
        if (cachedChapters != null) {
            postSuccess(callback, cachedChapters);
            return;
        }

        executor.execute(() -> {
            try {
                List<MangaChapter> chapters = LectorMangasLatClient.fetchChapters(cleanSlug);
                if (chapters != null && !chapters.isEmpty()) chapterCache.put(cleanSlug, chapters);
                postSuccess(callback, chapters);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando capítulos lector-mangas.lat: " + cleanSlug, e);
                postError(callback, e);
            }
        });
    }

    public void getChapterPages(String chapterUrl, Callback<List<String>> callback) {
        if (pageCache.containsKey(chapterUrl)) {
            postSuccess(callback, pageCache.get(chapterUrl));
            return;
        }

        executor.execute(() -> {
            try {
                List<String> pages = LectorMangasLatClient.fetchChapterPages(chapterUrl);
                pageCache.put(chapterUrl, pages);
                postSuccess(callback, pages);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando páginas lector-mangas.lat: " + chapterUrl, e);
                postError(callback, e);
            }
        });
    }

    public void getSlugForManga(String mangaKey, String mainTitle, List<String> altTitles, Callback<String> callback) {
        String cacheKey = (mangaKey != null && !mangaKey.isEmpty()) ? mangaKey : mainTitle;
        if (cacheKey != null && slugCache.containsKey(cacheKey)) {
            postSuccess(callback, slugCache.get(cacheKey));
            return;
        }

        executor.execute(() -> {
            try {
                String slug = LectorMangasLatClient.findMangaSlug(mainTitle, altTitles);
                if (slug != null && !slug.isEmpty()) {
                    if (cacheKey != null) {
                        slugCache.put(cacheKey, slug);
                    }
                    postSuccess(callback, slug);
                } else {
                    postSuccess(callback, null);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error buscando slug lector-mangas.lat para: " + mainTitle, e);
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
