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
import java.util.List;

public class AnimeDetailScraper {
    private static final String TAG = "AnimeDetailScraper";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";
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
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                        .header("Referer", "https://jkanime.net/")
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

                if (detail.getSeasons() == null || detail.getSeasons().isEmpty() ||
                        detail.getSeasons().get(0).getEpisodes().isEmpty()) {
                    // fallback to WebView render
                    ScheduleWebRenderer.renderRaw(activity, detailUrl, timeoutMs, new ScheduleWebRenderer.RawCallback() {
                        @Override
                        public void onHtml(String rawHtml) {
                            try {
                                Document d2 = Jsoup.parse(rawHtml);
                                d2.setBaseUri(detailUrl);
                                Log.d(TAG, "HTML length (rendered): " + (d2.html() != null ? d2.html().length() : 0));
                                AnimeDetail dd = parseDetailDoc(d2, detailUrl);
                                if (dd.getSeasons() == null || dd.getSeasons().isEmpty() ||
                                        dd.getSeasons().get(0).getEpisodes().isEmpty()) {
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

        // ── TÍTULO ──────────────────────────────────────────────────────────
        // jkanime.net: <h2 class="card-title"> o <h1> dentro de .anime__details
        Element titleEl = doc.selectFirst(
                ".anime__details__text h3, .anime__details__text h2, " +
                        ".anime-title, h2.card-title, h1.entry-title, h1.title, .post-title, h1");
        if (titleEl == null) {
            Element metaTitle = doc.selectFirst("meta[property=og:title], meta[name=title]");
            if (metaTitle != null) titleEl = metaTitle;
        }
        if (titleEl != null) {
            detail.setTitle(titleEl.hasAttr("content")
                    ? titleEl.attr("content").trim()
                    : titleEl.text().trim());
        }

        // ── IMAGEN ───────────────────────────────────────────────────────────
        // Orden de preferencia: og:image > data-animepic > src en contenedores conocidos
        String imageUrl = null;
        Element imgMeta = doc.selectFirst("meta[property=og:image]");
        if (imgMeta != null && imgMeta.hasAttr("content"))
            imageUrl = imgMeta.attr("content").trim();

        if (imageUrl == null || imageUrl.isEmpty()) {
            // jkanime: <img data-animepic="...">  o  .anime__details__pic img
            Element imgEl = doc.selectFirst(
                    "img[data-animepic], .anime__details__pic img, " +
                            ".d-thumb img, .poster img, .thumb img, .cover img, figure img");
            if (imgEl != null) {
                imageUrl = imgEl.hasAttr("data-animepic")
                        ? imgEl.attr("data-animepic")
                        : imgEl.absUrl("src");
            }
        }
        if (imageUrl != null && !imageUrl.isEmpty()) detail.setPoster(imageUrl);
        else Log.w(TAG, "No image found for " + sourceUrl);

        // ── SINOPSIS ─────────────────────────────────────────────────────────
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
        if (desc != null && !desc.trim().isEmpty()) detail.setDescription(desc.trim());
        else Log.w(TAG, "No synopsis found for " + sourceUrl);

        // ── AUDIO LATINO ─────────────────────────────────────────────────────
        // jkanime muestra "Idiomas: Japonés , Español Latino" en el detalle
        String rawHtmlFull = doc.html();
        boolean latino = false;
        // Estrategia 1: buscar "Idiomas" seguido de "Latino" en el HTML crudo
        if (rawHtmlFull != null) {
            java.util.regex.Matcher mLat = java.util.regex.Pattern
                    .compile("Idiomas[^<]{0,200}(Latino|Español\\s*Latino)",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(rawHtmlFull);
            if (mLat.find()) latino = true;
        }
        // Estrategia 2: buscar "LATINO" en el título de la página
        if (!latino) {
            Element titleTag = doc.selectFirst("title");
            if (titleTag != null && titleTag.text().toUpperCase().contains("LATINO")) {
                latino = true;
            }
        }
        // Estrategia 3: buscar selectores de idioma "Espanol latino"
        if (!latino && rawHtmlFull != null) {
            if (rawHtmlFull.toLowerCase().contains("espanol latino")
                    || rawHtmlFull.toLowerCase().contains("español latino")) {
                latino = true;
            }
        }
        detail.setHasLatino(latino);
        Log.d(TAG, "Latino audio detected: " + latino + " for " + sourceUrl);

        // ── EPISODIOS ────────────────────────────────────────────────────────
        // jkanime pagina episodios vía AJAX (16 por página).
        // Estrategia: extraer el slug y el número máximo de episodio,
        // luego generar TODAS las URLs programáticamente.
        List<Season> seasons = new ArrayList<>();
        String slug = extractSlugFromUrl(sourceUrl);
        int maxEp = findMaxEpisodeNumber(doc, slug);

        Log.d(TAG, "Slug: '" + slug + "', Max episode detected: " + maxEp);

        if (maxEp > 0 && slug != null && !slug.isEmpty()) {
            Season season = new Season("Temporada 1");
            for (int i = 1; i <= maxEp; i++) {
                Episode e = new Episode();
                e.setTitle("Episodio " + i);
                e.setEpisodeNumber(String.valueOf(i));
                e.setDetailUrl("https://jkanime.net/" + slug + "/" + i + "/");
                e.setEpisodeNumberInt(i);
                season.getEpisodes().add(e);
            }
            seasons.add(season);
        }

        Log.d(TAG, "Total episodes generated: " + maxEp + " for " + sourceUrl);
        if (maxEp <= 0) Log.e(TAG, "No episodes detected for " + sourceUrl);

        detail.setSeasons(seasons);
        return detail;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** Extrae el slug del anime desde una URL (ej: "https://jkanime.net/one-piece/" → "one-piece") */
    private static String extractSlugFromUrl(String url) {
        if (url == null) return null;
        String path = url.replaceAll("https?://jkanime\\.net/?", "");
        if (path.isEmpty()) return null;
        String[] parts = path.split("/");
        if (parts.length > 0 && !parts[0].isEmpty()) {
            return parts[0];
        }
        return null;
    }

    /**
     * Encuentra el número máximo de episodio usando múltiples estrategias.
     * Escanea el HTML crudo (no solo DOM) para encontrar datos cargados por JS.
     */
    private static int findMaxEpisodeNumber(Document doc, String slug) {
        int max = 0;
        // Usar HTML crudo para capturar contenido en <option>, data-attrs, scripts, etc.
        String rawHtml = doc.html();

        // ── Estrategia 1: buscar URLs /{slug}/{número}/ en TODO el HTML ──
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
        Log.d(TAG, "findMaxEp strategy 1 (slug URLs in raw HTML): " + max);

        // ── Estrategia 2: tabs "Ep X - Y" en HTML crudo (acepta -, –, —) ──
        java.util.regex.Matcher m2 = java.util.regex.Pattern
                .compile("Ep\\s*(\\d+)\\s*[-\\u2013\\u2014]\\s*(\\d+)")
                .matcher(rawHtml);
        while (m2.find()) {
            try {
                int n = Integer.parseInt(m2.group(2));
                if (n > max) max = n;
            } catch (Exception ignored) {}
        }
        Log.d(TAG, "findMaxEp strategy 2 (Ep X-Y in raw HTML): " + max);

        // ── Estrategia 3: metadato "Episodios" seguido de número (cruza tags HTML) ──
        java.util.regex.Matcher m3 = java.util.regex.Pattern
                .compile("Episodios[^\\d]{0,80}(\\d+)", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(rawHtml);
        while (m3.find()) {
            try {
                int n = Integer.parseInt(m3.group(1));
                if (n > 0 && n < 10000 && n > max) max = n;
            } catch (Exception ignored) {}
        }
        Log.d(TAG, "findMaxEp strategy 3 (Episodios:N in raw HTML): " + max);

        // ── Estrategia 4: enlace "último episodio" o "Nuevo" con URL de episodio ──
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
        Log.d(TAG, "findMaxEp strategy 4 (último/nuevo links): " + max);

        // ── Estrategia 5: body().text() completo para "Ep X - Y" (backup) ──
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
            Log.d(TAG, "findMaxEp strategy 5 (Ep X-Y in body text): " + max);
        }

        return max;
    }

    private static String cleanText(String t) {
        if (t == null) return "";
        return t.replaceAll("\\s+", " ").trim();
    }
}