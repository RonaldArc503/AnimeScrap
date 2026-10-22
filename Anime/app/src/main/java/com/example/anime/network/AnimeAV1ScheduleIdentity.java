package com.example.anime.network;

import java.io.IOException;
import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Reads a series' own MAL ID; genre/category IDs and related shows must never be used as identity. */
public final class AnimeAV1ScheduleIdentity {
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    private AnimeAV1ScheduleIdentity() { }

    public static int fetchMalId(String seriesUrl) throws IOException {
        if (!isSeriesUrl(seriesUrl)) throw new IOException("URL de serie AnimeAV1 inválida");
        return parseMalId(HumanRequestExecutor.getDocument(seriesUrl, USER_AGENT, 12000,
                "https://animeav1.com/").outerHtml(), seriesUrl);
    }

    public static boolean isSeriesUrl(String url) {
        try {
            URI uri = URI.create(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && "animeav1.com".equalsIgnoreCase(uri.getHost())
                    && uri.getPath().matches("/media/[a-zA-Z0-9_-]+/?");
        } catch (RuntimeException invalid) { return false; }
    }

    static int parseMalId(String html, String seriesUrl) {
        if (!isSeriesUrl(seriesUrl) || html == null) return 0;
        String path = URI.create(seriesUrl).getPath().replaceAll("/$", "");
        String slug = path.substring(path.lastIndexOf('/') + 1);
        // The provider serializes { ... slug:"the-series",malId:63382,seasons:... } in its loader data.
        // Anchor the ID to this exact slug, rather than taking the first malId found on the page.
        Pattern identity = Pattern.compile("(?:\"slug\"|slug)\\s*:\\s*\"" + Pattern.quote(slug)
                + "\"\\s*,\\s*(?:\"malId\"|malId)\\s*:\\s*(?:\"(\\d+)\"|(\\d+))\\s*[,}]");
        int found = 0;
        for (Element script : Jsoup.parse(html).select("script")) {
            Matcher matcher = identity.matcher(script.data());
            while (matcher.find()) {
                int id;
                try { id = Integer.parseInt(matcher.group(1) != null ? matcher.group(1) : matcher.group(2)); }
                catch (NumberFormatException invalid) { return 0; }
                if (id <= 0 || (found != 0 && found != id)) return 0;
                found = id;
            }
        }
        return found;
    }
}
