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
 * - OnfMangas (onfmangas.com), LectorMangasLat (lector-mangas.lat) y LectorTmo (lectortmo.vip) como fuentes primarias #1 (Español).
 * - MangaDex como fuente secundaria de respaldo #2 (Español).
 * - ManhuaTop como fuente terciaria de complemento automático para capítulos no traducidos #3 (Inglés).
 * - Deduplicación estricta con precedencia absoluta del español.
 */
public class HybridMangaRepository {

    private static final String TAG = "HybridMangaRepository";
    private static volatile HybridMangaRepository instance;

    private final OnfMangasRepository onfMangasRepository;
    private final LectorMangasLatRepository lectorMangasLatRepository;
    private final LectorTmoRepository lectorTmoRepository;
    private final MangaDexRepository mangaDexRepository;
    private final ManhuaTopRepository manhuaTopRepository;
    private final Handler mainHandler;

    // Caché en memoria para listas híbridas
    private final Map<String, List<MangaChapter>> hybridCache = new ConcurrentHashMap<>();

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
        default boolean isCurrent() { return true; }
    }

    private HybridMangaRepository() {
        this.onfMangasRepository = OnfMangasRepository.getInstance();
        this.lectorMangasLatRepository = LectorMangasLatRepository.getInstance();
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
     * Obtiene la lista combinada y optimizada de capítulos con prioridad máxima en español:
     * 1. Si el mangaId es de OnfMangas (onf_...), consulta OnfMangas directamente.
     * 2. Si el mangaId es de LectorMangasLat (lat_...), consulta LectorMangasLat directamente.
     * 3. Si el mangaId es de LectorTmo (tmo_...), consulta LectorTmo directamente.
     * 4. Si es de MangaDex (o búsqueda general), busca primero en OnfMangas, LectorMangasLat y LectorTmo
     *    para garantizar que títulos como Koori no Jouheki traigan todos sus capítulos en español.
     * 5. Complementa con MangaDex y ManhuaTop para capítulos faltantes.
     */
    public void getHybridChapters(String mangaId, String mangaTitle, List<String> altTitles, Callback<List<MangaChapter>> callback) {
        if (callback == null || !callback.isCurrent()) return;
        String cacheKey = "hybrid_" + mangaId;
        if (hybridCache.containsKey(cacheKey)) {
            postSuccess(callback, hybridCache.get(cacheKey));
            return;
        }

        boolean isOnf = (mangaId != null && mangaId.startsWith("onf_"));
        boolean isLat = (mangaId != null && mangaId.startsWith("lat_"));
        boolean isTmo = (mangaId != null && mangaId.startsWith("tmo_"));

        if (isOnf) {
            // Caso 1: Origen nativo OnfMangas (ej. koori-no-jouheki con 99+ caps hasta 106.00)
            String onfSlug = mangaId.substring(4);
            onfMangasRepository.getChapters(onfSlug, new OnfMangasRepository.Callback<List<MangaChapter>>() {
                @Override
                public void onSuccess(List<MangaChapter> onfChapters) {
                    if (!callback.isCurrent()) return;
                    final List<MangaChapter> safeOnfList = (onfChapters != null) ? onfChapters : new ArrayList<>();
                    completeWithEnglishFallback(mangaId, mangaTitle, altTitles, safeOnfList, cacheKey, callback);
                }

                @Override
                public void onError(Exception error) {
                    if (!callback.isCurrent()) return;
                    Log.w(TAG, "Error en OnfMangas nativo, probando LectorMangasLat", error);
                    tryLectorMangasLatFallback(mangaId, mangaTitle, altTitles, cacheKey, callback);
                }
            });
        } else if (isLat) {
            // Caso 2: Origen nativo LectorMangasLat
            String latSlug = mangaId.substring(4);
            lectorMangasLatRepository.getChapters(latSlug, new LectorMangasLatRepository.Callback<List<MangaChapter>>() {
                @Override
                public void onSuccess(List<MangaChapter> latChapters) {
                    if (!callback.isCurrent()) return;
                    final List<MangaChapter> safeLatList = (latChapters != null) ? latChapters : new ArrayList<>();
                    completeWithEnglishFallback(mangaId, mangaTitle, altTitles, safeLatList, cacheKey, callback);
                }

                @Override
                public void onError(Exception error) {
                    if (!callback.isCurrent()) return;
                    Log.w(TAG, "Error en LectorMangasLat nativo, probando OnfMangas", error);
                    tryOnfMangasFallback(mangaId, mangaTitle, altTitles, cacheKey, callback);
                }
            });
        } else if (isTmo) {
            // Caso 3: Origen nativo LectorTmo
            String tmoSlug = mangaId.substring(4);
            lectorTmoRepository.getChapters(tmoSlug, new LectorTmoRepository.Callback<List<MangaChapter>>() {
                @Override
                public void onSuccess(List<MangaChapter> tmoChapters) {
                    if (!callback.isCurrent()) return;
                    final List<MangaChapter> safeTmoList = (tmoChapters != null) ? tmoChapters : new ArrayList<>();
                    completeWithEnglishFallback(mangaId, mangaTitle, altTitles, safeTmoList, cacheKey, callback);
                }

                @Override
                public void onError(Exception error) {
                    if (!callback.isCurrent()) return;
                    Log.w(TAG, "Error en LectorTmo nativo, probando OnfMangas", error);
                    tryOnfMangasFallback(mangaId, mangaTitle, altTitles, cacheKey, callback);
                }
            });
        } else {
            // Caso 4: Origen MangaDex u otra fuente
            // Paso A: Buscar slug en OnfMangas primero (fuente más completa en español)
            if (mangaTitle != null && !mangaTitle.trim().isEmpty()) {
                onfMangasRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new OnfMangasRepository.Callback<String>() {
                    @Override
                    public void onSuccess(String onfSlug) {
                        if (!callback.isCurrent()) return;
                        if (onfSlug != null && !onfSlug.isEmpty()) {
                            onfMangasRepository.getChapters(onfSlug, new OnfMangasRepository.Callback<List<MangaChapter>>() {
                                @Override
                                public void onSuccess(List<MangaChapter> onfChapters) {
                                    if (!callback.isCurrent()) return;
                                    final List<MangaChapter> safeOnfList = (onfChapters != null) ? onfChapters : new ArrayList<>();
                                    mangaDexRepository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
                                        @Override
                                        public void onSuccess(List<MangaChapter> dexChapters) {
                                            if (!callback.isCurrent()) return;
                                            List<MangaChapter> merged = fuseChapters(safeOnfList, null, null, dexChapters, null);
                                            completeWithEnglishFallback(mangaId, mangaTitle, altTitles, merged, cacheKey, callback);
                                        }

                                        @Override
                                        public void onError(Exception error) {
                                            if (!callback.isCurrent()) return;
                                            completeWithEnglishFallback(mangaId, mangaTitle, altTitles, safeOnfList, cacheKey, callback);
                                        }
                                    });
                                }

                                @Override
                                public void onError(Exception error) {
                                    if (!callback.isCurrent()) return;
                                    tryLectorMangasLatForExternal(mangaId, mangaTitle, altTitles, cacheKey, callback);
                                }
                            });
                        } else {
                            tryLectorMangasLatForExternal(mangaId, mangaTitle, altTitles, cacheKey, callback);
                        }
                    }

                    @Override
                    public void onError(Exception error) {
                        if (!callback.isCurrent()) return;
                        tryLectorMangasLatForExternal(mangaId, mangaTitle, altTitles, cacheKey, callback);
                    }
                });
            } else {
                fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
            }
        }
    }

    private void tryLectorMangasLatForExternal(String mangaId, String mangaTitle, List<String> altTitles,
                                              String cacheKey, Callback<List<MangaChapter>> callback) {
        lectorMangasLatRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new LectorMangasLatRepository.Callback<String>() {
            @Override
            public void onSuccess(String latSlug) {
                if (!callback.isCurrent()) return;
                if (latSlug != null && !latSlug.isEmpty()) {
                    lectorMangasLatRepository.getChapters(latSlug, new LectorMangasLatRepository.Callback<List<MangaChapter>>() {
                        @Override
                        public void onSuccess(List<MangaChapter> latChapters) {
                            if (!callback.isCurrent()) return;
                            final List<MangaChapter> safeLatList = (latChapters != null) ? latChapters : new ArrayList<>();
                            mangaDexRepository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
                                @Override
                                public void onSuccess(List<MangaChapter> dexChapters) {
                                    if (!callback.isCurrent()) return;
                                    List<MangaChapter> merged = fuseChapters(null, safeLatList, null, dexChapters, null);
                                    completeWithEnglishFallback(mangaId, mangaTitle, altTitles, merged, cacheKey, callback);
                                }

                                @Override
                                public void onError(Exception error) {
                                    if (!callback.isCurrent()) return;
                                    completeWithEnglishFallback(mangaId, mangaTitle, altTitles, safeLatList, cacheKey, callback);
                                }
                            });
                        }

                        @Override
                        public void onError(Exception error) {
                            if (!callback.isCurrent()) return;
                            tryLectorTmoForExternal(mangaId, mangaTitle, altTitles, cacheKey, callback);
                        }
                    });
                } else {
                    tryLectorTmoForExternal(mangaId, mangaTitle, altTitles, cacheKey, callback);
                }
            }

            @Override
            public void onError(Exception error) {
                if (!callback.isCurrent()) return;
                tryLectorTmoForExternal(mangaId, mangaTitle, altTitles, cacheKey, callback);
            }
        });
    }

    private void tryLectorTmoForExternal(String mangaId, String mangaTitle, List<String> altTitles,
                                         String cacheKey, Callback<List<MangaChapter>> callback) {
        lectorTmoRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new LectorTmoRepository.Callback<String>() {
            @Override
            public void onSuccess(String tmoSlug) {
                if (!callback.isCurrent()) return;
                if (tmoSlug != null && !tmoSlug.isEmpty()) {
                    lectorTmoRepository.getChapters(tmoSlug, new LectorTmoRepository.Callback<List<MangaChapter>>() {
                        @Override
                        public void onSuccess(List<MangaChapter> tmoChapters) {
                            if (!callback.isCurrent()) return;
                            final List<MangaChapter> safeTmoList = (tmoChapters != null) ? tmoChapters : new ArrayList<>();
                            mangaDexRepository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
                                @Override
                                public void onSuccess(List<MangaChapter> dexChapters) {
                                    if (!callback.isCurrent()) return;
                                    List<MangaChapter> merged = fuseChapters(safeTmoList, null, dexChapters, null);
                                    completeWithEnglishFallback(mangaId, mangaTitle, altTitles, merged, cacheKey, callback);
                                }

                                @Override
                                public void onError(Exception error) {
                                    if (!callback.isCurrent()) return;
                                    completeWithEnglishFallback(mangaId, mangaTitle, altTitles, safeTmoList, cacheKey, callback);
                                }
                            });
                        }

                        @Override
                        public void onError(Exception error) {
                            if (!callback.isCurrent()) return;
                            fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
                        }
                    });
                } else {
                    fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
                }
            }

            @Override
            public void onError(Exception error) {
                if (!callback.isCurrent()) return;
                fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
            }
        });
    }

    private void tryOnfMangasFallback(String mangaId, String mangaTitle, List<String> altTitles,
                                      String cacheKey, Callback<List<MangaChapter>> callback) {
        if (mangaTitle != null && !mangaTitle.trim().isEmpty()) {
            onfMangasRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new OnfMangasRepository.Callback<String>() {
                @Override
                public void onSuccess(String onfSlug) {
                    if (!callback.isCurrent()) return;
                    if (onfSlug != null && !onfSlug.isEmpty()) {
                        onfMangasRepository.getChapters(onfSlug, new OnfMangasRepository.Callback<List<MangaChapter>>() {
                            @Override
                            public void onSuccess(List<MangaChapter> chapters) {
                                if (!callback.isCurrent()) return;
                                completeWithEnglishFallback(mangaId, mangaTitle, altTitles, chapters, cacheKey, callback);
                            }

                            @Override
                            public void onError(Exception error) {
                                if (!callback.isCurrent()) return;
                                tryLectorMangasLatFallback(mangaId, mangaTitle, altTitles, cacheKey, callback);
                            }
                        });
                    } else {
                        tryLectorMangasLatFallback(mangaId, mangaTitle, altTitles, cacheKey, callback);
                    }
                }

                @Override
                public void onError(Exception error) {
                    if (!callback.isCurrent()) return;
                    tryLectorMangasLatFallback(mangaId, mangaTitle, altTitles, cacheKey, callback);
                }
            });
        } else {
            fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
        }
    }

    private void tryLectorTmoFallback(String mangaId, String mangaTitle, List<String> altTitles,
                                     String cacheKey, Callback<List<MangaChapter>> callback) {
        if (mangaTitle != null && !mangaTitle.trim().isEmpty()) {
            lectorTmoRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new LectorTmoRepository.Callback<String>() {
                @Override
                public void onSuccess(String tmoSlug) {
                    if (!callback.isCurrent()) return;
                    if (tmoSlug != null && !tmoSlug.isEmpty()) {
                        lectorTmoRepository.getChapters(tmoSlug, new LectorTmoRepository.Callback<List<MangaChapter>>() {
                            @Override
                            public void onSuccess(List<MangaChapter> chapters) {
                                if (!callback.isCurrent()) return;
                                completeWithEnglishFallback(mangaId, mangaTitle, altTitles, chapters, cacheKey, callback);
                            }

                            @Override
                            public void onError(Exception error) {
                                if (!callback.isCurrent()) return;
                                fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
                            }
                        });
                    } else {
                        fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
                    }
                }

                @Override
                public void onError(Exception error) {
                    if (!callback.isCurrent()) return;
                    fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
                }
            });
        } else {
            fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
        }
    }

    private void tryLectorMangasLatFallback(String mangaId, String mangaTitle, List<String> altTitles,
                                           String cacheKey, Callback<List<MangaChapter>> callback) {
        if (mangaTitle != null && !mangaTitle.trim().isEmpty()) {
            lectorMangasLatRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new LectorMangasLatRepository.Callback<String>() {
                @Override
                public void onSuccess(String latSlug) {
                    if (!callback.isCurrent()) return;
                    if (latSlug != null && !latSlug.isEmpty()) {
                        lectorMangasLatRepository.getChapters(latSlug, new LectorMangasLatRepository.Callback<List<MangaChapter>>() {
                            @Override
                            public void onSuccess(List<MangaChapter> chapters) {
                                if (!callback.isCurrent()) return;
                                completeWithEnglishFallback(mangaId, mangaTitle, altTitles, chapters, cacheKey, callback);
                            }

                            @Override
                            public void onError(Exception error) {
                                if (!callback.isCurrent()) return;
                                tryLectorTmoFallback(mangaId, mangaTitle, altTitles, cacheKey, callback);
                            }
                        });
                    } else {
                        tryLectorTmoFallback(mangaId, mangaTitle, altTitles, cacheKey, callback);
                    }
                }

                @Override
                public void onError(Exception error) {
                    if (!callback.isCurrent()) return;
                    tryLectorTmoFallback(mangaId, mangaTitle, altTitles, cacheKey, callback);
                }
            });
        } else {
            fallbackToMangaDex(mangaId, mangaTitle, altTitles, cacheKey, callback);
        }
    }

    private void completeWithEnglishFallback(String mangaId, String mangaTitle, List<String> altTitles,
                                             List<MangaChapter> currentList, String cacheKey,
                                             Callback<List<MangaChapter>> callback) {
        final List<MangaChapter> safeList = (currentList != null) ? currentList : new ArrayList<>();

        if (mangaTitle == null || mangaTitle.trim().isEmpty()) {
            hybridCache.put(cacheKey, safeList);
            postSuccess(callback, safeList);
            return;
        }

        manhuaTopRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new ManhuaTopRepository.Callback<String>() {
            @Override
            public void onSuccess(String enSlug) {
                if (!callback.isCurrent()) return;
                if (enSlug == null || enSlug.trim().isEmpty()) {
                    hybridCache.put(cacheKey, safeList);
                    postSuccess(callback, safeList);
                    return;
                }

                manhuaTopRepository.getChapters(enSlug, new ManhuaTopRepository.Callback<List<MangaChapter>>() {
                    @Override
                    public void onSuccess(List<MangaChapter> enChapters) {
                        if (!callback.isCurrent()) return;
                        List<MangaChapter> merged = fuseChapters(safeList, null, null, enChapters);
                        hybridCache.put(cacheKey, merged);
                        postSuccess(callback, merged);
                    }

                    @Override
                    public void onError(Exception error) {
                        if (!callback.isCurrent()) return;
                        hybridCache.put(cacheKey, safeList);
                        postSuccess(callback, safeList);
                    }
                });
            }

            @Override
            public void onError(Exception error) {
                if (!callback.isCurrent()) return;
                hybridCache.put(cacheKey, safeList);
                postSuccess(callback, safeList);
            }
        });
    }

    private void fallbackToMangaDex(String mangaId, String mangaTitle, List<String> altTitles,
                                    String cacheKey, Callback<List<MangaChapter>> callback) {
        mangaDexRepository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
            @Override
            public void onSuccess(List<MangaChapter> dexChapters) {
                if (!callback.isCurrent()) return;
                completeWithEnglishFallback(mangaId, mangaTitle, altTitles, dexChapters, cacheKey, callback);
            }

            @Override
            public void onError(Exception error) {
                if (!callback.isCurrent()) return;
                if (mangaTitle != null && !mangaTitle.trim().isEmpty()) {
                    manhuaTopRepository.getSlugForManga(mangaId, mangaTitle, altTitles, new ManhuaTopRepository.Callback<String>() {
                        @Override
                        public void onSuccess(String enSlug) {
                            if (!callback.isCurrent()) return;
                            if (enSlug != null) {
                                manhuaTopRepository.getChapters(enSlug, new ManhuaTopRepository.Callback<List<MangaChapter>>() {
                                    @Override
                                    public void onSuccess(List<MangaChapter> enChapters) {
                                        if (!callback.isCurrent()) return;
                                        if (enChapters != null && !enChapters.isEmpty()) {
                                            hybridCache.put(cacheKey, enChapters);
                                            postSuccess(callback, enChapters);
                                        } else {
                                            postError(callback, error);
                                        }
                                    }

                                    @Override
                                    public void onError(Exception e) {
                                        if (!callback.isCurrent()) return;
                                        postError(callback, error);
                                    }
                                });
                            } else {
                                postError(callback, error);
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            if (!callback.isCurrent()) return;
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
     * Algoritmo de Fusión con Prioridad Estricta en Español:
     * 1. OnfMangas, LectorMangasLat y LectorTmo: Prevalecen siempre.
     * 2. MangaDex: Cubre capítulos faltantes en español.
     * 3. ManhuaTop: Cubre capítulos aún no traducidos al español.
     */
    private List<MangaChapter> fuseChapters(List<MangaChapter> onfEs, List<MangaChapter> latEs,
                                            List<MangaChapter> tmoEs, List<MangaChapter> dexList,
                                            List<MangaChapter> enList) {
        Map<String, MangaChapter> map = new LinkedHashMap<>();
        List<MangaChapter> unnumbered = new ArrayList<>();

        // 1. OnfMangas (Español)
        addChaptersToMap(onfEs, map, unnumbered, false);

        // 2. LectorMangasLat (Español)
        addChaptersToMap(latEs, map, unnumbered, false);

        // 3. LectorTmo (Español)
        addChaptersToMap(tmoEs, map, unnumbered, false);

        // 4. MangaDex (Español)
        addChaptersToMap(dexList, map, unnumbered, false);

        // 5. ManhuaTop (Inglés)
        addChaptersToMap(enList, map, unnumbered, true);

        // Ordenar numéricamente ascendente (1, 2, 3...)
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

    private void addChaptersToMap(List<MangaChapter> list, Map<String, MangaChapter> map,
                                  List<MangaChapter> unnumbered, boolean isEnglishFallback) {
        if (list == null) return;
        for (MangaChapter ch : list) {
            String num = ch.getChapterNumber();
            if (num == null || num.trim().isEmpty() || "-".equals(num.trim())) {
                if (!isEnglishFallback) unnumbered.add(ch);
                continue;
            }
            String key = normalizeNumber(num);
            if (!map.containsKey(key)) {
                if (isEnglishFallback) {
                    ch.setFallbackEnglish(true);
                }
                map.put(key, ch);
            }
        }
    }

    private List<MangaChapter> fuseChapters(List<MangaChapter> primaryEs, List<MangaChapter> secondaryEs,
                                            List<MangaChapter> dexList, List<MangaChapter> enList) {
        return fuseChapters(primaryEs, secondaryEs, null, dexList, enList);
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
        mainHandler.post(() -> { if (callback.isCurrent()) callback.onSuccess(result); });
    }

    private <T> void postError(Callback<T> callback, Exception error) {
        if (callback == null) return;
        mainHandler.post(() -> { if (callback.isCurrent()) callback.onError(error); });
    }
}
