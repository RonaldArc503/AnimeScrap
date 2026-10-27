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
 * Repositorio con soporte de caché en memoria y ejecución asíncrona para ONF Mangas (onfmangas.com).
 * Fuente primaria de manga en español con capítulos completos en alta resolución.
 */
public class OnfMangasRepository {

    private static final String TAG = "OnfMangasRepo";
    private static volatile OnfMangasRepository instance;

    private final ExecutorService executor;
    private final Handler mainHandler;

    // Cachés en memoria
    private final Map<String, String> slugCache = new ConcurrentHashMap<>();
    private final Map<String, MangaDetail> detailCache = new ConcurrentHashMap<>();
    private final MangaSourceCache<List<MangaChapter>> chapterCache = new MangaSourceCache<>(5 * 60 * 1000L);
    private final Map<String, List<String>> pageCache = new ConcurrentHashMap<>();

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
    }

    private OnfMangasRepository() {
        this.executor = Executors.newFixedThreadPool(2);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static OnfMangasRepository getInstance() {
        if (instance == null) {
            synchronized (OnfMangasRepository.class) {
                if (instance == null) {
                    instance = new OnfMangasRepository();
                }
            }
        }
        return instance;
    }

    public void searchManga(String query, Callback<List<MangaItem>> callback) {
        executor.execute(() -> {
            try {
                List<MangaItem> results = OnfMangasClient.searchManga(query);
                postSuccess(callback, results);
            } catch (Exception e) {
                Log.e(TAG, "Error buscando en onfmangas.com: " + query, e);
                postError(callback, e);
            }
        });
    }

    public void getMangaDetail(String slugOrId, Callback<MangaDetail> callback) {
        String cleanSlug = slugOrId.startsWith("onf_") ? slugOrId.substring(4) : slugOrId;
        if (detailCache.containsKey(cleanSlug)) {
            postSuccess(callback, detailCache.get(cleanSlug));
            return;
        }

        executor.execute(() -> {
            try {
                MangaDetail detail = OnfMangasClient.getMangaDetail(cleanSlug);
                if (detail != null) {
                    detailCache.put(cleanSlug, detail);
                }
                postSuccess(callback, detail);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando detalle onfmangas: " + cleanSlug, e);
                postError(callback, e);
            }
        });
    }

    public void getChapters(String slugOrId, Callback<List<MangaChapter>> callback) {
        String cleanSlug = slugOrId.startsWith("onf_") ? slugOrId.substring(4) : slugOrId;
        List<MangaChapter> cachedChapters = chapterCache.get(cleanSlug);
        if (cachedChapters != null) {
            postSuccess(callback, cachedChapters);
            return;
        }

        executor.execute(() -> {
            try {
                List<MangaChapter> chapters = OnfMangasClient.fetchChapters(cleanSlug);
                if (chapters != null && !chapters.isEmpty()) chapterCache.put(cleanSlug, chapters);
                postSuccess(callback, chapters);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando capítulos onfmangas: " + cleanSlug, e);
                postError(callback, e);
            }
        });
    }

    public void getChapterPages(String chapterUrlOrId, Callback<List<String>> callback) {
        if (pageCache.containsKey(chapterUrlOrId)) {
            postSuccess(callback, pageCache.get(chapterUrlOrId));
            return;
        }

        executor.execute(() -> {
            try {
                List<String> pages = OnfMangasClient.fetchChapterPages(chapterUrlOrId);
                pageCache.put(chapterUrlOrId, pages);
                postSuccess(callback, pages);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando páginas onfmangas: " + chapterUrlOrId, e);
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
                String slug = OnfMangasClient.findMangaSlug(mainTitle, altTitles);
                if (slug != null && !slug.isEmpty()) {
                    if (cacheKey != null) {
                        slugCache.put(cacheKey, slug);
                    }
                    postSuccess(callback, slug);
                } else {
                    postSuccess(callback, null);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error buscando slug onfmangas para: " + mainTitle, e);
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
