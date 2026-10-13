package com.example.anime.network;

import android.util.Log;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AudioLanguage;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.models.Server;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio de scraping para jkanime.net usando Jsoup.
 */
public class JKAnimeScraper implements AnimeSource {

    private static final String TAG = "JKAnimeScraper";
    private static final String BASE_URL = "https://jkanime.net/";
    private static final String SEARCH_URL = "https://jkanime.net/buscar/";
    private static final String CALENDARIO_URL = "https://jkanime.net/horario";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    private static final int TIMEOUT_MS = 20000;

    // In-memory cache for AnimeDetail (TTL: 10 minutes)
    private static final Map<String, AnimeDetail> detailCache = new ConcurrentHashMap<>();
    private static final Map<String, Long> detailCacheTime = new ConcurrentHashMap<>();
    private static final long DETAIL_CACHE_TTL_MS = 10 * 60 * 1000L;

    // In-memory cache for EpisodeData (TTL: 5 minutes)
    private static final Map<String, EpisodeData> episodeCache = new ConcurrentHashMap<>();
    private static final Map<String, Long> episodeCacheTime = new ConcurrentHashMap<>();
    private static final long EPISODE_CACHE_TTL_MS = 5 * 60 * 1000L;

    // ReadWriteLock for thread-safe check+put on caches above
    private static final ReentrantReadWriteLock cacheLock = new ReentrantReadWriteLock();

    @Override
    public List<AnimeItem> fetchByGenre(String genre, int page) throws IOException {
        // JKAnime no soporta paginado en esta ruta de género actual.
        return fetchAnimesByGenre(genre);
    }

    @Override
    public AnimeDetail getDetail(String url) throws IOException {
        return getAnimeDetail(url);
    }

    @Override
    public SourceEpisodeData getEpisode(String url) throws IOException {
        EpisodeData data = getEpisodeData(url);
        SourceEpisodeData mapped = new SourceEpisodeData();
        if (data != null) {
            mapped.titulo = data.titulo;
            mapped.servers = data.servers != null ? data.servers : mapped.servers;
            mapped.availableLanguages = data.availableLanguages != null ? data.availableLanguages : new ArrayList<>();
        }
        return mapped;
    }

    @Override
    public List<AnimeItem> search(String query) throws IOException {
        return searchAnime(query);
    }

    // ================== CALENDARIO ==================

