package com.example.anime.offline;

import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.utils.CanonicalAnimeUtil;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/** Builds bounded packages from the full catalog, never from its visible 24-item page. */
public final class OfflineSeasonPackages {
    public static final class Pack {
        public final String key, label;
        public final List<Episode> episodes;
        Pack(String key, String label, List<Episode> episodes) { this.key = key; this.label = label; this.episodes = episodes; }
    }
    private OfflineSeasonPackages() {}

    private static int number(Episode episode) {
        if (episode.getEpisodeNumberInt() > 0) return episode.getEpisodeNumberInt();
        int parsed = WatchedManager.extractEpisodeNumber(episode.getDetailUrl());
        return parsed > 0 ? parsed : Integer.MAX_VALUE;
    }
    private static String base(String url) {
        String slug = CanonicalAnimeUtil.extractSlugFromUrl(url);
        return slug.isEmpty() ? WatchedManager.normalize(WatchedManager.getAnimeBaseUrl(url)) : slug;
    }
    private static String key(Episode first) {
        int number = number(first);
        return base(first.getDetailUrl()) + "#from:" + (number == Integer.MAX_VALUE ? first.getDetailUrl() : number);
    }

    public static List<Pack> split(Season season) {
        List<Pack> result = new ArrayList<>();
        if (season == null || season.getEpisodes() == null) return result;
        LinkedHashMap<String, Episode> unique = new LinkedHashMap<>();
        for (Episode episode : season.getEpisodes()) {
            if (episode == null || episode.getDetailUrl() == null || episode.getDetailUrl().trim().isEmpty()) continue;
            unique.putIfAbsent(WatchedManager.normalize(episode.getDetailUrl()), episode);
        }
        List<Episode> catalog = new ArrayList<>(unique.values());
        catalog.sort(Comparator.comparingInt(OfflineSeasonPackages::number));
        int size = catalog.size() <= OfflineStoragePolicy.MAX_EPISODES ? OfflineStoragePolicy.MAX_EPISODES : OfflineStoragePolicy.BLOCK_SIZE;
        String name = season.getName() == null || season.getName().trim().isEmpty() ? "Temporada" : season.getName();
        for (int start = 0; start < catalog.size(); start += size) {
            List<Episode> episodes = new ArrayList<>(catalog.subList(start, Math.min(start + size, catalog.size())));
            String label = name;
            if (catalog.size() > OfflineStoragePolicy.MAX_EPISODES) {
                Episode first = episodes.get(0), last = episodes.get(episodes.size() - 1);
                String from = first.getEpisodeNumber() != null ? first.getEpisodeNumber() : String.valueOf(number(first));
                String to = last.getEpisodeNumber() != null ? last.getEpisodeNumber() : String.valueOf(number(last));
                label += " · " + from + "–" + to;
            }
            result.add(new Pack(key(episodes.get(0)), label, episodes));
        }
        return result;
    }

    public static String fallbackKey(AnimeItem item) {
        int number = WatchedManager.extractEpisodeNumber(item.getDetailUrl());
        int start = number > 0 ? ((number - 1) / OfflineStoragePolicy.BLOCK_SIZE) * OfflineStoragePolicy.BLOCK_SIZE + 1 : 1;
        return base(item.getDetailUrl()) + "#from:" + start;
    }
}
