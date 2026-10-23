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
 * Cliente HTTP y scraper Jsoup para lectortmo.vip (WordPress + Manganexus).
 * Fuente primaria en español con soporte para búsqueda, catálogo, detalles,
 * capítulos y páginas en formato WebP.
 */
public class LectorTmoClient {

    private static final String TAG = "LectorTmoClient";
    public static final String BASE_URL = "https://lectortmo.vip";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";

    private static final Pattern CHAPTER_NUM_PATTERN = Pattern.compile("(?i)cap(?:[íi]tulo)?\\.?\\s*([0-9]+(?:\\.[0-9]+)?)");
    private static final Pattern NUMBER_EXTRACT_PATTERN = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)");

    private static volatile OkHttpClient client;

    private static OkHttpClient getClient() {
        if (client == null) {
            synchronized (LectorTmoClient.class) {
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
     * Busca mangas en LectorTmo por texto de consulta.
     * WordPress devuelve artículos que pueden ser páginas de manga o capítulos;
     * este método extrae y deduplica los mangas limpios.
     */
    public static List<MangaItem> searchManga(@NonNull String query) throws IOException {
        String encodedQuery = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name());
        String url = BASE_URL + "/?s=" + encodedQuery;

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        Map<String, MangaItem> resultMap = new LinkedHashMap<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " en búsqueda LectorTmo");
            }
            ResponseBody body = response.body();
            if (body == null) return new ArrayList<>();

            Document doc = Jsoup.parse(body.string(), BASE_URL);
            Elements articles = doc.select("article");

            for (Element article : articles) {
                Element link = article.selectFirst("a[href*=/manga/], a[href*=/manga-chapter/]");
                if (link == null) continue;

                String href = link.attr("abs:href");
                String rawSlug = extractSlugFromUrl(href);
                if (rawSlug.isEmpty()) continue;

                // Limpiar slug si el enlace es de capítulo (ej. one-piece-cap-851 -> one-piece)
                String mangaSlug = rawSlug.replaceAll("(?i)-(?:cap(?:[íi]tulo)?|chapter)-[0-9.-]+$", "");

                String title = "";
                Element heading = article.selectFirst("h1, h2, h3, h4, h5, .title");
                if (heading != null) {
                    title = heading.text().trim();
                } else {
                    title = link.text().trim();
                }

                // Limpiar título de sufijos de capítulo (ej. "One Piece – Cap. 851" -> "One Piece")
                title = title.replaceAll("(?i)\\s*[–\\-]\\s*(?:Cap(?:[íi]tulo)?|Chapter)\\.?\\s*[0-9.-]+.*$", "").trim();
                if (title.isEmpty()) {
                    title = formatSlugToTitle(mangaSlug);
                }

                Element img = article.selectFirst("img");
                String coverUrl = "";
                if (img != null) {
                    coverUrl = img.hasAttr("data-src") && !img.attr("data-src").isEmpty()
                            ? img.attr("abs:data-src")
                            : img.attr("abs:src");
                }

                if (!resultMap.containsKey(mangaSlug)) {
                    MangaItem item = new MangaItem();
                    item.setId("tmo_" + mangaSlug);
                    item.setTitle(title);
                    item.setCoverUrl(coverUrl);
                    item.setStatus("Manga");
                    resultMap.put(mangaSlug, item);
                }
            }
        }

        return new ArrayList<>(resultMap.values());
    }

    /**
     * Obtiene el listado de mangas populares desde la portada de LectorTmo.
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
                throw new IOException("Error HTTP " + response.code() + " en inicio LectorTmo");
            }
            ResponseBody body = response.body();
            if (body == null) return new ArrayList<>();

            Document doc = Jsoup.parse(body.string(), BASE_URL);

            // 1. Mangas del slider/banner principal
            Elements slides = doc.select(".mn-slide, article");
            for (Element slide : slides) {
                Element link = slide.selectFirst("a[href*=/manga/]");
                if (link == null) continue;

                String href = link.attr("abs:href");
                String slug = extractSlugFromUrl(href);
                if (slug.isEmpty()) continue;

                Element img = slide.selectFirst("img");
                String cover = img != null ? (img.hasAttr("data-src") ? img.attr("abs:data-src") : img.attr("abs:src")) : "";
                String title = link.text().trim();
                if (title.isEmpty() && img != null) title = img.attr("alt").trim();
                if (title.isEmpty()) title = formatSlugToTitle(slug);

                if (!popularMap.containsKey(slug)) {
                    MangaItem item = new MangaItem("tmo_" + slug, title, cover, "Popular");
                    popularMap.put(slug, item);
                }
            }

            // 2. Sección de Populares (trending_up Populares)
            Elements allMangaLinks = doc.select("a[href*=/manga/]");
            for (Element a : allMangaLinks) {
                String href = a.attr("abs:href");
                if (href.contains("/manga/feed/")) continue;
                String slug = extractSlugFromUrl(href);
                if (slug.isEmpty() || popularMap.containsKey(slug)) continue;

                Element img = a.selectFirst("img");
                String cover = img != null ? (img.hasAttr("data-src") ? img.attr("abs:data-src") : img.attr("abs:src")) : "";
                String title = a.text().trim();
                if (title.isEmpty() && img != null) title = img.attr("alt").trim();
                if (title.isEmpty()) title = formatSlugToTitle(slug);

                if (!cover.isEmpty()) {
                    MangaItem item = new MangaItem("tmo_" + slug, title, cover, "Manga");
                    popularMap.put(slug, item);
                }
            }
        }

        return new ArrayList<>(popularMap.values());
    }

    /**
     * Obtiene el listado de mangas con actualizaciones recientes.
     */
    public static List<MangaItem> getRecentManga() throws IOException {
        Request request = new Request.Builder()
                .url(BASE_URL + "/")
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        Map<String, MangaItem> recentMap = new LinkedHashMap<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " en recientes LectorTmo");
            }
            ResponseBody body = response.body();
            if (body == null) return new ArrayList<>();

            Document doc = Jsoup.parse(body.string(), BASE_URL);

            Elements cards = doc.select("a[href*=/manga/], a[href*=/manga-chapter/]");
            for (Element a : cards) {
                String href = a.attr("abs:href");
                String rawSlug = extractSlugFromUrl(href);
                if (rawSlug.isEmpty()) continue;

                String mangaSlug = rawSlug.replaceAll("(?i)-(?:cap(?:[íi]tulo)?|chapter)-[0-9.-]+$", "");
                if (recentMap.containsKey(mangaSlug)) continue;

                Element img = a.selectFirst("img");
                String cover = img != null ? (img.hasAttr("data-src") ? img.attr("abs:data-src") : img.attr("abs:src")) : "";
                String title = a.text().trim();
                if (title.isEmpty() && img != null) title = img.attr("alt").trim();
                title = title.replaceAll("(?i)\\s*[–\\-]\\s*(?:Cap(?:[íi]tulo)?|Chapter)\\.?\\s*[0-9.-]+.*$", "").trim();
                if (title.isEmpty()) title = formatSlugToTitle(mangaSlug);

                if (!cover.isEmpty()) {
                    MangaItem item = new MangaItem("tmo_" + mangaSlug, title, cover, "Reciente");
                    recentMap.put(mangaSlug, item);
                }
            }
        }

        return new ArrayList<>(recentMap.values());
    }

    /**
     * Extrae los detalles y metadatos completos de un manga en LectorTmo.
     */
    public static MangaDetail getMangaDetail(@NonNull String slug) throws IOException {
        String cleanSlug = slug.startsWith("tmo_") ? slug.substring(4) : slug;
        String url = BASE_URL + "/manga/" + cleanSlug + "/";

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " en detalle de LectorTmo para: " + cleanSlug);
            }
            ResponseBody body = response.body();
            if (body == null) return null;

            Document doc = Jsoup.parse(body.string(), url);

            MangaDetail detail = new MangaDetail();
            detail.setId("tmo_" + cleanSlug);

            // Título
            Element h1 = doc.selectFirst("h1");
            String title = h1 != null ? h1.text().trim() : "";
            if (title.isEmpty()) {
                Element ogTitle = doc.selectFirst("meta[property=og:title]");
                if (ogTitle != null) {
                    title = ogTitle.attr("content").replaceAll("(?i)leer manga|online|lector\\s*tmo|[|➤–]", "").trim();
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
                Element poster = doc.selectFirst("img.poster, img.cover, .manga-poster img");
                if (poster != null) {
                    coverUrl = poster.hasAttr("data-src") ? poster.attr("abs:data-src") : poster.attr("abs:src");
                }
            }
            detail.setCoverUrl(coverUrl);

            // Sinopsis
            String synopsis = "";
            Elements paragraphs = doc.select("p");
            for (Element p : paragraphs) {
                String text = p.text().trim();
                if (text.startsWith("Sinopsis y Detalles")) {
                    synopsis = text.replace("Sinopsis y Detalles", "").trim();
                    break;
                } else if (text.length() > 60 && !text.contains("Inicia sesión") && !text.contains("Términos de uso")) {
                    synopsis = text;
                    break;
                }
            }
            detail.setDescription(synopsis);

            // Estado y Categoría
            String pageText = doc.text();
            if (pageText.contains("En Emisión")) {
                detail.setStatus("En Emisión");
            } else if (pageText.contains("Finalizado")) {
                detail.setStatus("Finalizado");
            } else {
                detail.setStatus("Manga");
            }

            // Géneros / Etiquetas
            Elements genreLinks = doc.select("a[href*=/manga-genre/]");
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
     * Obtiene el listado completo de capítulos de LectorTmo para un slug determinado.
     */
    public static List<MangaChapter> fetchChapters(@NonNull String slug) throws IOException {
        String cleanSlug = slug.startsWith("tmo_") ? slug.substring(4) : slug;
        String url = BASE_URL + "/manga/" + cleanSlug + "/";

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        List<MangaChapter> chapterList = new ArrayList<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " en capítulos de LectorTmo");
            }
            ResponseBody body = response.body();
            if (body == null) return chapterList;

            Document doc = Jsoup.parse(body.string(), url);
            Elements cards = doc.select("a.chapter-card, #mn-chapters-list a");

            Set<String> seenNumbers = new HashSet<>();

            for (Element card : cards) {
                String chapterUrl = card.attr("abs:href");
                if (chapterUrl.isEmpty() || !chapterUrl.contains("/manga-chapter/")) continue;

                String linkText = card.select(".font-bold").text().trim();
                if (linkText.isEmpty()) linkText = card.text().trim();

                String chNum = extractChapterNumber(linkText, chapterUrl);
                if (chNum.isEmpty()) continue;

                String normNum = normalizeChapterNumber(chNum);
                if (!seenNumbers.add(normNum)) {
                    continue; // Evitar duplicados
                }

                String releaseDate = card.select(".text-\\[11px\\], span:contains(/)").text().trim();

                MangaChapter ch = new MangaChapter();
                ch.setId("tmo_" + cleanSlug + "_ch_" + normNum);
                ch.setChapterNumber(normNum);
                ch.setTitle(linkText.isEmpty() ? ("Capítulo " + normNum) : linkText);
                ch.setTranslatedLanguage("es");
                ch.setScanlationGroup("LectorTmo");
                ch.setExternalUrl(chapterUrl);
                ch.setExternal(false);
                ch.setSource(MangaChapter.SOURCE_LECTORTMO);
                ch.setFallbackEnglish(false);
                if (!releaseDate.isEmpty()) {
                    ch.setReadableAt(releaseDate);
                }

                chapterList.add(ch);
            }
        }

        // Ordenar numéricamente ascendente (Capítulo 1, 2, 3... 148)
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
     * Extrae las URLs ordenadas de páginas/imágenes WebP de un capítulo.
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
                throw new IOException("Error HTTP " + response.code() + " cargando páginas de LectorTmo");
            }
            ResponseBody body = response.body();
            if (body == null) return pageUrls;

            Document doc = Jsoup.parse(body.string(), chapterUrl);
            Elements imgElements = doc.select("img");

            Set<String> seen = new HashSet<>();

            for (Element img : imgElements) {
                String alt = img.attr("alt").toLowerCase(Locale.ROOT);
                String src = img.hasAttr("data-src") && !img.attr("data-src").isEmpty()
                        ? img.attr("abs:data-src")
                        : img.attr("abs:src");

                if (src.isEmpty() || src.startsWith("data:")) continue;

                // Filtrar logos, iconos o temas
                String lowerSrc = src.toLowerCase(Locale.ROOT);
                if (lowerSrc.contains("logo") || lowerSrc.contains("avatar")
                        || lowerSrc.contains("icon") || lowerSrc.contains("/themes/")) {
                    continue;
                }

                // Criterio de inclusión: es una imagen del CDN de manga (repelishd.onl) o tiene alt de página
                boolean isMangaPage = lowerSrc.contains("repelishd.onl")
                        || alt.contains("página")
                        || alt.contains("pagina")
                        || lowerSrc.endsWith(".webp")
                        || lowerSrc.endsWith(".jpg")
                        || lowerSrc.endsWith(".png");

                if (isMangaPage && seen.add(src)) {
                    pageUrls.add(src);
                }
            }
        }

        return pageUrls;
    }

    /**
     * Localiza el slug de LectorTmo para un manga basándose en el título principal y alternativos.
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
                String normalizedTarget = normalize(mainTitle);
                for (MangaItem item : items) {
                    String candidateTitle = normalize(item.getTitle());
                    if (candidateTitle.contains(normalizedTarget) || normalizedTarget.contains(candidateTitle)) {
                        String id = item.getId();
                        return id.startsWith("tmo_") ? id.substring(4) : id;
                    }
                }
                // Si ninguna coincidencia exacta de título, tomar el primer resultado
                String firstId = items.get(0).getId();
                return firstId.startsWith("tmo_") ? firstId.substring(4) : firstId;
            }
        }

        return null;
    }

    private static String extractSlugFromUrl(String url) {
        if (url == null) return "";
        try {
            String path = url.replaceAll("\\?.*$", "").replaceAll("/+$", "");
            int lastSlash = path.lastIndexOf('/');
            if (lastSlash != -1) {
                return path.substring(lastSlash + 1);
            }
        } catch (Exception ignored) {}
        return "";
    }

    private static String extractChapterNumber(String text, String url) {
        if (text != null && !text.isEmpty()) {
            Matcher m = CHAPTER_NUM_PATTERN.matcher(text);
            if (m.find()) {
                return m.group(1);
            }
            Matcher m2 = NUMBER_EXTRACT_PATTERN.matcher(text);
            if (m2.find()) {
                return m2.group(1);
            }
        }
        if (url != null && !url.isEmpty()) {
            Matcher m = Pattern.compile("(?i)cap(?:[íi]tulo)?-([0-9]+(?:-[0-9]+)?)").matcher(url);
            if (m.find()) {
                return m.group(1).replace('-', '.');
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
