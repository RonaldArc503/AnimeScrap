package com.example.anime.search;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.SmartSearchQueryResolver;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.concurrent.CancellationException;

/** Provider order, aliases and ranking are shared by production and deterministic slow-request tests. */
public final class SearchQueryEngine {
    public interface Source { List<AnimeItem> search(String source, String query); }
    public interface Aliases { List<String> initial(String query); List<String> dynamic(String query); }
    private final Source source; private final Aliases aliases;
    public SearchQueryEngine(Source source, Aliases aliases) { this.source=source; this.aliases=aliases; }
    private void check(BooleanSupplier current) { if (!current.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new CancellationException(); }
    public List<AnimeItem> run(String query, BooleanSupplier current) {
        check(current); List<String> candidates=aliases.initial(query); check(current);
        List<AnimeItem> fallback = new ArrayList<>();
        for (String provider : Arrays.asList("animeav1", "jkanime")) for (String candidate : candidates) {
            List<AnimeItem> result=attempt(query,candidate,provider,current);
            if (strongMatch(candidate, result)) return result;
            if (fallback.isEmpty() && !result.isEmpty()) fallback = result;
        }
        if (query.length()>=3) {
            check(current); List<String> dynamic=aliases.dynamic(query); check(current);
            for (String alias : dynamic) {
                if (candidates.contains(alias)) continue;
                for (String provider : Arrays.asList("animeav1", "jkanime")) {
                    List<AnimeItem> result=attempt(query,alias,provider,current);
                    if (strongMatch(alias, result)) return result;
                    if (fallback.isEmpty() && !result.isEmpty()) fallback = result;
                }
            }
        }
        return fallback;
    }
    private boolean strongMatch(String candidate, List<AnimeItem> results) {
        String normalized = SmartSearchQueryResolver.normalizeText(candidate);
        if (normalized.isEmpty()) return false;
        for (AnimeItem item : results) {
            String title = SmartSearchQueryResolver.normalizeText(item.getTitulo());
            if (title.equals(normalized) || title.startsWith(normalized + " ") || title.endsWith(" " + normalized)
                    || normalized.length() >= 3 && !normalized.contains(" ") && title.startsWith(normalized)) return true;
        }
        return false;
    }
    private List<AnimeItem> attempt(String query,String candidate,String provider,BooleanSupplier current) {
        check(current); List<AnimeItem> found=source.search(provider,candidate); check(current);
        if (found==null) return new ArrayList<>();
        for (AnimeItem item : found) if (item!=null) {
            item.setFuente(provider);
            if (provider.equals("animeav1")) item.setDublado(CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getTitulo())
                    || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(item.getDetailUrl()));
        }
        return rankAndFilterByRelevance(query,candidate,found);
    }
    private List<AnimeItem> rankAndFilterByRelevance(String userQuery, String matchedQuery, List<AnimeItem> sourceResults) {
        if (sourceResults == null || sourceResults.isEmpty()) return new ArrayList<>();

        String normUserQuery = SmartSearchQueryResolver.normalizeText(userQuery);
        String normMatchedQuery = SmartSearchQueryResolver.normalizeText(matchedQuery);
        String[] queryTokens = normUserQuery.split(" ");
        List<RankedResult> ranked = new ArrayList<>();

        for (AnimeItem item : sourceResults) {
            String title = item != null && item.getTitulo() != null ? item.getTitulo() : "";
            String normTitle = SmartSearchQueryResolver.normalizeText(title);
            if (normTitle.isEmpty()) continue;

            int score = calculateMatchScore(normUserQuery, normMatchedQuery, queryTokens, normTitle);
            if (score <= 5) {
                ranked.add(new RankedResult(item, score, Math.abs(normTitle.length() - normUserQuery.length())));
            }
        }

        ranked.sort((a, b) -> {
            if (a.score != b.score) return Integer.compare(a.score, b.score);
            return Integer.compare(a.lengthDiff, b.lengthDiff);
        });

        List<AnimeItem> filtered = new ArrayList<>();
        for (RankedResult r : ranked) filtered.add(r.item);
        return filtered;
    }

    private int calculateMatchScore(String normUserQuery, String normMatchedQuery, String[] queryTokens, String normTitle) {
        // Coincidencia exacta con la query original o resuelta
        if (normTitle.equals(normUserQuery) || normTitle.equals(normMatchedQuery)) return 0;

        // Comienza con la query original o resuelta
        if (normTitle.startsWith(normUserQuery) || normTitle.startsWith(normMatchedQuery)) return 1;

        // Coincidencia por prefijos para palabras cortas (ej. "juju" para "Jujutsu Kaisen")
        for (String token : queryTokens) {
            if (token.length() >= 3 && SmartSearchQueryResolver.matchesPrefixOrToken(normTitle, token)) {
                return 2;
            }
        }

        // Todos los tokens presentes
        boolean allTokensPresent = true;
        for (String token : queryTokens) {
            if (token.isEmpty()) continue;
            if (!normTitle.contains(token)) {
                allTokensPresent = false;
                break;
            }
        }
        if (allTokensPresent) return 3;

        // El título contiene la query
        if (normTitle.contains(normUserQuery) || normTitle.contains(normMatchedQuery)) return 4;

        // Búsqueda difusa (Levenshtein)
        float similarity = com.example.anime.utils.SearchFuzzyMatcher.getSimilarity(normUserQuery, normTitle);
        if (similarity >= 60f) return 5;

        return 10;
    }

    private static class RankedResult {
        final AnimeItem item;
        final int score;
        final int lengthDiff;

        RankedResult(AnimeItem item, int score, int lengthDiff) {
            this.item = item;
            this.score = score;
            this.lengthDiff = lengthDiff;
        }
    }

}
