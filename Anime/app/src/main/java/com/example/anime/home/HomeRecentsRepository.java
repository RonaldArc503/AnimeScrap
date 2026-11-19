package com.example.anime.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Trace;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.WatchedManager;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.LocalJsonCacheManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Shared, worker-only feed storage. Release deltas never renew the full feed's age. */
public final class HomeRecentsRepository {
    private static final long TTL = HomeRecentsPolicy.CACHE_TTL_MS;
    private static final long RELEASE_TTL_MS = 24 * 60 * 60 * 1000L;
    private static final String RELEASES_KEY = "home_recents_releases";
    private static final Object LOCK = new Object();
    private static final MutableLiveData<Long> CHANGES = new MutableLiveData<>();
    private static long revision;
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
    public static LiveData<Long> changes() { return CHANGES; }

    public Cached readCache() {
        Trace.beginSection("Home.recents.cache");
        try {
            synchronized (LOCK) {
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
                return new Cached(merge(value.items, releases(), System.currentTimeMillis()), value.savedAt);
            }
        } finally { Trace.endSection(); }
    }
    public List<AnimeItem> fetch() throws Exception { return copy(JKAnimeScraper.fetchLatestEpisodes(30)); }
    public void save(List<AnimeItem> items) {
        if (items.isEmpty()) return; // A temporary empty provider response must not erase usable cache.
        saveSnapshot(items, System.currentTimeMillis());
        List<AnimeItem> snapshot = copy(items);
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

    public void saveSnapshot(List<AnimeItem> items, long observedAt) {
        if (items == null || items.isEmpty()) return;
        synchronized (LOCK) {
            long now = System.currentTimeMillis();
            if (observedAt > now || observedAt < 0) observedAt = 0;
            LocalJsonCacheManager.CacheEntry previous = cache.getEntry(LocalJsonCacheManager.KEY_HOME_RECENTS);
            if (previous != null && previous.savedAtMs <= now && previous.savedAtMs > observedAt) return;
            List<AnimeItem> snapshot = copy(items);
            if (!cache.putAnimeItemListAt(LocalJsonCacheManager.KEY_HOME_RECENTS, snapshot, TTL, observedAt)) {
                throw new IllegalStateException("Unable to persist recent episodes");
            }
            memory = new Cached(snapshot, observedAt);
            StringBuilder legacy = new StringBuilder();
            for (AnimeItem item : snapshot) {
                if (legacy.length() > 0) legacy.append("||");
                legacy.append(text(item.getTitulo())).append('|').append(text(item.getEpisodio())).append('|')
                        .append(text(item.getImagenUrl())).append('|').append(text(item.getDetailUrl()));
                if (!text(item.getFuente()).isEmpty()) legacy.append("@@").append(item.getFuente());
            }
            context.getSharedPreferences("watch_history", Context.MODE_PRIVATE).edit()
                    .putString("home_cache_recent", legacy.toString())
                    .putLong("home_cache_recent_ts", observedAt).apply();
            CHANGES.postValue(++revision);
        }
    }

    /** A release delta is durable independently of the full feed's age and in-flight downloads. */
    public boolean addPublished(List<AnimeItem> items, long observedAt) {
        if (items.isEmpty()) return true;
        synchronized (LOCK) {
            List<AnimeItem> updates = mergePublished(releases(), items, observedAt, System.currentTimeMillis());
            if (!cache.putAnimeItemListAt(RELEASES_KEY, updates, RELEASE_TTL_MS, observedAt)) return false;
            CHANGES.postValue(++revision);
            return true;
        }
    }

    private List<AnimeItem> releases() {
        return cache.parseAnimeItemList(cache.getEntry(RELEASES_KEY));
    }

    static List<AnimeItem> mergePublished(List<AnimeItem> existing, List<AnimeItem> incoming, long observedAt, long now) {
        List<AnimeItem> updates = copy(existing);
        for (AnimeItem item : copy(incoming)) {
            if (item.getNewEpisodeDetectedAt() <= 0) item.setNewEpisodeDetectedAt(observedAt);
            if (!contains(updates, item)) updates.add(item);
        }
        sortReleases(updates, now);
        return copy(updates);
    }

    private static void sortReleases(List<AnimeItem> updates, long now) {
        updates.removeIf(item -> item.getNewEpisodeDetectedAt() <= 0 || item.getNewEpisodeDetectedAt() > now
                || now - item.getNewEpisodeDetectedAt() >= RELEASE_TTL_MS);
        updates.sort((a, b) -> {
            int time = Long.compare(b.getNewEpisodeDetectedAt(), a.getNewEpisodeDetectedAt());
            return time != 0 ? time : Integer.compare(WatchedManager.extractEpisodeNumber(b.getDetailUrl()),
                    WatchedManager.extractEpisodeNumber(a.getDetailUrl()));
        });
    }

    static List<AnimeItem> merge(List<AnimeItem> base, List<AnimeItem> releases, long now) {
        List<AnimeItem> result = new ArrayList<>();
        List<AnimeItem> updates = copy(releases);
        sortReleases(updates, now);
        for (AnimeItem update : updates) if (!contains(base, update) && !contains(result, update)) result.add(update);
        for (AnimeItem item : base) if (!contains(result, item)) result.add(item);
        return copy(result);
    }

    private static boolean contains(List<AnimeItem> items, AnimeItem candidate) {
        for (AnimeItem item : items) {
            if (text(item.getDetailUrl()).equals(text(candidate.getDetailUrl()))) return true;
            int episode = WatchedManager.extractEpisodeNumber(item.getDetailUrl());
            if (episode > 0 && episode == WatchedManager.extractEpisodeNumber(candidate.getDetailUrl())
                    && CanonicalAnimeUtil.isSameTrackedAnime(item.getTitulo(), item.getDetailUrl(),
                    candidate.getTitulo(), candidate.getDetailUrl())) return true;
        }
        return false;
    }
    public void clear() {
        synchronized (LOCK) {
            memory = null;
            cache.invalidate(LocalJsonCacheManager.KEY_HOME_RECENTS);
            cache.invalidate(RELEASES_KEY);
            context.getSharedPreferences("watch_history", Context.MODE_PRIVATE).edit()
                    .remove("home_cache_recent").remove("home_cache_recent_ts").apply();
            CHANGES.postValue(++revision);
        }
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
            clone.setNewEpisodeDetectedAt(item.getNewEpisodeDetectedAt());
            clone.setSeasonUrls(item.getSeasonUrls() == null ? new ArrayList<>() : new ArrayList<>(item.getSeasonUrls()));
            result.add(clone);
            if (result.size() == 30) break;
        }
        return result;
    }
}
