package com.example.anime.search;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.CanonicalAnimeUtil;

/** Audio remains based on explicit catalog flags/tags; status and genre require catalog facts. */
public final class SearchFilters {
    private SearchFilters() { }
    public static boolean audioMatches(AnimeItem item, boolean latino) {
        return !latino || item.isDublado() || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getTitulo())
                || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getDetailUrl());
    }
    public static SearchMetadata.Decision decide(AnimeItem item, SearchMetadata metadata, boolean latino, int status, String genre) {
        if (!audioMatches(item, latino)) return SearchMetadata.Decision.REJECT;
        if (status == 0 && genre == null) return SearchMetadata.Decision.MATCH;
        return metadata == null ? SearchMetadata.Decision.UNKNOWN : metadata.decide(status, genre);
    }
}
