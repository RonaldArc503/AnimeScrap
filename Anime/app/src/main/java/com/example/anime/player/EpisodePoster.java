package com.example.anime.player;

import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.example.anime.R;
import com.example.anime.database.entities.CachedAnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.LatinoYTScraper;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.ArtworkUrls;
import com.example.anime.utils.DetailArtworkState;

import java.io.IOException;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import okhttp3.HttpUrl;

/** Binds series artwork independently of episode previews and playback loading. */
final class EpisodePoster {
    private static final ExecutorService LOOKUP = Executors.newFixedThreadPool(2);
    private static final int PLACEHOLDER = R.drawable.episode_poster_placeholder;

    private final ImageView image;
    private final BooleanSupplier screenClosed;
    private final Set<String> tried = new HashSet<>();
    private AnimeItem item;
    private String seriesKey;
    private String displayedUrl = "";
    private int generation;

    EpisodePoster(ImageView image, BooleanSupplier screenClosed) {
        this.image = image;
        this.screenClosed = screenClosed;
    }

    void bind(AnimeItem episode, boolean online) {
        String series = seriesUrl(episode.getDetailUrl());
        String key = series.isEmpty() ? episode.getDetailUrl() : series;
        boolean sameSeries = item != null && Objects.equals(seriesKey, key);
        item = episode;
        if (sameSeries) {
            if (!displayedUrl.isEmpty()) item.setAnimePosterUrl(displayedUrl);
            return;
        }

        seriesKey = key;
        displayedUrl = "";
        tried.clear();
        int request = ++generation;
        Glide.with(image).clear(image);
        image.setImageResource(PLACEHOLDER);
        load(DetailArtworkState.posterFor(episode), request, () -> {
            if (!series.isEmpty()) lookupCached(series, request, online);
        });
    }

    private void lookupCached(String series, int request, boolean online) {
        LOOKUP.execute(() -> {
            CachedAnimeDetail cached = CacheRepository.getInstance(image.getContext()).peekAnimeDetail(series);
            String url = cached == null ? "" : cached.posterUrl;
            image.post(() -> load(url, request, () -> {
                if (online) lookupSource(series, request);
            }));
        });
    }

    private void lookupSource(String series, int request) {
        LOOKUP.execute(() -> {
            try {
                String url = fetchPoster(HttpUrl.get(series));
                image.post(() -> load(url, request, () -> {}));
            } catch (IOException | RuntimeException ignored) {
                // Keep the placeholder when the source is unreachable.
            }
        });
    }

    private void load(String url, int request, Runnable onRejected) {
        if (!isCurrent(request)) return;
        if (!DetailArtworkState.isPosterUrl(url) || !ArtworkUrls.isUsable(url) || !tried.add(url)) {
            onRejected.run();
            return;
        }
        Glide.with(image).load(url).dontTransform().placeholder(PLACEHOLDER).error(PLACEHOLDER)
                .listener(new RequestListener<Drawable>() {
                    @Override public boolean onLoadFailed(@Nullable GlideException error, Object model,
                            Target<Drawable> target, boolean first) {
                        retry(request, onRejected);
                        return !isCurrent(request);
                    }

                    @Override public boolean onResourceReady(Drawable drawable, Object model,
                            Target<Drawable> target, DataSource source, boolean first) {
                        if (!isCurrent(request)) return true;
                        if (!DetailArtworkState.isPortrait(drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight())) {
                            retry(request, onRejected);
                            return true;
                        }
                        displayedUrl = url;
                        item.setAnimePosterUrl(url);
                        return false;
                    }
                }).into(image);
    }

    private void retry(int request, Runnable onRejected) {
        image.post(() -> {
            if (isCurrent(request)) onRejected.run();
        });
    }

    private boolean isCurrent(int request) {
        return request == generation && !screenClosed.getAsBoolean();
    }

    static String seriesUrl(@Nullable String episodeUrl) {
        HttpUrl url = episodeUrl == null ? null : HttpUrl.parse(episodeUrl.trim());
        if (url == null) return "";
        String host = url.host().replaceFirst("^www\\.", "");
        if (!host.equals("jkanime.net") && !host.equals("animeav1.com")
                && !host.equals("animev1.com") && !host.equals("latinoyt.com")) return "";
        String clean = url.newBuilder().host(host).query(null).fragment(null).build().toString();
        EpisodeUrlHelper.ParsedEpisodeUrl episode = EpisodeUrlHelper.parseEpisodeUrl(clean);
        if (episode.episodeNumber < 0) return "";
        String seriesBase = episode.baseUrl.endsWith("/") ? episode.baseUrl : "";
        return EpisodeUrlHelper.normalizeAnimeDetailUrl(clean, seriesBase);
    }

    private static String fetchPoster(HttpUrl series) throws IOException {
        String url = series.toString();
        switch (series.host()) {
            case "animeav1.com": return AnimeAV1Scraper.fetchPoster(url);
            case "animev1.com": return AnimeV1Scraper.getAnimeDetail(url).getPoster();
            case "latinoyt.com": return LatinoYTScraper.fetchPoster(url);
            case "jkanime.net": return JKAnimeScraper.fetchPoster(url);
            default: return "";
        }
    }
}
