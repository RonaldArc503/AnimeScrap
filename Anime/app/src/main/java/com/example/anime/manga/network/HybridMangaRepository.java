package com.example.anime.manga.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaItem;
import com.example.anime.manga.models.ExternalMangaMatcher;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Spanish chapters first, with MangaFire English chapters for missing numbers. */
public class HybridMangaRepository {
    private static volatile HybridMangaRepository instance;
    private final Consumer<Runnable> delivery;
    private final SourceGateway gateway;
    interface SourceGateway {
        void search(int source, String query, Callback<List<MangaItem>> callback);
        void chapters(int source, String id, Callback<List<MangaChapter>> callback);
        default void english(String mangaId, String title, List<String> aliases, Callback<List<MangaChapter>> callback) {
            callback.onSuccess(Collections.emptyList());
        }
    }
    private HybridMangaRepository() {
        Handler handler = new Handler(Looper.getMainLooper());
        delivery = task -> handler.post(task);
        gateway = new SourceGateway() {
            public void search(int source, String query, Callback<List<MangaItem>> callback) { searchSource(source, query, callback); }
            public void chapters(int source, String id, Callback<List<MangaChapter>> callback) { chaptersSource(source, id, callback); }
            public void english(String mangaId, String title, List<String> aliases, Callback<List<MangaChapter>> callback) {
                MangaFireRepository.getInstance().complement(mangaId, title, aliases, callback);
            }
        };
    }
    HybridMangaRepository(SourceGateway gateway, Consumer<Runnable> delivery) {
        this.gateway = gateway; this.delivery = delivery;
    }
    private final Map<String, List<MangaChapter>> hybridCache = new ConcurrentHashMap<>();
    private final Map<String, Long> cacheTimes = new ConcurrentHashMap<>();
    private final Map<String, String> associations = new ConcurrentHashMap<>();
    private SharedPreferences savedAssociations;
    private static final String[] SOURCES = {MangaChapter.SOURCE_ONFMANGAS,
            MangaChapter.SOURCE_LECTORMANGAS_LAT, MangaChapter.SOURCE_LECTORTMO};
    private static final String[] PREFIXES = {"onf_", "lat_", "tmo_"};
    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
        default boolean isCurrent() { return true; }
        default void onCandidates(String source, List<MangaItem> candidates, Consumer<MangaItem> selection) {
            selection.accept(null);
        }
    }
    public static HybridMangaRepository getInstance() {
        if (instance == null) synchronized (HybridMangaRepository.class) {
            if (instance == null) instance = new HybridMangaRepository();
        }
        return instance;
    }
    public static HybridMangaRepository getInstance(Context context) {
        HybridMangaRepository repository = getInstance();
        repository.savedAssociations = context.getApplicationContext().getSharedPreferences("manga_source_links_v1", Context.MODE_PRIVATE);
        return repository;
    }
    public void getHybridChapters(String mangaId, String title, List<String> aliases, Callback<List<MangaChapter>> callback) {
        if (callback == null || !callback.isCurrent()) return;
        String key = mangaId == null ? "title:" + title : mangaId;
        Long time = cacheTimes.get(key);
        if (time != null && System.currentTimeMillis() - time < 5 * 60 * 1000L && hybridCache.containsKey(key)) {
            postSuccess(callback, new ArrayList<>(hybridCache.get(key))); return;
        }
        new Resolution(key, mangaId, title, aliases, callback).next(0);
    }
    private final class Resolution {
        final String key, mangaId, title;
        final List<String> aliases, queries;
        final Callback<List<MangaChapter>> callback;
        final List<List<MangaChapter>> lists = new ArrayList<>();
        final java.util.Set<String> attemptedIds = new java.util.HashSet<>();
        int failures;
        Resolution(String key, String mangaId, String title, List<String> aliases, Callback<List<MangaChapter>> callback) {
            this.key = key; this.mangaId = mangaId; this.title = title; this.aliases = aliases;
            this.queries = ExternalMangaMatcher.queries(title, aliases); this.callback = callback;
            for (int i = 0; i < 3; i++) lists.add(new ArrayList<>());
        }
        void next(int source) {
            if (!callback.isCurrent()) return;
            if (source == 3) {
                List<MangaChapter> spanish = fuseChapters(lists.get(0), lists.get(1), lists.get(2), null, null);
                gateway.english(mangaId, title, aliases, new Callback<List<MangaChapter>>() {
                    @Override public boolean isCurrent() { return callback.isCurrent(); }
                    public void onSuccess(List<MangaChapter> english) {
                        finish(com.example.anime.manga.models.MangaEnglishComplement.merge(spanish, english));
                    }
                    public void onError(Exception error) {
                        failures++; finish(spanish);
                    }
                });
                return;
            }
            String linkKey = key + "_" + SOURCES[source];
            String id = associations.get(linkKey);
            if (id == null && savedAssociations != null) id = savedAssociations.getString(linkKey, null);
            if (mangaId != null && mangaId.startsWith(PREFIXES[source])) id = mangaId;
            if (id != null) { chapters(source, id); return; }
            search(source, 0, new LinkedHashMap<>());
        }
        void finish(List<MangaChapter> merged) {
            if (!callback.isCurrent()) return;
            if (!merged.isEmpty()) {
                if (hybridCache.size() >= 100) { hybridCache.clear(); cacheTimes.clear(); }
                hybridCache.put(key, merged); cacheTimes.put(key, System.currentTimeMillis());
                postSuccess(callback, new ArrayList<>(merged));
            } else if (failures > 0) postError(callback, new java.io.IOException("No se pudieron comprobar todas las fuentes"));
            else postSuccess(callback, merged);
        }
        void search(int source, int query, Map<String, MangaItem> candidates) {
            if (!callback.isCurrent()) return;
            if (query >= queries.size()) {
                if (candidates.isEmpty() || hasChapters()) { next(source + 1); return; }
                List<MangaItem> choices = new ArrayList<>(candidates.values());
                callback.onCandidates(SOURCES[source], choices.subList(0, Math.min(10, choices.size())), selected -> {
                    if (!callback.isCurrent()) return;
                    if (selected == null) next(source + 1); else chapters(source, selected.getId());
                });
                return;
            }
            gateway.search(source, queries.get(query), new Callback<List<MangaItem>>() {
                public void onSuccess(List<MangaItem> result) {
                    if (!callback.isCurrent()) return;
                    List<MangaItem> exact = ExternalMangaMatcher.exact(title, aliases, result);
                    if (exact.size() == 1 && ExternalMangaMatcher.exact(title, aliases,
                            new ArrayList<>(candidates.values())).isEmpty()) {
                        chapters(source, exact.get(0).getId()); return;
                    }
                    if (result != null) for (MangaItem item : result) {
                        String normalized = ExternalMangaMatcher.normalize(item.getTitle());
                        String target = ExternalMangaMatcher.normalize(queries.get(query));
                        if (item.getId() != null && target.length() >= 4
                                && (normalized.contains(target) || target.contains(normalized)) && !normalized.isEmpty()) {
                            candidates.put(item.getId(), item);
                        }
                    }
                    search(source, query + 1, candidates);
                }
                public void onError(Exception error) { failures++; next(source + 1); }
            });
        }
        boolean hasChapters() {
            for (List<MangaChapter> list : lists) if (!list.isEmpty()) return true;
            return false;
        }
        void chapters(int source, String id) {
            if (!callback.isCurrent()) return;
            if (!attemptedIds.add(source + ":" + id)) { next(source + 1); return; }
            gateway.chapters(source, id, new Callback<List<MangaChapter>>() {
                public void onSuccess(List<MangaChapter> result) {
                    if (!callback.isCurrent()) return;
                    if (result != null && !result.isEmpty()) {
                        List<MangaChapter> list = lists.get(source);
                        for (MangaChapter chapter : result) {
                            chapter.setSource(SOURCES[source]); chapter.setTranslatedLanguage("es");
                            chapter.setFallbackEnglish(false); list.add(chapter);
                        }
                        String linkKey = key + "_" + SOURCES[source];
                        associations.put(linkKey, id);
                        if (savedAssociations != null) savedAssociations.edit().putString(linkKey, id).apply();
                    }
                    next(source + 1);
                }
                public void onError(Exception error) {
                    failures++;
                    String linkKey = key + "_" + SOURCES[source];
                    associations.remove(linkKey);
                    if (savedAssociations != null) savedAssociations.edit().remove(linkKey).apply();
                    search(source, 0, new LinkedHashMap<>());
                }
            });
        }
    }
    private void searchSource(int source, String query, Callback<List<MangaItem>> callback) {
        switch (source) {
            case 0: OnfMangasRepository.getInstance().searchManga(query, new OnfMangasRepository.Callback<List<MangaItem>>() {
                public void onSuccess(List<MangaItem> result) { callback.onSuccess(result); }
                public void onError(Exception error) { callback.onError(error); }
            }); break;
            case 1: LectorMangasLatRepository.getInstance().searchManga(query, new LectorMangasLatRepository.Callback<List<MangaItem>>() {
                public void onSuccess(List<MangaItem> result) { callback.onSuccess(result); }
                public void onError(Exception error) { callback.onError(error); }
            }); break;
            case 2: LectorTmoRepository.getInstance().searchManga(query, new LectorTmoRepository.Callback<List<MangaItem>>() {
                public void onSuccess(List<MangaItem> result) { callback.onSuccess(result); }
                public void onError(Exception error) { callback.onError(error); }
            }); break;
        }
    }
    private void chaptersSource(int source, String id, Callback<List<MangaChapter>> callback) {
        switch (source) {
            case 0: OnfMangasRepository.getInstance().getChapters(id, new OnfMangasRepository.Callback<List<MangaChapter>>() {
                public void onSuccess(List<MangaChapter> result) { callback.onSuccess(result); }
                public void onError(Exception error) { callback.onError(error); }
            }); break;
            case 1: LectorMangasLatRepository.getInstance().getChapters(id, new LectorMangasLatRepository.Callback<List<MangaChapter>>() {
                public void onSuccess(List<MangaChapter> result) { callback.onSuccess(result); }
                public void onError(Exception error) { callback.onError(error); }
            }); break;
            case 2: LectorTmoRepository.getInstance().getChapters(id, new LectorTmoRepository.Callback<List<MangaChapter>>() {
                public void onSuccess(List<MangaChapter> result) { callback.onSuccess(result); }
                public void onError(Exception error) { callback.onError(error); }
            }); break;
        }
    }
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
        if (mangaId != null) { hybridCache.remove(mangaId); cacheTimes.remove(mangaId); }
    }
    private <T> void postSuccess(Callback<T> callback, T result) {
        delivery.accept(() -> { if (callback.isCurrent()) callback.onSuccess(result); });
    }
    private <T> void postError(Callback<T> callback, Exception error) {
        delivery.accept(() -> { if (callback.isCurrent()) callback.onError(error); });
    }
}
