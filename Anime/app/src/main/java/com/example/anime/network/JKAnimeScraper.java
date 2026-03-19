package com.example.anime.network;

import android.util.Log;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.models.Server;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio de scraping para jkanime.net usando Jsoup.
 */
public class JKAnimeScraper {

    private static final String TAG = "JKAnimeScraper";
    private static final String BASE_URL = "https://jkanime.net/";
    private static final String SEARCH_URL = "https://jkanime.net/buscar/";
    private static final String CALENDARIO_URL = "https://jkanime.net/horario";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    private static final int TIMEOUT_MS = 20000;

    // In-memory cache for AnimeDetail (TTL: 10 minutes)
    private static final Map<String, AnimeDetail> detailCache = new HashMap<>();
    private static final Map<String, Long> detailCacheTime = new HashMap<>();
    private static final long DETAIL_CACHE_TTL_MS = 10 * 60 * 1000L;

    // In-memory cache for EpisodeData (TTL: 5 minutes)
    private static final Map<String, EpisodeData> episodeCache = new HashMap<>();
    private static final Map<String, Long> episodeCacheTime = new HashMap<>();
    private static final long EPISODE_CACHE_TTL_MS = 5 * 60 * 1000L;

    // ================== CALENDARIO ==================

    public static Map<String, List<AnimeSchedule>> fetchFullSchedule() {
        Map<String, List<AnimeSchedule>> scheduleMap = new LinkedHashMap<>();
        String[] days = {"Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"};
        for (String day : days) scheduleMap.put(day, new ArrayList<>());

        try {
            Document doc = Jsoup.connect(CALENDARIO_URL).userAgent(USER_AGENT).timeout(TIMEOUT_MS).get();
            Log.d(TAG, "Calendar HTML length: " + doc.html().length());

            boolean found = tryHorarioStrategy(doc, scheduleMap);
            if (!found) found = tryTabStrategy(doc, scheduleMap);
            if (!found) found = tryContainerStrategy(doc, scheduleMap);
            if (!found) tryHeadingPlusSiblingsStrategy(doc, scheduleMap);

            int total = countScheduleItems(scheduleMap);
            Log.d(TAG, "Calendar items found: " + total);
        } catch (Exception e) {
            e.printStackTrace();
            Log.e(TAG, "Error fetching schedule: " + e.getMessage());
        }

        return scheduleMap;
    }

