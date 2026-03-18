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
                String normalizedUrl = normalizeDetailUrl(detailUrl);
                Log.d(TAG, "Fetching detail URL: " + normalizedUrl + " (from: " + detailUrl + ")");
                Connection.Response resp = Jsoup.connect(normalizedUrl)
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
                AnimeDetail detail = parseDetailDoc(doc, normalizedUrl);

                if (detail.getSeasons() == null || detail.getSeasons().isEmpty() ||
                        detail.getSeasons().get(0).getEpisodes().isEmpty()) {
                    // fallback to WebView render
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
                                    callback.onError(new Exception("No episodes found after render"));
                                } else {
                                    // Detectar temporadas adicionales si es LatinoYT
                                    if (normalizedUrl.contains("latinoyt.com")) {
                                        detectLatinoYTSeasons(dd, normalizedUrl);
                                    }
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
                    // Detectar temporadas adicionales si es LatinoYT
                    if (normalizedUrl.contains("latinoyt.com")) {
                        detectLatinoYTSeasons(detail, normalizedUrl);
                    }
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
        // IMPORTANTE: Solo LatinoYT tiene DOBLAJE real (Doblado)
        // JKAnime y otros servidores tienen SUBTÍTULOS (Subtitulado)
        // No confiar en etiquetas HTML de JKAnime que dicen "Español Latino" - eso es incorrecto
        boolean latino = sourceUrl != null && sourceUrl.toLowerCase().contains("latinoyt.com");
        detail.setHasLatino(latino);
        Log.d(TAG, "Latino audio detected: " + latino + " for " + sourceUrl + " (only LatinoYT has dubbed content)");

        // ── EPISODIOS ────────────────────────────────────────────────────────
        List<Season> seasons = new ArrayList<>();
        String slug = extractSlugFromUrl(sourceUrl);
        String baseDomain = extractBaseDomain(sourceUrl);

        int totalEpisodes = 0;
        if (baseDomain.contains("latinoyt.com")) {
            // En LatinoYT algunos títulos muestran "Episodios: N" pero no todos están publicados.
            // Priorizar enlaces reales detectados en HTML para evitar URLs 404.
            List<Episode> latinoEpisodes = extractLatinoYTEpisodes(doc, slug);
            if (!latinoEpisodes.isEmpty()) {
                Season season = new Season("Temporada 1");
                season.getEpisodes().addAll(latinoEpisodes);
                seasons.add(season);
                totalEpisodes = latinoEpisodes.size();
                Log.d(TAG, "LatinoYT episodios reales detectados: " + totalEpisodes);
            }
        }

        if (seasons.isEmpty()) {
            // Fallback para JKAnime y para casos donde no se pudo detectar lista real.
            int maxEp = findMaxEpisodeNumber(doc, slug);
            Log.d(TAG, "Slug: '" + slug + "', Max episode detected: " + maxEp);

            if (maxEp > 0 && slug != null && !slug.isEmpty()) {
                Season season = new Season("Temporada 1");
                for (int i = 1; i <= maxEp; i++) {
                    Episode e = new Episode();
                    e.setTitle("Episodio " + i);
                    e.setEpisodeNumber(String.valueOf(i));

                    String episodeUrl;
                    if (baseDomain.contains("latinoyt.com")) {
                        episodeUrl = "https://latinoyt.com/anime/" + slug + "-capitulo-" + i + "/";
                    } else {
                        episodeUrl = "https://jkanime.net/" + slug + "/" + i + "/";
                    }

                    e.setDetailUrl(episodeUrl);
                    e.setEpisodeNumberInt(i);
                    season.getEpisodes().add(e);
                }
                seasons.add(season);
                totalEpisodes = maxEp;
            }
        }

        Log.d(TAG, "Total episodes generated: " + totalEpisodes + " for " + sourceUrl);
        if (totalEpisodes <= 0) Log.e(TAG, "No episodes detected for " + sourceUrl);

        detail.setSeasons(seasons);
        return detail;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** Extrae el slug del anime desde una URL (ej: "https://jkanime.net/one-piece/" → "one-piece") */
    private static String extractSlugFromUrl(String url) {
        if (url == null) return null;
        
        // Maneja ambos: jkanime.net y latinoyt.com
        String path = url;
        if (path.contains("jkanime.net")) {
            path = path.replaceAll("https?://jkanime\\.net/?", "");
        } else if (path.contains("latinoyt.com")) {
            path = path.replaceAll("https?://latinoyt\\.com/anime/?", "");
        } else {
            // Fallback: extrae el primer segmento después del dominio
            path = path.replaceAll("https?://[^/]+/?", "");
        }
        
        if (path.isEmpty()) return null;
        String[] parts = path.split("/");
        if (parts.length > 0 && !parts[0].isEmpty()) {
            return parts[0];
        }
        return null;
    }

    /** Extrae el dominio base de una URL */
    private static String extractBaseDomain(String url) {
        if (url == null) return "";
        if (url.contains("jkanime.net")) return "jkanime.net";
        if (url.contains("latinoyt.com")) return "latinoyt.com";
        // Extrae dominio genérico
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("https?://([^/]+)")
                .matcher(url);
        if (m.find()) return m.group(1);
        return "";
    }

    /**
     * Encuentra el número máximo de episodio usando múltiples estrategias.
     * Escanea el HTML crudo (no solo DOM) para encontrar datos cargados por JS.
     */
    private static int findMaxEpisodeNumber(Document doc, String slug) {
        int max = 0;
        // Usar HTML crudo para capturar contenido en <option>, data-attrs, scripts, etc.
        String rawHtml = doc.html();

        // ── Estrategia 0 (LatinoYT): URLs tipo /anime/slug-capitulo-123/ ──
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
            Log.d(TAG, "findMaxEp strategy 0 (latinoyt slug-capitulo-N): " + max);
        }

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

        // ── Estrategia 6: buscar URLs tipo /capitulo-N/ en HTML crudo ──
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
            if (max > 0) {
                Log.d(TAG, "findMaxEp strategy 6 (capitulo-N URLs): " + max);
            }
        }

        // ── Estrategia 7: buscar palabras clave "capitulo", "episode", "ep" seguidas de número ──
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
            if (max > 0) {
                Log.d(TAG, "findMaxEp strategy 7 (keyword patterns): " + max);
            }
        }

        // ── Estrategia 8: buscar en opciones de select/dropdown ──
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
            if (max > 0) {
                Log.d(TAG, "findMaxEp strategy 8 (select/dropdown options): " + max);
            }
        }

        // ── Estrategia 9: Si aún no encontramos nada pero el HTML es largo, asumir que existe el anime ──
        if (max == 0 && rawHtml.length() > 50000) {
            // La página cargó contenido significativo, probablemente tiene al menos 1 episodio
            // Isso es un fallback para animes que existen pero no tenemos forma de detectar ep count
            max = 1;
            Log.d(TAG, "findMaxEp strategy 9 (fallback - page loaded with content): " + max);
        }

        return max;
    }

    private static List<Episode> extractLatinoYTEpisodes(Document doc, String slug) {
        List<Episode> episodes = new ArrayList<>();
        if (doc == null || slug == null || slug.isEmpty()) return episodes;

        Map<Integer, String> byEpisode = new LinkedHashMap<>();

        java.util.regex.Pattern episodePattern = java.util.regex.Pattern.compile(
                "https?://[^\\s\"']+/anime/" + java.util.regex.Pattern.quote(slug) +
                        "-(?:capitulo|episodio)-(\\d+)/?",
                java.util.regex.Pattern.CASE_INSENSITIVE);

        for (Element a : doc.select("a[href*='/anime/']")) {
            String href = a.absUrl("href");
            if (href == null || href.isEmpty()) continue;
            String clean = href.split("[#?]", 2)[0];
            if (!clean.endsWith("/")) clean += "/";

            java.util.regex.Matcher m = episodePattern.matcher(clean);
            if (m.find()) {
                try {
                    int ep = Integer.parseInt(m.group(1));
                    if (ep > 0 && ep < 10000 && !byEpisode.containsKey(ep)) {
                        byEpisode.put(ep, clean);
                    }
                } catch (Exception ignored) { }
            }
        }

        String rawHtml = doc.html();
        java.util.regex.Pattern rawPattern = java.util.regex.Pattern.compile(
                "(?:https?://[^\\s\"']+)?/anime/" + java.util.regex.Pattern.quote(slug) +
                        "-(?:capitulo|episodio)-(\\d+)/?",
                java.util.regex.Pattern.CASE_INSENSITIVE);
        java.util.regex.Matcher rawMatcher = rawPattern.matcher(rawHtml);
        while (rawMatcher.find()) {
            try {
                int ep = Integer.parseInt(rawMatcher.group(1));
                if (ep <= 0 || ep >= 10000 || byEpisode.containsKey(ep)) continue;
                String match = rawMatcher.group();
                String fullUrl = match.startsWith("http") ? match : ("https://latinoyt.com" + match);
                fullUrl = fullUrl.split("[#?]", 2)[0];
                if (!fullUrl.endsWith("/")) fullUrl += "/";
                byEpisode.put(ep, fullUrl);
            } catch (Exception ignored) { }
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
            episodes.add(e);
        }
        return episodes;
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
        } catch (Exception ignored) { }

        return normalized;
    }

    /**
     * Detecta todas las temporadas disponibles de un anime en LatinoYT.
     * Se ejecuta después de parseDetailDoc para llenar el campo seasonUrls.
     */
    private static void detectLatinoYTSeasons(AnimeDetail detail, String currentUrl) {
        if (detail == null || detail.getTitle() == null) return;

        try {
            // Buscar el anime en LatinoYT para encontrar todas sus temporadas
            List<AnimeItem> searchResults = LatinoYTScraper.searchAnimeAllResults(detail.getTitle());
            
            if (searchResults != null && !searchResults.isEmpty()) {
                // El primer resultado agrupado por título debería ser el correcto
                AnimeItem mainItem = searchResults.get(0);
                
                // Agregar las seasonUrls encontradas
                if (mainItem.getSeasonUrls() != null) {
                    for (String seasonUrl : mainItem.getSeasonUrls()) {
                        // No agregar la URL actual (ya está siendo procesada)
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
}