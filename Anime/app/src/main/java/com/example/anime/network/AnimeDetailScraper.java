package com.example.anime.network;

import android.app.Activity;
import android.util.Log;

import com.example.anime.models.AnimeDetail;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

public class AnimeDetailScraper {
    private static final String TAG = "AnimeDetailScraper";
    private static final String USER_AGENT = "Mozilla/5.0 (Android) Chrome/120.0.0 Mobile";
    private static final int DEFAULT_TIMEOUT = 15000;

    public interface DetailCallback {
        void onResult(AnimeDetail detail);
        void onError(Exception e);
    }

    public static void fetch(Activity activity, String detailUrl, DetailCallback callback) {
        fetch(activity, detailUrl, DEFAULT_TIMEOUT, callback);
    }

    public static void fetch(Activity activity, String detailUrl, int timeoutMs, DetailCallback callback) {
        new Thread(() -> {
            try {
                Log.d(TAG, "Fetching detail URL: " + detailUrl);
                Connection.Response resp = Jsoup.connect(detailUrl)
                        .userAgent(USER_AGENT)
                        .timeout(timeoutMs)
                        .followRedirects(true)
                        .ignoreHttpErrors(true)
                        .execute();

                if (resp.statusCode() == 403) {
                    callback.onError(new Exception("HTTP 403"));
                    return;
                }

                Document doc = resp.parse();
                Log.d(TAG, "HTML length (initial): " + (doc.html() != null ? doc.html().length() : 0));
                AnimeDetail detail = parseDetailDoc(doc, detailUrl);
                if (detail.getSeasons() == null || detail.getSeasons().isEmpty()) {
                    // fallback to WebView render
                    ScheduleWebRenderer.renderRaw(activity, detailUrl, timeoutMs, new ScheduleWebRenderer.RawCallback() {
                        @Override
                        public void onHtml(String rawHtml) {
                            try {
                                Document d2 = Jsoup.parse(rawHtml);
                                Log.d(TAG, "HTML length (rendered): " + (d2.html() != null ? d2.html().length() : 0));
                                AnimeDetail dd = parseDetailDoc(d2, detailUrl);
                                if (dd.getSeasons() == null || dd.getSeasons().isEmpty()) {
                                    callback.onError(new Exception("No episodes found after render"));
                                } else {
                                    callback.onResult(dd);
                                }
                            } catch (Exception e) {
                                callback.onError(e);
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            callback.onError(e);
                        }
                    });
                } else {
                    callback.onResult(detail);
                }

            } catch (Exception e) {
                callback.onError(e);
            }
        }).start();
    }

    private static AnimeDetail parseDetailDoc(Document doc, String sourceUrl) {
        AnimeDetail detail = new AnimeDetail();

        // Title: try multiple sources including meta
        Element titleEl = doc.selectFirst("h1.entry-title, h1.title, .anime-title, .post-title");
        if (titleEl == null) {
            Element metaTitle = doc.selectFirst("meta[property=og:title], meta[name=title]");
            if (metaTitle != null) titleEl = metaTitle;
        }
        if (titleEl != null) detail.setTitle(titleEl.hasAttr("content") ? titleEl.attr("content").trim() : titleEl.text().trim());

        // Image: prefer og:image, then structural selectors in main article
        Element imgMeta = doc.selectFirst("meta[property=og:image], meta[name=og:image]");
        String imageUrl = null;
        if (imgMeta != null && imgMeta.hasAttr("content")) imageUrl = imgMeta.attr("content").trim();
        if (imageUrl == null || imageUrl.isEmpty()) {
            Element main = findMainContainer(doc);
            Element imgEl = null;
            if (main != null) imgEl = main.selectFirst(".poster img, .thumb img, .cover img, .anime-cover img, figure img, .entry-thumb img");
            if (imgEl == null) imgEl = doc.selectFirst(".poster img, .thumb img, .cover img, img.featured, figure img");
            if (imgEl != null) imageUrl = imgEl.absUrl("src");
        }
        if (imageUrl != null && !imageUrl.isEmpty()) detail.setPoster(imageUrl);
        else Log.w(TAG, "No image found for " + sourceUrl);

        // Synopsis/description: try meta description, then common containers
        String desc = null;
        Element metaDesc = doc.selectFirst("meta[name=description], meta[property=og:description]");
        if (metaDesc != null && metaDesc.hasAttr("content")) desc = metaDesc.attr("content");
        if (desc == null || desc.trim().isEmpty()) {
            Element main = findMainContainer(doc);
            Element descEl = null;
            if (main != null) descEl = main.selectFirst(".sinopsis, .anime-sinopsis, .summary, .description, .entry-content, .post-content");
            if (descEl == null) descEl = doc.selectFirst(".sinopsis, .summary, .description, .entry-content, .post-content");
            if (descEl != null) desc = cleanText(descEl.text());
        }
        if (desc != null && !desc.trim().isEmpty()) detail.setDescription(desc.trim());
        else Log.w(TAG, "No synopsis found for " + sourceUrl);

        // Episodes: search inside main container first
        List<Season> seasons = new ArrayList<>();
        Season season = new Season("Episodios");

        Element main = findMainContainer(doc);
        Elements eps = new Elements();
        if (main != null) {
            eps = main.select(".episodios a[href], .episodes a[href], .episode-list a[href], .list-episodes a[href], .chapter-list a[href], .eps a[href]");
        }
        if (eps.isEmpty()) {
            eps = doc.select(".episodios a[href], .episodes a[href], .episode-list a[href], .list-episodes a[href], .chapter-list a[href], .eps a[href]");
        }

        // Header-based detection: find headers with 'episod' text
        if (eps.isEmpty()) {
            for (Element h : doc.select("h2, h3, h4")) {
                String t = h.text().toLowerCase();
                if (t.contains("episod") || t.contains("capít") || t.contains("capitulo") || t.contains("cap")) {
                    Element sibling = h.nextElementSibling();
                    if (sibling != null) {
                        Elements found = sibling.select("a[href]");
                        if (!found.isEmpty()) {
                            eps = found;
                            break;
                        }
                    }
                }
            }
        }

        // Last resort: anchors with known episode URL patterns within main
        if (eps.isEmpty()) {
            Elements candidates = (main != null) ? main.select("a[href]") : doc.select("a[href]");
            for (Element a : candidates) {
                String href = a.absUrl("href");
                if (href.contains("/ver/") || href.contains("/episodio/") || href.matches(".*/ep[0-9]+.*")) {
                    if (!isIgnoredAnchor(a)) eps.add(a);
                }
            }
        }

        // Build episodes list
        for (Element a : eps) {
            if (isIgnoredAnchor(a)) continue;
            String href = a.absUrl("href");
            String title = a.text().trim();
            if (title.isEmpty()) title = a.attr("title");
            if (href == null || href.isEmpty() || title == null || title.isEmpty()) continue;
            Episode e = new Episode();
            e.setTitle(title);
            e.setEpisodeNumber(extractEpisodeNumber(title));
            e.setDetailUrl(href);
            season.getEpisodes().add(e);
        }

        // Remove duplicates by URL
        List<Episode> unique = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Episode ep : season.getEpisodes()) {
            String key = (ep.getDetailUrl() + "|" + ep.getTitle()).toLowerCase();
            if (!seen.contains(key)) { seen.add(key); unique.add(ep); }
        }
        season.setEpisodes(unique);

        // Log count
        Log.d(TAG, "Detected episodes: " + unique.size() + " for " + sourceUrl);
        if (unique.isEmpty()) Log.e(TAG, "No episodes detected for " + sourceUrl);

        // Compute numeric episode index with multiple heuristics, then sort ascending
        for (Episode ep : season.getEpisodes()) {
            int num = -1;
            // try numeric part from extracted episodeNumber string
            try {
                String s = ep.getEpisodeNumber();
                if (s != null && !s.trim().isEmpty()) {
                    String digits = s.replaceAll("[^0-9]", "");
                    if (!digits.isEmpty()) num = Integer.parseInt(digits);
                }
            } catch (Exception ignored) {}

            // if still unknown, try to parse from title (e.g., "Capítulo 12")
            if (num < 0) {
                try {
                    String t = ep.getTitle();
                    if (t != null) {
                        String digits = t.replaceAll("[^0-9]", "");
                        if (!digits.isEmpty()) num = Integer.parseInt(digits);
                    }
                } catch (Exception ignored) {}
            }

            // if still unknown, try to parse last number from URL
            if (num < 0) {
                try {
                    String href = ep.getDetailUrl();
                    if (href != null) {
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)(?!.*\\d)").matcher(href);
                        if (m.find()) {
                            num = Integer.parseInt(m.group(1));
                        }
                    }
                } catch (Exception ignored) {}
            }

            ep.setEpisodeNumberInt(num);
            if ((ep.getEpisodeNumber() == null || ep.getEpisodeNumber().trim().isEmpty()) && num >= 0) {
                ep.setEpisodeNumber(String.valueOf(num));
            }
        }

