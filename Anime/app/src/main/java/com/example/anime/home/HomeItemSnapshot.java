package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Value captured at presentation time; later mutations cannot make a diff compare an object to itself. */
public final class HomeItemSnapshot {
    public final String identity;
    private final List<Object> content;
    private HomeItemSnapshot(AnimeItem item) {
        identity = text(item.getFuente()) + "\n" + text(item.getDetailUrl());
        content = Arrays.asList(item.getTitulo(), item.getEpisodio(), item.getImagenUrl(),
                item.getAnimePosterUrl(), item.getAnimeBannerUrl(), item.getEpisodeThumbnailUrl(),
                item.getSinopsis(), item.isAnime(), item.isDublado(), item.isHasLatino(),
                item.isNewEpisode(), item.getProgressMs(), item.getDurationMs(),
                item.getSeasonUrls() == null ? null : new ArrayList<>(item.getSeasonUrls()));
    }
    private static String text(String value) { return value == null ? "" : value.trim(); }
    public static List<HomeItemSnapshot> capture(List<AnimeItem> items) {
        List<HomeItemSnapshot> result = new ArrayList<>(items.size());
        for (AnimeItem item : items) result.add(new HomeItemSnapshot(item));
        return result;
    }
    @Override public boolean equals(Object other) {
        if (!(other instanceof HomeItemSnapshot)) return false;
        HomeItemSnapshot value = (HomeItemSnapshot) other;
        return identity.equals(value.identity) && content.equals(value.content);
    }
    @Override public int hashCode() { return Objects.hash(identity, content); }
}
