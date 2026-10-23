package com.example.anime.manga.network;

import android.util.Log;

import androidx.annotation.NonNull;

import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaDetail;
import com.example.anime.manga.models.MangaItem;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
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
 * Cliente HTTP y scraper para ONF Mangas (onfmangas.com).
 * Fuente primaria en español con extenso catálogo (ej. Koori no Jouheki con 99+ caps hasta 106.00).
 * Decodifica arrays hex de capítulos y páginas servidas directamente desde Amazon CloudFront WebP.
 */
public class OnfMangasClient {

    private static final String TAG = "OnfMangasClient";
    public static final String BASE_URL = "https://onfmangas.com";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";

    private static final Pattern HEX_PATTERN = Pattern.compile("const _hex\\w*\\s*=\\s*[\"']([0-9a-fA-F]+)[\"']");
    private static final Pattern NUMBER_EXTRACT_PATTERN = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)");

    private static volatile OkHttpClient client;

    private static OkHttpClient getClient() {
        if (client == null) {
            synchronized (OnfMangasClient.class) {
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
     * Decodifica una cadena hexadecimal en una cadena UTF-8 (JSON).
     */
    public static String decodeHex(String hex) {
        if (hex == null || hex.isEmpty()) return "";
        try {
            byte[] bytes = new byte[hex.length() / 2];
            for (int i = 0; i < hex.length(); i += 2) {
                bytes[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                        + Character.digit(hex.charAt(i + 1), 16));
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.e(TAG, "Error decodificando hex", e);
            return "";
        }
    }

    /**
     * Busca mangas en onfmangas.com mediante /buscar.php?q={query}.
     */
    public static List<MangaItem> searchManga(@NonNull String query) throws IOException {
        String encodedQuery = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name());
        String url = BASE_URL + "/buscar.php?q=" + encodedQuery;

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        Map<String, MangaItem> resultMap = new LinkedHashMap<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " buscando en onfmangas.com");
            }
            ResponseBody body = response.body();
            if (body == null) return new ArrayList<>();

            Document doc = Jsoup.parse(body.string(), BASE_URL);
            Elements cards = doc.select(".manga-card");

            for (Element card : cards) {
                Element link = card.selectFirst("a[href*=/manga/]");
                if (link == null) continue;

                String href = link.attr("href");
                String slugPath = extractSlugPath(href);
                if (slugPath.isEmpty()) continue;

                // Título
                String title = "";
                Element titleEl = card.selectFirst(".manga-title, h3, h2, h1");
                if (titleEl != null) {
                    title = titleEl.text().trim();
                }
                if (title.isEmpty()) {
                    Element img = card.selectFirst("img");
                    if (img != null) {
                        title = img.attr("alt").trim();
                    }
                }
                if (title.isEmpty()) {
                    title = formatSlugToTitle(slugPath);
                }

                // Portada
                String coverUrl = "";
                Element img = card.selectFirst("img");
                if (img != null) {
                    coverUrl = img.hasAttr("data-src") && !img.attr("data-src").isEmpty()
                            ? img.attr("abs:data-src")
                            : img.attr("abs:src");
                    if (coverUrl.isEmpty() && img.hasAttr("srcset")) {
                        String srcset = img.attr("srcset");
                        String[] parts = srcset.split(",");
                        if (parts.length > 0) {
                            coverUrl = parts[0].trim().split("\\s+")[0];
                        }
                    }
                }

                // Estado o Tipo
                String status = "Manga";
                Element badge = card.selectFirst(".card-badge");
                if (badge != null && !badge.text().trim().isEmpty()) {
                    status = badge.text().trim();
                }

                if (!resultMap.containsKey(slugPath)) {
                    MangaItem item = new MangaItem();
                    item.setId("onf_" + slugPath);
                    item.setTitle(title);
                    item.setCoverUrl(coverUrl);
                    item.setStatus(status);
                    resultMap.put(slugPath, item);
                }
            }
        }

        return new ArrayList<>(resultMap.values());
    }

    /**
     * Obtiene los metadatos completos de un manga desde onfmangas.com.
     */
    public static MangaDetail getMangaDetail(@NonNull String slugOrId) throws IOException {
        String cleanPath = cleanSlugPath(slugOrId);
        String url = BASE_URL + "/manga/" + cleanPath;

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " en detalle onfmangas para: " + cleanPath);
            }
            ResponseBody body = response.body();
            if (body == null) return null;

            String html = body.string();
            Document doc = Jsoup.parse(html, url);

            MangaDetail detail = new MangaDetail();
            detail.setId("onf_" + cleanPath);

            String title = "";
            String description = "";
            String coverUrl = "";
            List<String> tags = new ArrayList<>();
            String status = "Manga";

            // 1. Intentar extraer de JSON-LD Schema
            Elements jsonLdScripts = doc.select("script[type=application/ld+json]");
            for (Element script : jsonLdScripts) {
                try {
                    String jsonText = script.data();
                    JsonElement el = JsonParser.parseString(jsonText);
                    if (el.isJsonObject()) {
                        JsonObject obj = el.getAsJsonObject();
                        if (obj.has("@type") && ("ComicSeries".equalsIgnoreCase(obj.get("@type").getAsString())
                                || "Book".equalsIgnoreCase(obj.get("@type").getAsString()))) {
                            if (obj.has("name") && title.isEmpty()) {
                                title = obj.get("name").getAsString();
                            }
                            if (obj.has("description") && description.isEmpty()) {
                                description = obj.get("description").getAsString();
                            }
                            if (obj.has("genre") && obj.get("genre").isJsonArray()) {
                                JsonArray genreArray = obj.getAsJsonArray("genre");
                                for (JsonElement g : genreArray) {
                                    String tagStr = g.getAsString().trim();
                                    if (!tagStr.isEmpty() && !tags.contains(tagStr)) {
                                        tags.add(tagStr);
                                    }
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }

            // 2. Extraer de Meta Tags
            if (title.isEmpty()) {
                Element ogTitle = doc.selectFirst("meta[property=og:title], meta[name=twitter:title]");
                if (ogTitle != null) {
                    title = ogTitle.attr("content").replaceAll("(?i)leer online|onf\\s*mangas|[|–-].*$", "").trim();
                }
            }
            if (title.isEmpty()) {
                Element h1 = doc.selectFirst("h1");
                if (h1 != null) title = h1.text().trim();
            }
            if (title.isEmpty()) {
                title = formatSlugToTitle(cleanPath);
            }
            detail.setTitle(title);

            // Portada
            Element ogImg = doc.selectFirst("meta[property=og:image], meta[name=twitter:image]");
            if (ogImg != null && !ogImg.attr("content").isEmpty()) {
                coverUrl = ogImg.attr("content");
            }
            if (coverUrl.isEmpty()) {
                Element poster = doc.selectFirst(".manga-poster-wrapper img, .card-cover img, img[alt*=" + title + "]");
                if (poster != null) {
                    coverUrl = poster.hasAttr("data-src") ? poster.attr("abs:data-src") : poster.attr("abs:src");
                }
            }
            detail.setCoverUrl(coverUrl);

            // Descripción / Sinopsis
            if (description.isEmpty()) {
                Element metaDesc = doc.selectFirst("meta[name=description], meta[property=og:description]");
                if (metaDesc != null) {
                    description = metaDesc.attr("content").trim();
                }
            }
            detail.setDescription(description);

            // Estado
            String fullText = doc.text().toLowerCase(Locale.ROOT);
            if (fullText.contains("en emisión") || fullText.contains("en emision")) {
                status = "En emisión";
            } else if (fullText.contains("finalizado")) {
                status = "Finalizado";
            }
            detail.setStatus(status);

            // Tags adicionales desde enlaces de género
            Elements genreLinks = doc.select("a[href*=/genero/], a[href*=/mangas.php?genero=]");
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
     * Obtiene el listado completo de capítulos de un manga en onfmangas.com.
     * Los capítulos están contenidos en un script como variable hexadecimal JSON.
     */
    public static List<MangaChapter> fetchChapters(@NonNull String slugOrId) throws IOException {
        String cleanPath = cleanSlugPath(slugOrId);
        String url = BASE_URL + "/manga/" + cleanPath;

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        List<MangaChapter> chapterList = new ArrayList<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " obteniendo capítulos onfmangas: " + cleanPath);
            }
            ResponseBody body = response.body();
            if (body == null) return chapterList;

            String html = body.string();
            Matcher matcher = HEX_PATTERN.matcher(html);

            if (matcher.find()) {
                String hex = matcher.group(1);
                String jsonStr = decodeHex(hex);

                if (!jsonStr.isEmpty()) {
                    try {
                        JsonElement jsonElement = JsonParser.parseString(jsonStr);
                        if (jsonElement.isJsonArray()) {
                            JsonArray array = jsonElement.getAsJsonArray();
                            String mangaBaseId = extractNumericId(cleanPath);

                            for (JsonElement itemEl : array) {
                                if (!itemEl.isJsonObject()) continue;
                                JsonObject obj = itemEl.getAsJsonObject();

                                String chId = obj.has("id") ? obj.get("id").getAsString() : "";
                                String rawNum = obj.has("numero") ? obj.get("numero").getAsString() : "";
                                String title = obj.has("titulo_str") ? obj.get("titulo_str").getAsString()
                                        : (obj.has("titulo") ? obj.get("titulo").getAsString() : "");
                                String relUrl = obj.has("url") ? obj.get("url").getAsString() : "";
                                String dateStr = obj.has("fecha_str") ? obj.get("fecha_str").getAsString()
                                        : (obj.has("fecha_subida") ? obj.get("fecha_subida").getAsString() : "");

                                String groupName = "";
                                if (obj.has("grupo_cap_nombres")) {
                                    groupName = obj.get("grupo_cap_nombres").getAsString();
                                } else if (obj.has("grupos_list") && obj.get("grupos_list").isJsonArray()) {
                                    JsonArray groups = obj.getAsJsonArray("grupos_list");
                                    if (groups.size() > 0 && groups.get(0).isJsonObject()) {
                                        JsonObject gObj = groups.get(0).getAsJsonObject();
                                        if (gObj.has("nombre")) groupName = gObj.get("nombre").getAsString();
                                    }
                                }

                                String chapterNumber = cleanChapterNumber(rawNum);

                                MangaChapter chapter = new MangaChapter();
                                chapter.setId("onf_" + mangaBaseId + "_ch_" + chId);
                                chapter.setChapterNumber(chapterNumber);
                                chapter.setTitle(title.isEmpty() ? "Capítulo " + chapterNumber : title);
                                chapter.setExternalUrl(relUrl.startsWith("http") ? relUrl : BASE_URL + relUrl);
                                chapter.setReadableAt(dateStr);
                                chapter.setScanlationGroup(groupName);
                                chapter.setTranslatedLanguage("es");
                                chapter.setSource(MangaChapter.SOURCE_ONFMANGAS);
                                chapter.setFallbackEnglish(false);

                                chapterList.add(chapter);
                            }
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error parseando JSON de capítulos decodificado", e);
                    }
                }
            }
        }

        // Ordenar ascendentemente por número de capítulo (Capítulo 1 -> Capítulo N)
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
     * Extrae las URLs directas de las imágenes de un capítulo.
     * Las páginas están codificadas en una variable hex JSON y se sirven desde Amazon CloudFront WebP.
     */
    public static List<String> fetchChapterPages(@NonNull String chapterUrlOrId) throws IOException {
        String fullUrl;
        if (chapterUrlOrId.startsWith("http://") || chapterUrlOrId.startsWith("https://")) {
            fullUrl = chapterUrlOrId;
        } else if (chapterUrlOrId.startsWith("/lector/")) {
            fullUrl = BASE_URL + chapterUrlOrId;
        } else {
            // Es un ID del estilo onf_4440_ch_392285
            String chId = chapterUrlOrId.replaceAll("^.*_ch_", "");
            fullUrl = BASE_URL + "/lector/" + chId + "/capitulo";
        }

        Request request = new Request.Builder()
                .url(fullUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", BASE_URL + "/")
                .build();

        List<String> pageUrls = new ArrayList<>();

        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Error HTTP " + response.code() + " cargando páginas de onfmangas");
            }
            ResponseBody body = response.body();
            if (body == null) return pageUrls;

            String html = body.string();

            // 1. Decodificar desde la variable _hex
            Matcher matcher = HEX_PATTERN.matcher(html);
            if (matcher.find()) {
                String hex = matcher.group(1);
                String jsonStr = decodeHex(hex);

                if (!jsonStr.isEmpty()) {
                    try {
                        JsonElement element = JsonParser.parseString(jsonStr);
                        if (element.isJsonArray()) {
                            JsonArray pagesArray = element.getAsJsonArray();
                            for (JsonElement p : pagesArray) {
                                if (p.isJsonObject()) {
                                    JsonObject pageObj = p.getAsJsonObject();
                                    if (pageObj.has("src")) {
                                        String src = pageObj.get("src").getAsString().replace("\\/", "/");
                                        if (!src.isEmpty() && !pageUrls.contains(src)) {
                                            pageUrls.add(src);
                                        }
                                    }
                                }
                            }
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error parseando JSON de páginas en lector", e);
                    }
                }
            }

            // 2. Fallback: Parsear img tags o thumb tags en caso de que cambie la estructura
            if (pageUrls.isEmpty()) {
                Document doc = Jsoup.parse(html, fullUrl);
                Elements imgs = doc.select(".manga-page, .reader-image, img[src*=.webp]");
                for (Element img : imgs) {
                    String src = img.hasAttr("data-src") && !img.attr("data-src").isEmpty()
                            ? img.attr("abs:data-src")
                            : img.attr("abs:src");
                    if (!src.isEmpty() && !pageUrls.contains(src) && !src.contains("logo") && !src.contains("avatar")) {
                        pageUrls.add(src);
                    }
                }
            }
        }

        return pageUrls;
    }

    /**
     * Localiza el slug/path de ONF Mangas para un título dado comparando variantes.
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
                        return id.startsWith("onf_") ? id.substring(4) : id;
                    }
                }
                String firstId = items.get(0).getId();
                return firstId.startsWith("onf_") ? firstId.substring(4) : firstId;
            }
        }

        return null;
    }

    private static String extractSlugPath(String href) {
        if (href == null) return "";
        // Ejemplo: /manga/4440/koori-no-jouheki -> 4440/koori-no-jouheki
        Matcher m = Pattern.compile("(?i)/manga/(\\d+/[^/?#]+)").matcher(href);
        if (m.find()) {
            return m.group(1);
        }
        Matcher m2 = Pattern.compile("(?i)/manga/(\\d+)").matcher(href);
        if (m2.find()) {
            return m2.group(1);
        }
        return "";
    }

    private static String cleanSlugPath(String slugOrId) {
        if (slugOrId == null) return "";
        String s = slugOrId.startsWith("onf_") ? slugOrId.substring(4) : slugOrId;
        if (s.startsWith("/")) s = s.substring(1);
        return s;
    }

    private static String extractNumericId(String cleanPath) {
        Matcher m = Pattern.compile("^(\\d+)").matcher(cleanPath);
        if (m.find()) return m.group(1);
        return cleanPath;
    }

    private static String cleanChapterNumber(String raw) {
        if (raw == null || raw.isEmpty()) return "1";
        Matcher m = NUMBER_EXTRACT_PATTERN.matcher(raw);
        if (m.find()) {
            String num = m.group(1);
            if (num.endsWith(".00") || num.endsWith(".0")) {
                return num.substring(0, num.indexOf('.'));
            }
            return num;
        }
        return raw.trim();
    }

    private static String formatSlugToTitle(String slug) {
        if (slug == null || slug.isEmpty()) return "";
        String s = slug.replaceAll("^\\d+/", "").replace('-', ' ').replace('_', ' ').trim();
        StringBuilder sb = new StringBuilder();
        for (String w : s.split("\\s+")) {
            if (!w.isEmpty()) {
                sb.append(Character.toUpperCase(w.charAt(0)));
                if (w.length() > 1) sb.append(w.substring(1).toLowerCase(Locale.ROOT));
                sb.append(" ");
            }
        }
        return sb.toString().trim();
    }

    private static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        return n.replaceAll("[^\\p{ASCII}]", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
