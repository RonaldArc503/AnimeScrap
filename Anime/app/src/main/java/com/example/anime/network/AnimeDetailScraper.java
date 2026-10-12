package com.example.anime.network;

import android.app.Activity;
import android.util.Log;

import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AnimeDetailScraper {
    private static final String TAG = "AnimeDetailScraper";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";
    private static final int DEFAULT_TIMEOUT = 15000;
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();

    public interface DetailCallback {
        void onResult(AnimeDetail detail);
        void onError(Exception e);
    }

    /**
     * Método asíncrono para obtener detalle de anime
     */
    public static void fetch(Activity activity, String detailUrl, DetailCallback callback) {
        fetch(activity, detailUrl, DEFAULT_TIMEOUT, callback);
    }

    public static void fetch(Activity activity, String detailUrl, int timeoutMs, DetailCallback callback) {
        if (detailUrl != null && detailUrl.toLowerCase().contains("animeav1.com")) {
            executor.execute(() -> {
                try {
                    AnimeDetail detail = AnimeAV1Scraper.getAnimeDetail(detailUrl);
                    if (callback != null) {
                        activity.runOnUiThread(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            callback.onResult(detail);
                        });
                    }
                } catch (Exception e) {
                    if (callback != null) {
                        activity.runOnUiThread(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            callback.onError(e);
                        });
                    }
                }
            });
            return;
        }

        if (detailUrl != null && detailUrl.toLowerCase().contains("animev1.com")) {
            executor.execute(() -> {
                try {
                    AnimeDetail detail = AnimeV1Scraper.getAnimeDetail(detailUrl);
                    if (callback != null) {
                        activity.runOnUiThread(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            callback.onResult(detail);
                        });
                    }
                } catch (Exception e) {
                    if (callback != null) {
                        activity.runOnUiThread(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            callback.onError(e);
                        });
                    }
                }
            });
            return;
        }
        
        if (detailUrl != null && detailUrl.toLowerCase().contains("jkanime.net")) {
            executor.execute(() -> {
                try {
                    AnimeDetail detail = JKAnimeScraper.getAnimeDetail(detailUrl);
                    if (callback != null) {
                        activity.runOnUiThread(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            callback.onResult(detail);
                        });
                    }
                } catch (Exception e) {
                    if (callback != null) {
                        activity.runOnUiThread(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            callback.onError(e);
                        });
                    }
                }
            });
            return;
        }

        executor.execute(() -> {
            try {
                String normalizedUrl = normalizeDetailUrl(detailUrl);
                Log.d(TAG, "Fetching detail URL: " + normalizedUrl + " (from: " + detailUrl + ")");

                Connection.Response resp = HumanRequestExecutor.executeJsoup(normalizedUrl, () ->
                    HumanRequestExecutor.buildConnection(normalizedUrl, USER_AGENT, timeoutMs, "https://jkanime.net/")
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                        .ignoreHttpErrors(true));

                if (resp.statusCode() == 403) {
                    if (callback != null) {
                        activity.runOnUiThread(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            callback.onError(new Exception("HTTP 403"));
                        });
                    }
                    return;
                }

                Document doc = resp.parse();
                Log.d(TAG, "HTML length (initial): " + (doc.html() != null ? doc.html().length() : 0));
                AnimeDetail detail = parseDetailDoc(doc, normalizedUrl);

                if (detail.getSeasons() == null || detail.getSeasons().isEmpty() ||
                        detail.getSeasons().get(0).getEpisodes().isEmpty()) {
                    // Fallback to WebView render para páginas con contenido dinámico
                    ScheduleWebRenderer.renderRaw(activity, normalizedUrl, timeoutMs, new ScheduleWebRenderer.RawCallback() {
                        @Override
                        public void onHtml(String rawHtml) {
                            try {
                                Document d2 = Jsoup.parse(rawHtml);
                                d2.setBaseUri(normalizedUrl);
                                Log.d(TAG, "HTML length (rendered): " + (d2.html() != null ? d2.html().length() : 0));
                                AnimeDetail dd = parseDetailDoc(d2, normalizedUrl);

                                if (dd.getSeasons() == null || dd.getSeasons().isEmpty() ||
                                        dd.getSeasons().get(0).getEpisodes().isEmpty()) {
                                    if (callback != null) {
                                        activity.runOnUiThread(() -> {
                                            if (activity.isFinishing() || activity.isDestroyed()) return;
                                            callback.onError(new Exception("No episodes found after render"));
                                        });
                                    }
                                } else {
                                    if (normalizedUrl.contains("latinoyt.com")) {
                                        detectLatinoYTSeasons(dd, normalizedUrl);
                                    }
                                    if (callback != null) {
                                        activity.runOnUiThread(() -> {
                                            if (activity.isFinishing() || activity.isDestroyed()) return;
                                            callback.onResult(dd);
                                        });
                                    }
                                }
                            } catch (Exception e) {
                                if (callback != null) {
                                    activity.runOnUiThread(() -> {
                                        if (activity.isFinishing() || activity.isDestroyed()) return;
                                        callback.onError(e);
                                    });
                                }
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            if (callback != null) {
                                activity.runOnUiThread(() -> {
                                    if (activity.isFinishing() || activity.isDestroyed()) return;
                                    callback.onError(e);
                                });
                            }
                        }
                    });
                } else {
                    if (normalizedUrl.contains("latinoyt.com")) {
                        detectLatinoYTSeasons(detail, normalizedUrl);
                    }
                    if (callback != null) {
                        activity.runOnUiThread(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            callback.onResult(detail);
                        });
                    }
                }

            } catch (Exception e) {
                Log.e(TAG, "Error fetching detail", e);
                if (callback != null) {
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        callback.onError(e);
                    });
                }
            }
        });
    }

    /**
     * Método síncrono para obtener detalle de anime (para usar con ExecutorService)
     */
    public static AnimeDetail fetchSync(String detailUrl) throws Exception {
        // Si la URL es de animeav1.com, usar AnimeAV1Scraper directamente
        if (detailUrl != null && detailUrl.toLowerCase().contains("animeav1.com")) {
            return AnimeAV1Scraper.getAnimeDetail(detailUrl);
        }

        // Si la URL es de animev1.com, usar AnimeV1Scraper directamente
        if (detailUrl != null && detailUrl.toLowerCase().contains("animev1.com")) {
            return AnimeV1Scraper.getAnimeDetail(detailUrl);
        }
        
        // Si la URL es de jkanime.net, usar JKAnimeScraper directamente (AJAX + Gson)
        if (detailUrl != null && detailUrl.toLowerCase().contains("jkanime.net")) {
            return JKAnimeScraper.getAnimeDetail(detailUrl);
        }

        String normalizedUrl = normalizeDetailUrl(detailUrl);
        Log.d(TAG, "Fetching detail URL sync: " + normalizedUrl);

        Connection.Response resp = HumanRequestExecutor.executeJsoup(normalizedUrl, () ->
            HumanRequestExecutor.buildConnection(normalizedUrl, USER_AGENT, DEFAULT_TIMEOUT, "https://jkanime.net/")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                .ignoreHttpErrors(true));

        if (resp.statusCode() == 403) {
            throw new Exception("HTTP 403");
        }

        Document doc = resp.parse();
        AnimeDetail detail = parseDetailDoc(doc, normalizedUrl);

        if ((detail.getSeasons() == null || detail.getSeasons().isEmpty() ||
                detail.getSeasons().get(0).getEpisodes().isEmpty()) &&
                !normalizedUrl.contains("animev1.com")) {
            // Para contenido dinámico, lanzamos excepción para que el llamador maneje
            throw new Exception("No episodes found in initial parse, may need dynamic rendering");
        }

        if (normalizedUrl.contains("latinoyt.com")) {
            detectLatinoYTSeasons(detail, normalizedUrl);
        }

        return detail;
    }

    private static AnimeDetail parseDetailDoc(Document doc, String sourceUrl) {
        AnimeDetail detail = new AnimeDetail();

        // TÍTULO
        Element titleEl = doc.selectFirst(
                ".anime__details__text h3, .anime__details__text h2, " +
                        ".anime-title, h2.card-title, h1.entry-title, h1.title, " +
                        ".post-title, h1");
        if (titleEl == null) {
            Element metaTitle = doc.selectFirst("meta[property=og:title], meta[name=title]");
            if (metaTitle != null) titleEl = metaTitle;
        }
        if (titleEl != null) {
            detail.setTitle(titleEl.hasAttr("content")
                    ? titleEl.attr("content").trim()
                    : titleEl.text().trim());
        } else {
            detail.setTitle("Sin título");
        }

        // IMAGEN
        String imageUrl = null;
        Element imgMeta = doc.selectFirst("meta[property=og:image]");
        if (imgMeta != null && imgMeta.hasAttr("content"))
            imageUrl = imgMeta.attr("content").trim();

        if (imageUrl == null || imageUrl.isEmpty()) {
            Element imgEl = doc.selectFirst(
                    "img[data-animepic], .anime__details__pic img, " +
                            ".d-thumb img, .poster img, .thumb img, .cover img, figure img");
            if (imgEl != null) {
                imageUrl = imgEl.hasAttr("data-animepic")
                        ? imgEl.attr("data-animepic")
                        : imgEl.absUrl("src");
            }
        }
        if (imageUrl != null && !imageUrl.isEmpty()) {
            detail.setPoster(imageUrl);
        } else {
            Log.w(TAG, "No image found for " + sourceUrl);
        }

        // SINOPSIS
        String desc = null;
        Element metaDesc = doc.selectFirst("meta[name=description], meta[property=og:description]");
        if (metaDesc != null && metaDesc.hasAttr("content"))
            desc = metaDesc.attr("content");

        if (desc == null || desc.trim().isEmpty()) {
            Element descEl = doc.selectFirst(
                    ".sinopsis p, .anime-sinopsis p, .anime__details__text p, " +
                            ".summary p, .description p, .sinopsis, .anime-sinopsis, " +
                            ".summary, .description, .entry-content, .post-content");
            if (descEl != null) desc = cleanText(descEl.text());
        }
        if (desc != null && !desc.trim().isEmpty()) {
            detail.setDescription(desc.trim());
        } else {
            detail.setDescription("Sin sinopsis disponible");
        }

        // AUDIO LATINO
        boolean latino = sourceUrl != null && sourceUrl.toLowerCase().contains("latinoyt.com");
        detail.setHasLatino(latino);

        // EPISODIOS
        List<Season> seasons = new ArrayList<>();
        String slug = extractSlugFromUrl(sourceUrl);
        String baseDomain = extractBaseDomain(sourceUrl);

        int totalEpisodes = 0;

        // Para Latinoyt
        if (baseDomain.contains("latinoyt.com")) {
            List<Episode> latinoEpisodes = extractLatinoYTEpisodes(doc, slug);
            if (!latinoEpisodes.isEmpty()) {
                Season season = new Season("Temporada 1");
                season.getEpisodes().addAll(latinoEpisodes);
                seasons.add(season);
                totalEpisodes = latinoEpisodes.size();
                Log.d(TAG, "LatinoYT episodios detectados: " + totalEpisodes);
            }
        }

        // Para JKAnime y otros
        if (seasons.isEmpty()) {
            int maxEp = findMaxEpisodeNumber(doc, slug);
            Log.d(TAG, "Slug: '" + slug + "', Max episode detected: " + maxEp);

            if (maxEp > 0 && slug != null && !slug.isEmpty()) {
                Season season = new Season("Temporada 1");
                for (int i = 1; i <= maxEp; i++) {
                    Episode e = new Episode();
                    e.setTitle("Episodio " + i);
                    e.setEpisodeNumber(String.valueOf(i));
                    e.setEpisodeNumberInt(i);

                    String episodeUrl;
                    if (baseDomain.contains("latinoyt.com")) {
                        episodeUrl = "https://latinoyt.com/anime/" + slug + "-capitulo-" + i + "/";
                    } else {
                        episodeUrl = "https://jkanime.net/" + slug + "/" + i + "/";
                    }

                    e.setDetailUrl(episodeUrl);
                    season.getEpisodes().add(e);
                }
                seasons.add(season);
                totalEpisodes = maxEp;
            }
        }

        Log.d(TAG, "Total episodes generated: " + totalEpisodes + " for " + sourceUrl);
        if (totalEpisodes <= 0) {
            Log.w(TAG, "No episodes detected for " + sourceUrl);
        }

        applyEpisodeThumbnailFallback(seasons, detail.getPoster());
        detail.setSeasons(seasons);
        return detail;
    }

    private static String extractSlugFromUrl(String url) {
        if (url == null) return null;

        try {
            String path = url;
            if (path.contains("jkanime.net")) {
                path = path.replaceAll("https?://jkanime\\.net/?", "");
            } else if (path.contains("latinoyt.com")) {
                path = path.replaceAll("https?://latinoyt\\.com/anime/?", "");
            } else {
                path = path.replaceAll("https?://[^/]+/?", "");
            }

            if (path.isEmpty()) return null;
            String[] parts = path.split("/");
            if (parts.length > 0 && !parts[0].isEmpty()) {
                // Limpiar el slug de números de episodio
                return parts[0].replaceAll("-capitulo-[0-9]+$", "")
                        .replaceAll("-episodio-[0-9]+$", "");
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extracting slug: " + e.getMessage());
        }
        return null;
    }

    private static String extractBaseDomain(String url) {
        if (url == null) return "";
        if (url.contains("jkanime.net")) return "jkanime.net";
        if (url.contains("latinoyt.com")) return "latinoyt.com";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("https?://([^/]+)")
                .matcher(url);
        if (m.find()) return m.group(1);
        return "";
    }

    private static int findMaxEpisodeNumber(Document doc, String slug) {
        int max = 0;
        String rawHtml = doc.html();

        // Estrategia 0 (LatinoYT): URLs tipo /anime/slug-capitulo-123/
        if (slug != null && !slug.isEmpty()) {
            java.util.regex.Pattern p0 = java.util.regex.Pattern.compile(
                    "/anime/" + java.util.regex.Pattern.quote(slug) + "-capitulo-(\\d+)/",
                    java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher m0 = p0.matcher(rawHtml);
            while (m0.find()) {
                try {
                    int n = Integer.parseInt(m0.group(1));
                    if (n > max && n < 10000) max = n;
                } catch (Exception ignored) {}
            }
        }

        // Estrategia 1: buscar URLs /{slug}/{número}/
        if (slug != null && !slug.isEmpty()) {
            java.util.regex.Pattern p1 = java.util.regex.Pattern
                    .compile("/" + java.util.regex.Pattern.quote(slug) + "/(\\d+)");
            java.util.regex.Matcher m1 = p1.matcher(rawHtml);
            while (m1.find()) {
                try {
                    int n = Integer.parseInt(m1.group(1));
                    if (n > max && n < 10000) max = n;
                } catch (Exception ignored) {}
            }
        }

        // Estrategia 2: tabs "Ep X - Y"
        java.util.regex.Matcher m2 = java.util.regex.Pattern
                .compile("Ep\\s*(\\d+)\\s*[-\\u2013\\u2014]\\s*(\\d+)")
                .matcher(rawHtml);
        while (m2.find()) {
            try {
                int n = Integer.parseInt(m2.group(2));
                if (n > max) max = n;
            } catch (Exception ignored) {}
        }

        // Estrategia 3: metadato "Episodios" seguido de número
        java.util.regex.Matcher m3 = java.util.regex.Pattern
                .compile("Episodios[^\\d]{0,80}(\\d+)", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(rawHtml);
        while (m3.find()) {
            try {
                int n = Integer.parseInt(m3.group(1));
                if (n > 0 && n < 10000 && n > max) max = n;
            } catch (Exception ignored) {}
        }

        // Estrategia 4: enlace "último episodio"
        Elements allLinks = doc.select("a[href]");
        for (Element a : allLinks) {
            String href = a.attr("href");
            java.util.regex.Matcher m4 = java.util.regex.Pattern
                    .compile("/(\\d+)/?$").matcher(href);
            if (m4.find()) {
                String aText = a.text().toLowerCase() + " " + a.attr("title").toLowerCase();
                if (aText.contains("ltimo") || aText.contains("último") || aText.contains("ultimo")
                        || aText.contains("nuevo") || aText.contains("capitulo")) {
                    try {
                        int n = Integer.parseInt(m4.group(1));
                        if (n > max && n < 10000) max = n;
                    } catch (Exception ignored) {}
                }
            }
        }

        // Estrategia 5: body text
        if (max == 0) {
            String bodyText = doc.body() != null ? doc.body().text() : "";
            java.util.regex.Matcher m5 = java.util.regex.Pattern
                    .compile("Ep\\s*(\\d+)\\s*[-\\u2013\\u2014]\\s*(\\d+)")
                    .matcher(bodyText);
            while (m5.find()) {
                try {
                    int n = Integer.parseInt(m5.group(2));
                    if (n > max) max = n;
                } catch (Exception ignored) {}
            }
        }

        // Estrategia 6: /capitulo-N/
        if (max == 0) {
            java.util.regex.Matcher m6 = java.util.regex.Pattern
                    .compile("/capitulo-(\\d+)/", java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(rawHtml);
            while (m6.find()) {
                try {
                    int n = Integer.parseInt(m6.group(1));
                    if (n > max && n < 10000) max = n;
                } catch (Exception ignored) {}
            }
        }

        // Estrategia 7: palabras clave
        if (max == 0) {
            java.util.regex.Matcher m7 = java.util.regex.Pattern
                    .compile("(?:capitulo|chapter|episode|ep[\\s\\.]?)\\s*[:#\\-]?\\s*(\\d{1,4})",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(rawHtml);
            while (m7.find()) {
                try {
                    int n = Integer.parseInt(m7.group(1));
                    if (n > 0 && n < 10000 && n > max) max = n;
                } catch (Exception ignored) {}
            }
        }

        // Estrategia 8: select/dropdown
        if (max == 0) {
            Elements options = doc.select("option, li[data-ep], div[data-episode]");
            for (Element opt : options) {
                String text = opt.text() + " " + opt.attr("value") + " " + opt.attr("data-ep") + " " + opt.attr("data-episode");
                java.util.regex.Matcher m8 = java.util.regex.Pattern
                        .compile("(\\d{1,4})")
                        .matcher(text);
                while (m8.find()) {
                    try {
                        int n = Integer.parseInt(m8.group(1));
                        if (n > 0 && n < 10000 && n > max) max = n;
                    } catch (Exception ignored) {}
                }
            }
        }

        // Fallback: al menos 1 episodio
        if (max == 0 && rawHtml.length() > 50000) {
            max = 1;
        }

        return max;
    }

    private static List<Episode> extractLatinoYTEpisodes(Document doc, String slug) {
        List<Episode> episodes = new ArrayList<>();
        if (doc == null || slug == null || slug.isEmpty()) return episodes;

        Map<Integer, String> byEpisode = new LinkedHashMap<>();
        Map<Integer, String> thumbnailByEpisode = new LinkedHashMap<>();

        Pattern episodePattern = Pattern.compile(
                "https?://[^\\s\"']+/anime/" + java.util.regex.Pattern.quote(slug) +
                        "-(?:capitulo|episodio)-(\\d+)/?",
                java.util.regex.Pattern.CASE_INSENSITIVE);

        // Buscar en enlaces
        for (Element a : doc.select("a[href*='/anime/']")) {
            String href = a.absUrl("href");
            if (href == null || href.isEmpty()) continue;
            String clean = href.split("[#?]", 2)[0];
            if (!clean.endsWith("/")) clean += "/";

            Matcher m = episodePattern.matcher(clean);
            if (m.find()) {
                try {
                    int ep = Integer.parseInt(m.group(1));
                    if (ep > 0 && ep < 10000 && !byEpisode.containsKey(ep)) {
                        byEpisode.put(ep, clean);
                        String thumbnail = extractEpisodeThumbnail(a);
                        if (thumbnail != null) {
                            thumbnailByEpisode.put(ep, thumbnail);
                        }
                    }
                } catch (Exception ignored) {}
            }
        }

        // Buscar en HTML raw
        String rawHtml = doc.html();
        Pattern rawPattern = Pattern.compile(
                "(?:https?://[^\\s\"']+)?/anime/" + java.util.regex.Pattern.quote(slug) +
                        "-(?:capitulo|episodio)-(\\d+)/?",
                java.util.regex.Pattern.CASE_INSENSITIVE);
        Matcher rawMatcher = rawPattern.matcher(rawHtml);
        while (rawMatcher.find()) {
            try {
                int ep = Integer.parseInt(rawMatcher.group(1));
                if (ep <= 0 || ep >= 10000 || byEpisode.containsKey(ep)) continue;
                String match = rawMatcher.group();
                String fullUrl = match.startsWith("http") ? match : ("https://latinoyt.com" + match);
                fullUrl = fullUrl.split("[#?]", 2)[0];
                if (!fullUrl.endsWith("/")) fullUrl += "/";
                byEpisode.put(ep, fullUrl);
            } catch (Exception ignored) {}
        }

        if (byEpisode.isEmpty()) return episodes;

        List<Integer> ordered = new ArrayList<>(byEpisode.keySet());
        Collections.sort(ordered);
        for (Integer ep : ordered) {
            Episode e = new Episode();
            e.setEpisodeNumber(String.valueOf(ep));
            e.setEpisodeNumberInt(ep);
            e.setTitle("Episodio " + ep);
            e.setDetailUrl(byEpisode.get(ep));
            e.setThumbnail(thumbnailByEpisode.get(ep));
            episodes.add(e);
        }
        return episodes;
    }

    private static String extractEpisodeThumbnail(Element link) {
        if (link == null) return null;

        String direct = extractImageCandidate(link);
        if (direct != null) return direct;

        Element current = link;
        for (int depth = 0; current != null && depth < 5; depth++) {
            String candidate = extractImageCandidate(current);
            if (candidate != null) return candidate;

            for (Element child : current.children()) {
                candidate = extractImageCandidate(child);
                if (candidate != null) return candidate;
            }
            current = current.parent();
        }

        return null;
    }

    private static String extractImageCandidate(Element element) {
        if (element == null) return null;

        String[] attributeKeys = {
                "data-setbg", "data-src", "data-lazy-src", "data-original",
                "data-thumb", "data-thumbnail", "poster", "src"
        };
        for (String key : attributeKeys) {
            String value = element.absUrl(key);
            if (value.isEmpty()) value = element.attr(key);
            String normalized = normalizeThumbnailCandidate(value);
            if (normalized != null) return normalized;
        }

        Element img = element.selectFirst("img");
        if (img != null && img != element) {
            for (String key : attributeKeys) {
                String value = img.absUrl(key);
                if (value.isEmpty()) value = img.attr(key);
                String normalized = normalizeThumbnailCandidate(value);
                if (normalized != null) return normalized;
            }
        }

        String style = element.attr("style");
        if (style != null && !style.isEmpty()) {
            Matcher matcher = Pattern.compile("url\\((['\"]?)([^'\")]+)\\1\\)", Pattern.CASE_INSENSITIVE)
                    .matcher(style);
            if (matcher.find()) {
                String value = matcher.group(2);
                if (value != null && value.startsWith("//")) value = "https:" + value;
                String normalized = normalizeThumbnailCandidate(value);
                if (normalized != null) return normalized;
            }
        }

        return null;
    }

    private static String normalizeThumbnailCandidate(String candidate) {
        if (candidate == null) return null;
        String normalized = candidate.trim();
        if (normalized.isEmpty()) return null;
        if (normalized.startsWith("//")) normalized = "https:" + normalized;

        String lower = normalized.toLowerCase();
        if (lower.contains("placeholder")
                || lower.contains("blank.gif")
                || lower.contains("spinner")
                || lower.endsWith("logo.svg")) {
            return null;
        }
        return normalized;
    }

    private static String cleanText(String t) {
        if (t == null) return "";
        return t.replaceAll("\\s+", " ").trim();
    }

    private static String normalizeDetailUrl(String url) {
        if (url == null) return "";
        String normalized = url.trim();
        if (!normalized.endsWith("/")) normalized += "/";

        // LatinoYT episodio -> detalle anime
        if (normalized.contains("latinoyt.com/anime/")) {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(https?://[^/]+/anime/)([^/]+)/?", java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(normalized);
            if (m.find()) {
                String slug = m.group(2)
                        .replaceAll("-capitulo-[0-9]+$", "")
                        .replaceAll("-episodio-[0-9]+$", "");
                return m.group(1) + slug + "/";
            }
        }

        // JKAnime episodio -> detalle anime
        try {
            String trimmed = normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
            int lastSlash = trimmed.lastIndexOf('/');
            if (lastSlash > 0) {
                String tail = trimmed.substring(lastSlash + 1);
                if (tail.matches("\\d+")) {
                    return trimmed.substring(0, lastSlash + 1);
                }
            }
        } catch (Exception ignored) {}

        return normalized;
    }

    private static void detectLatinoYTSeasons(AnimeDetail detail, String currentUrl) {
        if (detail == null || detail.getTitle() == null) return;

        try {
            List<AnimeItem> searchResults = LatinoYTScraper.searchAnimeAllResults(detail.getTitle());

            if (searchResults != null && !searchResults.isEmpty()) {
                AnimeItem mainItem = searchResults.get(0);

                if (mainItem.getSeasonUrls() != null) {
                    for (String seasonUrl : mainItem.getSeasonUrls()) {
                        if (seasonUrl != null && !seasonUrl.isEmpty() && !seasonUrl.equals(currentUrl)) {
                            detail.addSeasonUrl(seasonUrl);
                            Log.d(TAG, "Added season URL from search: " + seasonUrl);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "Could not detect additional seasons: " + e.getMessage());
        }
    }

    private static void applyEpisodeThumbnailFallback(List<Season> seasons, String fallbackPoster) {
        if (seasons == null || seasons.isEmpty()) return;
        if (fallbackPoster == null || fallbackPoster.trim().isEmpty()) return;

        String safeFallback = fallbackPoster.trim();
        for (Season season : seasons) {
            if (season == null || season.getEpisodes() == null) continue;
            for (Episode episode : season.getEpisodes()) {
                if (episode == null) continue;
                if (episode.getThumbnail() == null || episode.getThumbnail().trim().isEmpty()) {
                    episode.setThumbnail(safeFallback);
                }
            }
        }
    }
}
