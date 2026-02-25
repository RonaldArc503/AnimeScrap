package com.example.anime.network;

import android.app.Activity;
import android.util.Log;

import com.example.anime.models.AnimeSearchResult;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class SearchScraper {
    private static final String TAG = "SearchScraper";
    private static final String BASE = "https://jkanime.net";
    private static final String USER_AGENT = "Mozilla/5.0 (Android) Chrome/120.0.0 Mobile";
    private static final int DEFAULT_TIMEOUT = 15000;

    public interface SearchCallback {
        void onResult(List<AnimeSearchResult> results);
        void onError(Exception e);
    }

    public static void search(Activity activity, String query, SearchCallback callback) {
        search(activity, query, DEFAULT_TIMEOUT, callback);
    }

    public static void search(Activity activity, String query, int timeoutMs, SearchCallback callback) {
        new Thread(() -> {
            try {
                String q = URLEncoder.encode(query, StandardCharsets.UTF_8.toString());
                String url = BASE + "/?s=" + q;
                Log.d(TAG, "Trying Jsoup search: " + url);

                Connection.Response resp = Jsoup.connect(url)
                        .userAgent(USER_AGENT)
                        .timeout(timeoutMs)
                        .followRedirects(true)
                        .ignoreHttpErrors(true)
                        .execute();

                int status = resp.statusCode();
                if (status == 403) {
                    callback.onError(new Exception("HTTP 403"));
                    return;
                }

                Document doc = resp.parse();
                List<AnimeSearchResult> results = parseSearchDoc(doc);

                Log.d(TAG, "Jsoup found results: " + results.size());

                if (results.isEmpty()) {
                    // Fallback: render with WebView to allow JS
                    Log.d(TAG, "No results via Jsoup, falling back to WebView render");
                    ScheduleWebRenderer.renderRaw(activity, url, timeoutMs, new ScheduleWebRenderer.RawCallback() {
                        @Override
                        public void onHtml(String rawHtml) {
                            try {
                                Document d = Jsoup.parse(rawHtml);
                                List<AnimeSearchResult> r2 = parseSearchDoc(d);
                                Log.d(TAG, "WebView-rendered results: " + r2.size());
                                if (r2.isEmpty()) {
                                    callback.onError(new Exception("No results after WebView render"));
                                } else {
                                    callback.onResult(r2);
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
                    callback.onResult(results);
                }

            } catch (Exception e) {
                callback.onError(e);
            }
        }).start();
    }

    private static List<AnimeSearchResult> parseSearchDoc(Document doc) {
        List<AnimeSearchResult> out = new ArrayList<>();

        // Try common result structures
        Elements cards = doc.select(".result, .post, .item, .anime, .anime-card, .entry, .card, .listing article, .buscar .result");
        if (cards.isEmpty()) {
            // Try anchors with images
            for (Element a : doc.select("a[href]")) {
                if (a.selectFirst("img") != null) {
                    String href = a.absUrl("href");
                    String title = a.attr("title").trim();
                    if (title.isEmpty()) title = a.text().trim();
                    String img = a.selectFirst("img").absUrl("src");
                    if (!href.isEmpty() && !title.isEmpty()) {
                        out.add(new AnimeSearchResult(title, img, href));
                    }
                }
            }
            return out;
        }

        for (Element card : cards) {
            Element link = card.selectFirst("a[href]");
            if (link == null) continue;
            String href = link.absUrl("href");
            String title = null;
            Element t = card.selectFirst("h2, h3, h4, .title, .card-title, .entry-title");
            if (t != null) title = t.text().trim();
            if (title == null || title.isEmpty()) title = link.attr("title");
            if (title == null || title.isEmpty()) title = link.text();
            if (title == null) continue;
            String img = "";
            Element imgEl = card.selectFirst("img");
            if (imgEl != null) img = imgEl.absUrl("src");

            out.add(new AnimeSearchResult(title.trim(), img, href));
        }

        return out;
    }
}