        // Sort: known numbers ascending first; unknown (-1) go to the end preserving relative order
        Collections.sort(season.getEpisodes(), new Comparator<Episode>() {
            @Override
            public int compare(Episode a, Episode b) {
                int na = a.getEpisodeNumberInt();
                int nb = b.getEpisodeNumberInt();
                if (na >= 0 && nb >= 0) return Integer.compare(na, nb);
                if (na >= 0) return -1;
                if (nb >= 0) return 1;
                return 0;
            }
        });

        seasons.add(season);
        detail.setSeasons(seasons);

        return detail;
    }

    private static Element findMainContainer(Document doc) {
        String[] selectors = new String[]{"article.post", "div.post", "div.single-content", "div.main-content", "#content", ".post-content", ".entry-content"};
        for (String sel : selectors) {
            Element e = doc.selectFirst(sel);
            if (e != null) return e;
        }
        return doc.body();
    }

    private static boolean isIgnoredAnchor(Element a) {
        String txt = a.text().toLowerCase();
        String cls = a.className().toLowerCase();
        if (txt.contains("reciente") || txt.contains("recomend") || cls.contains("reciente") || cls.contains("recommend")) return true;
        return false;
    }

    private static String extractEpisodeNumber(String text) {
        if (text == null) return "";
        String s = text.replaceAll("(?i)episodio|ep|capítulo|cap|chapter", "");
        s = s.replaceAll("[^0-9]", "");
        if (s.isEmpty()) return "";
        return s;
    }

    private static String cleanText(String t) {
        if (t == null) return "";
        return t.replaceAll("\\s+", " ").trim();
    }
}
