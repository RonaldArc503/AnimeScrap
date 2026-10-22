package com.example.anime.utils;

import com.example.anime.models.AnimeItem;
import java.util.ArrayList;
import java.util.List;

/** Copies for the shared carousel: publish renewable IDs instead of signed credentials. */
public final class CarouselCatalogArtwork {
    private CarouselCatalogArtwork() { }

    public static List<AnimeItem> forSharing(List<AnimeItem> items) {
        List<AnimeItem> copies = new ArrayList<>();
        if (items == null) return copies;
        for (AnimeItem item : items) {
            if (item == null) continue;
            AnimeItem copy = GsonInstance.getInstance().fromJson(
                    GsonInstance.getInstance().toJson(item), AnimeItem.class);
            String id = item.getKitsuAnimeId();
            if (id.isEmpty()) id = ArtworkUrls.kitsuAnimeId(item.getImagenUrl());
            if (id.isEmpty()) id = ArtworkUrls.kitsuAnimeId(item.getAnimePosterUrl());
            copy.setKitsuAnimeId(id);
            copy.setImagenUrl(ArtworkUrls.permanentOrEmpty(item.getImagenUrl()));
            copy.setAnimePosterUrl(ArtworkUrls.permanentOrEmpty(item.getAnimePosterUrl()));
            copy.setAnimeBannerUrl(ArtworkUrls.permanentOrEmpty(item.getAnimeBannerUrl()));
            copies.add(copy);
        }
        return copies;
    }
}
