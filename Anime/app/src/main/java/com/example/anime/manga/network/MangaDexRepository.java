package com.example.anime.manga.network;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaDetail;
import com.example.anime.manga.models.MangaItem;
import com.example.anime.manga.models.MangaPageList;
import com.example.anime.manga.models.dto.AtHomeResponseDto;
import com.example.anime.manga.models.dto.ChapterDto;
import com.example.anime.manga.models.dto.ChapterListResponseDto;
import com.example.anime.manga.models.dto.MangaDto;
import com.example.anime.manga.models.dto.MangaListResponseDto;
import com.example.anime.manga.models.dto.RelationshipDto;
import com.example.anime.manga.models.dto.SingleMangaResponseDto;
import com.example.anime.utils.GsonInstance;
import com.google.gson.Gson;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Repositorio central para interactuar con la API de MangaDex.
 * Incluye caché en memoria con TTL para reducir peticiones y proteger contra baneos.
 */
public class MangaDexRepository {

    private static final String TAG = "MangaDexRepository";
    private static volatile MangaDexRepository instance;

    private final OkHttpClient httpClient;
    private final Gson gson;
    private final ExecutorService executor;
    private final Handler mainHandler;

    // Caché en memoria con TTL
    private static final long LIST_CACHE_TTL_MS = 25 * 60 * 1000L; // 25 min
    private static final long DETAIL_CACHE_TTL_MS = 60 * 60 * 1000L; // 60 min
    private final Map<String, CacheEntry<List<MangaItem>>> listCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<MangaDetail>> detailCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<List<MangaChapter>>> chapterCache = new ConcurrentHashMap<>();

    private static class CacheEntry<T> {
        final T data;
        final long timestamp;

        CacheEntry(T data) {
            this.data = data;
            this.timestamp = System.currentTimeMillis();
        }

