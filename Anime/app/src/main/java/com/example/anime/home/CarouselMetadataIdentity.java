package com.example.anime.home;

import com.example.anime.completion.AnimeSeasonIdentity;
import com.example.anime.models.AnimeItem;
import com.example.anime.search.SearchMetadata;
import java.net.URI;
import java.util.*;

/** Discovery metadata may cross catalogs only through a unique exact work/season identity. */
public final class CarouselMetadataIdentity {
    private CarouselMetadataIdentity() { }
    public static boolean matches(AnimeItem provider, List<String> aliases) {
        if (provider == null || aliases == null || provider.getDetailUrl() == null) return false;
        boolean titleMatches = false, slugMatches = false;
        try {
            String path = new URI(provider.getDetailUrl()).getPath().replaceAll("/+$", "");
            String slug = path.substring(path.lastIndexOf('/') + 1).replace('-', ' ');
            for (String alias : aliases) {
                titleMatches |= AnimeSeasonIdentity.matches(alias, provider.getTitulo());
                slugMatches |= AnimeSeasonIdentity.matches(alias, slug);
            }
            return titleMatches && slugMatches;
        } catch (Exception invalid) { return false; }
    }
    public static AnimeItem unique(List<AnimeItem> candidates, List<String> aliases, String source) {
        AnimeItem match = null; String key = "";
        if (candidates == null) return null;
        for (AnimeItem candidate : candidates) if (matches(candidate, aliases)) {
            String current = SearchMetadata.key(source, candidate.getDetailUrl());
            if (current.isEmpty()) continue;
            if (match != null && !key.equals(current)) return null;
            match = candidate; key = current;
        }
        if (match != null) match.setFuente(source);
        return match;
    }
    public static boolean enrich(AnimeItem provider, List<String> aliases, String origin, String poster, String banner, String synopsis) {
        if (!matches(provider, aliases)) return false;
        if (poster != null && !poster.isEmpty()) { provider.setImagenUrl(poster); provider.setAnimePosterUrl(poster); }
        if (banner != null && !banner.isEmpty()) provider.setAnimeBannerUrl(banner);
        if (synopsis != null && !synopsis.isEmpty()) provider.setSinopsis(synopsis);
        provider.setCatalogMetadataSource(origin);
        return true;
    }
}
