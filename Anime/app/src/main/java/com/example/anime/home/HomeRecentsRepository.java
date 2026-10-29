package com.example.anime.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Trace;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.utils.LocalJsonCacheManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Cache preparation and persistence for Recents; every public IO method is called on HomeIo. */
public final class HomeRecentsRepository {
    private static final long TTL = HomeRecentsPolicy.CACHE_TTL_MS;
    private static volatile Cached memory;
    private final Context context;
    private final LocalJsonCacheManager cache;

    public static final class Cached {
        public final List<AnimeItem> items;
        private final long savedAt;
        Cached(List<AnimeItem> items, long savedAt) {
            this.items = Collections.unmodifiableList(items);
            this.savedAt = savedAt;
        }
        public boolean fresh() {
            return HomeRecentsPolicy.isFresh(savedAt, System.currentTimeMillis(), java.time.ZoneId.systemDefault());
        }
    }
    public HomeRecentsRepository(Context context, LocalJsonCacheManager cache) {
        this.context = context.getApplicationContext(); this.cache = cache;
    }
    public boolean hasFreshMemory() { Cached value = memory; return value != null && value.fresh(); }

    public Cached readCache() {
        Trace.beginSection("Home.recents.cache");
        try {
            Cached value = memory;
            if (value == null || !value.fresh()) {
                LocalJsonCacheManager.CacheEntry disk = cache.getEntry(LocalJsonCacheManager.KEY_HOME_RECENTS);
                if (disk != null) {
                    List<AnimeItem> items = cache.parseAnimeItemList(disk);
                    if (!items.isEmpty()) value = new Cached(copy(items), disk.savedAtMs);
                }
                if (value == null) {
                    SharedPreferences prefs = context.getSharedPreferences("watch_history", Context.MODE_PRIVATE);
                    value = new Cached(parseLegacy(prefs.getString("home_cache_recent", "")),
                            prefs.getLong("home_cache_recent_ts", 0));
                }
                memory = value;
            }
            return new Cached(copy(value.items), value.savedAt);
        } finally { Trace.endSection(); }
    }
    public List<AnimeItem> fetch() throws Exception { return copy(JKAnimeScraper.fetchLatestEpisodes()); }
    public void save(List<AnimeItem> items) {
        if (items.isEmpty()) return; // A temporary empty provider response must not erase usable cache.
        List<AnimeItem> snapshot = copy(items);
        memory = new Cached(snapshot, System.currentTimeMillis());
        cache.putAnimeItemList(LocalJsonCacheManager.KEY_HOME_RECENTS, snapshot, TTL);
        StringBuilder legacy = new StringBuilder();
        for (AnimeItem item : snapshot) {
            if (legacy.length() > 0) legacy.append("||");
            legacy.append(text(item.getTitulo())).append('|').append(text(item.getEpisodio())).append('|')
                    .append(text(item.getImagenUrl())).append('|').append(text(item.getDetailUrl()));
            if (!text(item.getFuente()).isEmpty()) legacy.append("@@").append(item.getFuente());
        }
        context.getSharedPreferences("watch_history", Context.MODE_PRIVATE).edit()
                .putString("home_cache_recent", legacy.toString())
                .putLong("home_cache_recent_ts", System.currentTimeMillis()).apply();
        com.example.anime.AnimeApp.APP_IO.execute(() -> {
            try {
                com.example.anime.data.remote.FirebaseCatalogService.HomeCatalogData catalog =
                        new com.example.anime.data.remote.FirebaseCatalogService.HomeCatalogData();
                catalog.recents = snapshot;
                catalog.carousel = cache.getAnimeItemList(LocalJsonCacheManager.KEY_HOME_CAROUSEL);
                catalog.popular = cache.getAnimeItemList("home:popular");
                com.example.anime.data.remote.FirebaseCatalogService.getInstance().saveHomeCatalogIfEligible(context, catalog);
            } catch (Exception ignored) { }
        });
    }
    public void clear() {
        memory = null;
        cache.invalidate(LocalJsonCacheManager.KEY_HOME_RECENTS);
        context.getSharedPreferences("watch_history", Context.MODE_PRIVATE).edit()
                .remove("home_cache_recent").remove("home_cache_recent_ts").apply();
    }
    static List<AnimeItem> parseLegacy(String raw) {
        List<AnimeItem> result = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return result;
        for (String entry : raw.split("\\|\\|")) {
            String[] parts = entry.split("\\|", 4);
            if (parts.length < 4) continue;
            String[] url = parts[3].split("@@", 2);
            AnimeItem item = new AnimeItem(parts[0], parts[1], parts[2], url[0], 0);
            if (url.length == 2) item.setFuente(url[1]);
            result.add(item);
        }
        return copy(result);
    }
    private static String text(String value) { return value == null ? "" : value; }
    static List<AnimeItem> copy(List<AnimeItem> source) {
        List<AnimeItem> result = new ArrayList<>();
        if (source == null) return result;
        for (AnimeItem item : source) {
            if (item == null) continue;
            AnimeItem clone = new AnimeItem(item.getTitulo(), item.getEpisodio(), item.getImagenUrl(), item.getDetailUrl(), item.getDayOfWeek());
            clone.setAnime(item.isAnime()); clone.setFuente(item.getFuente()); clone.setSinopsis(item.getSinopsis());
            clone.setAnimePosterUrl(item.getAnimePosterUrl()); clone.setAnimeBannerUrl(item.getAnimeBannerUrl());
            clone.setEpisodeThumbnailUrl(item.getEpisodeThumbnailUrl()); clone.setKitsuAnimeId(item.getKitsuAnimeId());
            clone.setSeasonUrls(item.getSeasonUrls() == null ? new ArrayList<>() : new ArrayList<>(item.getSeasonUrls()));
            result.add(clone);
            if (result.size() == 30) break;
        }
        return result;
    }
}
