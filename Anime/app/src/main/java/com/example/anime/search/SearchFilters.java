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
    public static SearchMetadata.Decision decide(AnimeItem item, SearchMetadata metadata, boolean latino,
            int status, String genre, int year, String format) {
        if (!audioMatches(item, latino)) return SearchMetadata.Decision.REJECT;
        if (status == 0 && genre == null && year == 0 && format == null) return SearchMetadata.Decision.MATCH;
        return metadata == null ? SearchMetadata.Decision.UNKNOWN : metadata.decide(status, genre, year, format);
    }

    /** Stable sorting preserves relevance for equal values, and keeps missing years at the end. */
    public static void sort(java.util.List<AnimeItem> items, java.util.Map<String, SearchMetadata> metadata, int order) {
        if (order == 1) {
            java.text.Collator names = java.text.Collator.getInstance(new java.util.Locale("es"));
            items.sort((a, b) -> names.compare(a.getTitulo() == null ? "" : a.getTitulo(), b.getTitulo() == null ? "" : b.getTitulo()));
        }
        else if (order == 2 || order == 3) items.sort((a, b) -> {
            SearchMetadata left = metadata.get(SearchMetadata.key(a)), right = metadata.get(SearchMetadata.key(b));
            int x = left == null ? 0 : left.year, y = right == null ? 0 : right.year;
            if (x == 0 || y == 0) return x == y ? 0 : x == 0 ? 1 : -1;
            return order == 2 ? Integer.compare(y, x) : Integer.compare(x, y);
        });
    }
}
