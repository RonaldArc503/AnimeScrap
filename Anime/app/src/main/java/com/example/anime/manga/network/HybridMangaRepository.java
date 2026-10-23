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
 * Repositorio orquestador híbrido multi-fuente:
 * - LectorTmo como fuente primaria y prioritaria #1 (Español).
 * - MangaDex como fuente secundaria y respaldo #2 (Español).
 * - ManhuaTop como fuente terciaria de complemento automático para capítulos no traducidos #3 (Inglés).
 * - Deduplicación estricta con precedencia absoluta del español.
 */
public class HybridMangaRepository {

    private static final String TAG = "HybridMangaRepository";
    private static volatile HybridMangaRepository instance;

    private final LectorTmoRepository lectorTmoRepository;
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
        this.lectorTmoRepository = LectorTmoRepository.getInstance();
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
     * Obtiene la lista combinada y optimizada de capítulos:
     * 1. Si el mangaId es de LectorTmo (tmo_...), consulta LectorTmo directamente.
     * 2. Si es de MangaDex, busca simultáneamente coincidencia en LectorTmo para priorizar español completo.
     * 3. Complementa con MangaDex y ManhuaTop para capítulos faltantes.
     */
    public void getHybridChapters(String mangaId, String mangaTitle, List<String> altTitles, Callback<List<MangaChapter>> callback) {
        String cacheKey = "hybrid_" + mangaId;
        if (hybridCache.containsKey(cacheKey)) {
            postSuccess(callback, hybridCache.get(cacheKey));
            return;
        }

        boolean isTmo = (mangaId != null && mangaId.startsWith("tmo_"));

        if (isTmo) {
            // Caso 1: Origen nativo LectorTmo
            String tmoSlug = mangaId.substring(4);
            lectorTmoRepository.getChapters(tmoSlug, new LectorTmoRepository.Callback<List<MangaChapter>>() {
                @Override
                public void onSuccess(List<MangaChapter> tmoChapters) {
                    final List<MangaChapter> safeTmoList = (tmoChapters != null) ? tmoChapters : new ArrayList<>();

                    // Si LectorTmo entregó capítulos, complementar con ManhuaTop (inglés) si faltan los últimos
                    if (mangaTitle != null && !mangaTitle.trim().isEmpty()) {
                        manhuaTopRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new ManhuaTopRepository.Callback<String>() {
                            @Override
                            public void onSuccess(String enSlug) {
                                if (enSlug == null || enSlug.trim().isEmpty()) {
                                    hybridCache.put(cacheKey, safeTmoList);
                                    postSuccess(callback, safeTmoList);
                                    return;
                                }

                                manhuaTopRepository.getChapters(enSlug, new ManhuaTopRepository.Callback<List<MangaChapter>>() {
                                    @Override
                                    public void onSuccess(List<MangaChapter> enChapters) {
                                        List<MangaChapter> merged = fuseChapters(safeTmoList, null, enChapters);
                                        hybridCache.put(cacheKey, merged);
                                        postSuccess(callback, merged);
                                    }

                                    @Override
                                    public void onError(Exception error) {
                                        hybridCache.put(cacheKey, safeTmoList);
                                        postSuccess(callback, safeTmoList);
                                    }
                                });
                            }

                            @Override
                            public void onError(Exception error) {
                                hybridCache.put(cacheKey, safeTmoList);
                                postSuccess(callback, safeTmoList);
                            }
                        });
                    } else {
                        hybridCache.put(cacheKey, safeTmoList);
                        postSuccess(callback, safeTmoList);
                    }
                }

                @Override
                public void onError(Exception error) {
                    Log.w(TAG, "Error en LectorTmo nativo, intentando fallback MangaDex", error);
                    fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
                }
            });
        } else {
            // Caso 2: Origen MangaDex (favoritos antiguos o navegación externa)
            // Primero intentamos buscar su slug en LectorTmo para conseguir los capítulos de LectorTmo
            if (mangaTitle != null && !mangaTitle.trim().isEmpty()) {
                lectorTmoRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new LectorTmoRepository.Callback<String>() {
                    @Override
                    public void onSuccess(String tmoSlug) {
                        if (tmoSlug != null && !tmoSlug.isEmpty()) {
                            lectorTmoRepository.getChapters(tmoSlug, new LectorTmoRepository.Callback<List<MangaChapter>>() {
                                @Override
                                public void onSuccess(List<MangaChapter> tmoChapters) {
                                    final List<MangaChapter> safeTmoList = (tmoChapters != null) ? tmoChapters : new ArrayList<>();
                                    // Mezclar con MangaDex y ManhuaTop
                                    mangaDexRepository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
                                        @Override
                                        public void onSuccess(List<MangaChapter> dexChapters) {
                                            completeWithManhuaTop(mangaId, mangaTitle, altTitles, safeTmoList, dexChapters, cacheKey, callback);
                                        }

                                        @Override
                                        public void onError(Exception error) {
                                            completeWithManhuaTop(mangaId, mangaTitle, altTitles, safeTmoList, null, cacheKey, callback);
                                        }
                                    });
                                }

                                @Override
                                public void onError(Exception error) {
                                    fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
                                }
                            });
                        } else {
                            fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
                        }
                    }

                    @Override
                    public void onError(Exception error) {
                        fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
                    }
                });
            } else {
                fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
            }
        }
    }

    private void completeWithManhuaTop(String mangaId, String mangaTitle, List<String> altTitles,
                                       List<MangaChapter> tmoList, List<MangaChapter> dexList,
                                       String cacheKey, Callback<List<MangaChapter>> callback) {
        if (mangaTitle == null || mangaTitle.trim().isEmpty()) {
            List<MangaChapter> merged = fuseChapters(tmoList, dexList, null);
            hybridCache.put(cacheKey, merged);
            postSuccess(callback, merged);
            return;
        }

        manhuaTopRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new ManhuaTopRepository.Callback<String>() {
            @Override
            public void onSuccess(String enSlug) {
                if (enSlug == null || enSlug.trim().isEmpty()) {
                    List<MangaChapter> merged = fuseChapters(tmoList, dexList, null);
                    hybridCache.put(cacheKey, merged);
                    postSuccess(callback, merged);
                    return;
                }

                manhuaTopRepository.getChapters(enSlug, new ManhuaTopRepository.Callback<List<MangaChapter>>() {
                    @Override
                    public void onSuccess(List<MangaChapter> enChapters) {
                        List<MangaChapter> merged = fuseChapters(tmoList, dexList, enChapters);
                        hybridCache.put(cacheKey, merged);
                        postSuccess(callback, merged);
                    }

                    @Override
                    public void onError(Exception error) {
                        List<MangaChapter> merged = fuseChapters(tmoList, dexList, null);
                        hybridCache.put(cacheKey, merged);
                        postSuccess(callback, merged);
                    }
                });
            }

            @Override
            public void onError(Exception error) {
                List<MangaChapter> merged = fuseChapters(tmoList, dexList, null);
                hybridCache.put(cacheKey, merged);
                postSuccess(callback, merged);
            }
        });
    }

    private void fallbackToMangaDex(String mangaId, String mangaTitle, List<String> altTitles,
                                    String cacheKey, Callback<List<MangaChapter>> callback) {
        mangaDexRepository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
            @Override
            public void onSuccess(List<MangaChapter> dexChapters) {
                completeWithManhuaTop(mangaId, mangaTitle, altTitles, null, dexChapters, cacheKey, callback);
            }

            @Override
            public void onError(Exception error) {
                // Último recurso: intentar ManhuaTop solo si hay título
                if (mangaTitle != null && !mangaTitle.trim().isEmpty()) {
                    manhuaTopRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new ManhuaTopRepository.Callback<String>() {
                        @Override
                        public void onSuccess(String enSlug) {
                            if (enSlug != null) {
                                manhuaTopRepository.getChapters(enSlug, new ManhuaTopRepository.Callback<List<MangaChapter>>() {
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
     * Algoritmo de Fusión Tri-Fuente con Prioridad Estricta:
     * 1. LectorTmo (Prioridad #1 Español): Prevalece siempre.
     * 2. MangaDex (Prioridad #2 Español): Cubre capítulos en español faltantes en LectorTmo.
     * 3. ManhuaTop (Prioridad #3 Inglés): Cubre capítulos no traducidos al español.
     */
    private List<MangaChapter> fuseChapters(List<MangaChapter> tmoList, List<MangaChapter> dexList, List<MangaChapter> enList) {
        Map<String, MangaChapter> map = new LinkedHashMap<>();
        List<MangaChapter> unnumbered = new ArrayList<>();

        // 1. Agregar capítulos de LectorTmo
        if (tmoList != null) {
            for (MangaChapter ch : tmoList) {
                String num = ch.getChapterNumber();
                if (num == null || num.trim().isEmpty() || "-".equals(num.trim())) {
                    unnumbered.add(ch);
                    continue;
                }
                String key = normalizeNumber(num);
                map.put(key, ch);
            }
        }

        // 2. Agregar capítulos de MangaDex solo si no existen en LectorTmo
        if (dexList != null) {
            for (MangaChapter ch : dexList) {
                String num = ch.getChapterNumber();
                if (num == null || num.trim().isEmpty() || "-".equals(num.trim())) {
                    if (map.isEmpty()) unnumbered.add(ch);
                    continue;
                }
                String key = normalizeNumber(num);
                if (!map.containsKey(key)) {
                    map.put(key, ch);
                }
            }
        }

        // 3. Agregar capítulos de ManhuaTop solo si no existen en español
        if (enList != null) {
            for (MangaChapter ch : enList) {
                String num = ch.getChapterNumber();
                if (num == null || num.trim().isEmpty() || "-".equals(num.trim())) {
                    continue;
                }
                String key = normalizeNumber(num);
                if (!map.containsKey(key)) {
                    ch.setFallbackEnglish(true);
                    map.put(key, ch);
                }
            }
        }

        // 4. Ordenar numéricamente ascendente (1, 2, 3...)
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