    public static Map<String, List<AnimeSchedule>> fetchFullSchedule() {
        Map<String, List<AnimeSchedule>> scheduleMap = new LinkedHashMap<>();
        String[] days = {"Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"};
        for (String day : days) scheduleMap.put(day, new ArrayList<>());

        try {
            Document doc = HumanRequestExecutor.getDocument(CALENDARIO_URL, USER_AGENT, TIMEOUT_MS, BASE_URL);
            Log.d(TAG, "Calendar HTML length: " + doc.html().length());

            boolean found = tryHorarioStrategy(doc, scheduleMap);
            if (!found) found = tryTabStrategy(doc, scheduleMap);
            if (!found) found = tryContainerStrategy(doc, scheduleMap);
            if (!found) tryHeadingPlusSiblingsStrategy(doc, scheduleMap);

            int total = countScheduleItems(scheduleMap);
            Log.d(TAG, "Calendar items found: " + total);
        } catch (Exception e) {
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

    public static EpisodeData getEpisodeData(String episodeUrl) throws IOException {
        // Check in-memory cache (read lock)
        cacheLock.readLock().lock();
        try {
            Long cachedTime = episodeCacheTime.get(episodeUrl);
            if (cachedTime != null && (System.currentTimeMillis() - cachedTime) < EPISODE_CACHE_TTL_MS) {
                EpisodeData cached = episodeCache.get(episodeUrl);
                if (cached != null) {
                    Log.d(TAG, "EpisodeData cache hit: " + episodeUrl);
                    return cached;
                }
            }
        } finally {
            cacheLock.readLock().unlock();
        }

        // Detectar si es latinoyt.com
        if (episodeUrl != null && episodeUrl.contains("latinoyt.com")) {
            Log.d(TAG, "URL de latinoyt.com detectada, usando LatinoYTVideoExtractor");
            try {
                return getLatinoYTEpisodeData(episodeUrl);
            } catch (Exception e) {
                Log.e(TAG, "Error usando LatinoYTVideoExtractor, fallback: " + e.getMessage());
            }
        }

        Document doc = configureConnection(episodeUrl)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Referer", BASE_URL)
                .get();

        EpisodeData data = new EpisodeData();

        Element titleEl = doc.selectFirst("h1.mb-2, h1");
        if (titleEl != null) data.titulo = titleEl.text().trim();

        Element sinopsisEl = doc.selectFirst("div.video_i p, div.video-info p");
        if (sinopsisEl != null) data.sinopsis = sinopsisEl.text().trim();

        // JKAnime siempre es subtitulado (solo latinoyt.com tiene doblaje)
        data.availableLanguages.add(new AudioLanguage(
                "ja", "\u65E5\u672C\u8A9E", "Japon\u00E9s (Subtitulado)",
                com.example.anime.R.drawable.ic_flag_jp,
                AudioLanguage.Type.SUBBED
        ));

        List<Server> servers = new ArrayList<>();

        // ── Extraer nombres de botones de servidor del DOM ──
        // jkanime tiene: <div class="tab-video">
        //   <button data-server="0">Desu</button>
        //   <button data-server="1">Magi</button>
        // </div>
        Map<Integer, String> serverIndexToName = extractServerNamesFromDom(doc);
        Log.d(TAG, "Server names from DOM: " + serverIndexToName);

        // ── ESTRATEGIA PRINCIPAL: arrays JS video[N] = '...' ──
        // Esta es LA estrategia que funciona en jkanime. Las demás son fallback.
        extractVideoArrayServers(doc.html(), serverIndexToName, servers);
        Log.d(TAG, "After Strategy MAIN (video array): " + servers.size() + " servers");

        // ── ESTRATEGIA AJAX: /ajax/servers/{id}/ ──
        if (servers.isEmpty()) {
            tryAjaxServerExtraction(doc, episodeUrl, servers);
            Log.d(TAG, "After Strategy AJAX: " + servers.size() + " servers");
        }

        // ── ESTRATEGIA IFRAMES: iframes directos en el DOM ──
        if (servers.isEmpty()) {
            extractIframeServers(doc, servers);
            Log.d(TAG, "After Strategy IFRAMES: " + servers.size() + " servers");
        }

        // ── ESTRATEGIA DATA ATTRS ──
        if (servers.isEmpty()) {
            extractDataAttrServers(doc, servers);
            Log.d(TAG, "After Strategy DATA ATTRS: " + servers.size() + " servers");
        }

        // ── ESTRATEGIA SCRIPT JSON: sources, file, etc. ──
        if (servers.isEmpty()) {
            extractScriptJsonServers(doc.html(), servers);
            Log.d(TAG, "After Strategy SCRIPT JSON: " + servers.size() + " servers");
        }

        // ── ESTRATEGIA REGEX AMPLIO DE SERVIDORES CONOCIDOS ──
        if (servers.isEmpty()) {
            extractKnownServerUrls(doc.html(), servers);
            Log.d(TAG, "After Strategy KNOWN SERVERS: " + servers.size() + " servers");
        }

        // ── ESTRATEGIA AJAX DIRECTO (último recurso) ──
        if (servers.isEmpty()) {
            tryAjaxDirectFetch(episodeUrl, servers);
            Log.d(TAG, "After Strategy AJAX DIRECT: " + servers.size() + " servers");
        }

        Log.d(TAG, "Total servers found: " + servers.size() + " for " + episodeUrl);

        // Procesar URLs FileMoon /d/ para extraer video directo
        for (int i = 0; i < servers.size(); i++) {
            Server s = servers.get(i);
            if (s.getEmbedUrl() != null && s.getEmbedUrl().contains("filemoon") && s.getEmbedUrl().contains("/d/")) {
                try {
                    String directUrl = FileMoonVideoExtractor.extractVideoUrl(s.getEmbedUrl());
                    if (directUrl != null && !directUrl.isEmpty()) {
                        s.setEmbedUrl(directUrl);
                        Log.d(TAG, "FileMoon /d/ → Direct URL: " + directUrl);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Error extracting FileMoon direct URL: " + e.getMessage());
                }
            }
        }

        // Procesar URLs mp4upload embed para extraer video directo
        for (int i = 0; i < servers.size(); i++) {
            Server s = servers.get(i);
            if (s.getEmbedUrl() != null && s.getEmbedUrl().contains("mp4upload")) {
                try {
                    String directUrl = Mp4UploadVideoExtractor.extractVideoUrl(s.getEmbedUrl());
                    if (directUrl != null && !directUrl.isEmpty()) {
                        s.setEmbedUrl(directUrl);
                        Log.d(TAG, "Mp4Upload → Direct URL: " + directUrl);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Error extracting Mp4Upload direct URL: " + e.getMessage());
                }
            }
        }

        data.servers = servers;

        cacheLock.writeLock().lock();
        try {
            episodeCache.put(episodeUrl, data);
            episodeCacheTime.put(episodeUrl, System.currentTimeMillis());
        } finally {
            cacheLock.writeLock().unlock();
        }

        return data;
    }

    // =========================================================
    // FIX PRINCIPAL: Extraer nombres de servidores del DOM
    // jkanime muestra botones con data-server="N" y texto = nombre
    // =========================================================
    private static Map<Integer, String> extractServerNamesFromDom(Document doc) {
        Map<Integer, String> names = new HashMap<>();

        // Selectores conocidos de jkanime para los botones de servidor
        String[] selectors = {
                "div.tab-video button[data-server]",
                "div.tab-video a[data-server]",
                "ul.tab-server li[data-server]",
                "div.servers button[data-server]",
                ".video-tab button[data-server]",
                "[data-server]"
        };

        for (String sel : selectors) {
            Elements buttons = doc.select(sel);
            if (buttons.isEmpty()) continue;
            for (Element btn : buttons) {
                String idxStr = btn.attr("data-server").trim();
                if (idxStr.isEmpty()) continue;
                try {
                    int idx = Integer.parseInt(idxStr);
                    String name = btn.text().trim();
                    if (name.isEmpty()) name = btn.attr("title").trim();
                    if (!name.isEmpty()) names.put(idx, name);
                } catch (NumberFormatException ignored) {}
            }
            if (!names.isEmpty()) break;
        }

        return names;
    }

    // =========================================================
    // FIX PRINCIPAL: Extraer servidores del array JS video[N]
    //
    // jkanime pone en <script>:
    //   var video = [];
    //   video[0] = '<iframe src="https://jkdesu.com/embed/CODE" ...></iframe>';
    //   video[1] = '<iframe src="https://jkmagi.com/player/?v=CODE" ...></iframe>';
    //
    // BUG ORIGINAL: El regex anterior mezclaba comillas — buscaba
    //   src=["']([^"']+)["'] dentro de una cadena delimitada por '
    //   lo que hacía que el regex terminara en la primera ' antes del src.
    //
    // FIX: Primero extraer el string completo de cada video[N],
    //       luego buscar src="..." dentro de ese string.
    // =========================================================
    private static void extractVideoArrayServers(String html,
                                                 Map<Integer, String> serverNames,
                                                 List<Server> servers) {
        // Paso 1: Extraer cada asignación video[N] = '...' o video[N] = "..."
        // Captura el índice N y el contenido completo del string asignado.
        // Soporta tanto comillas simples como dobles como delimitadores externos.
        Pattern pEntry = Pattern.compile(
                "video\\s*\\[\\s*(\\d+)\\s*]\\s*=\\s*'((?:[^'\\\\]|\\\\.)*)'|" +
                        "video\\s*\\[\\s*(\\d+)\\s*]\\s*=\\s*\"((?:[^\"\\\\]|\\\\.)*)\"|" +
                        "video\\s*\\[\\s*(\\d+)\\s*]\\s*=\\s*`((?:[^`\\\\]|\\\\.)*)`",
                Pattern.DOTALL);

        Matcher mEntry = pEntry.matcher(html);
        while (mEntry.find()) {
            // Determinar qué grupo capturó (según qué alternativa del OR)
            String idxStr = null;
            String content = null;

            if (mEntry.group(1) != null) {
                idxStr = mEntry.group(1);
                content = mEntry.group(2);
            } else if (mEntry.group(3) != null) {
                idxStr = mEntry.group(3);
                content = mEntry.group(4);
            } else if (mEntry.group(5) != null) {
                idxStr = mEntry.group(5);
                content = mEntry.group(6);
            }

            if (idxStr == null || content == null || content.isEmpty()) continue;

            // Limpiar escapes JS: \' → ' y \" → "
            content = content.replace("\\'", "'").replace("\\\"", "\"").replace("\\\\", "\\");
            content = cleanUrl(content);

            int idx = -1;
            try { idx = Integer.parseInt(idxStr.trim()); } catch (NumberFormatException e) { continue; }

            Log.d(TAG, "video[" + idx + "] raw content: " + content.substring(0, Math.min(content.length(), 120)));

            // Paso 2: Extraer la URL del src dentro del content
            // El content puede ser un <iframe src="URL"> o directamente una URL
            String embedUrl = extractSrcFromContent(content);
            if (embedUrl == null || embedUrl.isEmpty()) continue;
            if (isDuplicateServer(servers, embedUrl)) continue;

            // Paso 3: Determinar nombre del servidor
            String serverName = serverNames.get(idx);
            if (serverName == null || serverName.isEmpty()) {
                serverName = identifyServer(embedUrl);
            } else {
                // Enriquecer el nombre del botón DOM con sufijo (Sub) o (Latino)
                serverName = enrichServerName(serverName, embedUrl);
            }

            servers.add(new Server(serverName, embedUrl));
            Log.d(TAG, "video[" + idx + "] → server: " + serverName + " url: " + embedUrl);
        }
    }

    /**
     * Extrae la URL src de un string que puede ser un iframe HTML o una URL directa.
     * Maneja comillas simples, dobles, y atributos con o sin espacio.
     */
    private static String extractSrcFromContent(String content) {
        if (content == null || content.isEmpty()) return null;
        content = content.trim();

        // Caso 1: Es un iframe — buscar src="..." o src='...'
        // Usamos [^<>"'] como clase de caracteres válidos en la URL
        // para no confundir el cierre de comilla con el de la URL.
        Pattern pSrc = Pattern.compile(
                "src\\s*=\\s*\"([^\"]+)\"|src\\s*=\\s*'([^']+)'",
                Pattern.CASE_INSENSITIVE);
        Matcher mSrc = pSrc.matcher(content);
        if (mSrc.find()) {
            String url = mSrc.group(1) != null ? mSrc.group(1) : mSrc.group(2);
            return cleanUrl(url.trim());
        }

        // Caso 2: Es una URL directa (sin iframe)
        if (content.startsWith("http://") || content.startsWith("https://") || content.startsWith("//")) {
            return cleanUrl(content);
        }

        // Caso 3: URL codificada con entidades HTML
        String decoded = content.replace("&amp;", "&").replace("&#x2F;", "/").replace("&#47;", "/");
        if (decoded.startsWith("http")) return cleanUrl(decoded);

        return null;
    }

    /**
     * Enriquece el nombre del botón DOM con el sufijo (Sub)/(Latino) correcto.
     * El nombre del botón suele ser "Desu", "Magi", "JK", etc.
     */
    private static String enrichServerName(String domName, String embedUrl) {
        if (domName == null || domName.isEmpty()) return identifyServer(embedUrl);
        String lower = embedUrl.toLowerCase();

        // Si la URL indica explícitamente latino
        if (lower.contains("lang=es") || lower.contains("spanish") || lower.contains("lat=1")) {
            return domName + " (Latino)";
        }
        // Servidores internos de JKAnime siempre son sub
        if (lower.contains("jkdesu") || lower.contains("jkdesa") || lower.contains("jkmagi") ||
                lower.contains("jkplayer") || lower.contains("jklatino") || lower.contains("jkanime")) {
            return domName + " (Sub)";
        }
        // Servidores externos: usar identifyServer para el sufijo correcto
        String identified = identifyServer(embedUrl);
        // Si identifyServer devuelve algo genérico, usar el nombre del botón
        if (identified.equals("Servidor")) return domName;
        return identified;
    }

    /**
     * Estrategia de respaldo: iframes directos en el HTML (no en scripts JS).
     * En jkanime el primer iframe visible es el reproductor activo.
     */
    private static void extractIframeServers(Document doc, List<Server> servers) {
        Elements iframes = doc.select(
                "div.anime__video__body iframe, " +
                        "#video_box iframe, " +
                        ".video-embed iframe, " +
                        ".player-container iframe, " +
                        "iframe[src*='jkdesu'], iframe[src*='jkmagi'], iframe[src*='jkplayer'], " +
                        "iframe[src*='streamwish'], iframe[src*='filemoon'], iframe[src*='voe.'], " +
                        "iframe[src*='mixdrop'], iframe[src*='streamtape'], iframe[src*='mp4upload'], " +
                        "iframe[src*='vidhide'], iframe[src*='doodstream'], iframe[src*='dood.']");

        for (Element iframe : iframes) {
            String src = iframe.absUrl("src");
            if (src.isEmpty()) src = iframe.attr("src");
            src = cleanUrl(src);
            if (!src.isEmpty() && isVideoServer(src) && !isDuplicateServer(servers, src)) {
                servers.add(new Server(identifyServer(src), src));
                Log.d(TAG, "IFRAME strategy found: " + src);
            }
        }

        // Fallback: cualquier iframe con src http
        if (servers.isEmpty()) {
            for (Element iframe : doc.select("iframe[src]")) {
                String src = iframe.absUrl("src");
                if (src.isEmpty()) src = iframe.attr("src");
                src = cleanUrl(src);
                if (!src.isEmpty() && !src.contains("google") && !src.contains("facebook") &&
                        !src.contains("twitter") && !src.contains("disqus") &&
                        !isDuplicateServer(servers, src)) {
                    servers.add(new Server(identifyServer(src), src));
                    Log.d(TAG, "IFRAME fallback found: " + src);
                }
            }
        }
    }

    /**
     * Estrategia de respaldo: atributos data-src, data-url, data-embed, data-video.
     */
    private static void extractDataAttrServers(Document doc, List<Server> servers) {
        Elements els = doc.select("[data-src],[data-url],[data-embed],[data-video]");
        for (Element el : els) {
            String src = el.attr("data-src");
            if (src.isEmpty()) src = el.attr("data-url");
            if (src.isEmpty()) src = el.attr("data-embed");
            if (src.isEmpty()) src = el.attr("data-video");
            src = cleanUrl(src);
            if (!src.isEmpty()) {
                if (!src.startsWith("http")) src = "https:" + src;
                if (isVideoServer(src) && !isDuplicateServer(servers, src)) {
                    servers.add(new Server(identifyServer(src), src));
                    Log.d(TAG, "DATA ATTR strategy found: " + src);
                }
            }
        }
    }

    /**
     * Estrategia de respaldo: JSON en scripts — {"file":"URL"}, sources:[{file:"URL"}]
     */
    private static void extractScriptJsonServers(String html, List<Server> servers) {
        Pattern pFile = Pattern.compile(
                "(?:\"file\"|'file'|\\bfile\\b)\\s*:\\s*[\"']?(https?://[^\"'\\s,}\\\\]+)[\"']?",
                Pattern.CASE_INSENSITIVE);
        Matcher mFile = pFile.matcher(html);
        while (mFile.find()) {
            String url = cleanUrl(mFile.group(1).trim());
            if (!url.isEmpty() && (url.contains(".m3u8") || url.contains(".mp4") || isVideoServer(url))
                    && !isDuplicateServer(servers, url)) {
                servers.add(new Server(identifyServer(url), url));
                Log.d(TAG, "SCRIPT JSON strategy found: " + url);
            }
        }
    }

    /**
     * Estrategia de respaldo: regex amplio buscando dominios de servidores conocidos.
     */
    private static void extractKnownServerUrls(String html, List<Server> servers) {
        Pattern pG = Pattern.compile(
                "https?://(?:" +
                        "jkdesu\\.com|jkdesa\\.com|jkmagi\\.com|jkplayers?\\.com|jklatino\\.com|" +
                        "sfastwish\\.com|streamwish\\.com|wishembed\\.com|strwish\\.com|" +
                        "awish\\.pro|dwish\\.pro|flaswish\\.com|hlswish\\.com|fvs\\.io|fvs1\\.cc|" +
                        "voe\\.sx|voe\\.to|voe\\.la|voe\\.pm|voe\\.de|" +
                        "filemoon\\.sx|filemoon\\.to|filemoon\\.in|filemoon\\.link|" +
                        "moonplayer\\.com|f75s\\.com|" +
                        "mixdrop\\.co|mixdrop\\.to|mixdrop\\.sx|mixdroop\\.co|" +
                        "mp4upload\\.com|" +
                        "streamtape\\.com|strtape\\.cloud|stape\\.fun|strtpe\\.link|" +
                        "vidhide\\.com|vidhidepro\\.com|" +
                        "doodstream\\.com|dood\\.[a-z]+|doods\\.pro|ds2play\\.com|" +
                        "mega\\.nz|ok\\.ru|" +
                        "earnvids\\.com|savefiles\\.com|hexupload\\.net|" +
                        "zoplayer\\.com|burstcloud\\.co|burstcloud\\.net|" +
                        "playmudos\\.com|playmudos\\.net" +
                        ")[^\"'\\s\\\\>]+",
                Pattern.CASE_INSENSITIVE);

        Matcher mG = pG.matcher(html);
        while (mG.find()) {
            String url = cleanUrl(mG.group(0));
            if (!url.isEmpty() && !isDuplicateServer(servers, url)) {
                servers.add(new Server(identifyServer(url), url));
                Log.d(TAG, "KNOWN SERVER strategy found: " + url);
            }
        }
    }

    /**
     * Estrategia A: Detectar ID del episodio y llamar al endpoint AJAX
     * GET /ajax/servers/{id}/
     */
    private static void tryAjaxServerExtraction(Document doc, String episodeUrl, List<Server> servers) {
        try {
            String episodeId = null;

            // 1. Buscar data-id en elementos del DOM
            String[] idSelectors = {
                    "div[data-id]", "#main-video[data-id]", ".anime__video[data-id]",
                    ".video-container[data-id]", "div.video_i[data-id]", "[data-episode-id]",
                    "div.tab-video[data-id]", ".anime__video__body[data-id]"
            };
            for (String sel : idSelectors) {
                Element el = doc.selectFirst(sel);
                if (el != null) {
                    episodeId = el.attr("data-id");
                    if (episodeId.isEmpty()) episodeId = el.attr("data-episode-id");
                    if (!episodeId.isEmpty()) break;
                }
            }

            // 2. Buscar en scripts JS: var video_id = 12345
            if (episodeId == null || episodeId.isEmpty()) {
                String html = doc.html();
                Pattern pId = Pattern.compile(
                        "(?:video_id|episode_id|episodeid|var\\s+id|\"id\"|'id')\\s*[=:]\\s*\"?(\\d+)\"?",
                        Pattern.CASE_INSENSITIVE);
                Matcher mId = pId.matcher(html);
                if (mId.find()) episodeId = mId.group(1);
            }

            // 3. Buscar endpoint AJAX ya embebido en el HTML
            if (episodeId == null || episodeId.isEmpty()) {
                Pattern pUrlId = Pattern.compile("/ajax/servers/(\\d+)/");
                Matcher mUrlId = pUrlId.matcher(doc.html());
                if (mUrlId.find()) episodeId = mUrlId.group(1);
            }

            if (episodeId == null || episodeId.isEmpty()) {
                Log.d(TAG, "Strategy AJAX: no episode ID found");
                return;
            }

            Log.d(TAG, "Strategy AJAX: found episode ID = " + episodeId);

            String ajaxUrl = BASE_URL + "ajax/servers/" + episodeId + "/";
            String ajaxResponse = HumanRequestExecutor.executeJsoup(ajaxUrl, () ->
                    configureConnection(ajaxUrl)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Referer", episodeUrl)
                        .header("Accept", "application/json, text/javascript, */*; q=0.01")
                        .timeout(10000)
                        .ignoreContentType(true))
                    .body();

            if (ajaxResponse == null || ajaxResponse.isEmpty()) return;

            Log.d(TAG, "AJAX response length: " + ajaxResponse.length());

            // Extraer URLs de la respuesta AJAX
            // La respuesta puede ser JSON con iframes HTML embebidos
            extractVideoArrayServers(ajaxResponse, new HashMap<>(), servers);
            if (servers.isEmpty()) extractKnownServerUrls(ajaxResponse, servers);

            // También parsear como HTML
            Document ajaxDoc = Jsoup.parse(ajaxResponse);
            extractIframeServers(ajaxDoc, servers);

        } catch (Exception e) {
            Log.w(TAG, "Strategy AJAX failed: " + e.getMessage());
        }
    }

    /**
     * Estrategia H: Intentar fetch directo de endpoints conocidos de jkanime.
     */
    private static void tryAjaxDirectFetch(String episodeUrl, List<Server> servers) {
        try {
            Pattern pSlugEp = Pattern.compile("jkanime\\.net/([^/]+)/(\\d+)");
            Matcher m = pSlugEp.matcher(episodeUrl);
            if (!m.find()) return;

            String slug = m.group(1);
            String epNum = m.group(2);

            String[] ajaxEndpoints = {
                    BASE_URL + "ajax/anime/get_videos/" + slug + "/" + epNum + "/",
                    BASE_URL + "api/episode/" + slug + "/" + epNum + "/",
                    BASE_URL + slug + "/" + epNum + "/?format=json"
            };

            for (String endpoint : ajaxEndpoints) {
                try {
                    String response = HumanRequestExecutor.executeJsoup(endpoint, () ->
                            configureConnection(endpoint)
                                .header("X-Requested-With", "XMLHttpRequest")
                                .header("Referer", episodeUrl)
                                .timeout(8000)
                                .ignoreContentType(true)
                                .ignoreHttpErrors(true))
                            .body();

                    if (response == null || response.isEmpty() || response.startsWith("<")) continue;

                    extractVideoArrayServers(response, new HashMap<>(), servers);
                    if (servers.isEmpty()) extractKnownServerUrls(response, servers);
                    if (!servers.isEmpty()) break;
                } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            Log.w(TAG, "Strategy AJAX DIRECT failed: " + e.getMessage());
        }
    }

    // ================== EXTRACTOR DE VIDEO DIRECTO ==================

    public static String extractDirectVideoUrl(String embedUrl) {
        try {
            if (embedUrl != null) {
                String lower = embedUrl.toLowerCase();
                if ((lower.contains("filemoon") || lower.contains("moonplayer")) &&
                        (lower.contains("/d/") || lower.contains("/e/"))) {
                    try {
                        String directFromFileMoon = FileMoonVideoExtractor.extractVideoUrl(embedUrl);
                        if (directFromFileMoon != null && !directFromFileMoon.isEmpty()) {
                            String normalized = toPlayableVideoUrl(directFromFileMoon);
                            if (normalized != null) {
                                Log.d(TAG, "✓ Direct URL from FileMoonVideoExtractor: " + normalized);
                                return normalized;
                            }
                        }
                    } catch (Exception fmEx) {
                        Log.w(TAG, "FileMoon dedicated extraction failed: " + fmEx.getMessage());
                    }
                }

                if (lower.contains("mp4upload")) {
                    try {
                        String ref = (lower.contains("animeav1") || (embedUrl != null && embedUrl.contains("animeav1")))
                                ? "https://animeav1.com/"
                                : "https://jkanime.net/";
                        String directUrl = Mp4UploadVideoExtractor.extractVideoUrl(embedUrl, ref);
                        if (directUrl != null && !directUrl.isEmpty()) {
                            String normalized = toPlayableVideoUrl(directUrl);
                            if (normalized != null) {
                                Log.d(TAG, "✓ Direct URL from Mp4UploadVideoExtractor: " + normalized);
                                return normalized;
                            }
                        }
                    } catch (Exception mpEx) {
                        Log.w(TAG, "Mp4Upload dedicated extraction failed: " + mpEx.getMessage());
                    }
                }
                // Si la URL ya es un manifiesto HLS directo, retornarla sin scraping
                if (lower.contains("m3u8") || lower.contains("zilla-networks") || lower.contains("player.zilla")) {
                    String normalized = toPlayableVideoUrl(embedUrl);
                    if (normalized != null) {
                        Log.d(TAG, "✓ Direct HLS URL: " + normalized);
                        return normalized;
                    }
                }
            }

            Log.d(TAG, "Extrayendo video directo de: " + embedUrl);

            Document doc = HumanRequestExecutor.executeJsoup(embedUrl, () ->
                    configureConnection(embedUrl)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                        .header("Origin", (embedUrl != null && (embedUrl.contains("animeav1") || embedUrl.contains("uns.bio") || embedUrl.contains("zilla"))) ? "https://animeav1.com" : "https://jkanime.net")
                        .timeout(15000)
                        .ignoreContentType(true))
                    .parse();

            String html = doc.html();

            // PATRÓN 1: .m3u8
            Pattern m3u8Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.m3u8[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE);
            Matcher matcher = m3u8Pattern.matcher(html);
            if (matcher.find()) {
                String playable = toPlayableVideoUrl(matcher.group(1));
                if (playable != null) return playable;
            }

            // PATRÓN 2: .mp4
            Pattern mp4Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.mp4[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE);
            matcher = mp4Pattern.matcher(html);
            if (matcher.find()) {
                String playable = toPlayableVideoUrl(matcher.group(1));
                if (playable != null) return playable;
            }

            // PATRÓN 3: objetos JS
            Pattern jsPattern = Pattern.compile(
                    "(?:file|src|source|video_url)\\s*[=:]\\s*['\"]([^'\"]+\\.(?:m3u8|mp4|webm)[^'\"]*)['\"]",
                    Pattern.CASE_INSENSITIVE);
            matcher = jsPattern.matcher(html);
            if (matcher.find()) {
                String playable = toPlayableVideoUrl(matcher.group(1));
                if (playable != null) return playable;
            }

            // PATRÓN 4: FileMoon específico
            if (embedUrl != null && (embedUrl.contains("filemoon") || embedUrl.contains("moonplayer"))) {
                Elements iframes = doc.select("iframe[src]");
                for (Element iframe : iframes) {
                    String src = iframe.attr("src");
                    if (src.contains("filemoon") || src.contains("moonplayer") || src.contains("embed")) {
                        String result = extractDirectVideoUrl(src);
                        if (result != null) return result;
                    }
                }

                Pattern fmPattern1 = Pattern.compile(
                        "sources:\\s*\\[\\{\\s*file:\\s*['\"]([^'\"]+)['\"]",
                        Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
                matcher = fmPattern1.matcher(html);
                if (matcher.find()) {
                    String playable = toPlayableVideoUrl(matcher.group(1));
                    if (playable != null) return playable;
                }

                Pattern fmPattern2 = Pattern.compile(
                        "\"src\"\\s*:\\s*['\"]([^'\"]+(?:\\.m3u8|\\.mp4)[^'\"]*)['\"]",
                        Pattern.CASE_INSENSITIVE);
                matcher = fmPattern2.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    String playable = toPlayableVideoUrl(url);
                    if (playable != null) return playable;
                }

                Pattern fmPattern3 = Pattern.compile(
                        "file\\s*:\\s*['\"]([^'\"]+(?:\\.m3u8|\\.mp4)[^'\"]*)['\"]",
                        Pattern.CASE_INSENSITIVE);
                matcher = fmPattern3.matcher(html);
                if (matcher.find()) {
                    String playable = toPlayableVideoUrl(matcher.group(1));
                    if (playable != null) return playable;
                }
            }

            // PATRÓN 5: StreamWish/StreamTape
            if (embedUrl != null && (embedUrl.contains("streamwish") || embedUrl.contains("streamtape") ||
                    embedUrl.contains("strtape") || embedUrl.contains("sfastwish"))) {
                Pattern swPattern = Pattern.compile(
                        "video_url\\s*=\\s*['\"]([^'\"]+)['\"]", Pattern.CASE_INSENSITIVE);
                matcher = swPattern.matcher(html);
                if (matcher.find()) {
                    String playable = toPlayableVideoUrl(matcher.group(1));
                    if (playable != null) return playable;
                }
            }

            // PATRÓN 6: VOE
            if (embedUrl != null && embedUrl.contains("voe")) {
                Pattern voePattern = Pattern.compile(
                        "sources?:\\s*\\[\\{src:\\s*['\"]([^'\"]+)['\"]", Pattern.CASE_INSENSITIVE);
                matcher = voePattern.matcher(html);
                if (matcher.find()) {
                    String playable = toPlayableVideoUrl(matcher.group(1));
                    if (playable != null) return playable;
                }
            }

            // PATRÓN 7: atributos data-*
            Elements dataEls = doc.select("[data-src], [data-url], [data-video], [data-file]");
            for (Element el : dataEls) {
                String src = el.attr("data-src");
                if (src.isEmpty()) src = el.attr("data-url");
                if (src.isEmpty()) src = el.attr("data-video");
                if (src.isEmpty()) src = el.attr("data-file");
                if (!src.isEmpty()) {
                    String playable = toPlayableVideoUrl(src);
                    if (playable != null) return playable;
                }
            }

            // PATRÓN 8: meta tags
            Elements metas = doc.select("meta[property='og:video'], meta[name='twitter:player']");
            for (Element meta : metas) {
                String content = meta.attr("content");
                if (!content.isEmpty()) {
                    String playable = toPlayableVideoUrl(content);
                    if (playable != null) return playable;
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error extrayendo URL directa de " + embedUrl, e);
        }
        return null;
    }

    private static String toPlayableVideoUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return null;
        String normalized = normalizeUrl(cleanUrl(rawUrl));
        String lower = normalized.toLowerCase();

        // Convert Pixeldrain share/embed URL to direct API endpoint.
        if (lower.contains("pixeldrain.com/u/")) {
            String fileId = extractPixeldrainFileId(normalized);
            if (fileId != null && !fileId.isEmpty()) {
                return "https://pixeldrain.com/api/file/" + fileId;
            }
        }

        // Pixeldrain direct endpoint (no file extension but serves media bytes)
        if (lower.contains("pixeldrain.com/api/file/")) {
            return normalized;
        }

        String base = lower;
        int q = base.indexOf('?');
        if (q >= 0) base = base.substring(0, q);
        int h = base.indexOf('#');
        if (h >= 0) base = base.substring(0, h);

        if (base.endsWith(".css") || base.endsWith(".js") || base.endsWith(".json") ||
                base.endsWith(".png") || base.endsWith(".jpg") || base.endsWith(".jpeg") ||
                base.endsWith(".gif") || base.endsWith(".svg") || base.endsWith(".ico") ||
                base.endsWith(".woff") || base.endsWith(".woff2") || base.endsWith(".ttf") ||
                base.endsWith(".otf") || base.endsWith(".vtt") || base.endsWith(".srt")) {
            return null;
        }

        if (base.matches(".*\\.(m3u8|mp4|webm|mkv|mpd)$") ||
                lower.contains("master.m3u8") || lower.contains("index.m3u8") || lower.contains("/hls/") || lower.contains("/m3u8/")) {
            return normalized;
        }

        return null;
    }

    private static String extractPixeldrainFileId(String url) {
        if (url == null || url.trim().isEmpty()) return null;
        Matcher matcher = Pattern.compile("pixeldrain\\.com/u/([A-Za-z0-9]+)", Pattern.CASE_INSENSITIVE).matcher(url);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    // ================== LATINOYT ==================

    private static EpisodeData getLatinoYTEpisodeData(String episodeUrl) throws Exception {
        EpisodeData data = new EpisodeData();

        Document doc = HumanRequestExecutor.getDocument(episodeUrl, USER_AGENT, TIMEOUT_MS, BASE_URL);

        Element titleEl = doc.selectFirst("h1.mb-2, h1, h2");
        if (titleEl != null) data.titulo = titleEl.text().trim();

        Element sinopsisEl = doc.selectFirst("div.video_i p, div.video-info p, div.description");
        if (sinopsisEl != null) data.sinopsis = sinopsisEl.text().trim();

        data.availableLanguages.add(new AudioLanguage(
                "es", "Espa\u00F1ol", "Espa\u00F1ol Latino (Doblado)",
                com.example.anime.R.drawable.ic_flag_mx,
                AudioLanguage.Type.LATINO
        ));

        List<Server> servers = new ArrayList<>();

        try {
            java.util.List<com.example.anime.models.VideoServer> videoServers =
                    LatinoYTVideoExtractor.extractAvailableServers(episodeUrl);

            for (com.example.anime.models.VideoServer vs : videoServers) {
                if (vs != null && vs.getUrl() != null && !vs.getUrl().isEmpty()) {
                    servers.add(new Server(vs.getName() + " (Latino)", vs.getUrl()));
                    Log.d(TAG, "LatinoYT server: " + vs.getName() + " -> " + vs.getUrl());
                }
            }

            if (servers.isEmpty()) {
                java.util.List<String> urls = LatinoYTVideoExtractor.extractAllVideoUrls(episodeUrl);
                int index = 1;
                for (String url : urls) {
                    if (url == null || url.isEmpty()) continue;
                    boolean duplicated = false;
                    for (Server existing : servers) {
                        if (existing.getEmbedUrl() != null && existing.getEmbedUrl().equalsIgnoreCase(url)) {
                            duplicated = true; break;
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
            try {
                String directUrl = LatinoYTVideoExtractor.extractVideoUrl(episodeUrl);
                if (directUrl != null && !directUrl.isEmpty()) {
                    servers.add(new Server("Servidor Latino", directUrl));
                }
            } catch (Exception ignored) {}
        }

        data.servers = servers;
        if (!servers.isEmpty()) {
            cacheLock.writeLock().lock();
            try {
                episodeCache.put(episodeUrl, data);
                episodeCacheTime.put(episodeUrl, System.currentTimeMillis());
            } finally {
                cacheLock.writeLock().unlock();
            }
        }
        return data;
    }

    // ================== ANIME DETAIL ==================

    public static AnimeDetail getAnimeDetail(String detailUrl) throws IOException {
        String normalizedDetailUrl = ensureTrailingSlash(detailUrl);

        // Check in-memory cache (read lock)
        cacheLock.readLock().lock();
        try {
            Long cachedTime = detailCacheTime.get(normalizedDetailUrl);
            if (cachedTime != null && (System.currentTimeMillis() - cachedTime) < DETAIL_CACHE_TTL_MS) {
                AnimeDetail cached = detailCache.get(normalizedDetailUrl);
                if (cached != null) {
                    String cachedTitle = cached.getTitle() != null ? cached.getTitle().trim() : "";
                    if (!cachedTitle.isEmpty()) {
                        Log.d(TAG, "AnimeDetail cache hit: " + normalizedDetailUrl);
                        return cached;
                    }

                    // Evitar mantener cache inválida donde faltó el título.
                    Log.d(TAG, "AnimeDetail cache stale (empty title), refreshing: " + normalizedDetailUrl);
                    detailCache.remove(normalizedDetailUrl);
                    detailCacheTime.remove(normalizedDetailUrl);
                }
            }
        } finally {
            cacheLock.readLock().unlock();
        }
        
        org.jsoup.Connection.Response detailResponse = configureConnection(normalizedDetailUrl).execute();
        Document doc = detailResponse.parse();
        Map<String, String> detailCookies = new HashMap<>(detailResponse.cookies());
        AnimeDetail detail = new AnimeDetail();

        // ── Título ────────────────────────────────────────────────
        detail.setTitle(extractAnimeTitle(doc, normalizedDetailUrl));

        // ── Poster ────────────────────────────────────────────────
        String poster = extractPosterUrl(doc);
        if (!poster.isEmpty()) {
            detail.setPoster(poster);
        } else {
            Log.w(TAG, "No poster found for detail: " + normalizedDetailUrl);
        }

        // ── Sinopsis ──────────────────────────────────────────────
        Element descEl = doc.selectFirst("div.anime_info p.scroll, div.anime_info p, .anime__details__text p, .anime__details__desc p");
        if (descEl != null) {
            detail.setDescription(descEl.text().trim());
        }
        if (detail.getDescription() == null || detail.getDescription().isEmpty()) {
            Element metaDesc = doc.selectFirst("meta[property=og:description], meta[name=description]");
            if (metaDesc != null) detail.setDescription(metaDesc.attr("content").trim());
        }

        // ── Estado (En emisión / Finalizado) ────────────────────────
        try {
            Element mainInfo = doc.selectFirst(".anime__details__content, .anime_info, .anime__details__widget, .anime__details__text");
            Element statusEl = null;
            if (mainInfo != null) {
                statusEl = mainInfo.selectFirst("li:has(span:matchesOwn((?i)Estado)) div, li:has(span:matchesOwn((?i)Estado)), div.enemision, div.finalizado");
            }
            if (statusEl == null) {
                statusEl = doc.selectFirst("li:has(span:matchesOwn((?i)Estado)) div, li:has(span:matchesOwn((?i)Estado)), div.enemision, div.finalizado");
            }
            if (statusEl != null) {
                String rawStatus = statusEl.text().toLowerCase();
                if (rawStatus.contains("emision") || rawStatus.contains("emisión")) {
                    detail.setStatusText("En emisión");
                } else if (rawStatus.contains("finalizado") || rawStatus.contains("concluido") || rawStatus.contains("terminado")) {
                    detail.setStatusText("Finalizado");
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extrayendo estado de anime: " + e.getMessage());
        }

        // ── Anime ID para AJAX ────────────────────────────────────
        List<String> animeIdCandidates = extractAnimeIdCandidates(doc, normalizedDetailUrl);
        Log.d(TAG, "Anime ID candidates: " + animeIdCandidates + " for " + normalizedDetailUrl);
        
        // ── Cargar episodios vía AJAX ─────────────────────────────
        List<Season> seasons = new ArrayList<>();
        List<Episode> episodes = new ArrayList<>();

        for (String animeId : animeIdCandidates) {
            if (animeId == null || animeId.isEmpty()) continue;
            fetchEpisodesViaAjax(animeId, normalizedDetailUrl, doc, episodes, detailCookies);
            if (!episodes.isEmpty()) {
                Log.d(TAG, "Episodes loaded using anime ID: " + animeId);
                break;
            }
        }

        if (episodes.isEmpty()) {
            extractEpisodesFromHtml(doc, normalizedDetailUrl, episodes);
        }

        if (episodes.isEmpty()) {
            buildEpisodesFromStaticCount(doc, normalizedDetailUrl, episodes);
        }

        if (!episodes.isEmpty()) {
            sortEpisodesByNumber(episodes);
        }

        applyEpisodeThumbnailFallback(episodes, detail.getPoster());

        if (!episodes.isEmpty()) {
            Season defaultSeason = new Season("Episodios");
            defaultSeason.setEpisodes(episodes);
            seasons.add(defaultSeason);
        } else {
            Log.w(TAG, "No episodes found for: " + normalizedDetailUrl);
        }
        
        detail.setSeasons(seasons);

        cacheLock.writeLock().lock();
        try {
            if (!seasons.isEmpty()) {
                detailCache.put(normalizedDetailUrl, detail);
                detailCacheTime.put(normalizedDetailUrl, System.currentTimeMillis());
            } else {
                Log.w(TAG, "Skipping detail cache due empty parse result: " + normalizedDetailUrl);
            }
        } finally {
            cacheLock.writeLock().unlock();
        }
        return detail;
    }

    private static String ensureTrailingSlash(String url) {
        if (url == null || url.isEmpty()) return "";
        int queryIdx = url.indexOf('?');
        if (queryIdx >= 0) url = url.substring(0, queryIdx);
        int hashIdx = url.indexOf('#');
        if (hashIdx >= 0) url = url.substring(0, hashIdx);
        return url.endsWith("/") ? url : (url + "/");
    }

    private static String extractAnimeTitle(Document doc, String detailUrl) {
        String[] selectors = {
                "div.anime_info > h3",
                "div.anime_info h3",
                ".anime__details__text h3",
                ".anime__details__title h3",
                "h1"
        };

        for (String selector : selectors) {
            Element el = doc.selectFirst(selector);
            if (el == null) continue;

            String title = sanitizeAnimeTitle(el.text());
            if (!title.isEmpty() && !isNoiseHeading(title)) return title;
        }

        Element ogTitle = doc.selectFirst("meta[property=og:title], meta[name=og:title], meta[name=title]");
        if (ogTitle != null) {
            String title = sanitizeAnimeTitle(ogTitle.attr("content"));
            if (!title.isEmpty()) return title;
        }

        Element titleTag = doc.selectFirst("title");
        if (titleTag != null) {
            String title = sanitizeAnimeTitle(titleTag.text());
            if (!title.isEmpty()) return title;
        }

        String slug = detailUrl
                .replace("https://jkanime.net/", "")
                .replace("http://jkanime.net/", "")
                .replace("https://www.jkanime.net/", "")
                .replace("http://www.jkanime.net/", "")
                .replaceAll("/$", "");

        if (slug.contains("/")) {
            slug = slug.substring(0, slug.indexOf('/'));
        }

        if (slug.isEmpty()) return "";

        String[] parts = slug.split("-");
        StringBuilder titleBuilder = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isEmpty()) continue;
            if (titleBuilder.length() > 0) titleBuilder.append(' ');
            titleBuilder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) titleBuilder.append(part.substring(1));
        }
        return titleBuilder.toString().trim();
    }

    private static String sanitizeAnimeTitle(String rawTitle) {
        if (rawTitle == null) return "";

        String title = rawTitle
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replaceAll("\\s+", " ")
                .trim();

        if (title.isEmpty()) return "";

        title = title.replaceAll("(?i)\\s*-\\s*anime\\s+.*$", "");
        title = title.replaceAll("(?i)\\s*online\\s*jkanime\\s*$", "");
        title = title.replaceAll("(?i)\\s*-\\s*jkanime\\s*$", "");
        title = title.replaceAll("(?i)\\s*\\|\\s*jkanime\\s*$", "");

        return title.trim();
    }

    private static String extractPosterUrl(Document doc) {
        if (doc == null) return "";

        String[] metaSelectors = {
                "meta[property=og:image]",
                "meta[name=og:image]",
                "meta[name=twitter:image]",
                "meta[name=twitter:image:src]"
        };
        for (String selector : metaSelectors) {
            Element meta = doc.selectFirst(selector);
            if (meta == null) continue;
            String fromMeta = normalizeImageUrl(meta.absUrl("content"), meta.attr("content"));
            if (!fromMeta.isEmpty()) return fromMeta;
        }

        String[] imageSelectors = {
                "img[data-animepic]",
                "div.anime_pic img",
                "div.movpic img",
                ".anime__details__pic img",
                ".anime__item__pic img",
                ".d-thumb img",
                ".poster img",
                "figure img",
                "img[src*='assets/images/animes/image']"
        };
        for (String selector : imageSelectors) {
            Element img = doc.selectFirst(selector);
            if (img == null) continue;

            String[] attrs = {"data-animepic", "data-src", "data-lazy-src", "src"};
            for (String attr : attrs) {
                String candidate = normalizeImageUrl(img.absUrl(attr), img.attr(attr));
                if (!candidate.isEmpty()) return candidate;
            }
        }

        String[] bgSelectors = {
                ".anime__details__pic[data-setbg]",
                ".anime_pic[data-setbg]",
                ".movpic[data-setbg]",
                "[data-setbg]",
                ".anime__details__pic[style*=background-image]",
                ".anime_pic[style*=background-image]",
                ".movpic[style*=background-image]"
        };
        for (String selector : bgSelectors) {
            Element box = doc.selectFirst(selector);
            if (box == null) continue;

            String fromDataSetBg = normalizeImageUrl(box.absUrl("data-setbg"), box.attr("data-setbg"));
            if (!fromDataSetBg.isEmpty()) return fromDataSetBg;

            String style = box.attr("style");
            if (style != null && !style.isEmpty()) {
                Matcher matcher = Pattern.compile("url\\((['\"]?)([^'\")]+)\\1\\)", Pattern.CASE_INSENSITIVE)
                        .matcher(style);
                if (matcher.find()) {
                    String fromStyle = normalizeImageUrl(matcher.group(2), matcher.group(2));
                    if (!fromStyle.isEmpty()) return fromStyle;
                }
            }
        }

        String html = doc.html();
        Matcher matcher = Pattern.compile(
                "https?://[^\\s\"']+\\.(?:jpg|jpeg|png|webp)(?:\\?[^\"'\\s]*)?",
                Pattern.CASE_INSENSITIVE
        ).matcher(html);
        while (matcher.find()) {
            String candidate = normalizeImageUrl(matcher.group(), matcher.group());
            if (candidate.isEmpty()) continue;

            String lower = candidate.toLowerCase();
            if (lower.contains("assets/images/animes/image") || lower.contains("/uploads/")) {
                return candidate;
            }
        }

        return "";
    }

    private static String normalizeImageUrl(String preferred, String fallback) {
        String candidate = preferred != null ? preferred.trim() : "";
        if (candidate.isEmpty()) candidate = fallback != null ? fallback.trim() : "";
        if (candidate.isEmpty()) return "";

        if (candidate.startsWith("//")) candidate = "https:" + candidate;
        if (candidate.startsWith("/")) candidate = BASE_URL.substring(0, BASE_URL.length() - 1) + candidate;
        if (!candidate.startsWith("http://") && !candidate.startsWith("https://")
                && !candidate.contains("://")
                && !candidate.startsWith("data:")
                && !candidate.startsWith("blob:")) {
            candidate = BASE_URL + candidate.replaceFirst("^\\./", "");
        }

        String lower = candidate.toLowerCase();
        if (lower.contains("placeholder")
                || lower.contains("blank.gif")
                || lower.contains("spinner")
                || lower.contains("no-image")
                || lower.endsWith("logo.svg")) {
            return "";
        }

        if (!candidate.startsWith("http://") && !candidate.startsWith("https://")) {
            return "";
        }
        return candidate;
    }

    private static boolean isNoiseHeading(String title) {
        if (title == null || title.isEmpty()) return true;
        String t = title.toLowerCase();
        return t.contains("buscado recientemente")
                || t.contains("te recomendamos")
                || t.contains("comenta el anime")
                || t.equals("inicio")
                || t.equals("episodios");
    }

    private static List<String> extractAnimeIdCandidates(Document doc, String detailUrl) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();

        // Prioridad alta: contenedores explícitos del botón guardar
        Elements animeNodes = doc.select("#guardar-anime[data-anime], .guardar_anime[data-anime], [data-anime]");
        for (Element node : animeNodes) {
            addAnimeIdCandidate(candidates, node.attr("data-anime"));
        }

        String html = doc.html();
        Pattern[] patterns = new Pattern[] {
                Pattern.compile("/ajax/episodes/(\\d+)/", Pattern.CASE_INSENSITIVE),
                Pattern.compile("/ajax/search_episode/(\\d+)/", Pattern.CASE_INSENSITIVE),
                Pattern.compile("data-anime\\s*=\\s*['\"](\\d{2,})['\"]", Pattern.CASE_INSENSITIVE),
                Pattern.compile("(?:anime_id|animeid|id_anime)\\s*[:=]\\s*['\"]?(\\d{2,})", Pattern.CASE_INSENSITIVE)
        };

        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(html);
            while (matcher.find()) {
                addAnimeIdCandidate(candidates, matcher.group(1));
            }
        }

        // Fallback final si la URL termina en número
        Pattern p = Pattern.compile("/(\\d+)/?$");
        Matcher m = p.matcher(detailUrl);
        if (m.find()) addAnimeIdCandidate(candidates, m.group(1));

        return new ArrayList<>(candidates);
    }

    private static void addAnimeIdCandidate(Set<String> candidates, String rawValue) {
        if (rawValue == null) return;
        String clean = rawValue.trim().replaceAll("[^0-9]", "");
        if (clean.length() < 2 || clean.length() > 8) return;
        candidates.add(clean);
    }

    private static void fetchEpisodesViaAjax(String animeId,
                                             String detailUrl,
                                             Document doc,
                                             List<Episode> episodes,
                                             Map<String, String> baseCookies) {
        try {
            Log.d(TAG, "Fetching episodes via AJAX for anime ID: " + animeId);

            Map<String, String> cookies = new HashMap<>();
            if (baseCookies != null && !baseCookies.isEmpty()) {
                cookies.putAll(baseCookies);
            }
            try {
                if (cookies.isEmpty()) {
                    cookies.putAll(configureConnection(detailUrl).execute().cookies());
                }
            } catch (Exception ignored) {}

            Element csrfMeta = doc.selectFirst("meta[name=csrf-token]");
            final String csrfToken = csrfMeta != null ? csrfMeta.attr("content").trim() : "";

            Set<String> seenNumbers = new HashSet<>();
            for (Episode ep : episodes) {
                if (ep.getEpisodeNumber() != null) seenNumbers.add(ep.getEpisodeNumber());
            }

            int expectedTotal = -1;
            for (int page = 1; page <= 80; page++) {
                String ajaxUrl = BASE_URL + "ajax/episodes/" + animeId + "/" + page;

                final boolean preferPost = !csrfToken.isEmpty();
                org.jsoup.Connection.Response response = HumanRequestExecutor.executeJsoup(ajaxUrl, () -> {
                    org.jsoup.Connection baseRequest = configureConnection(ajaxUrl)
                            .header("Accept", "application/json, text/javascript, */*; q=0.01")
                            .header("X-Requested-With", "XMLHttpRequest")
                            .header("Referer", detailUrl)
                            .header("Origin", "https://jkanime.net")
                            .timeout(TIMEOUT_MS)
                            .ignoreHttpErrors(true)
                            .ignoreContentType(true)
                            .followRedirects(true)
                            .cookies(cookies)
                            .method(preferPost ? org.jsoup.Connection.Method.POST : org.jsoup.Connection.Method.GET);
                    if (!csrfToken.isEmpty()) {
                        baseRequest.header("X-CSRF-TOKEN", csrfToken);
                        if (preferPost) {
                            baseRequest.data("_token", csrfToken);
                        }
                    }
                    return baseRequest;
                });
                if (response.cookies() != null && !response.cookies().isEmpty()) {
                    cookies.putAll(response.cookies());
                }
                String responseBody = response.body() != null ? response.body() : "";

                String responseLower = responseBody.toLowerCase();
                boolean needsFallback = response.statusCode() == 419
                    || response.statusCode() == 403
                    || response.statusCode() == 405
                    || responseLower.contains("page expired")
                    || responseLower.contains("supported methods:")
                    || responseLower.contains("method is not supported");

                if (needsFallback) {
                    final org.jsoup.Connection.Method fallbackMethod = preferPost
                            ? org.jsoup.Connection.Method.GET
                            : org.jsoup.Connection.Method.POST;
                    response = HumanRequestExecutor.executeJsoup(ajaxUrl, () -> {
                        org.jsoup.Connection fallbackRequest = configureConnection(ajaxUrl)
                            .header("Accept", "application/json, text/javascript, */*; q=0.01")
                            .header("X-Requested-With", "XMLHttpRequest")
                            .header("Referer", detailUrl)
                            .header("Origin", "https://jkanime.net")
                            .timeout(TIMEOUT_MS)
                            .ignoreHttpErrors(true)
                            .ignoreContentType(true)
                            .followRedirects(true)
                            .cookies(cookies)
                            .method(fallbackMethod);
                        if (!csrfToken.isEmpty()) {
                            fallbackRequest.header("X-CSRF-TOKEN", csrfToken);
                            if (fallbackMethod == org.jsoup.Connection.Method.POST) {
                                fallbackRequest.data("_token", csrfToken);
                            }
                        }
                        return fallbackRequest;
                    });
                    if (response.cookies() != null && !response.cookies().isEmpty()) {
                        cookies.putAll(response.cookies());
                    }
                    responseBody = response.body() != null ? response.body() : "";
                }

                if (response.statusCode() >= 400) {
                    if (page == 1) {
                        Log.w(TAG, "AJAX episodes returned HTTP " + response.statusCode() + " for " + ajaxUrl);
                    }
                    break;
                }

                if (responseBody.trim().isEmpty()) break;

                JsonElement root;
                try {
                    root = JsonParser.parseString(responseBody);
                } catch (Exception parseEx) {
                    if (page == 1) {
                        Log.w(TAG, "AJAX episodes invalid JSON on page 1");
                    }
                    break;
                }

                JsonArray dataArray = null;
                JsonObject jsonObj = null;
                if (root.isJsonObject()) {
                    jsonObj = root.getAsJsonObject();
                    if (jsonObj.has("data") && jsonObj.get("data").isJsonArray()) {
                        dataArray = jsonObj.getAsJsonArray("data");
                    }
                    if (expectedTotal < 0 && jsonObj.has("total") && !jsonObj.get("total").isJsonNull()) {
                        try { expectedTotal = jsonObj.get("total").getAsInt(); } catch (Exception ignored) {}
                    }
                } else if (root.isJsonArray()) {
                    dataArray = root.getAsJsonArray();
                }

                if (dataArray == null || dataArray.size() == 0) break;

                int beforeSize = episodes.size();

                for (JsonElement elem : dataArray) {
                    if (elem == null || elem.isJsonNull() || !elem.isJsonObject()) continue;
                    JsonObject epObj = elem.getAsJsonObject();

                    String[] keys = {"number", "episode", "cap", "capitulo", "ep", "id"};
                    String number = "";
                    for (String key : keys) {
                        if (epObj.has(key) && !epObj.get(key).isJsonNull()) {
                            number = epObj.get(key).getAsString().trim();
                            break;
                        }
                    }

                    if (number.isEmpty()) continue;
                    number = number.replaceAll("[^0-9.]", "");
                    if (number.isEmpty() || seenNumbers.contains(number)) continue;
                    seenNumbers.add(number);

                    Episode ep = new Episode();
                    ep.setEpisodeNumber(number);
                    ep.setTitle("Episodio " + number);
                    ep.setDetailUrl(detailUrl + number + "/");
                    ep.setThumbnail(extractEpisodeThumbnail(epObj));

                    try {
                        ep.setEpisodeNumberInt(Integer.parseInt(number.split("\\.")[0]));
                    } catch (Exception ignored) {}

                    episodes.add(ep);
                }

                int added = episodes.size() - beforeSize;
                if (added == 0) break;

                if (expectedTotal > 0 && episodes.size() >= expectedTotal) break;
            }

            if (!episodes.isEmpty()) {
                Log.d(TAG, "Loaded " + episodes.size() + " episodes from AJAX");
            }
        } catch (Exception e) {
            Log.e(TAG, "Error fetching episodes via AJAX: " + e.getMessage());
        }
    }

    private static void extractEpisodesFromHtml(Document doc, String detailUrl, List<Episode> episodes) {
        Set<String> seenNumbers = new HashSet<>();
        for (Episode ep : episodes) {
            if (ep.getEpisodeNumber() != null) seenNumbers.add(ep.getEpisodeNumber());
        }

        Elements links = doc.select("a[href]");
        for (Element link : links) {
            String href = link.absUrl("href");
            if (href.isEmpty()) {
                href = link.attr("href");
                if (href.startsWith("//")) href = "https:" + href;
                if (href.startsWith("/")) href = BASE_URL.substring(0, BASE_URL.length() - 1) + href;
            }
            if (href.isEmpty()) continue;

            String cleanHref = href.split("[#?]", 2)[0];
            if (!cleanHref.startsWith(detailUrl)) continue;

            String relative = cleanHref.substring(detailUrl.length());
            if (relative.endsWith("/")) relative = relative.substring(0, relative.length() - 1);
            if (relative.isEmpty() || relative.contains("/")) continue;

            String number = extractEpisodeNumber(cleanHref, link.text());
            if ("0".equals(number) && relative.matches("\\d+(?:\\.\\d+)?")) {
                number = relative;
            }
            if (number == null || number.isEmpty() || "0".equals(number) || seenNumbers.contains(number)) {
                continue;
            }

            seenNumbers.add(number);
            Episode ep = new Episode();
            ep.setEpisodeNumber(number);

            String label = link.text() != null ? link.text().trim() : "";
            if (label.isEmpty()) label = "Episodio " + number;
            ep.setTitle(label);
            ep.setDetailUrl(detailUrl + number + "/");
            ep.setThumbnail(extractEpisodeThumbnail(link));

            try {
                ep.setEpisodeNumberInt(Integer.parseInt(number.split("\\.")[0]));
            } catch (Exception ignored) {}

            episodes.add(ep);
        }

        if (episodes.isEmpty()) {
            Pattern inlineEpisodePattern = Pattern.compile(Pattern.quote(detailUrl) + "(\\d+(?:\\.\\d+)?)/");
            Matcher matcher = inlineEpisodePattern.matcher(doc.html());
            while (matcher.find()) {
                String number = matcher.group(1);
                if (number == null || number.isEmpty() || seenNumbers.contains(number)) continue;
                seenNumbers.add(number);

                Episode ep = new Episode();
                ep.setEpisodeNumber(number);
                ep.setTitle("Episodio " + number);
                ep.setDetailUrl(detailUrl + number + "/");
                try {
                    ep.setEpisodeNumberInt(Integer.parseInt(number.split("\\.")[0]));
                } catch (Exception ignored) {}
                episodes.add(ep);
            }
        }

        if (!episodes.isEmpty()) {
            Log.d(TAG, "Loaded " + episodes.size() + " episodes from HTML fallback");
        }
    }

    private static String extractEpisodeThumbnail(JsonObject epObj) {
        if (epObj == null) return null;

        String[] directKeys = {
                "image", "img", "thumb", "thumbnail", "poster",
                "cover", "preview", "background", "bg", "photo"
        };
        for (String key : directKeys) {
            if (!epObj.has(key) || epObj.get(key).isJsonNull()) continue;
            String value = epObj.get(key).getAsString();
            String normalized = normalizeThumbnailCandidate(value);
            if (normalized != null) return normalized;
        }

        String[] nestedKeys = {"data", "attributes", "episode"};
        for (String key : nestedKeys) {
            if (!epObj.has(key) || !epObj.get(key).isJsonObject()) continue;
            String nested = extractEpisodeThumbnail(epObj.getAsJsonObject(key));
            if (nested != null) return nested;
        }

        return null;
    }

    private static String extractEpisodeThumbnail(Element link) {
        if (link == null) return null;

        String direct = extractImageCandidate(link);
        if (direct != null) return direct;

        Element current = link;
        for (int depth = 0; current != null && depth < 5; depth++) {
            String candidate = extractImageCandidate(current);
            if (candidate != null) return candidate;

            for (Element sibling : current.children()) {
                candidate = extractImageCandidate(sibling);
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
        if (normalized.isEmpty() || normalized.equalsIgnoreCase("null") || normalized.equalsIgnoreCase("undefined")) {
            return null;
        }

        if (normalized.contains("jkvideo_")) {
            int idx = normalized.lastIndexOf("jkvideo_");
            String filename = normalized.substring(idx);
            return "https://cdn.jkdesa.com/assets/images/animes/video/image_thumb/" + filename;
        }

        if (normalized.startsWith("//")) {
            normalized = "https:" + normalized;
        } else if (normalized.startsWith("/")) {
            normalized = "https://jkanime.net" + normalized;
        } else if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
            normalized = "https://jkanime.net/" + normalized.replaceFirst("^\\./", "");
        }

        String lower = normalized.toLowerCase();
        if (lower.contains("placeholder")
                || lower.contains("blank.gif")
                || lower.contains("spinner")
                || lower.contains("no-image")
                || lower.endsWith("logo.svg")) {
            return null;
        }
        return normalized;
    }

    private static void buildEpisodesFromStaticCount(Document doc, String detailUrl, List<Episode> episodes) {
        int totalEpisodes = -1;

        Element episodesMeta = doc.selectFirst("li > span:matchesOwn((?i)\\s*Episodios\\s*:?)");
        if (episodesMeta != null) {
            Matcher m = Pattern.compile("(\\d{1,4})").matcher(episodesMeta.parent().text());
            if (m.find()) {
                try { totalEpisodes = Integer.parseInt(m.group(1)); } catch (Exception ignored) {}
            }
        }

        if (totalEpisodes <= 0) {
            Element episodesLi = doc.selectFirst("li:matches((?i)Episodios\\s*:)");
            if (episodesLi != null) {
                Matcher m = Pattern.compile("(\\d{1,4})").matcher(episodesLi.text());
                if (m.find()) {
                    try { totalEpisodes = Integer.parseInt(m.group(1)); } catch (Exception ignored) {}
                }
            }
        }

        if (totalEpisodes <= 0) {
            Matcher m = Pattern.compile("(?i)ep\\s*\\d+\\s*-\\s*(\\d{1,4})").matcher(doc.text());
            if (m.find()) {
                try { totalEpisodes = Integer.parseInt(m.group(1)); } catch (Exception ignored) {}
            }
        }

        if (totalEpisodes <= 0 || totalEpisodes > 5000) return;

        Set<String> seenNumbers = new HashSet<>();
        for (Episode ep : episodes) {
            if (ep.getEpisodeNumber() != null) seenNumbers.add(ep.getEpisodeNumber());
        }

        for (int i = 1; i <= totalEpisodes; i++) {
            String number = String.valueOf(i);
            if (seenNumbers.contains(number)) continue;

            Episode ep = new Episode();
            ep.setEpisodeNumber(number);
            ep.setTitle("Episodio " + number);
            ep.setEpisodeNumberInt(i);
            ep.setDetailUrl(detailUrl + number + "/");
            episodes.add(ep);
        }

        if (!episodes.isEmpty()) {
            Log.d(TAG, "Built " + episodes.size() + " episodes from static-count fallback");
        }
    }

    private static void sortEpisodesByNumber(List<Episode> episodes) {
        Collections.sort(episodes, (a, b) -> {
            int aNum = a != null ? a.getEpisodeNumberInt() : Integer.MAX_VALUE;
            int bNum = b != null ? b.getEpisodeNumberInt() : Integer.MAX_VALUE;

            if (aNum < 0 && a != null && a.getEpisodeNumber() != null) {
                try {
                    aNum = Integer.parseInt(a.getEpisodeNumber().split("\\.")[0]);
                } catch (Exception ignored) {
                    aNum = Integer.MAX_VALUE;
                }
            }
            if (bNum < 0 && b != null && b.getEpisodeNumber() != null) {
                try {
                    bNum = Integer.parseInt(b.getEpisodeNumber().split("\\.")[0]);
                } catch (Exception ignored) {
                    bNum = Integer.MAX_VALUE;
                }
            }
            return Integer.compare(aNum, bNum);
        });
    }

    private static void applyEpisodeThumbnailFallback(List<Episode> episodes, String fallbackPoster) {
        if (episodes == null || episodes.isEmpty()) return;
        String safeFallback = (fallbackPoster != null && !fallbackPoster.trim().isEmpty()) ? fallbackPoster.trim() : null;

        for (Episode episode : episodes) {
            if (episode == null) continue;
            String thumb = episode.getThumbnail();
            if (thumb != null && thumb.contains("jkvideo_") && !thumb.contains("cdn.jkdesa.com")) {
                int idx = thumb.lastIndexOf("jkvideo_");
                episode.setThumbnail("https://cdn.jkdesa.com/assets/images/animes/video/image_thumb/" + thumb.substring(idx));
            } else if ((thumb == null || thumb.trim().isEmpty()) && safeFallback != null) {
                episode.setThumbnail(safeFallback);
            }
        }
    }

    public static void clearDetailCache() {
        cacheLock.writeLock().lock();
        try {
            detailCache.clear();
            detailCacheTime.clear();
            episodeCache.clear();
            episodeCacheTime.clear();
        } finally {
            cacheLock.writeLock().unlock();
        }
    }

    public static void invalidateDetailCache(String detailUrl) {
        if (detailUrl == null || detailUrl.isEmpty()) return;
        String normalized = ensureTrailingSlash(detailUrl);
        cacheLock.writeLock().lock();
        try {
            detailCache.remove(normalized);
            detailCacheTime.remove(normalized);
            Log.d(TAG, "Invalidated detail cache for: " + normalized);
        } finally {
            cacheLock.writeLock().unlock();
        }
    }

    // ================== HELPERS ==================

    /**
     * Extrae el número de episodio del href o del texto del enlace
     */
    private static String extractEpisodeNumber(String href, String text) {
        // Intentar extraer del texto primero (más confiable)
        if (!text.isEmpty() && text.matches("\\d+")) {
            return text;
        }
        
        // Intentar extraer del href: .../123/ o .../ep-123
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("/(\\d+)/?$");
        java.util.regex.Matcher m = p.matcher(href);
        if (m.find()) {
            return m.group(1);
        }
        
        // Fallback: cualquier número posterior en el href
        p = java.util.regex.Pattern.compile("\\d+");
        m = p.matcher(href);
        if (m.find()) {
            return m.group();
        }
        
        return "0";
    }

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
                    Matcher m = Pattern.compile("url\\(['\"]?([^'\"\\)]+)['\"]?\\)").matcher(style);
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
        return HumanRequestExecutor.buildConnection(url, USER_AGENT, TIMEOUT_MS, BASE_URL);
    }

    private static String identifyServer(String url) {
        if (url == null) return "Servidor";
        String lower = url.toLowerCase();

        if (lower.contains("zoplayer") || lower.contains("zo-player")) return "ZOPlayer (Latino)";
        if (lower.contains("earnvids")) return "EARNVIDS (Latino)";
        if (lower.contains("savefiles")) return "Savefiles (Latino)";
        if (lower.contains("hexupload")) return "HEXUPLOAD (Latino)";

        if (lower.contains("streamwish") || lower.contains("sfastwish") ||
                lower.contains("wishembed") || lower.contains("strwish") ||
                lower.contains("awish") || lower.contains("fvs.io") || lower.contains("fvs1.cc")) {
            return "STREAMWISH (Sub)";
        }
        if (lower.contains("streamtape") || lower.contains("strtape") || lower.contains("stape.") ||
                lower.contains("tapecontent") || lower.contains("tapewithadblock")) {
            return "STREAMTAPE (Sub)";
        }
        if (lower.contains("filemoon") || lower.contains("moonplayer") || lower.contains("f75s.com")) {
            return "FILEMOON (Sub)";
        }
        if (lower.contains("jkdesu") || lower.contains("desudesu")) return "Desu (Sub)";
        if (lower.contains("jkmagi") || lower.contains("magiplayer")) return "Magi (Sub)";
        if (lower.contains("jkplayer") || lower.contains("jkfembed")) return "JKAnime Player (Sub)";
        if (lower.contains("jklatino") || lower.contains("jklat")) return "JKLatino (Latino)";
        if (lower.contains("jkdesa")) return "JKDesa (Sub)";
        if (lower.contains("fembed") || lower.contains("femax") || lower.contains("feurl")) return "Fembed (Sub)";

        if (lower.contains("voe.sx") || lower.contains("voe.to") || lower.contains("voe.la") ||
                lower.contains("voe.pm") || lower.contains("voe.de")) return "VOE (Sub)";
        if (lower.contains("vidhide") || lower.contains("vidhidepro")) return "Vidhide (Sub)";
        if (lower.contains("mixdrop") || lower.contains("mixdroop")) return "Mixdrop (Sub)";
        if (lower.contains("mp4upload")) return "Mp4upload (Sub)";
        if (lower.contains("doodstream") || lower.contains("dood.") || lower.contains("doods.") ||
                lower.contains("ds2play")) return "Doodstream (Sub)";
        if (lower.contains("mega.nz") || lower.contains("mega.co") || lower.contains("mega.io")) return "Mega (Sub)";
        if (lower.contains("ok.ru") || lower.contains("odnoklassniki")) return "OK.ru (Sub)";

        return "Servidor";
    }

    private static boolean isDuplicateServer(List<Server> servers, String url) {
        if (url == null) return false;
        String urlBase = url.split("\\?")[0].toLowerCase();
        for (Server s : servers) {
            if (s.getEmbedUrl() == null) continue;
            if (s.getEmbedUrl().equalsIgnoreCase(url)) return true;
            if (s.getEmbedUrl().split("\\?")[0].equalsIgnoreCase(urlBase)) return true;
        }
        return false;
    }

    private static boolean isVideoServer(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return lower.contains("streamwish") || lower.contains("sfastwish") ||
                lower.contains("wishembed") || lower.contains("strwish") ||
                lower.contains("awish") || lower.contains("fvs.io") || lower.contains("fvs1.cc") ||
                lower.contains("voe.sx") || lower.contains("voe.to") || lower.contains("voe.la") ||
                lower.contains("voe.pm") || lower.contains("voe.de") ||
                lower.contains("filemoon") || lower.contains("moonplayer") || lower.contains("f75s.com") ||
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

    // ================== ANIMES POPULARES PARA CARRUSEL ==================
    // Agregar este método en JKAnimeScraper.java, junto a los demás métodos públicos

    /**
     * Trae animes populares/destacados para el carrusel del home.
     * Scrappea la sección de directorio ordenada por popularidad,
     * o el top de la página principal si el directorio no está disponible.
     * Cada AnimeItem tiene: título, póster real del anime, sinopsis, detailUrl con anime=true.
     */
    public static List<AnimeItem> fetchPopularAnimes() throws IOException {
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        // Estrategia 1: directorio ordenado por popularidad
        try {
            String url = BASE_URL + "directorio/?orden=popularidad";
            Document doc = configureConnection(url).get();

            Elements animeEls = doc.select("div.anime__item");
            if (animeEls.isEmpty()) animeEls = doc.select(".col-lg-2 .anime__item, .col-md-3 .anime__item");

            for (Element el : animeEls) {
                AnimeItem item = parsePopularAnimeItem(el);
                if (item != null && !seenUrls.contains(item.getDetailUrl())) {
                    seenUrls.add(item.getDetailUrl());
                    items.add(item);
                }
                if (items.size() >= 12) break;
            }
            Log.d(TAG, "fetchPopularAnimes (directorio): " + items.size());
        } catch (Exception e) {
            Log.w(TAG, "Estrategia directorio falló: " + e.getMessage());
        }

        // Estrategia 2: home principal — sección de animes más vistos / populares
        if (items.size() < 6) {
            try {
                Document doc = configureConnection(BASE_URL).get();

                // jkanime tiene sección "anime__sidebar" con los más vistos
                Elements sideItems = doc.select("div.anime__sidebar div.anime__sidebar__view__item");
                if (sideItems.isEmpty()) sideItems = doc.select(".widget-anime li, .sidebar-anime a[href]");

                for (Element el : sideItems) {
                    AnimeItem item = parsePopularAnimeItem(el);
                    if (item != null && !seenUrls.contains(item.getDetailUrl())) {
                        seenUrls.add(item.getDetailUrl());
                        items.add(item);
                    }
                    if (items.size() >= 12) break;
                }

                // Estrategia 3: sección trending si existe
                if (items.size() < 6) {
                    Elements trending = doc.select(".trending__anime .anime__item, .popular .anime__item");
                    for (Element el : trending) {
                        AnimeItem item = parsePopularAnimeItem(el);
                        if (item != null && !seenUrls.contains(item.getDetailUrl())) {
                            seenUrls.add(item.getDetailUrl());
                            items.add(item);
                        }
                        if (items.size() >= 12) break;
                    }
                }

                Log.d(TAG, "fetchPopularAnimes (home sidebar/trending): " + items.size());
            } catch (Exception e) {
                Log.w(TAG, "Estrategia home falló: " + e.getMessage());
            }
        }

        // Estrategia 4 (último recurso): buscar animes populares conocidos por nombre
        if (items.isEmpty()) {
            String[] popularTitles = {"one piece", "naruto", "dragon ball", "bleach", "attack on titan"};
            for (String q : popularTitles) {
                try {
                    List<AnimeItem> results = searchAnime(q);
                    for (AnimeItem r : results) {
                        if (!seenUrls.contains(r.getDetailUrl())) {
                            seenUrls.add(r.getDetailUrl());
                            items.add(r);
                        }
                        if (items.size() >= 12) break;
                    }
                    if (items.size() >= 12) break;
                } catch (Exception ignored) {}
            }
        }

        Log.d(TAG, "fetchPopularAnimes total: " + items.size());
        return items;
    }

    /**
     * Parsea un elemento de anime (del directorio o sidebar) para el carrusel.
     * Extrae póster real (no thumbnail de episodio), título, sinopsis y URL de detalle.
     */
    private static AnimeItem parsePopularAnimeItem(Element el) {
        try {
            // URL de detalle
            Element linkEl = el.selectFirst("a[href]");
            if (linkEl == null) return null;
            String detailUrl = linkEl.absUrl("href");
            if (detailUrl.isEmpty()) return null;

            // Validar que sea URL de anime (no episodio, no género)
            if (!isAnimeDetailUrl(detailUrl)) return null;
            // Descartar URLs que sean de episodio (contienen número final como /5/)
            // Los animes del directorio tienen forma: jkanime.net/nombre-anime/
            String path = detailUrl.replace("https://jkanime.net/", "");
            String[] segments = path.split("/");
            // Si el último segmento no vacío es solo dígitos, es un episodio → descartar
            String lastSeg = "";
            for (int i = segments.length - 1; i >= 0; i--) {
                if (!segments[i].isEmpty()) { lastSeg = segments[i]; break; }
            }
            if (lastSeg.matches("\\d+")) return null;

            // Título
            String titulo = "";
            Element titleEl = el.selectFirst("h5, h5 a, h4, h3, .anime__item__text h5, .title");
            if (titleEl != null) titulo = titleEl.text().trim();
            if (titulo.isEmpty()) titulo = linkEl.attr("title").trim();
            if (titulo.isEmpty()) titulo = linkEl.text().trim();
            if (titulo.isEmpty()) return null;

            // Póster — priorizar data-setbg (suele ser la imagen del anime, no del episodio)
            String imageUrl = "";

            Element bgDiv = el.selectFirst(".anime__item__pic[data-setbg], [data-setbg]");
            if (bgDiv != null) imageUrl = bgDiv.attr("data-setbg").trim();

            if (imageUrl.isEmpty()) {
                Element imgEl = el.selectFirst("img");
                if (imgEl != null) {
                    imageUrl = imgEl.absUrl("src");
                    if (imageUrl.isEmpty()) imageUrl = imgEl.absUrl("data-src");
                    if (imageUrl.isEmpty()) imageUrl = imgEl.attr("src");
                }
            }

            if (!imageUrl.isEmpty() && !imageUrl.startsWith("http")) {
                imageUrl = "https://jkanime.net" + (imageUrl.startsWith("/") ? "" : "/") + imageUrl;
            }

            // Sinopsis (si está disponible en el elemento, raro pero posible)
            String sinopsis = "";
            Element descEl = el.selectFirst("p, .synopsis, .description");
            if (descEl != null) sinopsis = descEl.text().trim();

            AnimeItem item = new AnimeItem(titulo, "", imageUrl, detailUrl, 0);
            item.setAnime(true);
            if (!sinopsis.isEmpty()) item.setSinopsis(sinopsis);
            return item;

        } catch (Exception e) {
            Log.w(TAG, "Error parseando anime popular: " + e.getMessage());
            return null;
        }
    }

    // ================== CLASE AUXILIAR ==================

    public static class EpisodeData {
        public String titulo = "";
        public String sinopsis = "";
        public List<AudioLanguage> availableLanguages = new ArrayList<>();
        public List<Server> servers = new ArrayList<>();
    }
}


