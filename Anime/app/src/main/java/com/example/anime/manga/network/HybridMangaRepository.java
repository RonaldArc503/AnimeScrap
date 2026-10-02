package com.example.anime.manga.network;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.anime.manga.models.MangaChapter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Repositorio orquestador híbrido:
 * - MangaDex en español como fuente principal y prioritaria.
 * - ManhuaTop en inglés como fuente de complemento automático para capítulos faltantes.
 * - Deduplicación estricta: si un capítulo existe en español, prevalece siempre.
 */
public class HybridMangaRepository {

    private static final String TAG = "HybridMangaRepository";
    private static volatile HybridMangaRepository instance;

    private final MangaDexRepository mangaDexRepository;
    private final ManhuaTopRepository manhuaTopRepository;
    private final Handler mainHandler;

    // Caché en memoria para listas híbridas
    private final Map<String, List<MangaChapter>> hybridCache = new ConcurrentHashMap<>();

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
    }

    private HybridMangaRepository() {
        this.mangaDexRepository = MangaDexRepository.getInstance();
        this.manhuaTopRepository = ManhuaTopRepository.getInstance();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static HybridMangaRepository getInstance() {
        if (instance == null) {
            synchronized (HybridMangaRepository.class) {
                if (instance == null) {
                    instance = new HybridMangaRepository();
                }
            }
        }
        return instance;
    }

    /**
     * Obtiene la lista combinada de capítulos:
     * 1. Consulta MangaDex (Español).
     * 2. Si hay capítulos faltantes o incompletos, busca en ManhuaTop (Inglés).
     * 3. Fusiona y deduplica garantizando precedencia del español.
     */
    public void getHybridChapters(String mangaId, String mangaTitle, List<String> altTitles, Callback<List<MangaChapter>> callback) {
        String cacheKey = "hybrid_" + mangaId;
        if (hybridCache.containsKey(cacheKey)) {
            postSuccess(callback, hybridCache.get(cacheKey));
            return;
        }

        // Paso 1: Consultar MangaDex (Español)
        mangaDexRepository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
            @Override
            public void onSuccess(List<MangaChapter> esChapters) {
                final List<MangaChapter> safeEsList = esChapters != null ? esChapters : new ArrayList<>();

                if (mangaTitle == null || mangaTitle.trim().isEmpty()) {
                    // Si no tenemos título para buscar en ManhuaTop, retornar lista de MangaDex
                    postSuccess(callback, safeEsList);
                    return;
                }

                // Paso 2: Buscar slug en ManhuaTop con el título y títulos alternativos
                manhuaTopRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new ManhuaTopRepository.Callback<String>() {
                    @Override
                    public void onSuccess(String slug) {
                        if (slug == null || slug.trim().isEmpty()) {
                            // No se encontró en ManhuaTop; entregar MangaDex
                            postSuccess(callback, safeEsList);
                            return;
                        }

                        // Paso 3: Obtener capítulos en inglés de ManhuaTop
                        manhuaTopRepository.getChapters(slug, new ManhuaTopRepository.Callback<List<MangaChapter>>() {
                            @Override
                            public void onSuccess(List<MangaChapter> enChapters) {
                                List<MangaChapter> merged = fuseChapters(safeEsList, enChapters);
                                hybridCache.put(cacheKey, merged);
                                postSuccess(callback, merged);
                            }

                            @Override
                            public void onError(Exception error) {
                                Log.w(TAG, "Error obteniendo capítulos de ManhuaTop, usando solo MangaDex", error);
                                postSuccess(callback, safeEsList);
                            }
                        });
                    }

                    @Override
                    public void onError(Exception error) {
                        Log.w(TAG, "Error buscando slug en ManhuaTop, usando solo MangaDex", error);
                        postSuccess(callback, safeEsList);
                    }
                });
            }

            @Override
            public void onError(Exception error) {
                // Si falla MangaDex por completo, intentar buscar como último recurso en ManhuaTop si hay título
                if (mangaTitle != null && !mangaTitle.trim().isEmpty()) {
                    manhuaTopRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new ManhuaTopRepository.Callback<String>() {
                        @Override
                        public void onSuccess(String slug) {
                            if (slug != null) {
                                manhuaTopRepository.getChapters(slug, new ManhuaTopRepository.Callback<List<MangaChapter>>() {
                                    @Override
                                    public void onSuccess(List<MangaChapter> enChapters) {
                                        if (enChapters != null && !enChapters.isEmpty()) {
                                            hybridCache.put(cacheKey, enChapters);
                                            postSuccess(callback, enChapters);
                                        } else {
                                            postError(callback, error);
                                        }
                                    }

                                    @Override
                                    public void onError(Exception e) {
                                        postError(callback, error);
                                    }
                                });
                            } else {
                                postError(callback, error);
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            postError(callback, error);
                        }
                    });
                } else {
                    postError(callback, error);
                }
            }
        });
    }

    /**
     * Algoritmo de Fusión:
     * - Inserta primero todos los capítulos en español de MangaDex.
     * - Agrega de ManhuaTop únicamente aquellos números de capítulo que NO existan en español.
     * - Si en el futuro aparece el capítulo en español, automáticamente reemplaza al de inglés.
     */
    private List<MangaChapter> fuseChapters(List<MangaChapter> esList, List<MangaChapter> enList) {
        Map<String, MangaChapter> map = new LinkedHashMap<>();
        List<MangaChapter> unnumbered = new ArrayList<>();

        // 1. Agregar todos los capítulos en español (Precedencia absoluta)
        if (esList != null) {
            for (MangaChapter esCh : esList) {
                String num = esCh.getChapterNumber();
                if (num == null || num.trim().isEmpty() || "-".equals(num.trim())) {
                    unnumbered.add(esCh);
                    continue;
                }
                String key = normalizeNumber(num);
                map.put(key, esCh);
            }
        }

        // 2. Agregar capítulos en inglés de ManhuaTop SOLO si no están en español
        if (enList != null) {
            for (MangaChapter enCh : enList) {
                String num = enCh.getChapterNumber();
                if (num == null || num.trim().isEmpty() || "-".equals(num.trim())) {
                    continue;
                }
                String key = normalizeNumber(num);
                if (!map.containsKey(key)) {
                    enCh.setFallbackEnglish(true);
                    map.put(key, enCh);
                }
            }
        }

        // 3. Ordenar numéricamente ascendente
        List<MangaChapter> result = new ArrayList<>(map.values());
        Collections.sort(result, (c1, c2) -> {
            try {
                double n1 = Double.parseDouble(c1.getChapterNumber().trim());
                double n2 = Double.parseDouble(c2.getChapterNumber().trim());
                return Double.compare(n1, n2);
            } catch (Exception ignored) {
                return c1.getChapterNumber().compareToIgnoreCase(c2.getChapterNumber());
            }
        });

        result.addAll(unnumbered);
        return result;
    }

    private String normalizeNumber(String num) {
        if (num == null) return "";
        String trimmed = num.trim();
        try {
            double d = Double.parseDouble(trimmed);
            if (d == (long) d) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        } catch (Exception e) {
            return trimmed;
        }
    }

    /**
     * Limpia la caché híbrida para forzar una sincronización fresca si el usuario hace pull-to-refresh.
     */
    public void invalidateCache(String mangaId) {
        if (mangaId != null) {
            hybridCache.remove("hybrid_" + mangaId);
        }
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
