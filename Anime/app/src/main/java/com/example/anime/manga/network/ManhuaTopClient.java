package com.example.anime.manga.network;

import android.util.Log;

import androidx.annotation.NonNull;

import com.example.anime.manga.models.MangaChapter;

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
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Cliente HTTP y scraper Jsoup especializado para ManhuaTop.org.
 * Fuente secundaria para complementar capítulos en inglés no disponibles en MangaDex.
 */
public class ManhuaTopClient {

    private static final String TAG = "ManhuaTopClient";
    public static final String BASE_URL = "https://manhuatop.org";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";

    private static final Pattern CHAPTER_NUM_PATTERN = Pattern.compile("(?i)chapter\\s*([0-9]+(?:\\.[0-9]+)?)");
    private static final Pattern NUMBER_EXTRACT_PATTERN = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)");

    private static volatile OkHttpClient client;

    private static OkHttpClient getClient() {
        if (client == null) {
            synchronized (ManhuaTopClient.class) {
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
     * Busca un manga en ManhuaTop y retorna su slug (ej: "nina-the-starry-bride")
     * usando el título principal y la lista de títulos alternativos.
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

        // Probar con las primeras 3 consultas más prometedoras
        int tried = 0;
        for (String query : searchQueries) {
            if (tried >= 3) break;
            tried++;

            String slug = executeSearch(query, mainTitle, altTitles);
            if (slug != null && !slug.isEmpty()) {
                return slug;
            }
        }

        return null;
    }

    private static String executeSearch(String query, String mainTitle, List<String> allTitlesToMatch) throws IOException {
        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        String url = BASE_URL + "/?s=" + encodedQuery + "&post_type=wp-manga";

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                return null;
            }
            ResponseBody body = response.body();
            if (body == null) return null;

            Document doc = Jsoup.parse(body.string(), BASE_URL);
            Elements items = doc.select(".c-tabs-item__content, .page-item-detail, .row.c-tabs-item__content");
            if (items.isEmpty()) {
                return null;
            }

            String bestSlug = null;
            float bestScore = 0.0f;

            for (Element item : items) {
                Element linkEl = item.selectFirst(".post-title a, h3 a, h4 a");
                if (linkEl == null) continue;

                String href = linkEl.attr("href");
                String itemTitle = linkEl.text().trim();
                String itemSlug = extractSlugFromUrl(href);
                if (itemSlug == null || itemSlug.isEmpty()) continue;

                String altContent = item.select(".mg_alternative .summary-content, .post-content_item.mg_alternative").text();

                float score = calculateMatchScore(itemTitle, altContent, mainTitle, allTitlesToMatch);
                if (score > bestScore) {
                    bestScore = score;
                    bestSlug = itemSlug;
                }
            }

            // Si la puntuación es satisfactoria (mayor o igual a 0.5), aceptamos el slug
            if (bestScore >= 0.5f) {
                return bestSlug;
            } else if (items.size() == 1 && bestScore > 0.2f) {
                // Si solo hubo un resultado en la búsqueda y tiene cierta similitud
                return bestSlug;
            }
        }

        return null;
    }

    private static String extractSlugFromUrl(String url) {
        if (url == null) return null;
        try {
            String trimmed = url.trim();
            if (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            int idx = trimmed.lastIndexOf('/');
            if (idx != -1) {
                return trimmed.substring(idx + 1);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static float calculateMatchScore(String itemTitle, String itemAlt, String mainTarget, List<String> altTargets) {
        String cleanItemTitle = normalize(itemTitle);
        String cleanItemAlt = normalize(itemAlt);

        List<String> targets = new ArrayList<>();
        if (mainTarget != null) targets.add(normalize(mainTarget));
        if (altTargets != null) {
            for (String t : altTargets) {
                if (t != null) targets.add(normalize(t));
            }
        }

        for (String target : targets) {
            if (target.isEmpty()) continue;

            if (cleanItemTitle.equals(target)) return 1.0f;
            if (cleanItemAlt.contains(target)) return 0.95f;
            if (cleanItemTitle.contains(target) || target.contains(cleanItemTitle)) return 0.85f;

            // Comparación de palabras clave
            String[] targetWords = target.split("\\s+");
            if (targetWords.length >= 2) {
                int matchedWords = 0;
                for (String word : targetWords) {
                    if (word.length() > 2 && (cleanItemTitle.contains(word) || cleanItemAlt.contains(word))) {
                        matchedWords++;
                    }
                }
                float ratio = (float) matchedWords / targetWords.length;
                if (ratio > 0.6f) return Math.max(0.6f, ratio);
            }
        }

        return 0.0f;
    }

    private static String normalize(String input) {
        if (input == null) return "";
        return input.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /**
     * Obtiene el listado completo de capítulos de ManhuaTop para un slug determinado.
     */
    public static List<MangaChapter> fetchChapters(@NonNull String slug) throws IOException {
        String url = BASE_URL + "/index.php";

        FormBody formBody = new FormBody.Builder()
                .add("manga-core", slug)
                .add("manga_ajax", "1")
                .add("maction", "get_chapters")
                .build();

        Request request = new Request.Builder()
                .url(url)
                .post(formBody)
                .header("User-Agent", USER_AGENT)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", BASE_URL + "/manhua/" + slug + "/")
                .build();

        List<MangaChapter> chapterList = new ArrayList<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " en ManhuaTop chapters");
            }
            ResponseBody body = response.body();
            if (body == null) return chapterList;

            Document doc = Jsoup.parse(body.string(), BASE_URL);
            Elements liElements = doc.select("li.wp-manga-chapter");

            Set<String> seenNumbers = new HashSet<>();

            for (Element li : liElements) {
                Element a = li.selectFirst("a");
                if (a == null) continue;

                String chapterUrl = a.attr("abs:href");
                String linkText = a.text().trim();

                String chNum = extractChapterNumber(linkText, chapterUrl);
                if (chNum.isEmpty()) continue;

                String normNum = normalizeChapterNumber(chNum);
                if (!seenNumbers.add(normNum)) {
                    // Evitar duplicados del mismo número en ManhuaTop
                    continue;
                }

                String releaseDate = li.select(".chapter-release-date").text().trim();

                MangaChapter ch = new MangaChapter();
                ch.setId("manhuatop_" + slug + "_ch_" + normNum);
                ch.setChapterNumber(normNum);
                ch.setTitle(linkText.isEmpty() ? ("Chapter " + normNum) : linkText);
                ch.setTranslatedLanguage("en");
                ch.setScanlationGroup("ManhuaTop (EN)");
                ch.setExternalUrl(chapterUrl);
                ch.setExternal(false);
                ch.setSource(MangaChapter.SOURCE_MANHUATOP);
                ch.setFallbackEnglish(true);
                if (!releaseDate.isEmpty()) {
                    ch.setReadableAt(releaseDate);
                }

                chapterList.add(ch);
            }
        }

        // Ordenar numéricamente ascendente (1, 2, 3... 70)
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
            Matcher m = Pattern.compile("chapter-([0-9]+(?:-[0-9]+)?)").matcher(url);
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

    /**
     * Obtiene la lista ordenada de URLs directas de imágenes de un capítulo en ManhuaTop.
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
                throw new IOException("Error HTTP " + response.code() + " cargando páginas de ManhuaTop");
            }
            ResponseBody body = response.body();
            if (body == null) return pageUrls;

            Document doc = Jsoup.parse(body.string(), chapterUrl);
            Elements imgElements = doc.select("div.page-break img, .wp-manga-chapter-img, .reading-content img");

            Set<String> seen = new HashSet<>();

            for (Element img : imgElements) {
                String src = img.attr("abs:src");
                if (src.isEmpty() || src.startsWith("data:")) {
                    src = img.attr("abs:data-src");
                }
                if (src.isEmpty() || src.startsWith("data:")) {
                    src = img.attr("abs:data-lazy-src");
                }

                if (src.isEmpty()) continue;
                String trimmed = src.trim();

                // Filtrar banners decorativos o marcadores de finalización conocidos
                if (trimmed.toLowerCase(Locale.ROOT).contains("to_be_continued")
                        || trimmed.toLowerCase(Locale.ROOT).contains("logo")
                        || trimmed.toLowerCase(Locale.ROOT).contains("banner")) {
                    continue;
                }

                if (seen.add(trimmed)) {
                    pageUrls.add(trimmed);
                }
            }
        }

        return pageUrls;
    }
}
