package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

final class HomeSectionsTestSupport {
    static final long NOW = 100_000_000L;

    static AnimeItem item(String title) {
        AnimeItem item = new AnimeItem(title, "Episodio 1", "https://img.test/" + title + ".jpg",
                "https://anime.test/" + title, 2);
        item.setFuente("animeav1");
        item.setSinopsis("Sinopsis " + title);
        return item;
    }

    static final class Disk implements HomeSectionsRepository.DiskCache {
        final Map<String, HomeSectionsRepository.Entry> entries = new HashMap<>();
        final Map<String, Long> ttls = new HashMap<>();
        final List<String> cleared = new ArrayList<>();
        int reads, writes;
        @Override public HomeSectionsRepository.Entry read(String key) { reads++; return entries.get(key); }
        @Override public void write(String key, List<AnimeItem> items, long ttlMs) {
            writes++;
            ttls.put(key, ttlMs);
            entries.put(key, new HomeSectionsRepository.Entry(HomeSectionsRepository.copyItems(items), NOW));
        }
        @Override public void clear(String key) { cleared.add(key); entries.remove(key); }
        @Override public void writeNotice(String key, String notice, long ttlMs) {
            HomeSectionsRepository.Entry previous = entries.get(key);
            if (previous != null) entries.put(key, new HomeSectionsRepository.Entry(previous.items, previous.savedAt, notice));
        }
    }

    static final class Sources implements HomeSectionsRepository.Sources {
        final List<String> calls = new ArrayList<>();
        List<AnimeItem> items = new ArrayList<>();
        boolean fail;
        Runnable beforeReturn;
        String notice = "";
        final List<Boolean> forces = new ArrayList<>();
        @Override public HomeSectionsRepository.Result discovery(HomeSectionsRepository.Kind kind, boolean force) throws Exception {
            forces.add(force);
            HomeSectionsRepository.Result result = HomeSectionsRepository.Sources.super.discovery(kind, force);
            return new HomeSectionsRepository.Result(result.items, notice);
        }
        Sources() { items.add(item("network")); }
        List<AnimeItem> load(String call) throws Exception {
            calls.add(call);
            if (fail) throw new Exception("provider unavailable");
            if (beforeReturn != null) beforeReturn.run();
            return new ArrayList<>(items);
        }
        @Override public List<AnimeItem> recommendations() throws Exception { return load("recommendations"); }
        @Override public List<AnimeItem> dubbed(boolean forceRefresh) throws Exception { return load("dubbed"); }
        @Override public List<AnimeItem> popular() throws Exception { return load("popular"); }
        @Override public List<AnimeItem> currentSeason() throws Exception { return load("current"); }
        @Override public List<AnimeItem> searchedSeason() throws Exception { return load("searched"); }
        @Override public List<AnimeItem> genre(boolean av1, String slug) throws Exception {
            return load((av1 ? "av1:" : "v1:") + slug);
        }
        @Override public List<AnimeItem> category(String slug) throws Exception { return load("category:" + slug); }
    }

    static final class Fixture {
        final Disk disk = new Disk();
        final Sources sources = new Sources();
        final AtomicLong clock = new AtomicLong(NOW);
        final HomeSectionsRepository.MemoryCache memory = new HomeSectionsRepository.MemoryCache();
        final HomeSectionsRepository repository = new HomeSectionsRepository(disk, memory, sources, clock::get);
        final List<HomeSectionsRepository.Section> sections = HomeSectionsRepository.activeSections();
        final HomeSectionsRepository.Section popular = sections.get(0);

        void cacheAll(List<AnimeItem> items) {
            for (HomeSectionsRepository.Section section : sections) repository.saveFresh(section, items);
        }
    }
}
