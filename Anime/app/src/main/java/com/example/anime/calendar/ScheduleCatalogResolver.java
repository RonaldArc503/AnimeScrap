package com.example.anime.calendar;

import android.content.Context;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeScheduleLink;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeAV1ScheduleIdentity;
import com.example.anime.utils.LocalJsonCacheManager;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.Map;
import java.util.HashMap;
import java.util.HashSet;

/** Resolves just the requested card, never an entire week of provider searches. */
public final class ScheduleCatalogResolver {
    interface Source {
        List<AnimeItem> search(String title) throws IOException;
        int malId(String url) throws IOException;
    }

    static final class Resolution {
        final AnimeItem item;
        final int verifiedMalId;
        Resolution(AnimeItem item, int verifiedMalId) { this.item = item; this.verifiedMalId = verifiedMalId; }
    }

    private ScheduleCatalogResolver() { }

    public static AnimeItem resolve(Context context, AnimeSchedule schedule) throws IOException {
        LocalJsonCacheManager cache = LocalJsonCacheManager.getInstance(context);
        String key = "calendar_link_" + schedule.anilistId;
        AnimeItem verified = verifiedItem(schedule, cache.get(verifiedKey(schedule.anilistId), AnimeScheduleLink.class));
        if (verified != null) return asSeries(verified);
        AnimeItem linked = cache.get(key, AnimeItem.class);
        List<AnimeItem> candidates = new ArrayList<>();
        if (linked != null) candidates.add(linked);
        candidates.addAll(com.example.anime.FavoritesManager.getFavorites(context));
        for (String local : new String[]{LocalJsonCacheManager.KEY_HOME_RECENTS, LocalJsonCacheManager.KEY_HOME_CAROUSEL,
                "home:season_now", "home:popular", "home:recommendations"}) {
            candidates.addAll(cache.parseAnimeItemList(cache.getEntry(local)));
        }
        AnimeItem match = ScheduleCatalogMatcher.find(schedule, candidates);
        if (match != null && match.getDetailUrl().contains("animeav1.com/")) return asSeries(match);
        AnimeItem fallback = match;

        Resolution resolution;
        try {
            resolution = resolveFromSource(schedule, new Source() {
                @Override public List<AnimeItem> search(String title) throws IOException { return AnimeAV1Scraper.searchAnime(title); }
                @Override public int malId(String url) throws IOException { return AnimeAV1ScheduleIdentity.fetchMalId(url); }
            });
        } catch (IOException error) {
            if (fallback != null) return asSeries(fallback);
            throw error;
        }
        if (resolution != null) {
            AnimeItem result = asSeries(resolution.item);
            if (resolution.verifiedMalId > 0) {
                AnimeScheduleLink link = new AnimeScheduleLink();
                link.anilistId = schedule.anilistId; link.malId = resolution.verifiedMalId; link.anime = result;
                cache.put(verifiedKey(schedule.anilistId), link, TimeUnit.DAYS.toMillis(7));
                android.util.Log.d("ScheduleCatalogResolver", "Provider link verified: AniList=" + schedule.anilistId + ", MAL=" + link.malId);
            } else cache.put(key, result, TimeUnit.DAYS.toMillis(7));
            return result;
        }
        return fallback == null ? null : asSeries(fallback);
    }

    static Resolution resolveFromSource(AnimeSchedule schedule, Source source) throws IOException {
        Set<String> titles = new LinkedHashSet<>();
        titles.add(schedule.title);
        if (schedule.titles != null) titles.addAll(schedule.titles);
        int attempts = 0;
        IOException lastFailure = null;
        Set<String> inspected = new HashSet<>();
        for (String title : titles) {
            if (title == null || title.trim().isEmpty()) continue;
            if (++attempts > 2) break;
            List<AnimeItem> candidates;
            try { candidates = source.search(title); }
            catch (IOException error) { lastFailure = error; continue; }
            AnimeItem match = ScheduleCatalogMatcher.find(schedule, candidates);
            if (match != null) {
                return new Resolution(match, 0);
            }
            if (schedule.malId > 0) for (AnimeItem candidate : candidates) {
                if (candidate == null || !AnimeAV1ScheduleIdentity.isSeriesUrl(candidate.getDetailUrl())) continue;
                String url = com.example.anime.WatchedManager.getAnimeBaseUrl(candidate.getDetailUrl());
                if (inspected.size() >= 2) break;
                if (!inspected.add(url)) continue;
                try {
                    if (source.malId(url) == schedule.malId) return new Resolution(candidate, schedule.malId);
                } catch (IOException error) { lastFailure = error; }
            }
        }
        if (lastFailure != null) throw lastFailure;
        return null;
    }

    private static String verifiedKey(int anilistId) { return "calendar_verified_link_" + anilistId; }

    static AnimeItem verifiedItem(AnimeSchedule schedule, AnimeScheduleLink link) {
        return link != null && schedule.anilistId > 0 && schedule.malId > 0 && link.anilistId == schedule.anilistId
                && link.malId == schedule.malId && link.anime != null
                && AnimeAV1ScheduleIdentity.isSeriesUrl(link.anime.getDetailUrl()) ? link.anime : null;
    }

    /** Cache-only metadata for the background favorites index; this never issues provider requests. */
    public static Map<Integer, AnimeItem> cachedVerifiedLinks(Context context, Iterable<List<AnimeSchedule>> days) {
        LocalJsonCacheManager cache = LocalJsonCacheManager.getInstance(context);
        Map<Integer, AnimeItem> links = new HashMap<>();
        Set<Integer> seen = new HashSet<>();
        for (List<AnimeSchedule> day : days) {
            if (day == null) continue;
            for (AnimeSchedule schedule : day) {
                if (schedule == null || schedule.anilistId <= 0 || !seen.add(schedule.anilistId)) continue;
                AnimeItem item = verifiedItem(schedule, cache.get(verifiedKey(schedule.anilistId), AnimeScheduleLink.class));
                if (item != null) links.put(schedule.anilistId, item);
            }
        }
        return links;
    }

    private static AnimeItem asSeries(AnimeItem item) {
        // Home entries may point at an episode. Reuse its actual provider URL, normalized to the series.
        AnimeItem result = new AnimeItem();
        result.setTitulo(item.getTitulo());
        result.setDetailUrl(com.example.anime.WatchedManager.getAnimeBaseUrl(item.getDetailUrl()));
        result.setImagenUrl(item.getImagenUrl());
        result.setAnimePosterUrl(item.getAnimePosterUrl());
        result.setAnimeBannerUrl(item.getAnimeBannerUrl());
        result.setFuente(java.net.URI.create(item.getDetailUrl()).getHost().equalsIgnoreCase("animeav1.com") ? "animeav1" : "jkanime");
        result.setAnime(true);
        return result;
    }
}
