package com.example.anime.offline;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.WatchedManager;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.CancelableNetworkTask;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.player.EpisodeCrossSourceResolver;
import com.example.anime.player.EpisodeServerResolver;
import com.example.anime.player.EpisodeUrlHelper;
import com.example.anime.player.PlayerLanguageManager;
import com.example.anime.utils.CanonicalAnimeUtil;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class OfflineEpisodeSources {
    private OfflineEpisodeSources() {}

    static List<Server> load(AnimeItem item, String language) throws IOException, InterruptedException {
        String url = item.getDetailUrl();
        List<Server> servers = new ArrayList<>();
        EpisodeCrossSourceResolver cross = new EpisodeCrossSourceResolver();
        if (EpisodeUrlHelper.isAnimeV1Source(item)) {
            servers.addAll(AnimeV1Scraper.getEpisodeData(url).servers);
        } else if (url.contains("latinoyt.com")) {
            servers.addAll(JKAnimeScraper.getEpisodeData(url).servers);
        } else {
            try {
                String av1 = url.contains("animeav1.com") ? url
                        : cross.resolveAnimeAv1EpisodeUrlForJkEpisode(url, item, new AnimeSourceResolver());
                if (av1 != null) servers.addAll(EpisodeServerResolver.sortServersByPriority(
                        AnimeAV1Scraper.getEpisodeData(av1).servers, true, language));
            } catch (Exception unavailable) { checkCanceled(); }
            checkCanceled();
            try {
                String jk = url.contains("jkanime.net") ? url : cross.resolveJkEpisodeUrlForAv1Episode(url, item);
                if (jk != null) {
                    JKAnimeScraper.invalidateEpisodeCache(jk);
                    List<Server> jkServers = forJkPage(JKAnimeScraper.getEpisodeData(jk).servers,
                            CanonicalAnimeUtil.hasExplicitLatinoAudioTag(jk)
                                    || (jk.equals(url) && CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getTitulo())));
                    servers.addAll(EpisodeServerResolver.sortServersByPriority(jkServers, false, language));
                    if ("es".equals(language) && OfflineServerSelection.select(jkServers, language).isEmpty()) {
                        servers.addAll(findJkDub(item));
                    }
                }
            } catch (Exception unavailable) { checkCanceled(); }
        }
        checkCanceled();
        return OfflineServerSelection.select(servers, language);
    }

    static List<Server> forJkPage(List<Server> servers, boolean dubbedPage) {
        if (servers == null) return new ArrayList<>();
        if (!dubbedPage) return servers;
        List<Server> result = new ArrayList<>();
        for (Server server : servers) {
            if (server == null) continue;
            result.add(new Server(server.getNombre(), server.getEmbedUrl(), PlayerLanguageManager.createSpanish()));
        }
        return result;
    }

    private static List<Server> findJkDub(AnimeItem item) throws IOException, InterruptedException {
        int number = WatchedManager.extractEpisodeNumber(item.getDetailUrl());
        if (number <= 0) return new ArrayList<>();
        List<AnimeItem> matches = JKAnimeScraper.searchAnime(CanonicalAnimeUtil.normalizeAnimeTitle(item.getTitulo()) + " latino");
        for (AnimeItem match : matches) {
            checkCanceled();
            if (match == null || match.getDetailUrl() == null || !match.getDetailUrl().startsWith("https://jkanime.net/")) continue;
            if (!(CanonicalAnimeUtil.hasExplicitLatinoAudioTag(match.getTitulo())
                    || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(match.getDetailUrl()))) continue;
            if (!CanonicalAnimeUtil.isSameAnime(match.getTitulo(), match.getDetailUrl(), item.getTitulo(), item.getDetailUrl())) continue;
            String episodeUrl = WatchedManager.getAnimeBaseUrl(match.getDetailUrl()) + number + "/";
            return forJkPage(JKAnimeScraper.getEpisodeData(episodeUrl).servers, true);
        }
        return new ArrayList<>();
    }

    private static void checkCanceled() throws InterruptedException {
        if (CancelableNetworkTask.isCancellationRequested()) throw new InterruptedException("Download canceled");
    }
}
