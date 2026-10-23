package com.example.anime.manga.network;

import android.util.Log;

import androidx.annotation.NonNull;

import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaDetail;
import com.example.anime.manga.models.MangaItem;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Cliente HTTP y scraper Jsoup para lector-mangas.lat (Astro SSR).
 * Fuente primaria en español con amplio catálogo (ej. Koori no Jouheki 43+ caps),
 * soporte para búsqueda, catálogo, detalles, capítulos y páginas WebP.
 */
public class LectorMangasLatClient {

    private static final String TAG = "LectorMangasLatClient";
    public static final String BASE_URL = "https://lector-mangas.lat";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";

    private static final Pattern CHAPTER_PATH_PATTERN = Pattern.compile("(?i)/(?:capitulo|chapter)-([0-9]+(?:\\.[0-9]+)?)");
    private static final Pattern NUMBER_EXTRACT_PATTERN = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)");

    private static volatile OkHttpClient client;

    private static OkHttpClient getClient() {
        if (client == null) {
            synchronized (LectorMangasLatClient.class) {
                if (client == null) {
                    client = new OkHttpClient.Builder()
                            .addInterceptor(new MangaRateLimitInterceptor(350))
                            .connectTimeout(15, TimeUnit.SECONDS)
                            .readTimeout(20, TimeUnit.SECONDS)
                            .followRedirects(true)
                            .followSslRedirects(true)
                            .build();
                }
            }
        }
        return client;
    }

    /**
     * Busca mangas en lector-mangas.lat.
     */
    public static List<MangaItem> searchManga(@NonNull String query) throws IOException {
        String encodedQuery = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name());
        String url = BASE_URL + "/comics?search=" + encodedQuery;

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        Map<String, MangaItem> resultMap = new LinkedHashMap<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " buscando en lector-mangas.lat");
            }
            ResponseBody body = response.body();
            if (body == null) return new ArrayList<>();

            Document doc = Jsoup.parse(body.string(), BASE_URL);
            Elements cards = doc.select(".card-body, .card-cover-wrap, a[href*=/comics/]");

            for (Element card : cards) {
                Element link = card.is("a[href*=/comics/]") ? card : card.selectFirst("a[href*=/comics/]");
                if (link == null) continue;

                String href = link.attr("abs:href");
                String slug = extractComicSlug(href);
                if (slug.isEmpty() || "comics".equals(slug) || slug.startsWith("genre") || slug.startsWith("status")) {
                    continue;
                }

                String title = link.attr("title").trim();
                if (title.isEmpty()) {
                    Element heading = card.selectFirst("h1, h2, h3, h4, h5, .title, .card-title");
                    if (heading != null) title = heading.text().trim();
                }
                if (title.isEmpty()) {
                    Element img = card.selectFirst("img");
                    if (img != null) {
                        String alt = img.attr("alt").trim();
                        title = alt.replaceAll("(?i)^portada\\s*de\\s*", "").trim();
                    }
                }
                if (title.isEmpty()) {
                    title = formatSlugToTitle(slug);
                }

                Element img = card.selectFirst("img");
                String coverUrl = "";
                if (img != null) {
                    coverUrl = img.hasAttr("data-src") && !img.attr("data-src").isEmpty()
                            ? img.attr("abs:data-src")
                            : img.attr("abs:src");
                }

                if (!resultMap.containsKey(slug)) {
                    MangaItem item = new MangaItem();
                    item.setId("lat_" + slug);
                    item.setTitle(title);
                    item.setCoverUrl(coverUrl);
                    item.setStatus("Manga");
                    resultMap.put(slug, item);
                }
            }
        }

        return new ArrayList<>(resultMap.values());
    }

    /**
     * Obtiene el listado de cómics de portada/populares en lector-mangas.lat.
     */
    public static List<MangaItem> getPopularManga() throws IOException {
        Request request = new Request.Builder()
                .url(BASE_URL + "/")
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        Map<String, MangaItem> popularMap = new LinkedHashMap<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " en inicio lector-mangas.lat");
            }
            ResponseBody body = response.body();
            if (body == null) return new ArrayList<>();

            Document doc = Jsoup.parse(body.string(), BASE_URL);
            Elements cards = doc.select("a[href*=/comics/]");

            for (Element a : cards) {
                String href = a.attr("abs:href");
                String slug = extractComicSlug(href);
                if (slug.isEmpty() || "comics".equals(slug) || slug.startsWith("genre") || slug.startsWith("status")) {
                    continue;
                }

                String title = a.attr("title").trim();
                Element img = a.selectFirst("img");
                String cover = img != null ? (img.hasAttr("data-src") ? img.attr("abs:data-src") : img.attr("abs:src")) : "";
                if (title.isEmpty() && img != null) {
                    title = img.attr("alt").replaceAll("(?i)^portada\\s*de\\s*", "").trim();
                }
                if (title.isEmpty()) title = formatSlugToTitle(slug);

                if (!popularMap.containsKey(slug) && !cover.isEmpty()) {
                    MangaItem item = new MangaItem("lat_" + slug, title, cover, "Popular");
                    popularMap.put(slug, item);
                }
            }
        }

        return new ArrayList<>(popularMap.values());
    }

    /**
     * Extrae los metadatos completos de un manga desde lector-mangas.lat.
     */
    public static MangaDetail getMangaDetail(@NonNull String slug) throws IOException {
        String cleanSlug = slug.startsWith("lat_") ? slug.substring(4) : slug;
        String url = BASE_URL + "/comics/" + cleanSlug;

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " en detalle lector-mangas.lat para: " + cleanSlug);
            }
            ResponseBody body = response.body();
            if (body == null) return null;

            Document doc = Jsoup.parse(body.string(), url);

            MangaDetail detail = new MangaDetail();
            detail.setId("lat_" + cleanSlug);

            // Título
            Element h1 = doc.selectFirst("h1");
            String title = h1 != null ? h1.text().trim() : "";
            if (title.isEmpty()) {
                Element ogTitle = doc.selectFirst("meta[property=og:title]");
                if (ogTitle != null) {
                    title = ogTitle.attr("content").replaceAll("(?i)leer online|lector\\s*manga|[|➤–]", "").trim();
                }
            }
            if (title.isEmpty()) title = formatSlugToTitle(cleanSlug);
            detail.setTitle(title);

            // Portada
            String coverUrl = "";
            Element ogImg = doc.selectFirst("meta[property=og:image]");
            if (ogImg != null && !ogImg.attr("content").isEmpty()) {
                coverUrl = ogImg.attr("content");
            }
            if (coverUrl.isEmpty()) {
                Element poster = doc.selectFirst("img.card-cover-img, img.rounded, img[alt*=Portada]");
                if (poster != null) {
                    coverUrl = poster.hasAttr("data-src") ? poster.attr("abs:data-src") : poster.attr("abs:src");
                }
            }
            detail.setCoverUrl(coverUrl);

            // Sinopsis
            String synopsis = "";
            Element metaDesc = doc.selectFirst("meta[name=description], meta[property=og:description]");
            if (metaDesc != null && !metaDesc.attr("content").isEmpty()) {
                synopsis = metaDesc.attr("content").trim();
            }
            if (synopsis.isEmpty() || synopsis.length() < 20) {
                Elements paras = doc.select("p");
                for (Element p : paras) {
                    String t = p.text().trim();
                    if (t.length() > 50 && !t.contains("Lector manga") && !t.contains("Términos")) {
                        synopsis = t;
                        break;
                    }
                }
            }
            detail.setDescription(synopsis);

            // Estado
            String text = doc.text().toLowerCase(Locale.ROOT);
            if (text.contains("en emisión") || text.contains("en emision")) {
                detail.setStatus("En emisión");
            } else if (text.contains("finalizado")) {
                detail.setStatus("Finalizado");
            } else {
                detail.setStatus("Manga");
            }

            // Géneros / Etiquetas
            Elements genreLinks = doc.select("a[href*=/comics/genre/]");
            List<String> tags = new ArrayList<>();
            for (Element g : genreLinks) {
                String tag = g.text().trim();
                if (!tag.isEmpty() && !tags.contains(tag)) {
                    tags.add(tag);
                }
            }
            detail.setTags(tags);

            return detail;
        }
    }

    /**
     * Obtiene el listado completo de capítulos de un manga en lector-mangas.lat.
     */
    public static List<MangaChapter> fetchChapters(@NonNull String slug) throws IOException {
        String cleanSlug = slug.startsWith("lat_") ? slug.substring(4) : slug;
        String url = BASE_URL + "/comics/" + cleanSlug;

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        List<MangaChapter> chapterList = new ArrayList<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " obteniendo capítulos de lector-mangas.lat");
            }
            ResponseBody body = response.body();
            if (body == null) return chapterList;

            Document doc = Jsoup.parse(body.string(), url);
            Elements links = doc.select("a[href*=/comics/" + cleanSlug + "/]");

            Set<String> seenNumbers = new HashSet<>();

            for (Element a : links) {
                String chapterUrl = a.attr("abs:href");
                String rawText = a.text().trim();

                String chNum = extractChapterNumber(chapterUrl, rawText);
                if (chNum.isEmpty()) continue;

                String normNum = normalizeChapterNumber(chNum);
                if (!seenNumbers.add(normNum)) {
                    continue;
                }

                MangaChapter ch = new MangaChapter();
                ch.setId("lat_" + cleanSlug + "_ch_" + normNum);
                ch.setChapterNumber(normNum);
                ch.setTitle("Capítulo " + normNum);
                ch.setTranslatedLanguage("es");
                ch.setScanlationGroup("LectorManga");
                ch.setExternalUrl(chapterUrl);
                ch.setExternal(false);
                ch.setSource(MangaChapter.SOURCE_LECTORMANGAS_LAT);
                ch.setFallbackEnglish(false);

                // Fecha aproximada si existe texto de tiempo
                if (rawText.contains("hace")) {
                    Matcher dateMatcher = Pattern.compile("hace\\s+[0-9]+\\s+[a-zA-Záéíóú]+").matcher(rawText);
                    if (dateMatcher.find()) {
                        ch.setReadableAt(dateMatcher.group(0));
                    }
                }

                chapterList.add(ch);
            }
        }

        // Ordenar numéricamente ascendente (1, 2, ... 43)
        Collections.sort(chapterList, (c1, c2) -> {
            try {
                double n1 = Double.parseDouble(c1.getChapterNumber());
                double n2 = Double.parseDouble(c2.getChapterNumber());
                return Double.compare(n1, n2);
            } catch (Exception ignored) {
                return c1.getChapterNumber().compareToIgnoreCase(c2.getChapterNumber());
            }
        });

        return chapterList;
    }

    /**
     * Extrae las URLs ordenadas de las páginas de un capítulo.
     */
    public static List<String> fetchChapterPages(@NonNull String chapterUrl) throws IOException {
        Request request = new Request.Builder()
                .url(chapterUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        List<String> pageUrls = new ArrayList<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " cargando páginas de lector-mangas.lat");
            }
            ResponseBody body = response.body();
            if (body == null) return pageUrls;

            Document doc = Jsoup.parse(body.string(), chapterUrl);
            Elements imgElements = doc.select("img");

            Set<String> seen = new HashSet<>();

            for (Element img : imgElements) {
                String src = img.hasAttr("data-src") && !img.attr("data-src").isEmpty()
                        ? img.attr("abs:data-src")
                        : img.attr("abs:src");

                if (src.isEmpty() || src.startsWith("data:")) continue;

                String lower = src.toLowerCase(Locale.ROOT);
                if (lower.contains("logo") || lower.contains("avatar") || lower.contains("portadas") || lower.contains("/img/")) {
                    continue;
                }

                boolean isPage = lower.contains("media.ikigaicomics.lat")
                        || lower.contains("page_")
                        || lower.contains("capitulos")
                        || lower.endsWith(".webp")
                        || lower.endsWith(".jpg")
                        || lower.endsWith(".png")
                        || img.hasClass("reader-page-img");

                if (isPage && seen.add(src)) {
                    pageUrls.add(src);
                }
            }
        }

        return pageUrls;
    }

    /**
     * Localiza el slug de lector-mangas.lat para un manga dado.
     */
    public static String findMangaSlug(String mainTitle, List<String> altTitles) throws IOException {
        List<String> searchQueries = new ArrayList<>();
        if (mainTitle != null && !mainTitle.trim().isEmpty()) {
            searchQueries.add(mainTitle.trim());
        }
        if (altTitles != null) {
            for (String alt : altTitles) {
                if (alt != null && !alt.trim().isEmpty() && !searchQueries.contains(alt.trim())) {
                    searchQueries.add(alt.trim());
                }
            }
        }

        int tried = 0;
        for (String query : searchQueries) {
            if (tried >= 3) break;
            tried++;

            List<MangaItem> items = searchManga(query);
            if (items != null && !items.isEmpty()) {
                String targetNorm = normalize(mainTitle);
                for (MangaItem it : items) {
                    String candidateNorm = normalize(it.getTitle());
                    if (candidateNorm.contains(targetNorm) || targetNorm.contains(candidateNorm)) {
                        String id = it.getId();
                        return id.startsWith("lat_") ? id.substring(4) : id;
                    }
                }
                String firstId = items.get(0).getId();
                return firstId.startsWith("lat_") ? firstId.substring(4) : firstId;
            }
        }

        return null;
    }

    private static String extractComicSlug(String url) {
        if (url == null) return "";
        try {
            String path = url.replaceAll("\\?.*$", "").replaceAll("/+$", "");
            int idx = path.indexOf("/comics/");
            if (idx != -1) {
                String sub = path.substring(idx + 8);
                int slash = sub.indexOf('/');
                return (slash != -1) ? sub.substring(0, slash) : sub;
            }
        } catch (Exception ignored) {}
        return "";
    }

    private static String extractChapterNumber(String url, String text) {
        if (url != null) {
            Matcher m = Pattern.compile("(?i)/(?:capitulo|chapter)-([0-9]+(?:\\.[0-9]+)?)").matcher(url);
            if (m.find()) {
                return m.group(1);
            }
        }
        if (text != null) {
            Matcher m = Pattern.compile("(?i)cap(?:[íi]tulo)?\\.?\\s*([0-9]+(?:\\.[0-9]+)?)").matcher(text);
            if (m.find()) {
                return m.group(1);
            }
            Matcher m2 = NUMBER_EXTRACT_PATTERN.matcher(text);
            if (m2.find()) {
                return m2.group(1);
            }
        }
        return "";
    }

    private static String normalizeChapterNumber(String num) {
        if (num == null) return "";
        String trimmed = num.trim();
        try {
            double d = Double.parseDouble(trimmed);
            if (d == (long) d) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        } catch (Exception e) {
            return trimmed;
        }
    }

    private static String formatSlugToTitle(String slug) {
        if (slug == null || slug.isEmpty()) return "";
        String[] parts = slug.split("-");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isEmpty()) {
                sb.append(Character.toUpperCase(part.charAt(0)));
                if (part.length() > 1) {
                    sb.append(part.substring(1));
                }
                sb.append(" ");
            }
        }
        return sb.toString().trim();
    }

    private static String normalize(String input) {
        if (input == null) return "";
        return input.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