        boolean isValid(long ttl) {
            return (System.currentTimeMillis() - timestamp) < ttl;
        }
    }

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
    }

    private MangaDexRepository() {
        this.httpClient = MangaDexClient.getClient();
        this.gson = GsonInstance.getInstance();
        this.executor = Executors.newFixedThreadPool(2);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static MangaDexRepository getInstance() {
        if (instance == null) {
            synchronized (MangaDexRepository.class) {
                if (instance == null) {
                    instance = new MangaDexRepository();
                }
            }
        }
        return instance;
    }

    /**
     * Mangas más populares / seguidos en español
     */
    public void getPopularManga(int limit, int offset, Callback<List<MangaItem>> callback) {
        String cacheKey = "popular_" + limit + "_" + offset;
        CacheEntry<List<MangaItem>> entry = listCache.get(cacheKey);
        if (entry != null && entry.isValid(LIST_CACHE_TTL_MS)) {
            postSuccess(callback, entry.data);
            return;
        }

        String url = MangaDexClient.BASE_URL + "/manga?order[followedCount]=desc"
                + "&limit=" + limit + "&offset=" + offset
                + "&includes[]=cover_art"
                + "&hasAvailableChapters=true"
                + "&availableTranslatedLanguage[]=es&availableTranslatedLanguage[]=es-la"
                + "&contentRating[]=safe&contentRating[]=suggestive";

        fetchMangaList(url, cacheKey, callback);
    }

    /**
     * Mangas en emisión con capítulos recientes
     */
    public void getOngoingManga(int limit, int offset, Callback<List<MangaItem>> callback) {
        String cacheKey = "ongoing_" + limit + "_" + offset;
        CacheEntry<List<MangaItem>> entry = listCache.get(cacheKey);
        if (entry != null && entry.isValid(LIST_CACHE_TTL_MS)) {
            postSuccess(callback, entry.data);
            return;
        }

        String url = MangaDexClient.BASE_URL + "/manga?status[]=ongoing&order[latestUploadedChapter]=desc"
                + "&limit=" + limit + "&offset=" + offset
                + "&includes[]=cover_art"
                + "&hasAvailableChapters=true"
                + "&availableTranslatedLanguage[]=es&availableTranslatedLanguage[]=es-la"
                + "&contentRating[]=safe&contentRating[]=suggestive";

        fetchMangaList(url, cacheKey, callback);
    }

    /**
     * Mangas mejor valorados
     */
    public void getTopRatedManga(int limit, int offset, Callback<List<MangaItem>> callback) {
        String cacheKey = "top_rated_" + limit + "_" + offset;
        CacheEntry<List<MangaItem>> entry = listCache.get(cacheKey);
        if (entry != null && entry.isValid(LIST_CACHE_TTL_MS)) {
            postSuccess(callback, entry.data);
            return;
        }

        String url = MangaDexClient.BASE_URL + "/manga?order[rating]=desc"
                + "&limit=" + limit + "&offset=" + offset
                + "&includes[]=cover_art"
                + "&hasAvailableChapters=true"
                + "&availableTranslatedLanguage[]=es&availableTranslatedLanguage[]=es-la"
                + "&contentRating[]=safe&contentRating[]=suggestive";

        fetchMangaList(url, cacheKey, callback);
    }

    /**
     * Mangas recién agregados
     */
    public void getRecentManga(int limit, int offset, Callback<List<MangaItem>> callback) {
        String cacheKey = "recent_" + limit + "_" + offset;
        CacheEntry<List<MangaItem>> entry = listCache.get(cacheKey);
        if (entry != null && entry.isValid(LIST_CACHE_TTL_MS)) {
            postSuccess(callback, entry.data);
            return;
        }

        String url = MangaDexClient.BASE_URL + "/manga?order[createdAt]=desc"
                + "&limit=" + limit + "&offset=" + offset
                + "&includes[]=cover_art"
                + "&hasAvailableChapters=true"
                + "&availableTranslatedLanguage[]=es&availableTranslatedLanguage[]=es-la"
                + "&contentRating[]=safe&contentRating[]=suggestive";

        fetchMangaList(url, cacheKey, callback);
    }

    /**
     * Búsqueda por título en español o general
     */
    public void searchManga(String query, int limit, int offset, Callback<List<MangaItem>> callback) {
        String encodedQuery;
        try {
            encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            encodedQuery = query;
        }

        String cacheKey = "search_" + encodedQuery + "_" + limit + "_" + offset;
        CacheEntry<List<MangaItem>> entry = listCache.get(cacheKey);
        if (entry != null && entry.isValid(LIST_CACHE_TTL_MS)) {
            postSuccess(callback, entry.data);
            return;
        }

        String url = MangaDexClient.BASE_URL + "/manga?title=" + encodedQuery
                + "&limit=" + limit + "&offset=" + offset
                + "&includes[]=cover_art"
                + "&availableTranslatedLanguage[]=es&availableTranslatedLanguage[]=es-la"
                + "&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica";

        fetchMangaList(url, cacheKey, callback);
    }

    /**
     * Detalle completo de un Manga por su ID
     */
    public void getMangaDetail(String mangaId, Callback<MangaDetail> callback) {
        String cacheKey = "detail_" + mangaId;
        CacheEntry<MangaDetail> entry = detailCache.get(cacheKey);
        if (entry != null && entry.isValid(DETAIL_CACHE_TTL_MS)) {
            postSuccess(callback, entry.data);
            return;
        }

        executor.execute(() -> {
            String url = MangaDexClient.BASE_URL + "/manga/" + mangaId
                    + "?includes[]=cover_art&includes[]=author&includes[]=artist";

            Request request = new Request.Builder().url(url).build();
            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    throw new IOException("Error HTTP " + response.code());
                }
                ResponseBody body = response.body();
                if (body == null) throw new IOException("Respuesta vacía");

                SingleMangaResponseDto dto = gson.fromJson(body.charStream(), SingleMangaResponseDto.class);
                if (dto == null || dto.data == null) {
                    throw new IOException("Datos no encontrados");
                }

                MangaDetail detail = mapToDetail(dto.data);
                detailCache.put(cacheKey, new CacheEntry<>(detail));
                postSuccess(callback, detail);
            } catch (Exception e) {
                Log.e(TAG, "Error obteniendo detalle de manga " + mangaId, e);
                postError(callback, e);
            }
        });
    }

    /**
     * Lista de capítulos para un manga
     */
    public void getChapters(String mangaId, Callback<List<MangaChapter>> callback) {
        String cacheKey = "chapters_" + mangaId;
        CacheEntry<List<MangaChapter>> entry = chapterCache.get(cacheKey);
        if (entry != null && entry.isValid(LIST_CACHE_TTL_MS)) {
            postSuccess(callback, entry.data);
            return;
        }

        executor.execute(() -> {
            String url = MangaDexClient.BASE_URL + "/manga/" + mangaId + "/feed"
                    + "?translatedLanguage[]=es&translatedLanguage[]=es-la"
                    + "&order[chapter]=asc&limit=100"
                    + "&includes[]=scanlation_group";

            Request request = new Request.Builder().url(url).build();
            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    throw new IOException("Error HTTP " + response.code());
                }
                ResponseBody body = response.body();
                if (body == null) throw new IOException("Respuesta vacía");

                ChapterListResponseDto dto = gson.fromJson(body.charStream(), ChapterListResponseDto.class);
                List<MangaChapter> rawChapters = new ArrayList<>();
                if (dto != null && dto.data != null) {
                    for (ChapterDto chDto : dto.data) {
                        rawChapters.add(mapToChapter(chDto));
                    }
                }

                // Filtrar duplicados para dejar estrictamente una versión por número (1, 2, 3, 4...)
                List<MangaChapter> chapters = deduplicateChapters(rawChapters);

                chapterCache.put(cacheKey, new CacheEntry<>(chapters));
                postSuccess(callback, chapters);
            } catch (Exception e) {
                Log.e(TAG, "Error obteniendo capítulos de manga " + mangaId, e);
                postError(callback, e);
            }
        });
    }

    /**
     * Filtra capítulos repetidos (ej. varios 1, 1, 1) y garantiza orden limpio 1, 2, 3, 4...
     */
    private List<MangaChapter> deduplicateChapters(List<MangaChapter> rawList) {
        if (rawList == null || rawList.isEmpty()) return new ArrayList<>();

        Map<String, MangaChapter> uniqueMap = new LinkedHashMap<>();
        List<MangaChapter> withoutNumber = new ArrayList<>();

        for (MangaChapter newCh : rawList) {
            String num = newCh.getChapterNumber();
            if (num == null || num.trim().isEmpty() || "-".equals(num.trim())) {
                withoutNumber.add(newCh);
                continue;
            }

            String key = normalizeChapterNumber(num);

            if (!uniqueMap.containsKey(key)) {
                uniqueMap.put(key, newCh);
            } else {
                MangaChapter existing = uniqueMap.get(key);
                if (existing != null) {
                    // Si el existente es externo y el nuevo es scan interno, preferir el interno
                    if (existing.isExternal() && !newCh.isExternal()) {
                        uniqueMap.put(key, newCh);
                    } else if (!existing.isExternal() && !newCh.isExternal()) {
                        // Si ambos son internos, preferir el que tenga más páginas o título descriptivo
                        if (newCh.getPagesCount() > existing.getPagesCount()) {
                            uniqueMap.put(key, newCh);
                        } else if (newCh.getPagesCount() == existing.getPagesCount()
                                && (existing.getTitle() == null || existing.getTitle().isEmpty())
                                && (newCh.getTitle() != null && !newCh.getTitle().isEmpty())) {
                            uniqueMap.put(key, newCh);
                        }
                    }
                }
            }
        }

        List<MangaChapter> deduplicated = new ArrayList<>(uniqueMap.values());

        // Ordenar numéricamente (1, 2, 3, 4...)
        Collections.sort(deduplicated, (c1, c2) -> {
            try {
                double n1 = Double.parseDouble(c1.getChapterNumber().trim());
                double n2 = Double.parseDouble(c2.getChapterNumber().trim());
                return Double.compare(n1, n2);
            } catch (Exception ignored) {
                return c1.getChapterNumber().compareToIgnoreCase(c2.getChapterNumber());
            }
        });

        deduplicated.addAll(withoutNumber);
        return deduplicated;
    }

    private String normalizeChapterNumber(String num) {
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
     * Páginas de un capítulo listas para el reader (sin duplicados)
     */
    public void getChapterPages(String chapterId, boolean forceOriginalQuality, Callback<MangaPageList> callback) {
        executor.execute(() -> {
            String url = MangaDexClient.BASE_URL + "/at-home/server/" + chapterId;
            Request request = new Request.Builder().url(url).build();
            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    throw new IOException("Error HTTP " + response.code());
                }
                ResponseBody body = response.body();
                if (body == null) throw new IOException("Respuesta vacía");

                AtHomeResponseDto dto = gson.fromJson(body.charStream(), AtHomeResponseDto.class);
                if (dto == null || dto.chapter == null || dto.baseUrl == null) {
                    throw new IOException("Datos de entrega de páginas no válidos");
                }

                String baseUrl = dto.baseUrl;
                String hash = dto.chapter.hash;
                boolean useDataSaver = !forceOriginalQuality && dto.chapter.dataSaver != null && !dto.chapter.dataSaver.isEmpty();
                List<String> files = useDataSaver ? dto.chapter.dataSaver : dto.chapter.data;
                String qualityPath = useDataSaver ? "data-saver" : "data";

                List<String> pageUrls = new ArrayList<>();
                if (files != null) {
                    Set<String> seen = new HashSet<>();
                    for (String file : files) {
                        if (file != null && !file.trim().isEmpty() && seen.add(file.trim())) {
                            pageUrls.add(baseUrl + "/" + qualityPath + "/" + hash + "/" + file.trim());
                        }
                    }
                }

                MangaPageList pageList = new MangaPageList(chapterId, baseUrl, hash, pageUrls, useDataSaver);
                postSuccess(callback, pageList);
            } catch (Exception e) {
                Log.e(TAG, "Error obteniendo páginas para capítulo " + chapterId, e);
                postError(callback, e);
            }
        });
    }

    // --- Métodos privados de mapeo y consulta ---

    private void fetchMangaList(String url, String cacheKey, Callback<List<MangaItem>> callback) {
        executor.execute(() -> {
            Request request = new Request.Builder().url(url).build();
            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    throw new IOException("Error HTTP " + response.code());
                }
                ResponseBody body = response.body();
                if (body == null) throw new IOException("Respuesta vacía");

                MangaListResponseDto dto = gson.fromJson(body.charStream(), MangaListResponseDto.class);
                List<MangaItem> items = new ArrayList<>();
                if (dto != null && dto.data != null) {
                    for (MangaDto mDto : dto.data) {
                        items.add(mapToItem(mDto));
                    }
                }

                listCache.put(cacheKey, new CacheEntry<>(items));
                postSuccess(callback, items);
            } catch (Exception e) {
                Log.e(TAG, "Error consultando lista de mangas: " + url, e);
                postError(callback, e);
            }
        });
    }

    private MangaItem mapToItem(MangaDto dto) {
        MangaItem item = new MangaItem();
        item.setId(dto.id);
        item.setTitle(resolveTitle(dto.attributes != null ? dto.attributes.title : null));
        item.setDescription(resolveDescription(dto.attributes != null ? dto.attributes.description : null));
        item.setStatus(dto.attributes != null ? dto.attributes.status : "");
        item.setYear(dto.attributes != null && dto.attributes.year != null ? String.valueOf(dto.attributes.year) : "");

        String coverFileName = extractCoverFileName(dto.relationships);
        if (coverFileName != null && !coverFileName.isEmpty()) {
            item.setCoverUrl(MangaDexClient.COVERS_BASE_URL + "/" + dto.id + "/" + coverFileName + ".256.jpg");
        }

        if (dto.attributes != null && dto.attributes.tags != null) {
            List<String> tagNames = new ArrayList<>();
            for (MangaDto.TagDto tag : dto.attributes.tags) {
                if (tag.attributes != null && tag.attributes.name != null) {
                    String tagName = tag.attributes.name.get("es");
                    if (tagName == null) tagName = tag.attributes.name.get("en");
                    if (tagName != null) tagNames.add(tagName);
                }
            }
            item.setTags(tagNames);
        }

        return item;
    }

    private MangaDetail mapToDetail(MangaDto dto) {
        MangaDetail detail = new MangaDetail();
        detail.setId(dto.id);
        detail.setTitle(resolveTitle(dto.attributes != null ? dto.attributes.title : null));
        detail.setDescription(resolveDescription(dto.attributes != null ? dto.attributes.description : null));
        detail.setStatus(dto.attributes != null ? dto.attributes.status : "");
        detail.setYear(dto.attributes != null && dto.attributes.year != null ? String.valueOf(dto.attributes.year) : "");

        String coverFileName = extractCoverFileName(dto.relationships);
        if (coverFileName != null && !coverFileName.isEmpty()) {
            detail.setCoverUrl(MangaDexClient.COVERS_BASE_URL + "/" + dto.id + "/" + coverFileName + ".512.jpg");
        }

        List<String> authors = new ArrayList<>();
        if (dto.relationships != null) {
            for (RelationshipDto rel : dto.relationships) {
                if ("author".equals(rel.type) || "artist".equals(rel.type)) {
                    if (rel.attributes != null && rel.attributes.name != null) {
                        if (!authors.contains(rel.attributes.name)) {
                            authors.add(rel.attributes.name);
                        }
                    }
                }
            }
        }
        detail.setAuthors(authors);

        if (dto.attributes != null && dto.attributes.tags != null) {
            List<String> tagNames = new ArrayList<>();
            for (MangaDto.TagDto tag : dto.attributes.tags) {
                if (tag.attributes != null && tag.attributes.name != null) {
                    String tagName = tag.attributes.name.get("es");
                    if (tagName == null) tagName = tag.attributes.name.get("en");
                    if (tagName != null) tagNames.add(tagName);
                }
            }
            detail.setTags(tagNames);
        }

        List<String> altTitlesList = new ArrayList<>();
        if (dto.attributes != null && dto.attributes.altTitles != null) {
            for (Map<String, String> altMap : dto.attributes.altTitles) {
                if (altMap != null) {
                    for (String val : altMap.values()) {
                        if (val != null && !val.trim().isEmpty() && !altTitlesList.contains(val.trim())) {
                            altTitlesList.add(val.trim());
                        }
                    }
                }
            }
        }
        detail.setAllAltTitles(altTitlesList);
        if (!altTitlesList.isEmpty()) {
            detail.setAltTitle(altTitlesList.get(0));
        }

        return detail;
    }

    private MangaChapter mapToChapter(ChapterDto dto) {
        MangaChapter ch = new MangaChapter();
        ch.setId(dto.id);
        if (dto.attributes != null) {
            ch.setChapterNumber(dto.attributes.chapter);
            ch.setTitle(dto.attributes.title);
            ch.setTranslatedLanguage(dto.attributes.translatedLanguage);
            ch.setPagesCount(dto.attributes.pages);
            ch.setExternalUrl(dto.attributes.externalUrl);
            ch.setExternal(dto.attributes.externalUrl != null && !dto.attributes.externalUrl.isEmpty());
            ch.setReadableAt(dto.attributes.readableAt);
        }

        if (dto.relationships != null) {
            for (RelationshipDto rel : dto.relationships) {
                if ("scanlation_group".equals(rel.type) && rel.attributes != null && rel.attributes.name != null) {
                    ch.setScanlationGroup(rel.attributes.name);
                    break;
                }
            }
        }
        return ch;
    }

    private String resolveTitle(Map<String, String> map) {
        if (map == null || map.isEmpty()) return "Sin título";
        if (map.containsKey("es")) return map.get("es");
        if (map.containsKey("es-la")) return map.get("es-la");
        if (map.containsKey("en")) return map.get("en");
        if (map.containsKey("ja-ro")) return map.get("ja-ro");
        return map.values().iterator().next();
    }

    private String resolveDescription(Map<String, String> map) {
        if (map == null || map.isEmpty()) return "";
        if (map.containsKey("es")) return map.get("es");
        if (map.containsKey("es-la")) return map.get("es-la");
        if (map.containsKey("en")) return map.get("en");
        return map.values().iterator().next();
    }

    private String extractCoverFileName(List<RelationshipDto> relationships) {
        if (relationships == null) return null;
        for (RelationshipDto rel : relationships) {
            if ("cover_art".equals(rel.type) && rel.attributes != null) {
                return rel.attributes.fileName;
            }
        }
        return null;
    }

    private <T> void postSuccess(Callback<T> callback, T data) {
        if (callback != null) {
            mainHandler.post(() -> callback.onSuccess(data));
        }
    }

    private <T> void postError(Callback<T> callback, Exception error) {
        if (callback != null) {
            mainHandler.post(() -> callback.onError(error));
        }
    }
}
