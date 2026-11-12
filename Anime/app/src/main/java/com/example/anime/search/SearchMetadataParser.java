package com.example.anime.search;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Only the detail's own header/widget is evidence; recommendations and numeric script codes are not. */
public final class SearchMetadataParser {
    private SearchMetadataParser() { }
    public static SearchMetadata parse(String source, String url, String html, long now) {
        SearchMetadata result = new SearchMetadata(); result.key = SearchMetadata.key(source, url);
        result.origin = source + ":detail"; result.observedAt = now;
        Document doc = Jsoup.parse(html, url);
        Element scope = null;
        if ("animeav1".equals(source)) {
            Element title = doc.selectFirst("h1");
            if (title != null) for (Element parent = title.parent(); parent != null; parent = parent.parent()) {
                if (parent.tagName().equals("header")) { scope = parent; break; }
            }
            if (scope != null) for (Element span : scope.select("span")) {
                SearchMetadata.Status state = SearchMetadata.status(span.ownText());
                if (state != SearchMetadata.Status.UNKNOWN) { result.status = state; break; }
            }
        } else if ("jkanime".equals(source)) {
            scope = doc.selectFirst(".anime__details__content, .anime_info, .anime__details__widget");
            // Some layouts place the widget before anime_info; scope by its labelled data, never by page text.
            Element status = doc.selectFirst("li:has(span:matchesOwn((?i)Estado))");
            if (status != null) result.status = SearchMetadata.status(status.text().replaceFirst("(?i)Estado\\s*:", ""));
            Element genres = doc.selectFirst("li:has(span:matchesOwn((?i)G[eé]neros?))");
            if (genres != null) scope = genres;
        }
        if (scope != null) for (Element link : scope.select("a[href]")) {
            String href = link.attr("href");
            if (!(href.contains("?genre=") || href.contains("&genre=") || href.contains("/genero/"))) continue;
            String genre = SearchMetadata.genre(link.text());
            if (!genre.isEmpty() && !result.genres.contains(genre)) result.genres.add(genre);
        }
        result.genresKnown = !result.genres.isEmpty();
        Element facts = "animeav1".equals(source) ? scope : doc.selectFirst(".anime__details__widget, .anime__details__content, .anime_info");
        if (facts != null) {
            for (Element fact : facts.select("li, span, time, a[href]")) {
                String text = fact.ownText().trim();
                String value = SearchMetadata.format(text);
                if (!value.isEmpty() && result.format == null) result.format = value;
                String date = fact.tagName().equals("time") ? fact.attr("datetime") : text;
                if (date.matches("(?:19|20)\\d{2}(?:-\\d{2}(?:-\\d{2})?)?")) result.year = Integer.parseInt(date.substring(0, 4));
                Element label = fact.selectFirst("span");
                if (fact.tagName().equals("li") && label != null) {
                    String caption = label.text().toLowerCase(java.util.Locale.ROOT);
                    String content = fact.text().substring(label.text().length()).replaceFirst("^\\s*:\\s*", "").trim();
                    if (caption.matches(".*(?:año|ano|estreno|emisi[oó]n|lanzamiento).*")) {
                        java.util.regex.Matcher match = java.util.regex.Pattern.compile("\\b((?:19|20)\\d{2})\\b").matcher(content);
                        if (match.find()) result.year = Integer.parseInt(match.group(1));
                    }
                    if (caption.contains("tipo") || caption.contains("formato")) {
                        String normalized = SearchMetadata.format(content); if (!normalized.isEmpty()) result.format = normalized;
                    }
                }
            }
        }
        return result;
    }
}
