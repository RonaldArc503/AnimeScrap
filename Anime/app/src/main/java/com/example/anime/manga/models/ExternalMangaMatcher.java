package com.example.anime.manga.models;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Exact normalized title aliases only; partial results require an explicit user choice. */
public final class ExternalMangaMatcher {
    private ExternalMangaMatcher() {}
    public static String normalize(String value) { return AnimeMangaMatcher.normalize(value); }
    public static List<String> queries(String title, List<String> aliases) {
        Map<String, String> queries = new LinkedHashMap<>();
        addQuery(queries, title);
        if (aliases != null) for (String alias : aliases) addQuery(queries, alias);
        return new ArrayList<>(queries.values()).subList(0, Math.min(3, queries.size()));
    }
    private static void addQuery(Map<String, String> queries, String value) {
        String normalized = normalize(value);
        if (!normalized.isEmpty()) queries.putIfAbsent(normalized, value.trim());
    }
    public static List<MangaItem> exact(String title, List<String> aliases, List<MangaItem> items) {
        Set<String> targets = new LinkedHashSet<>(); targets.add(normalize(title));
        if (aliases != null) for (String alias : aliases) targets.add(normalize(alias));
        targets.remove("");
        Map<String, MangaItem> matches = new LinkedHashMap<>();
        if (items != null) for (MangaItem item : items) {
            if (item != null && item.getId() != null && targets.contains(normalize(item.getTitle()))) {
                matches.putIfAbsent(item.getId(), item);
            }
        }
        return new ArrayList<>(matches.values());
    }
    public static MangaItem unambiguous(String title, List<String> aliases, List<MangaItem> items) {
        List<MangaItem> matches = exact(title, aliases, items);
        return matches.size() == 1 ? matches.get(0) : null;
    }
}
