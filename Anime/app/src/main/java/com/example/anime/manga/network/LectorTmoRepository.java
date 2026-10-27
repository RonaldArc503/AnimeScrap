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
 * Repositorio con soporte de caché en memoria y ejecución asíncrona para LectorTmo.
 * Fuente primaria de manga en español.
 */
public class LectorTmoRepository {

    private static final String TAG = "LectorTmoRepository";
    private static volatile LectorTmoRepository instance;

    private final ExecutorService executor;
    private final Handler mainHandler;

    // Cachés en memoria
    private final Map<String, String> slugCache = new ConcurrentHashMap<>();
    private final Map<String, MangaDetail> detailCache = new ConcurrentHashMap<>();
    private final MangaSourceCache<List<MangaChapter>> chapterCache = new MangaSourceCache<>(5 * 60 * 1000L);
    private final Map<String, List<String>> pageCache = new ConcurrentHashMap<>();
    private volatile List<MangaItem> popularCache = null;
    private volatile List<MangaItem> recentCache = null;

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
    }

    private LectorTmoRepository() {
        this.executor = Executors.newFixedThreadPool(2);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static LectorTmoRepository getInstance() {
        if (instance == null) {
            synchronized (LectorTmoRepository.class) {
                if (instance == null) {
                    instance = new LectorTmoRepository();
                }
            }
        }
        return instance;
    }

    /**
     * Busca mangas en LectorTmo.
     */
    public void searchManga(String query, Callback<List<MangaItem>> callback) {
        executor.execute(() -> {
            try {
                List<MangaItem> results = LectorTmoClient.searchManga(query);
                postSuccess(callback, results);
            } catch (Exception e) {
                Log.e(TAG, "Error buscando en LectorTmo: " + query, e);
                postError(callback, e);
            }
        });
    }

    /**
     * Obtiene mangas populares de la portada de LectorTmo.
     */
    public void getPopularManga(Callback<List<MangaItem>> callback) {
        if (popularCache != null && !popularCache.isEmpty()) {
            postSuccess(callback, popularCache);
            return;
        }

        executor.execute(() -> {
            try {
                List<MangaItem> items = LectorTmoClient.getPopularManga();
                popularCache = items;
                postSuccess(callback, items);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando populares de LectorTmo", e);
                postError(callback, e);
            }
        });
    }

    /**
     * Obtiene mangas recientes de la portada de LectorTmo.
     */
    public void getRecentManga(Callback<List<MangaItem>> callback) {
        if (recentCache != null && !recentCache.isEmpty()) {
            postSuccess(callback, recentCache);
            return;
        }

        executor.execute(() -> {
            try {
                List<MangaItem> items = LectorTmoClient.getRecentManga();
                recentCache = items;
                postSuccess(callback, items);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando recientes de LectorTmo", e);
                postError(callback, e);
            }
        });
    }

    /**
     * Obtiene los metadatos y detalle de un manga.
     */
    public void getMangaDetail(String slug, Callback<MangaDetail> callback) {
        String cleanSlug = slug.startsWith("tmo_") ? slug.substring(4) : slug;
        if (detailCache.containsKey(cleanSlug)) {
            postSuccess(callback, detailCache.get(cleanSlug));
            return;
        }

        executor.execute(() -> {
            try {
                MangaDetail detail = LectorTmoClient.getMangaDetail(cleanSlug);
                if (detail != null) {
                    detailCache.put(cleanSlug, detail);
                }
                postSuccess(callback, detail);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando detalle de LectorTmo para: " + cleanSlug, e);
                postError(callback, e);
            }
        });
    }

    /**
     * Obtiene la lista ordenada de capítulos de un manga.
     */
    public void getChapters(String slug, Callback<List<MangaChapter>> callback) {
        String cleanSlug = slug.startsWith("tmo_") ? slug.substring(4) : slug;
        List<MangaChapter> cachedChapters = chapterCache.get(cleanSlug);
        if (cachedChapters != null) {
            postSuccess(callback, cachedChapters);
            return;
        }

        executor.execute(() -> {
            try {
                List<MangaChapter> chapters = LectorTmoClient.fetchChapters(cleanSlug);
                if (chapters != null && !chapters.isEmpty()) chapterCache.put(cleanSlug, chapters);
                postSuccess(callback, chapters);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando capítulos de LectorTmo para: " + cleanSlug, e);
                postError(callback, e);
            }
        });
    }

    /**
     * Obtiene las URLs de las páginas de un capítulo.
     */
    public void getChapterPages(String chapterUrl, Callback<List<String>> callback) {
        if (pageCache.containsKey(chapterUrl)) {
            postSuccess(callback, pageCache.get(chapterUrl));
            return;
        }

        executor.execute(() -> {
            try {
                List<String> pages = LectorTmoClient.fetchChapterPages(chapterUrl);
                pageCache.put(chapterUrl, pages);
                postSuccess(callback, pages);
            } catch (Exception e) {
                Log.e(TAG, "Error cargando páginas de LectorTmo: " + chapterUrl, e);
                postError(callback, e);
            }
        });
    }

    /**
     * Resuelve el slug de LectorTmo usando título principal y títulos alternativos.
     */
    public void getSlugForManga(String mangaKey, String mainTitle, List<String> altTitles, Callback<String> callback) {
        String cacheKey = (mangaKey != null && !mangaKey.isEmpty()) ? mangaKey : mainTitle;
        if (cacheKey != null && slugCache.containsKey(cacheKey)) {
            postSuccess(callback, slugCache.get(cacheKey));
            return;
        }

        executor.execute(() -> {
            try {
                String slug = LectorTmoClient.findMangaSlug(mainTitle, altTitles);
                if (slug != null && !slug.isEmpty()) {
                    if (cacheKey != null) {
                        slugCache.put(cacheKey, slug);
                    }
                    postSuccess(callback, slug);
                } else {
                    postSuccess(callback, null);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error buscando slug en LectorTmo para: " + mainTitle, e);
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
