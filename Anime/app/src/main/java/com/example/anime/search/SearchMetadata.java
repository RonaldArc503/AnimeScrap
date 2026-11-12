package com.example.anime.search;

import com.example.anime.models.AnimeItem;
import com.example.anime.network.AniListApiClient;
import java.net.URI;
import java.text.Normalizer;
import java.util.*;

/** Search catalog facts, independent of watched/completed state and progress storage. */
public final class SearchMetadata {
    public enum Status { UNKNOWN, AIRING, FINISHED, UPCOMING }
    public enum Decision { MATCH, REJECT, UNKNOWN }
    public int version = 1;
    public String key;
    public Status status = Status.UNKNOWN;
    public List<String> genres = new ArrayList<>();
    public boolean genresKnown;
    public long observedAt;
    public String origin;
    public int year;
    public String format;

    public static String format(String value) {
        String v = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        switch (v) {
            case "TV": case "SERIE": case "SERIES": case "ANIME": return "TV";
            case "MOVIE": case "PELÍCULA": case "PELICULA": case "PELICULAS": return "MOVIE";
            case "OVA": case "OVAS": return "OVA";
            case "ONA": case "ONAS": return "ONA";
            case "SPECIAL": case "ESPECIAL": case "ESPECIALES": case "TV_SPECIAL": return "SPECIAL";
            case "TV_SHORT": case "CORTO": return "TV_SHORT";
            default: return "";
        }
    }

    public static String key(AnimeItem item) { return key(item.getFuente(), item.getDetailUrl()); }
    public static String key(String source, String url) {
        try {
            URI uri = new URI(url.trim()).normalize();
            String host = uri.getHost();
            if (host == null || !(uri.getScheme().equalsIgnoreCase("https") || uri.getScheme().equalsIgnoreCase("http"))) return "";
            return (source == null ? "" : source.toLowerCase(Locale.ROOT)) + "|" + host.toLowerCase(Locale.ROOT)
                    + uri.getPath().replaceAll("/+$", "");
        } catch (Exception invalid) { return ""; }
    }
    public static String genre(String value) {
        String normalized = Normalizer.normalize(value == null ? "" : value.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "").toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) return "";
        if (normalized.equals("ciencia ficcion") || normalized.equals("ciencia-ficcion") || normalized.equals("science fiction")) return "sci-fi";
        return AniListApiClient.mapGenre(normalized).slug;
    }
    public static Status status(String raw) {
        String value = Normalizer.normalize(raw == null ? "" : raw, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "").trim().toLowerCase(Locale.ROOT);
        if (value.matches(".*\\b(finalizado|concluido|terminado|finished)\\b.*")) return Status.FINISHED;
        if (value.matches(".*\\b(proximo|proximamente|estreno|not_yet_released|upcoming)\\b.*")) return Status.UPCOMING;
        if (value.matches(".*\\b(en emision|emitiendose|releasing|airing)\\b.*")) return Status.AIRING;
        return Status.UNKNOWN;
    }
    public Decision decide(int statusIndex, String genre) {
        Status wanted = statusIndex == 1 ? Status.AIRING : statusIndex == 2 ? Status.FINISHED : Status.UPCOMING;
        if (statusIndex > 0 && status != null && status != Status.UNKNOWN && status != wanted) return Decision.REJECT;
        if (genre != null && genresKnown && genres != null && !genres.contains(genre(genre))) return Decision.REJECT;
        if (statusIndex > 0 && (status == null || status == Status.UNKNOWN) || genre != null && (!genresKnown || genres == null)) return Decision.UNKNOWN;
        return Decision.MATCH;
    }
    public Decision decide(int statusIndex, String genre, int wantedYear, String wantedFormat) {
        Decision base = decide(statusIndex, genre);
        if (base == Decision.REJECT) return base;
        if (wantedYear > 0 && year > 0 && wantedYear != year) return Decision.REJECT;
        String actualFormat = format(format);
        if (wantedFormat != null && !actualFormat.isEmpty() && !wantedFormat.equals(actualFormat)) return Decision.REJECT;
        if (base == Decision.UNKNOWN || wantedYear > 0 && year <= 0
                || wantedFormat != null && actualFormat.isEmpty()) return Decision.UNKNOWN;
        return Decision.MATCH;
    }
    public boolean fresh(long now) {
        long ttl = status == Status.AIRING || status == Status.UPCOMING ? 3_600_000L : 86_400_000L;
        if (status == Status.UNKNOWN && !genresKnown) ttl = 300_000L;
        return version == 1 && observedAt > 0 && now >= observedAt && now - observedAt < ttl;
    }
}
