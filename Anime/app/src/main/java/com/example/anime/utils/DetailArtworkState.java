package com.example.anime.utils;

import com.example.anime.models.AnimeItem;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Stable artwork; a small source cover may be upgraded once catalog artwork arrives. */
public final class DetailArtworkState {
    private final Set<String> posters = new LinkedHashSet<>();
    private final Set<String> failedPosters = new LinkedHashSet<>();
    private final Set<String> banners = new LinkedHashSet<>();
    private final Set<String> failedBanners = new LinkedHashSet<>();
    private String poster = "", banner = "";
    private long generation;
    private Object boundDetail;
    private boolean closed;
    private boolean requestInFlight;

    /** Returns 0 while a load is pending, without invalidating its callbacks. */
    public synchronized long beginRequest() {
        if (closed || requestInFlight) return 0L;
        requestInFlight = true;
        return ++generation;
    }
    public synchronized boolean isRequestInFlight() { return requestInFlight; }
    public synchronized void finishRequest(long request) {
        if (request == generation) requestInFlight = false;
    }
    public synchronized long requestId() { return generation; }
    public synchronized void bind(Object detail) { boundDetail = detail; }
    public synchronized boolean isCurrent(long request) { return !closed && request == generation; }
    public synchronized boolean isCurrent(long request, Object detail) {
        return isCurrent(request) && detail == boundDetail;
    }
    public synchronized void close() {
        closed = true;
        generation++;
        boundDetail = null;
        requestInFlight = false;
    }

    public synchronized String offerPoster(String candidate) {
        String url = clean(candidate);
        if (isPosterUrl(url) && ArtworkUrls.isUsable(url)) posters.add(url);
        if (!ArtworkUrls.isUsable(poster)) poster = firstAvailable(posters, failedPosters);
        else if (ArtworkUrls.isProviderThumbnail(poster) && posters.contains(url)
                && !ArtworkUrls.isProviderThumbnail(url) && !failedPosters.contains(url)) poster = url;
        return poster;
    }

    public synchronized String failPoster(String failedUrl) {
        String url = clean(failedUrl);
        if (!url.equals(poster)) return poster;
        failedPosters.add(url);
        poster = firstAvailable(posters, failedPosters);
        return poster;
    }

    public synchronized String offerBanner(String candidate) {
        String url = clean(candidate);
        if (ArtworkUrls.isUsable(url) && !url.equals(poster) && !isKnownPosterUrl(url)) banners.add(url);
        if (!ArtworkUrls.isUsable(banner)) banner = firstAvailable(banners, failedBanners);
        return banner;
    }

    public synchronized String failBanner(String failedUrl) {
        String url = clean(failedUrl);
        if (!url.equals(banner)) return banner;
        failedBanners.add(url);
        banner = firstAvailable(banners, failedBanners);
        return banner;
    }

    public synchronized String poster() {
        if (!ArtworkUrls.isUsable(poster)) poster = firstAvailable(posters, failedPosters);
        return poster;
    }
    public synchronized String banner() {
        if (!ArtworkUrls.isUsable(banner)) banner = firstAvailable(banners, failedBanners);
        return banner;
    }
    public synchronized String hero() { return banner().isEmpty() ? poster() : banner; }

    public static String posterFor(AnimeItem item) {
        if (item == null) return "";
        String preview = clean(item.getEpisodeThumbnailUrl());
        String poster = clean(item.getAnimePosterUrl());
        if (!poster.equals(preview) && isPosterUrl(poster)) return poster;
        String image = clean(item.getImagenUrl());
        if (image.equals(preview)) return "";
        return isPosterUrl(image) ? image : "";
    }

    public static boolean isPosterUrl(String value) {
        String url = clean(value).toLowerCase(Locale.ROOT);
        return isImageUrl(url) && !url.contains("/cover_image/") && !url.contains("/banner/")
                && !url.contains("/backdrops/") && !url.contains("/screenshots/")
                && !url.contains("/thumbnails/") && !url.contains("/image_thumb/");
    }

    public static boolean isPortrait(int width, int height) {
        return width > 0 && height > width;
    }

    private static boolean isKnownPosterUrl(String value) {
        String url = value.toLowerCase(Locale.ROOT);
        return url.contains("/poster_image/") || url.contains("/media/anime/cover/")
                || url.contains("/assets/images/animes/image/");
    }

    private static boolean isImageUrl(String value) {
        return value.startsWith("https://") || value.startsWith("http://");
    }

    private static String clean(String value) { return value == null ? "" : value.trim(); }
    private static String firstAvailable(Set<String> choices, Set<String> rejected) {
        for (String choice : choices) {
            if (!rejected.contains(choice) && ArtworkUrls.isUsable(choice)) return choice;
        }
        return "";
    }
}