    private static boolean tryHorarioStrategy(Document doc, Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements dayBoxes = doc.select("div.box.semana");
        if (dayBoxes.isEmpty()) {
            dayBoxes = doc.select("div.horarybox div.box");
            if (dayBoxes.isEmpty()) return false;
        }

        for (Element dayBox : dayBoxes) {
            Element h2 = dayBox.selectFirst("h2");
            if (h2 == null) continue;
            String day = detectDayFromText(h2.text());
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list == null) continue;

            Elements animeItems = dayBox.select("div.box.img, div.cajas > div");
            if (animeItems.isEmpty()) animeItems = dayBox.select("div.cajas a[href]");

            Set<String> seenUrls = new HashSet<>();
            for (Element item : animeItems) {
                try {
                    String title = "";
                    Element h3 = item.selectFirst("h3");
                    if (h3 != null) title = h3.text().trim();
                    if (title.isEmpty()) title = item.attr("title").trim();
                    if (title.isEmpty()) {
                        Element img = item.selectFirst("img");
                        if (img != null) title = img.attr("title").trim();
                    }
                    if (title.isEmpty()) {
                        Element a = item.selectFirst("a[href]");
                        if (a != null) title = a.attr("title").trim();
                    }
                    if (title.isEmpty()) continue;

                    String url = "";
                    Element linkEl = item.selectFirst("a[href]");
                    if (linkEl != null) url = linkEl.absUrl("href");
                    if (url.isEmpty() || seenUrls.contains(url)) continue;
                    seenUrls.add(url);

                    String imageUrl = "";
                    Element imgEl = item.selectFirst("img");
                    if (imgEl != null) {
                        imageUrl = imgEl.absUrl("src");
                        if (imageUrl.isEmpty()) imageUrl = imgEl.absUrl("data-src");
                        if (imageUrl.isEmpty()) imageUrl = imgEl.attr("src");
                    }

                    list.add(new AnimeSchedule(day, title, imageUrl, url));
                } catch (Exception ignored) {}
            }
        }
        return countScheduleItems(scheduleMap) > 0;
    }

    private static boolean tryTabStrategy(Document doc, Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements tabs = doc.select(".tab-pane, [role=tabpanel], .schedule-tab, .day-tab");
        if (tabs.isEmpty()) return false;

        for (Element tab : tabs) {
            String day = detectDayFromText(tab.id() + " " + tab.className() + " " +
                    tab.attr("data-day") + " " + tab.attr("aria-label"));
            if (day == null) {
                Element h = tab.selectFirst("h2, h3, h4, strong");
                if (h != null) day = detectDayFromText(h.text());
            }
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list != null) parseAnimeItemsIntoList(tab, list, day);
        }
        return countScheduleItems(scheduleMap) > 0;
    }

    private static boolean tryContainerStrategy(Document doc, Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements containers = doc.select(".schedule-list, .schedule-day, .calendar-section, " +
                ".anime-schedule, .day-schedule, .day-section, .horario");
        if (containers.isEmpty()) {
            containers = doc.select("div:has(> h2), div:has(> h3), section:has(> h2), section:has(> h3)");
        }

        for (Element container : containers) {
            Element heading = container.selectFirst("h2, h3, h4, .day-title, .schedule-title");
            if (heading == null) continue;
            String day = detectDayFromText(heading.text());
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list != null) parseAnimeItemsIntoList(container, list, day);
        }
        return countScheduleItems(scheduleMap) > 0;
    }

    private static void tryHeadingPlusSiblingsStrategy(Document doc,
                                                       Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements headings = doc.select("h2, h3, h4, strong, b, .day-name, .schedule-day-title");

        for (Element heading : headings) {
            String day = detectDayFromText(heading.text().trim());
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list == null) continue;

            Element parent = heading.parent();
            if (parent == null) continue;
            boolean afterHeading = false;
            for (Element sibling : parent.children()) {
                if (sibling == heading) { afterHeading = true; continue; }
                if (!afterHeading) continue;
                if (sibling.tagName().matches("h[2-4]") || sibling.hasClass("day-name")) {
                    if (detectDayFromText(sibling.text()) != null) break;
                }
                parseAnimeItemsIntoList(sibling, list, day);
            }
        }
    }

    private static void parseAnimeItemsIntoList(Element container,
                                                List<AnimeSchedule> list, String day) {
        Elements items = container.select("div.anime__item, .anime-card, .schedule-item, " +
                ".anime-box, article.anime, .card:has(img)");
        if (items.isEmpty()) items = container.select("a:has(img)");

        Set<String> seenUrls = new HashSet<>();
        for (Element item : items) {
            try {
                String title = "";
                Element titleEl = item.selectFirst(
                        "h5, h5 a, h4, h4 a, .anime__item__text h5, .title, .name");
                if (titleEl != null) title = titleEl.text().trim();
                if (title.isEmpty()) {
                    Element linkEl = item.selectFirst("a[href]");
                    if (linkEl != null) title = linkEl.attr("title").trim();
                }
                if (title.isEmpty()) continue;

                String url = "";
                Element linkEl = item.selectFirst("a[href]");
                if (linkEl != null) url = linkEl.absUrl("href");
                if (url.isEmpty() || seenUrls.contains(url)) continue;
                seenUrls.add(url);

                String imageUrl = "";
                Element bgDiv = item.selectFirst("[data-setbg]");
                if (bgDiv != null) imageUrl = bgDiv.attr("data-setbg");
                if (imageUrl.isEmpty()) {
                    Element imgEl = item.selectFirst("img");
                    if (imgEl != null) {
                        imageUrl = imgEl.absUrl("src");
                        if (imageUrl.isEmpty()) imageUrl = imgEl.absUrl("data-src");
                    }
                }

                list.add(new AnimeSchedule(day, title, imageUrl, url));
            } catch (Exception ignored) {}
        }
    }

    private static String detectDayFromText(String text) {
        if (text == null || text.isEmpty()) return null;
        String lh = text.toLowerCase();
        if (lh.contains("lunes") || lh.contains("monday")) return "Lunes";
        if (lh.contains("martes") || lh.contains("tuesday")) return "Martes";
        if (lh.contains("miércoles") || lh.contains("miercoles") || lh.contains("wednesday")) return "Miércoles";
        if (lh.contains("jueves") || lh.contains("thursday")) return "Jueves";
        if (lh.contains("viernes") || lh.contains("friday")) return "Viernes";
        if (lh.contains("sábado") || lh.contains("sabado") || lh.contains("saturday")) return "Sábado";
        if (lh.contains("domingo") || lh.contains("sunday")) return "Domingo";
        return null;
    }

    private static int countScheduleItems(Map<String, List<AnimeSchedule>> map) {
        int total = 0;
        for (List<AnimeSchedule> l : map.values()) total += l.size();
        return total;
    }

    // ================== ANIMES POR GÉNERO ==================

    public static List<AnimeItem> fetchAnimesByGenre(String genreSlug) throws IOException {
        String url = BASE_URL + "genero/" + genreSlug + "/";
        Log.d(TAG, "Fetching genre animes from: " + url);

        Document doc = configureConnection(url).get();
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        Elements animeEls = doc.select("div.anime__item");
        if (animeEls.isEmpty()) {
            animeEls = doc.select(".card:has(a[href]):has(img), .anime-card, article:has(a[href]):has(img)");
        }
        if (animeEls.isEmpty()) {
            animeEls = doc.select("a[href]:has(img)");
        }

        for (Element el : animeEls) {
            try {
                AnimeItem item = parseSearchResult(el);
                if (item != null && item.getDetailUrl() != null
                        && !seenUrls.contains(item.getDetailUrl())
                        && isAnimeDetailUrl(item.getDetailUrl())) {
                    seenUrls.add(item.getDetailUrl());
                    item.setAnime(true);
                    items.add(item);
                }
            } catch (Exception ignored) {}
            if (items.size() >= 30) break;
        }

        if (items.isEmpty()) {
            Elements allLinks = doc.select("a[href]");
            for (Element link : allLinks) {
                String href = link.absUrl("href");
                if (href.isEmpty()) continue;
                if (!isAnimeDetailUrl(href) || seenUrls.contains(href)) continue;

                String titulo = link.attr("title").trim();
                if (titulo.isEmpty()) titulo = link.text().trim();
                if (titulo.isEmpty() || titulo.length() < 2) continue;

                String imageUrl = "";
                Element img = link.selectFirst("img");
                if (img != null) {
                    imageUrl = img.absUrl("src");
                    if (imageUrl.isEmpty()) imageUrl = img.absUrl("data-src");
                }
                Element bgDiv = link.selectFirst("[data-setbg]");
                if (imageUrl.isEmpty() && bgDiv != null) {
                    imageUrl = bgDiv.attr("data-setbg");
                }

                seenUrls.add(href);
                AnimeItem item = new AnimeItem(titulo, "", imageUrl, href, 0);
                item.setAnime(true);
                items.add(item);
                if (items.size() >= 30) break;
            }
        }

        Log.d(TAG, "Genre '" + genreSlug + "' found " + items.size() + " animes");
        return items;
    }

    private static boolean isAnimeDetailUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        if (!url.startsWith("https://jkanime.net/")) return false;
        String path = url.replace("https://jkanime.net/", "").replace("https://jkanime.net", "");
        if (path.isEmpty() || path.equals("/")) return false;
        return !path.startsWith("genero/") && !path.startsWith("directorio")
                && !path.startsWith("buscar") && !path.startsWith("horario")
                && !path.startsWith("comunidad") && !path.startsWith("calendario")
                && !path.startsWith("aplicacion") && !path.startsWith("aleatorio")
                && !path.startsWith("#");
    }

    // ================== ÚLTIMOS EPISODIOS ==================

    public static List<AnimeItem> fetchLatestEpisodes() throws IOException {
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();
        int MAX_PAGES   = 5;
        int MAX_ITEMS   = 120;

        for (int page = 1; page <= MAX_PAGES; page++) {
            try {
                String url = (page == 1) ? BASE_URL : BASE_URL + "page/" + page + "/";
                Document doc = configureConnection(url).get();

                Elements cards = doc.select("div.trending__anime div.card");
                if (cards.isEmpty()) cards = doc.select("div.card:has(div.d-thumb)");
                if (cards.isEmpty()) cards = doc.select(".col-12 .card, .col-sm-6 .card, .col-md-4 .card");

                if (cards.isEmpty()) {
                    Log.d(TAG, "Page " + page + ": no cards found, stopping");
                    break;
                }

                int addedThisPage = 0;
                for (Element card : cards) {
                    try {
                        AnimeItem item = parseHomeCard(card);
                        if (item != null && item.getDetailUrl() != null
                                && !seenUrls.contains(item.getDetailUrl())) {
                            seenUrls.add(item.getDetailUrl());
                            items.add(item);
                            addedThisPage++;
                        }
                    } catch (Exception ignored) {}
                    if (items.size() >= MAX_ITEMS) break;
                }

                Log.d(TAG, "Page " + page + ": added " + addedThisPage + " eps (total=" + items.size() + ")");

                if (items.size() >= MAX_ITEMS) break;
                if (addedThisPage < 5) break;

            } catch (IOException e) {
                if (page == 1) throw e;
                Log.d(TAG, "Page " + page + " no disponible, deteniendo: " + e.getMessage());
                break;
            }
        }

        Log.d(TAG, "fetchLatestEpisodes total: " + items.size());
        return items;
    }

    // ================== BÚSQUEDA POR TÍTULO ====================

    public static List<AnimeItem> searchAnime(String query) throws IOException {
        String encodedQuery = URLEncoder.encode(query.trim(), "UTF-8");
        String searchUrl = SEARCH_URL + encodedQuery + "/";

        Log.d(TAG, "Search URL: " + searchUrl);

        Document doc = configureConnection(searchUrl).get();
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        Elements results = doc.select("div.anime__item");
        if (results.isEmpty()) {
            results = doc.select(".col-lg-2 .anime__item, .col-md-3 .anime__item, " +
                    ".anime-list .anime__item, .search-result .anime__item");
        }

        Log.d(TAG, "Search results found: " + results.size());

        for (Element result : results) {
            try {
                AnimeItem item = parseSearchResult(result);
                if (item != null && !seenUrls.contains(item.getDetailUrl())) {
                    seenUrls.add(item.getDetailUrl());
                    items.add(item);
                }
            } catch (Exception e) {
                Log.w(TAG, "Error parsing search result: " + e.getMessage());
            }
            if (items.size() >= 30) break;
        }

        return items;
    }


    // ================== DATOS DE EPISODIO ==================
    // FIX ERROR 1: Extracción de servidores completamente reescrita.
    // jkanime carga servidores por AJAX desde /ajax/servers/{id}/ y también
    // los embebe en el HTML como arrays JS: video[0]="<iframe src='...'>"
    // o como JSON en scripts: {"file":"...","label":"..."}
    // Se agregan múltiples estrategias robustas.
    // TODO 2: Detectar si es latinoyt.com y usar LatinoYTVideoExtractor

    public static EpisodeData getEpisodeData(String episodeUrl) throws IOException {
        // Check in-memory cache
        Long cachedTime = episodeCacheTime.get(episodeUrl);
        if (cachedTime != null && (System.currentTimeMillis() - cachedTime) < EPISODE_CACHE_TTL_MS) {
            EpisodeData cached = episodeCache.get(episodeUrl);
            if (cached != null) {
                Log.d(TAG, "EpisodeData cache hit: " + episodeUrl);
                return cached;
            }
        }

        // ── DETECTAR SI ES LATINOYT.COM Y USAR EXTRACTOR APROPIADO ──
        if (episodeUrl.contains("latinoyt.com")) {
            Log.d(TAG, "URL de latinoyt.com detectada, usando LatinoYTVideoExtractor");
            try {
                return getLatinoYTEpisodeData(episodeUrl);
            } catch (Exception e) {
                Log.e(TAG, "Error usando LatinoYTVideoExtractor, fallback a jkanime: " + e.getMessage());
                // Fallback a métodos normales si LatinoYT falla
            }
        }

        Document doc = Jsoup.connect(episodeUrl)
                .userAgent(USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "es-419,es;q=0.9,en;q=0.8")
                .header("Referer", BASE_URL)
                .timeout(TIMEOUT_MS)
                .followRedirects(true)
                .get();

        EpisodeData data = new EpisodeData();

        Element titleEl = doc.selectFirst("h1.mb-2, h1");
        if (titleEl != null) data.titulo = titleEl.text().trim();

        Element sinopsisEl = doc.selectFirst("div.video_i p, div.video-info p");
        if (sinopsisEl != null) data.sinopsis = sinopsisEl.text().trim();

        List<Server> servers = new ArrayList<>();
        String html = doc.html();

        // ── IMPORTANTE: Detectar audio latino SOLO por URL ──
        // Solo LatinoYT tiene doblaje real. JKAnime siempre es subtitulado.
        // Ignorar etiquetas HTML incorrectas de JKAnime que dicen "Español Latino"
        boolean isPageLatino = episodeUrl.contains("latinoyt.com");
        data.isLatino = isPageLatino;
        Log.d(TAG, "Episode page isLatino: " + isPageLatino + " for " + episodeUrl + " (only LatinoYT has dubbed content)");

        // ── ESTRATEGIA A: Extracción vía AJAX /ajax/servers/{id}/ ──
        // jkanime pone el ID del episodio en un atributo data del DOM
        // Buscar: <div id="main-video" data-id="12345"> o similar
        tryAjaxServerExtraction(doc, episodeUrl, servers);

        // ── ESTRATEGIA B: Arrays JS video[N] = "<iframe src='URL'>" ──
        // Patrón exacto: video[0] = "<iframe width="..." src="URL">"
        Pattern pArray = Pattern.compile(
                "video\\s*\\[\\s*\\d+\\s*\\]\\s*=\\s*[\"']<iframe[^>]+src=[\"']([^\"']+)[\"']",
                Pattern.CASE_INSENSITIVE);
        Matcher mArray = pArray.matcher(html);
        while (mArray.find()) {
            String url = mArray.group(1).trim();
            if (!url.isEmpty() && !isDuplicateServer(servers, url)) {
                servers.add(new Server(identifyServer(url), url));
                Log.d(TAG, "Strategy B found: " + url);
            }
        }

        // Variante: video[N] = 'URL' (sin iframe)
        Pattern pArrayUrl = Pattern.compile(
                "video\\s*\\[\\s*\\d+\\s*\\]\\s*=\\s*[\"'](https?://[^\"']+)[\"']",
                Pattern.CASE_INSENSITIVE);
        Matcher mArrayUrl = pArrayUrl.matcher(html);
        while (mArrayUrl.find()) {
            String url = mArrayUrl.group(1).trim();
            if (!url.isEmpty() && isVideoServer(url) && !isDuplicateServer(servers, url)) {
                servers.add(new Server(identifyServer(url), url));
                Log.d(TAG, "Strategy B2 found: " + url);
            }
        }

        // ── ESTRATEGIA C: Scripts con JSON de servidores ──
        // Formato: {"file":"URL","label":"720p"} o sources:[{file:"URL"}]
        Pattern pFile = Pattern.compile(
                "(?:\"file\"|'file'|file)\\s*:\\s*[\"']?(https?://[^\"'\\s,}]+)[\"']?",
                Pattern.CASE_INSENSITIVE);
        Matcher mFile = pFile.matcher(html);
        while (mFile.find()) {
            String url = mFile.group(1).trim();
            if (!url.isEmpty() && (url.contains(".m3u8") || url.contains(".mp4") || isVideoServer(url))
                    && !isDuplicateServer(servers, url)) {
                servers.add(new Server(identifyServer(url), url));
                Log.d(TAG, "Strategy C found: " + url);
            }
        }

        // ── ESTRATEGIA D: Iframes directos en el HTML ──
        Elements iframes = doc.select("iframe[src]");
        for (Element iframe : iframes) {
            String src = iframe.absUrl("src");
            if (src.isEmpty()) src = iframe.attr("src");
            src = cleanUrl(src);  // FIX: Clean HTML entities like &amp; → &
            if (!src.isEmpty() && isVideoServer(src) && !isDuplicateServer(servers, src)) {
                servers.add(new Server(identifyServer(src), src));
                Log.d(TAG, "Strategy D found iframe: " + src);
            }
        }

        // ── ESTRATEGIA E: data-src, data-url, data-embed ──
        Elements dataSrcEls = doc.select("[data-src],[data-url],[data-embed],[data-video]");
        for (Element el : dataSrcEls) {
            String src = el.attr("data-src");
            if (src.isEmpty()) src = el.attr("data-url");
            if (src.isEmpty()) src = el.attr("data-embed");
            if (src.isEmpty()) src = el.attr("data-video");
            src = cleanUrl(src);  // FIX: Clean HTML entities
            if (!src.isEmpty() && isVideoServer(src) && !isDuplicateServer(servers, src)) {
                if (!src.startsWith("http")) src = "https:" + src;
                servers.add(new Server(identifyServer(src), src));
                Log.d(TAG, "Strategy E found: " + src);
            }
        }

        // ── ESTRATEGIA F: Links/botones de servidores ──
        Elements serverLinks = doc.select(
                "a[data-url], a[data-embed], li.servidor a, " +
                        ".server-item a, .tab-video a, " +
                        "button[data-url], button[data-src], " +
                        "li[data-url], li[onclick*='video'], " +
                        ".servers-list a, .server-list a, " +
                        "div[data-url], span[data-url]");
        for (Element link : serverLinks) {
            String url = link.attr("data-url");
            if (url.isEmpty()) url = link.attr("data-embed");
            if (url.isEmpty()) url = link.attr("data-src");
            if (url.isEmpty()) {
                // Intentar extraer de onclick
                String onclick = link.attr("onclick");
                if (!onclick.isEmpty()) {
                    Matcher onclickMatcher = Pattern.compile("https?://[^\"'\\s)]+")
                            .matcher(onclick);
                    if (onclickMatcher.find()) url = onclickMatcher.group(0);
                }
            }
            if (!url.isEmpty() && isVideoServer(url) && !isDuplicateServer(servers, url)) {
                if (!url.startsWith("http")) url = "https:" + url;
                servers.add(new Server(identifyServer(url), url));
                Log.d(TAG, "Strategy F found: " + url);
            }
        }

        // ── ESTRATEGIA G: Regex amplio de URLs de servidores en scripts ──
        Pattern pG = Pattern.compile(
                "https?://(?:" +
                        "jkdesu|jkdesa|jkmagi|jkplayer|jklatino|" +
                        "sfastwish|streamwish|wishembed|strwish|awish|" +
                        "voe\\.sx|voe\\.to|voe\\.la|voe\\.pm|" +
                        "filemoon|moonplayer|" +
                        "mixdrop|mixdroop|" +
                        "mp4upload|" +
                        "streamtape|strtape|stape\\.|" +
                        "vidhide|vidhidepro|" +
                        "doodstream|dood\\.|doods\\.|ds2play|" +
                        "mega\\.nz|mega\\.co|" +
                        "ok\\.ru|odnoklassniki|" +
                        "earnvids|savefiles|hexupload|zoplayer|burstcloud" +
                        ")[^\"'\\s\\\\>]+",
                Pattern.CASE_INSENSITIVE);
        Matcher mG = pG.matcher(html);
        while (mG.find()) {
            String url = mG.group(0);
            url = cleanUrl(url);
            if (!url.isEmpty() && !isDuplicateServer(servers, url)) {
                servers.add(new Server(identifyServer(url), url));
                Log.d(TAG, "Strategy G found: " + url);
            }
        }

        // ── ESTRATEGIA H: jkanime API endpoint /ajax/servers/ ──
        // Algunos episodios cargan servidores dinámicamente via AJAX
        if (servers.isEmpty()) {
            tryAjaxDirectFetch(episodeUrl, servers);
        }

        Log.d(TAG, "Total servers found: " + servers.size() + " for " + episodeUrl);

        // ── PROCESAR URLs FileMoon /d/ para extraer video directo ──
        // FileMoon en modo descarga (/d/) no tiene ads, pero muestra interfaz web
        // Extraer URL de video directo para mejor reproducción
        for (int i = 0; i < servers.size(); i++) {
            Server s = servers.get(i);
            if (s.getEmbedUrl() != null && s.getEmbedUrl().contains("filemoon") && s.getEmbedUrl().contains("/d/")) {
                try {
                    Log.d(TAG, "Extracting direct video from FileMoon /d/: " + s.getEmbedUrl());
                    String directUrl = FileMoonVideoExtractor.extractVideoUrl(s.getEmbedUrl());
                    if (directUrl != null && !directUrl.isEmpty()) {
                        s.setEmbedUrl(directUrl);
                        Log.d(TAG, "FileMoon /d/ → Direct URL: " + directUrl);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Error extracting FileMoon direct URL: " + e.getMessage());
                    // Mantener URL original si falla
                }
            }
        }

        // ── Relabeling para páginas Latino ──
        if (isPageLatino) {
            for (Server s : servers) {
                String name = s.getNombre();
                if (name != null) {
                    if (name.equals("FILEMOON (Sub)")) s.setNombre("FILEMOON (Latino)");
                    else if (name.equals("STREAMWISH (Sub)")) s.setNombre("STREAMWISH (Latino)");
                    else if (name.equals("STREAMTAPE (Sub)")) s.setNombre("STREAMTAPE (Latino)");
                    else if (name.equals("VOE (Sub)")) s.setNombre("VOE (Latino)");
                    else if (name.equals("Vidhide (Sub)")) s.setNombre("Vidhide (Latino)");
                    else if (name.equals("Mp4upload (Sub)")) s.setNombre("Mp4upload (Latino)");
                    else if (name.equals("Mixdrop (Sub)")) s.setNombre("Mixdrop (Latino)");
                    else if (name.equals("Doodstream (Sub)")) s.setNombre("Doodstream (Latino)");
                    else if (name.equals("Servidor")) s.setNombre("Servidor (Latino)");
                }
            }
        }

        data.servers = servers;

        episodeCache.put(episodeUrl, data);
        episodeCacheTime.put(episodeUrl, System.currentTimeMillis());

        return data;
    }

    /**
     * Obtiene datos de episodio desde latinoyt.com usando LatinoYTVideoExtractor
     * FIX ERROR 2: Integración completa con LatinoYTVideoExtractor
     */
    private static EpisodeData getLatinoYTEpisodeData(String episodeUrl) throws Exception {
        EpisodeData data = new EpisodeData();
        
        Document doc = Jsoup.connect(episodeUrl)
                .userAgent(USER_AGENT)
                .header("Accept-Language", "es-419,es;q=0.9,en;q=0.8")
                .timeout(TIMEOUT_MS)
                .followRedirects(true)
                .get();

        // Extraer título
        Element titleEl = doc.selectFirst("h1.mb-2, h1, h2");
        if (titleEl != null) data.titulo = titleEl.text().trim();

        // Extraer sinopsis
        Element sinopsisEl = doc.selectFirst("div.video_i p, div.video-info p, div.description");
        if (sinopsisEl != null) data.sinopsis = sinopsisEl.text().trim();

        data.isLatino = true;  // latinoyt siempre tiene audio latino

        List<Server> servers = new ArrayList<>();

        try {
            // Usar LatinoYTVideoExtractor para obtener servidores
            java.util.List<com.example.anime.models.VideoServer> videoServers = 
                    LatinoYTVideoExtractor.extractAvailableServers(episodeUrl);
            
            for (com.example.anime.models.VideoServer vs : videoServers) {
                if (vs != null && vs.getUrl() != null && !vs.getUrl().isEmpty()) {
                    Server server = new Server(vs.getName() + " (Latino)", vs.getUrl());
                    servers.add(server);
                    Log.d(TAG, "LatinoYT server: " + vs.getName() + " -> " + vs.getUrl());
                }
            }

            // Fallback adicional si la lista con nombres vino vacía.
            if (servers.isEmpty()) {
                java.util.List<String> urls = LatinoYTVideoExtractor.extractAllVideoUrls(episodeUrl);
                int index = 1;
                for (String url : urls) {
                    if (url == null || url.isEmpty()) continue;
                    boolean duplicated = false;
                    for (Server existing : servers) {
                        if (existing.getEmbedUrl() != null && existing.getEmbedUrl().equalsIgnoreCase(url)) {
                            duplicated = true;
                            break;
                        }
                    }
                    if (!duplicated) {
                        servers.add(new Server("Latino " + index, url));
                        index++;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extracting with LatinoYTVideoExtractor: " + e.getMessage());
            // Fallback: intentar extraer URLs directamente
            try {
                String directUrl = LatinoYTVideoExtractor.extractVideoUrl(episodeUrl);
                if (directUrl != null && !directUrl.isEmpty()) {
                    servers.add(new Server("Servidor Latino", directUrl));
                    Log.d(TAG, "LatinoYT fallback URL: " + directUrl);
                }
            } catch (Exception fallbackException) {
                Log.e(TAG, "Fallback failed: " + fallbackException.getMessage());
            }
        }

        data.servers = servers;

        if (servers.size() > 0) {
            episodeCache.put(episodeUrl, data);
            episodeCacheTime.put(episodeUrl, System.currentTimeMillis());
        }

        return data;
    }

    /**
     * Estrategia A: Detectar ID del episodio en el DOM y llamar al endpoint AJAX
     * de jkanime: GET /ajax/servers/{episodeId}/
     */
    private static void tryAjaxServerExtraction(Document doc, String episodeUrl, List<Server> servers) {
        try {
            // jkanime pone el ID en: <div class="anime__video__title" data-id="N">
            // o en <script> como: var video_id = N;
            String episodeId = null;

            // Buscar data-id en elementos comunes
            String[] idSelectors = {
                    "div[data-id]", "#main-video[data-id]", ".anime__video[data-id]",
                    ".video-container[data-id]", "div.video_i[data-id]", "[data-episode-id]"
            };
            for (String sel : idSelectors) {
                Element el = doc.selectFirst(sel);
                if (el != null) {
                    episodeId = el.attr("data-id");
                    if (episodeId.isEmpty()) episodeId = el.attr("data-episode-id");
                    if (!episodeId.isEmpty()) break;
                }
            }

            // Buscar en scripts: var video_id = 12345 o episodeId = 12345
            if (episodeId == null || episodeId.isEmpty()) {
                String html = doc.html();
                Pattern pId = Pattern.compile(
                        "(?:video_id|episode_id|episodeid|var\\s+id)\\s*[=:]\\s*(\\d+)",
                        Pattern.CASE_INSENSITIVE);
                Matcher mId = pId.matcher(html);
                if (mId.find()) {
                    episodeId = mId.group(1);
                }
            }

            // Extraer ID numérico de la URL del episodio como último recurso
            if (episodeId == null || episodeId.isEmpty()) {
                // URL formato: /anime-slug/123/ → ID no disponible directamente
                // Intentar desde la URL de la página
                Pattern pUrlId = Pattern.compile("/ajax/servers/(\\d+)/");
                Matcher mUrlId = pUrlId.matcher(doc.html());
                if (mUrlId.find()) {
                    episodeId = mUrlId.group(1);
                }
            }

            if (episodeId == null || episodeId.isEmpty()) {
                Log.d(TAG, "Strategy A: no episode ID found");
                return;
            }

            Log.d(TAG, "Strategy A: found episode ID = " + episodeId);

            // Llamar al endpoint AJAX
            String ajaxUrl = BASE_URL + "ajax/servers/" + episodeId + "/";
            String ajaxResponse = Jsoup.connect(ajaxUrl)
                    .userAgent(USER_AGENT)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Referer", episodeUrl)
                    .header("Accept", "application/json, text/javascript, */*; q=0.01")
                    .timeout(10000)
                    .ignoreContentType(true)
                    .execute()
                    .body();

            if (ajaxResponse == null || ajaxResponse.isEmpty()) return;

            Log.d(TAG, "Strategy A AJAX response length: " + ajaxResponse.length());

            // Parsear JSON de respuesta — formato esperado:
            // [{"server":"nombre","iframe":"<iframe src='URL'>"}] o similar
            // Extraer todas las URLs de la respuesta
            Pattern pUrls = Pattern.compile(
                    "(?:iframe|src|url|embed)\\s*[\":]+\\s*[\"']?\\\\?[\"']?(https?://[^\"'\\\\\\s]+)",
                    Pattern.CASE_INSENSITIVE);
            Matcher mUrls = pUrls.matcher(ajaxResponse);
            while (mUrls.find()) {
                String url = cleanUrl(mUrls.group(1));
                if (!url.isEmpty() && isVideoServer(url) && !isDuplicateServer(servers, url)) {
                    servers.add(new Server(identifyServer(url), url));
                    Log.d(TAG, "Strategy A AJAX found: " + url);
                }
            }

            // También buscar en el HTML generado por el AJAX
            Document ajaxDoc = Jsoup.parse(ajaxResponse);
            for (Element iframe : ajaxDoc.select("iframe[src]")) {
                String src = iframe.attr("src");
                if (!src.isEmpty() && isVideoServer(src) && !isDuplicateServer(servers, src)) {
                    servers.add(new Server(identifyServer(src), src));
                    Log.d(TAG, "Strategy A AJAX iframe found: " + src);
                }
            }

        } catch (Exception e) {
            Log.w(TAG, "Strategy A failed: " + e.getMessage());
        }
    }

    /**
     * Estrategia H: Intentar fetch directo de URLs de API conocidas de jkanime
     */
    private static void tryAjaxDirectFetch(String episodeUrl, List<Server> servers) {
        try {
            // Extraer slug y número de episodio de la URL
            // Formato: https://jkanime.net/anime-slug/123/
            Pattern pSlugEp = Pattern.compile("jkanime\\.net/([^/]+)/(\\d+)");
            Matcher m = pSlugEp.matcher(episodeUrl);
            if (!m.find()) return;

            String slug = m.group(1);
            String epNum = m.group(2);

            // Intentar endpoint alternativo conocido de jkanime
            String[] ajaxEndpoints = {
                    BASE_URL + "ajax/anime/get_videos/" + slug + "/" + epNum + "/",
                    BASE_URL + "api/episode/" + slug + "/" + epNum + "/",
                    BASE_URL + slug + "/" + epNum + "/?format=json"
            };

            for (String endpoint : ajaxEndpoints) {
                try {
                    String response = Jsoup.connect(endpoint)
                            .userAgent(USER_AGENT)
                            .header("X-Requested-With", "XMLHttpRequest")
                            .header("Referer", episodeUrl)
                            .timeout(8000)
                            .ignoreContentType(true)
                            .ignoreHttpErrors(true)
                            .execute()
                            .body();

                    if (response == null || response.isEmpty() || response.startsWith("<")) continue;

                    Pattern pUrls = Pattern.compile("https?://[^\"'\\s\\\\>]+");
                    Matcher mUrls = pUrls.matcher(response);
                    while (mUrls.find()) {
                        String url = cleanUrl(mUrls.group(0));
                        if (isVideoServer(url) && !isDuplicateServer(servers, url)) {
                            servers.add(new Server(identifyServer(url), url));
                            Log.d(TAG, "Strategy H found: " + url + " from " + endpoint);
                        }
                    }

                    if (!servers.isEmpty()) break;
                } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            Log.w(TAG, "Strategy H failed: " + e.getMessage());
        }
    }

    // ================== EXTRACTOR DE VIDEO DIRECTO ==================

    public static String extractDirectVideoUrl(String embedUrl) {
        try {
            if (embedUrl != null) {
                String lower = embedUrl.toLowerCase();
                if ((lower.contains("filemoon") || lower.contains("moonplayer")) &&
                        (lower.contains("/d/") || lower.contains("/e/"))) {
                    // Mantener la URL original (/d/ o /e/) para no romper la extracción dedicada.
                    // FileMoonVideoExtractor ya convierte internamente a /d/ cuando conviene.
                    // Prioridad alta: extracción dedicada para FileMoon antes del parseo genérico.
                    try {
                        String directFromFileMoon = FileMoonVideoExtractor.extractVideoUrl(embedUrl);
                        if (directFromFileMoon != null && !directFromFileMoon.isEmpty()) {
                            String normalized = normalizeUrl(directFromFileMoon);
                            String nl = normalized.toLowerCase();
                            if (nl.contains(".m3u8") || nl.contains(".mp4") || nl.contains(".mkv") || nl.contains(".webm") ||
                                    nl.contains("/hls") || nl.contains("master.m3u8") || nl.contains("index.m3u8")) {
                                Log.d(TAG, "✓ Direct URL from FileMoonVideoExtractor: " + normalized);
                                return normalized;
                            }
                            Log.d(TAG, "FileMoon extractor returned non-media URL, continuing fallback parse: " + normalized);
                        }
                    } catch (Exception fmEx) {
                        Log.w(TAG, "FileMoon dedicated extraction failed, fallback to generic parser: " + fmEx.getMessage());
                    }
                }
            }

            Log.d(TAG, "Extrayendo video directo de: " + embedUrl);

            Document doc = Jsoup.connect(embedUrl)
                    .userAgent(USER_AGENT)
                    .referrer(BASE_URL)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                    .header("Origin", "https://jkanime.net")
                    .timeout(15000)
                    .ignoreContentType(true)
                    .followRedirects(true)
                    .get();

            String html = doc.html();

            // PATRÓN 1: URLs .m3u8 (HLS)
            Pattern m3u8Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.m3u8[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE);
            Matcher matcher = m3u8Pattern.matcher(html);
            if (matcher.find()) {
                String url = matcher.group(1);
                Log.d(TAG, "✓ Encontrado .m3u8: " + url);
                return cleanUrl(url);
            }

            // PATRÓN 2: URLs .mp4
            Pattern mp4Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.mp4[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE);
            matcher = mp4Pattern.matcher(html);
            if (matcher.find()) {
                String url = matcher.group(1);
                Log.d(TAG, "✓ Encontrado .mp4: " + url);
                return cleanUrl(url);
            }

            // PATRÓN 3: Objetos JavaScript
            Pattern jsPattern = Pattern.compile(
                    "(?:file|src|source|video_url)\\s*[=:]\\s*['\"]([^'\"]+\\.(?:m3u8|mp4|webm)[^'\"]*)['\"]",
                    Pattern.CASE_INSENSITIVE);
            matcher = jsPattern.matcher(html);
            if (matcher.find()) {
                String url = matcher.group(1);
                Log.d(TAG, "✓ Encontrado en JS: " + url);
                return normalizeUrl(url);
            }

            // PATRÓN 4: FileMoon específico - MEJORADO y más robusto
            if (embedUrl.contains("filemoon") || embedUrl.contains("moonplayer")) {
                // Intentar extraer de iframes embebidos
                Elements iframes = doc.select("iframe[src]");
                for (Element iframe : iframes) {
                    String src = iframe.attr("src");
                    if (src.contains("filemoon") || src.contains("moonplayer") || src.contains("embed")) {
                        String result = extractDirectVideoUrl(src);
                        if (result != null) return result;
                    }
                }

                // PATRÓN A: sources: [{file: "..."}]
                Pattern fmPattern1 = Pattern.compile(
                        "sources:\\s*\\[\\{\\s*file:\\s*['\"]([^'\"]+)['\"]",
                        Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
                matcher = fmPattern1.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    Log.d(TAG, "✓ Encontrado FileMoon (pattern A - sources.file): " + url);
                    return normalizeUrl(url);
                }

                // PATRÓN B: "src": "https://..." (JSON embebido)
                Pattern fmPattern2 = Pattern.compile(
                        "\"src\"\\s*:\\s*['\"]([^'\"]+(?:\\.m3u8|\\.mp4)[^'\"]*)['\"]",
                        Pattern.CASE_INSENSITIVE);
                matcher = fmPattern2.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    if (url.contains(".m3u8") || url.contains(".mp4")) {
                        Log.d(TAG, "✓ Encontrado FileMoon (pattern B - JSON src): " + url);
                        return normalizeUrl(url);
                    }
                }

                // PATRÓN C: file: "https://..." (sin sources array)
                Pattern fmPattern3 = Pattern.compile(
                        "file\\s*:\\s*['\"]([^'\"]+(?:\\.m3u8|\\.mp4)[^'\"]*)['\"]",
                        Pattern.CASE_INSENSITIVE);
                matcher = fmPattern3.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    Log.d(TAG, "✓ Encontrado FileMoon (pattern C - file direct): " + url);
                    return normalizeUrl(url);
                }

                // PATRÓN D: URL en atributos data-*
                Elements dataEls = doc.select("[data-src*='.m3u8'], [data-src*='.mp4']," +
                        "[data-url*='.m3u8'], [data-url*='.mp4']," +
                        "[data-file*='.m3u8'], [data-file*='.mp4']");
                for (Element el : dataEls) {
                    String src = el.attr("data-src");
                    if (src.isEmpty()) src = el.attr("data-url");
                    if (src.isEmpty()) src = el.attr("data-file");
                    if (!src.isEmpty() && (src.contains(".m3u8") || src.contains(".mp4"))) {
                        Log.d(TAG, "✓ Encontrado FileMoon (pattern D - data attrib): " + src);
                        return normalizeUrl(src);
                    }
                }

                // PATRÓN E: tags <source> dentro de <video>
                Elements sources = doc.select("video source[src], video > source");
                for (Element source : sources) {
                    String src = source.attr("src");
                    if (!src.isEmpty() && (src.contains(".m3u8") || src.contains(".mp4"))) {
                        Log.d(TAG, "✓ Encontrado FileMoon (pattern E - video source): " + src);
                        return normalizeUrl(src);
                    }
                }

                // PATRÓN F: URL directa en scripts variables (jwplayer config)
                Pattern fmPattern6 = Pattern.compile(
                        "(?:jwplayer|player)\\(['\"]?[^'\"]*['\"]?\\)\\.setup\\s*\\(\\s*\\{[^}]*?file\\s*:\\s*['\"]([^'\"]+)['\"]",
                        Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
                matcher = fmPattern6.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    Log.d(TAG, "✓ Encontrado FileMoon (pattern F - jwplayer config): " + url);
                    return normalizeUrl(url);
                }
            }

            // PATRÓN 5: StreamWish/StreamTape
            if (embedUrl.contains("streamwish") || embedUrl.contains("streamtape") ||
                    embedUrl.contains("strtape") || embedUrl.contains("sfastwish")) {

                Pattern swPattern = Pattern.compile(
                        "video_url\\s*=\\s*['\"]([^'\"]+)['\"]",
                        Pattern.CASE_INSENSITIVE);
                matcher = swPattern.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    Log.d(TAG, "✓ Encontrado StreamWish: " + url);
                    return normalizeUrl(url);
                }

                Elements sources = doc.select("source[src], video source");
                for (Element source : sources) {
                    String src = source.attr("src");
                    if (!src.isEmpty() && (src.contains(".m3u8") || src.contains(".mp4"))) {
                        return normalizeUrl(src);
                    }
                }
            }

            // PATRÓN 6: VOE
            if (embedUrl.contains("voe")) {
                Pattern voePattern = Pattern.compile(
                        "sources?:\\s*\\[\\{src:\\s*['\"]([^'\"]+)['\"]",
                        Pattern.CASE_INSENSITIVE);
                matcher = voePattern.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    Log.d(TAG, "✓ Encontrado VOE: " + url);
                    return normalizeUrl(url);
                }
            }

            // PATRÓN 7: Atributos data-*
            Elements dataEls = doc.select("[data-src], [data-url], [data-video], [data-file]");
            for (Element el : dataEls) {
                String src = el.attr("data-src");
                if (src.isEmpty()) src = el.attr("data-url");
                if (src.isEmpty()) src = el.attr("data-video");
                if (src.isEmpty()) src = el.attr("data-file");

                if (!src.isEmpty() && (src.contains(".m3u8") || src.contains(".mp4"))) {
                    return normalizeUrl(src);
                }
            }

            // PATRÓN 8: Meta tags
            Elements metas = doc.select("meta[property='og:video'], meta[name='twitter:player']");
            for (Element meta : metas) {
                String content = meta.attr("content");
                if (!content.isEmpty()) {
                    return normalizeUrl(content);
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error extrayendo URL directa de " + embedUrl, e);
        }
        return null;
    }

    public static AnimeDetail getAnimeDetail(String detailUrl) throws IOException {
        Long cachedTime = detailCacheTime.get(detailUrl);
        if (cachedTime != null && (System.currentTimeMillis() - cachedTime) < DETAIL_CACHE_TTL_MS) {
            AnimeDetail cached = detailCache.get(detailUrl);
            if (cached != null) {
                Log.d(TAG, "AnimeDetail cache hit: " + detailUrl);
                return cached;
            }
        }
        Document doc = configureConnection(detailUrl).get();
        AnimeDetail detail = new AnimeDetail();

        Element img = doc.selectFirst("div.d-thumb img, div.anime__details__pic img");
        if (img != null) {
            String poster = img.hasAttr("data-animepic") ? img.attr("data-animepic") : img.absUrl("src");
            detail.setPoster(poster);
        }

        Element titleEl = doc.selectFirst("h1, h2, div.anime__details__text h3");
        if (titleEl != null) detail.setTitle(titleEl.text().trim());

        Element descEl = doc.selectFirst("div.anime__details__text p, div.description");
        if (descEl != null) detail.setDescription(descEl.text().trim());

        List<Season> seasons = new ArrayList<>();
        Season defaultSeason = new Season("Episodios");
        List<Episode> episodes = new ArrayList<>();

        Elements episodeLinks = doc.select("a[href*='/']:matches(\\d+)");
        for (Element link : episodeLinks) {
            String href = link.absUrl("href");
            if (href.matches(".*/\\d+/$")) {
                Episode ep = new Episode();
                ep.setDetailUrl(href);
                ep.setTitle(link.text().trim());
                ep.setEpisodeNumber(extractEpisodeNumber(href));
                episodes.add(ep);
            }
        }

        if (!episodes.isEmpty()) {
            defaultSeason.setEpisodes(episodes);
            seasons.add(defaultSeason);
        }
        detail.setSeasons(seasons);

        detailCache.put(detailUrl, detail);
        detailCacheTime.put(detailUrl, System.currentTimeMillis());

        return detail;
    }

    public static void clearDetailCache() {
        detailCache.clear();
        detailCacheTime.clear();
        episodeCache.clear();
        episodeCacheTime.clear();
    }

    // ================== MÉTODOS AUXILIARES ==================

    private static AnimeItem parseHomeCard(Element card) {
        Element linkEl = card.selectFirst("a[href]");
        if (linkEl == null) return null;
        String detailUrl = linkEl.absUrl("href");
        if (detailUrl.isEmpty()) return null;

        String titulo = "";
        Element titleEl = card.selectFirst("h5.card-title");
        if (titleEl != null) titulo = titleEl.text().trim();

        String episodio = "";
        Element epBadge = card.selectFirst("span.badge");
        if (epBadge != null) episodio = epBadge.text().trim();

        String imageUrl = "";
        Element imgEl = card.selectFirst("img");
        if (imgEl != null) imageUrl = imgEl.absUrl("src");

        return new AnimeItem(titulo, episodio, imageUrl, detailUrl, 0);
    }

    private static AnimeItem parseSearchResult(Element element) {
        Element linkEl = element.selectFirst("a[href]");
        if (linkEl == null) return null;
        String detailUrl = linkEl.absUrl("href");
        if (detailUrl.isEmpty()) return null;

        String titulo = "";
        Element titleEl = element.selectFirst("h5");
        if (titleEl != null) titulo = titleEl.text().trim();
        if (titulo.isEmpty()) {
            titleEl = element.selectFirst("h5 a, h4 a, .anime__item__text h5");
            if (titleEl != null) titulo = titleEl.text().trim();
        }
        if (titulo.isEmpty()) titulo = linkEl.attr("title").trim();
        if (titulo.isEmpty()) titulo = linkEl.text().trim();

        String imageUrl = "";
        Element bgDiv = element.selectFirst(".anime__item__pic, [data-setbg], .set-bg");
        if (bgDiv != null) {
            imageUrl = bgDiv.attr("data-setbg");
            if (imageUrl.isEmpty()) {
                String style = bgDiv.attr("style");
                if (style.contains("background-image")) {
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("url\\(['\"]?([^'\"\\)]+)['\"]?\\)")
                            .matcher(style);
                    if (m.find()) imageUrl = m.group(1).trim();
                }
            }
        }

        if (imageUrl.isEmpty()) {
            Element imgEl = element.selectFirst("img");
            if (imgEl != null) {
                imageUrl = imgEl.absUrl("src");
                if (imageUrl.isEmpty()) imageUrl = imgEl.absUrl("data-src");
                if (imageUrl.isEmpty()) imageUrl = imgEl.attr("src");
            }
        }

        if (!imageUrl.isEmpty() && !imageUrl.startsWith("http")) {
            imageUrl = "https://jkanime.net" + (imageUrl.startsWith("/") ? "" : "/") + imageUrl;
        }

        if (titulo.isEmpty() && imageUrl.isEmpty()) return null;

        AnimeItem item = new AnimeItem(titulo, "", imageUrl, detailUrl, 0);
        item.setAnime(true);
        return item;
    }

    private static org.jsoup.Connection configureConnection(String url) {
        return Jsoup.connect(url)
                .userAgent(USER_AGENT)
                .header("Accept-Language", "es-419,es;q=0.9,en;q=0.8")
                .timeout(TIMEOUT_MS)
                .followRedirects(true);
    }

    private static String extractEpisodeNumber(String url) {
        Pattern pattern = Pattern.compile("/(\\d+)/?$");
        Matcher matcher = pattern.matcher(url);
        if (matcher.find()) return "Episodio " + matcher.group(1);
        return "";
    }

    private static String identifyServer(String url) {
        if (url == null) return "Servidor";
        String lower = url.toLowerCase();

        if (lower.contains("zoplayer") || lower.contains("zo-player") || lower.contains("zoplay"))
            return "ZOPlayer (Latino)";
        if (lower.contains("earnvids") || lower.contains("earn-vids"))
            return "EARNVIDS (Latino)";
        if (lower.contains("savefiles") || lower.contains("save-files"))
            return "Savefiles (Latino)";
        if (lower.contains("hexupload") || lower.contains("hex-upload"))
            return "HEXUPLOAD (Latino)";

        if (lower.contains("streamwish") || lower.contains("sfastwish") ||
                lower.contains("wishembed") || lower.contains("strwish")) {
            if (lower.contains("lang=es") || lower.contains("spanish") || lower.contains("lat"))
                return "STREAMWISH (Latino)";
            return "STREAMWISH (Sub)";
        }
        if (lower.contains("streamtape") || lower.contains("strtape") || lower.contains("stape.")) {
            if (lower.contains("lang=es") || lower.contains("spanish") || lower.contains("lat"))
                return "STREAMTAPE (Latino)";
            return "STREAMTAPE (Sub)";
        }
        if (lower.contains("filemoon") || lower.contains("moonplayer") || lower.contains("fmoon")) {
            if (lower.contains("lang=es") || lower.contains("spanish") || lower.contains("lat"))
                return "FILEMOON (Latino)";
            return "FILEMOON (Sub)";
        }

        if (lower.contains("jkdesu") || lower.contains("desudesu") || lower.contains("desuvid"))
            return "Desu (Latino)";
        if (lower.contains("jkmagi") || lower.contains("magiplayer") || lower.contains("/magi"))
            return "Magi (Latino)";
        if (lower.contains("jkplayer") || lower.contains("jkfembed") || lower.contains("jkanime.net/jk"))
            return "JKAnime Player (Latino)";
        if (lower.contains("jk-latino") || lower.contains("jklat") || lower.contains("jklatino"))
            return "JKLatino (Latino)";
        if (lower.contains("fembed") || lower.contains("femax") || lower.contains("feurl"))
            return "Fembed (Latino/Sub)";

        if (lower.contains("voe.sx") || lower.contains("voe.to") || lower.contains("voe.la") ||
                lower.contains("voe.pm") || lower.contains("voe.de"))
            return "VOE (Sub)";
        if (lower.contains("vidhide") || lower.contains("vidhidepro"))
            return "Vidhide (Sub)";
        if (lower.contains("mixdrop") || lower.contains("mixdroop"))
            return "Mixdrop (Sub)";
        if (lower.contains("mp4upload")) return "Mp4upload (Sub)";
        if (lower.contains("doodstream") || lower.contains("dood.") || lower.contains("doods."))
            return "Doodstream (Sub)";
        if (lower.contains("mega.nz") || lower.contains("mega.co") || lower.contains("mega.io"))
            return "Mega (Sub)";
        if (lower.contains("ok.ru") || lower.contains("odnoklassniki"))
            return "OK.ru (Sub)";

        return "Servidor";
    }

    private static boolean isDuplicateServer(List<Server> servers, String url) {
        if (url == null) return false;
        // Normalizar para comparación (quitar query params menores)
        String urlBase = url.split("\\?")[0];
        for (Server s : servers) {
            if (s.getEmbedUrl() == null) continue;
            if (s.getEmbedUrl().equals(url)) return true;
            if (s.getEmbedUrl().split("\\?")[0].equals(urlBase)) return true;
        }
        return false;
    }

    private static boolean isVideoServer(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return lower.contains("streamwish") || lower.contains("sfastwish") ||
                lower.contains("wishembed") || lower.contains("strwish") ||
                lower.contains("voe.sx") || lower.contains("voe.to") || lower.contains("voe.la") ||
                lower.contains("voe.pm") || lower.contains("voe.de") ||
                lower.contains("filemoon") || lower.contains("moonplayer") ||
                lower.contains("mixdrop") || lower.contains("mixdroop") ||
                lower.contains("mp4upload") ||
                lower.contains("streamtape") || lower.contains("strtape") || lower.contains("stape.") ||
                lower.contains("doodstream") || lower.contains("dood.") || lower.contains("doods.") ||
                lower.contains("ds2play") ||
                lower.contains("mega.nz") || lower.contains("mega.co") ||
                lower.contains("ok.ru") || lower.contains("odnoklassniki") ||
                lower.contains("jkdesu") || lower.contains("jkdesa") || lower.contains("jkmagi") ||
                lower.contains("jkplayers") || lower.contains("jklatino") ||
                lower.contains("vidhide") || lower.contains("vidhidepro") ||
                lower.contains("earnvids") || lower.contains("savefiles") ||
                lower.contains("hexupload") || lower.contains("zoplayer") ||
                lower.contains("burstcloud") || lower.contains("jkanime.net") ||
                lower.contains(".m3u8") || lower.contains(".mp4");
    }

    private static String cleanUrl(String url) {
        if (url == null) return "";
        // Limpiar caracteres de escape y HTML entities
        return url.replace("\\", "")
                .replace("&amp;", "&")
                .replace("amp;", "")
                .replace("&#x2F;", "/")
                .replace("&#47;", "/")
                .replace("&#x3D;", "=")
                .replace("&#61;", "=")
                .replace("&#x3A;", ":")
                .replace("&#58;", ":")
                .replace("&quot;", "\"")
                .replace("&#34;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .trim();
    }

    private static String normalizeUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        url = url.trim();
        if (url.startsWith("//")) return "https:" + url;
        if (!url.startsWith("http")) return "https://" + url;
        return url;
    }

    // ================== CLASE AUXILIAR ==================

    public static class EpisodeData {
        public String titulo = "";
        public String sinopsis = "";
        public boolean isLatino = false;
        public List<Server> servers = new ArrayList<>();
    }
}