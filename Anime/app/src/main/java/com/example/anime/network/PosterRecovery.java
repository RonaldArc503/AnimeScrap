package com.example.anime.network;

import com.example.anime.models.AnimeItem;
import com.example.anime.utils.ArtworkUrls;
import com.example.anime.utils.DetailArtworkState;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Bounded recovery using the exact Kitsu ID and the already-resolved source page. */
public final class PosterRecovery {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS).retryOnConnectionFailure(false).build();

    interface Sources {
        String renewKitsu(String id) throws Exception;
        String sourcePoster(AnimeItem item) throws Exception;
    }

    private PosterRecovery() { }

    public static List<String> candidates(AnimeItem item, String failedUrl) {
        AniListApiClient.rejectArtworkUrl(failedUrl);
        return candidates(item, failedUrl, new Sources() {
            @Override public String renewKitsu(String id) throws Exception {
                HttpUrl url = HttpUrl.get("https://kitsu.app/api/edge/anime/" + id).newBuilder()
                        .addQueryParameter("fields[anime]", "posterImage").build();
                Request request = new Request.Builder().url(url)
                        .header("Accept", "application/vnd.api+json")
                        .header("Cache-Control", "no-cache").build();
                try (Response response = CatalogHttp.execute(CLIENT, request)) {
                    return response.body() == null ? "" : parseKitsuPoster(response.body().string());
                }
            }

            @Override public String sourcePoster(AnimeItem anime) throws Exception {
                HttpUrl source = anime.getDetailUrl() == null ? null : HttpUrl.parse(anime.getDetailUrl());
                if (source == null || !(source.host().equals("animeav1.com")
                        || source.host().equals("www.animeav1.com"))) return "";
                return AnimeAV1Scraper.fetchPoster(source.toString());
            }
        });
    }

    static List<String> candidates(AnimeItem item, String failedUrl, Sources sources) {
        List<String> posters = new ArrayList<>();
        String id = item.getKitsuAnimeId();
        if (id.isEmpty()) id = ArtworkUrls.kitsuAnimeId(failedUrl);
        if (id.matches("[0-9]+")) {
            try { add(posters, sources.renewKitsu(id), failedUrl); } catch (Exception ignored) { }
        }
        // Fetch only the poster from this exact source URL, without resolving another season.
        try { add(posters, sources.sourcePoster(item), failedUrl); } catch (Exception ignored) { }
        return posters;
    }

    static String parseKitsuPoster(String body) {
        try {
            JsonObject poster = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("data")
                    .getAsJsonObject("attributes").getAsJsonObject("posterImage");
            List<String> values = new ArrayList<>();
            for (String size : new String[]{"original", "large", "medium", "small"}) {
                if (poster.has(size) && !poster.get(size).isJsonNull()) values.add(poster.get(size).getAsString());
            }
            return ArtworkUrls.firstUsable(values.toArray(new String[0]));
        } catch (RuntimeException malformed) { return ""; }
    }

    private static void add(List<String> posters, String url, String failedUrl) {
        if (ArtworkUrls.isUsable(url) && DetailArtworkState.isPosterUrl(url)
                && !url.equals(failedUrl) && !posters.contains(url)) posters.add(url);
    }
}
