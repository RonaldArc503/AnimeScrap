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

            // ── Estrategia 0: estructura de jkanime.net/horario (div.box.semana) ──
            boolean found = tryHorarioStrategy(doc, scheduleMap);
            if (!found) {
            // ── Estrategia 1: tabs con id/data de día (ej. <div id="lunes" class="tab-pane">) ──
            found = tryTabStrategy(doc, scheduleMap);
            }
            if (!found) {
                // ── Estrategia 2: contenedor wrapper con heading + tarjetas adyacentes ──
                found = tryContainerStrategy(doc, scheduleMap);
            }
            if (!found) {
                // ── Estrategia 3: heading seguido de hermanos/hijos con anime__item ──
                tryHeadingPlusSiblingsStrategy(doc, scheduleMap);
            }

            int total = countScheduleItems(scheduleMap);
            Log.d(TAG, "Calendar items found: " + total);
        } catch (Exception e) {
            e.printStackTrace();
            Log.e(TAG, "Error fetching schedule: " + e.getMessage());
        }

        return scheduleMap;
    }

    /** Estrategia 0: estructura específica de jkanime.net/horario con div.box.semana */
    private static boolean tryHorarioStrategy(Document doc, Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements dayBoxes = doc.select("div.box.semana");
        if (dayBoxes.isEmpty()) {
            // Fallback: intentar con la estructura alternativa
            dayBoxes = doc.select("div.horarybox div.box");
            if (dayBoxes.isEmpty()) return false;
        }

        for (Element dayBox : dayBoxes) {
            // Extraer nombre del día del h2
            Element h2 = dayBox.selectFirst("h2");
            if (h2 == null) continue;
            String day = detectDayFromText(h2.text());
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list == null) continue;

            // Cada anime está en div.box.img o div.cajas > div
            Elements animeItems = dayBox.select("div.box.img, div.cajas > div");
            if (animeItems.isEmpty()) animeItems = dayBox.select("div.cajas a[href]");

            Set<String> seenUrls = new HashSet<>();
            for (Element item : animeItems) {
                try {
                    // Título: h3 o img[title] o a[title] o div.box.img[title]
                    String title = "";
                    Element h3 = item.selectFirst("h3");
                    if (h3 != null) title = h3.text().trim();
                    if (title.isEmpty()) {
                        title = item.attr("title").trim();
                    }
                    if (title.isEmpty()) {
                        Element img = item.selectFirst("img");
                        if (img != null) title = img.attr("title").trim();
                    }
                    if (title.isEmpty()) {
                        Element a = item.selectFirst("a[href]");
                        if (a != null) title = a.attr("title").trim();
                    }
                    if (title.isEmpty()) continue;

                    // URL
                    String url = "";
                    Element linkEl = item.selectFirst("a[href]");
                    if (linkEl != null) url = linkEl.absUrl("href");
                    if (url.isEmpty() || seenUrls.contains(url)) continue;
                    seenUrls.add(url);

                    // Imagen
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

    /** Estrategia 1: estructura de tabs con id/data que contiene el nombre del día */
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

    /** Estrategia 2: contenedores con un heading de día y tarjetas de anime dentro */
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

    /**
     * Estrategia 3: recorre headings buscando nombre de día; luego recoge
     * los anime__item que aparecen después como hermanos o dentro del padre inmediato.
     */
    private static void tryHeadingPlusSiblingsStrategy(Document doc,
                                                         Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements headings = doc.select("h2, h3, h4, strong, b, .day-name, .schedule-day-title");

        for (Element heading : headings) {
            String day = detectDayFromText(heading.text().trim());
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list == null) continue;

            // Recolectar hermanos que vienen después del heading hasta el próximo heading de día
            Element parent = heading.parent();
            if (parent == null) continue;
            boolean afterHeading = false;
            for (Element sibling : parent.children()) {
                if (sibling == heading) { afterHeading = true; continue; }
                if (!afterHeading) continue;
                // Parar si encontramos otro heading con nombre de día
                if (sibling.tagName().matches("h[2-4]") || sibling.hasClass("day-name")) {
                    if (detectDayFromText(sibling.text()) != null) break;
                }
                parseAnimeItemsIntoList(sibling, list, day);
            }
        }
    }

    /** Extrae anime items de un contenedor y los añade a la lista */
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

    /** Detecta el nombre del día (en español) a partir de un texto libre */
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

    /**
     * Obtiene animes de una categoría/género específica de jkanime.
     * Devuelve series de anime completas (NO episodios individuales).
     * @param genreSlug slug del género, ej: "accion", "romance", "sci-fi", "drama", "comedia"
     */
    public static List<AnimeItem> fetchAnimesByGenre(String genreSlug) throws IOException {
        String url = BASE_URL + "genero/" + genreSlug + "/";
        Log.d(TAG, "Fetching genre animes from: " + url);

        Document doc = configureConnection(url).get();
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        // === Estrategia 1: selectores estándar de jkanime ===
        Elements animeEls = doc.select("div.anime__item");

        // === Estrategia 2: cards genéricos ===
        if (animeEls.isEmpty()) {
            animeEls = doc.select(".card:has(a[href]):has(img), .anime-card, article:has(a[href]):has(img)");
        }

        // === Estrategia 3: enlaces directos a animes con imagen ===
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

        // === Estrategia 4 (fallback): parsear todos los <a> que apuntan a series ===
        if (items.isEmpty()) {
            Elements allLinks = doc.select("a[href]");
            for (Element link : allLinks) {
                String href = link.absUrl("href");
                if (href.isEmpty()) continue;
                if (!isAnimeDetailUrl(href) || seenUrls.contains(href)) continue;

                String titulo = link.attr("title").trim();
                if (titulo.isEmpty()) titulo = link.text().trim();
                if (titulo.isEmpty() || titulo.length() < 2) continue;

                // Buscar imagen dentro del enlace o en hermanos cercanos
                String imageUrl = "";
                Element img = link.selectFirst("img");
                if (img != null) {
                    imageUrl = img.absUrl("src");
                    if (imageUrl.isEmpty()) imageUrl = img.absUrl("data-src");
                    if (imageUrl.isEmpty()) imageUrl = img.attr("data-setbg");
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

    /** Verifica si una URL es una página de detalle de anime (no género, no directorio, etc.) */
    private static boolean isAnimeDetailUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        if (!url.startsWith("https://jkanime.net/")) return false;
        // Excluir páginas que NO son detalle de anime
        String path = url.replace("https://jkanime.net/", "").replace("https://jkanime.net", "");
        if (path.isEmpty() || path.equals("/")) return false;
        return !path.startsWith("genero/") && !path.startsWith("directorio")
                && !path.startsWith("buscar") && !path.startsWith("horario")
                && !path.startsWith("comunidad") && !path.startsWith("calendario")
                && !path.startsWith("aplicacion") && !path.startsWith("aleatorio")
                && !path.startsWith("#");
    }

    // ================== ÚLTIMOS EPISODIOS ==================

    /**
     * Obtiene los últimos episodios desde la página de inicio.
     * Carga hasta 5 páginas para cubrir los episodios desde el domingo más reciente.
     * jkanime soporta paginación vía: https://jkanime.net/, /page/2/, /page/3/ ...
     */
    public static List<AnimeItem> fetchLatestEpisodes() throws IOException {
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();
        int MAX_PAGES   = 5;   // ~ una semana completa
        int MAX_ITEMS   = 120; // techo total para no saturar

        for (int page = 1; page <= MAX_PAGES; page++) {
            try {
                String url = (page == 1) ? BASE_URL : BASE_URL + "page/" + page + "/";
                Document doc = configureConnection(url).get();

                // Selector principal: sección trending del home
                Elements cards = doc.select("div.trending__anime div.card");
                // Selector alternativo: cualquier card con miniatura
                if (cards.isEmpty()) cards = doc.select("div.card:has(div.d-thumb)");
                // Selector de respaldo más amplio
                if (cards.isEmpty()) cards = doc.select(".col-12 .card, .col-sm-6 .card, .col-md-4 .card");

                if (cards.isEmpty()) {
                    Log.d(TAG, "Page " + page + ": no cards found, stopping");
                    break; // No hay más contenido: salir del loop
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

                // Si la página trajo menos de 5 items nuevos, probablemente no hay más páginas
                if (addedThisPage < 5) break;

            } catch (IOException e) {
                // Página 1: propagar el error. Páginas 2+: simplemente detener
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
        // FIX: NO añadir "latino" — jkanime busca por título exacto
        String encodedQuery = URLEncoder.encode(query.trim(), "UTF-8");
        String searchUrl = SEARCH_URL + encodedQuery + "/";

        Log.d(TAG, "Search URL: " + searchUrl);

        Document doc = configureConnection(searchUrl).get();
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        // jkanime.net usa div.anime__item dentro de div.col-*
        Elements results = doc.select("div.anime__item");

        // Fallback: buscar por estructura de grid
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
        // Check in-memory cache first
        Long cachedTime = episodeCacheTime.get(episodeUrl);
        if (cachedTime != null && (System.currentTimeMillis() - cachedTime) < EPISODE_CACHE_TTL_MS) {
            EpisodeData cached = episodeCache.get(episodeUrl);
            if (cached != null) return cached;
        }

        Document doc = configureConnection(episodeUrl).get();
        EpisodeData data = new EpisodeData();

        Element titleEl = doc.selectFirst("h1.mb-2, h1");
        if (titleEl != null) data.titulo = titleEl.text().trim();

        Element sinopsisEl = doc.selectFirst("div.video_i p, div.video-info p");
        if (sinopsisEl != null) data.sinopsis = sinopsisEl.text().trim();

        List<Server> servers = new ArrayList<>();
        String html = doc.html();

        // ── Detectar si la página es LATINO ──
        // jkanime pone "LATINO" en el título y "Espanol latino" en el selector de idioma
        boolean isPageLatino = false;
        String htmlLower = html.toLowerCase();
        if (data.titulo != null && data.titulo.toUpperCase().contains("LATINO")) {
            isPageLatino = true;
        }
        if (!isPageLatino && (htmlLower.contains("espanol latino") || htmlLower.contains("español latino"))) {
            isPageLatino = true;
        }
        data.isLatino = isPageLatino;
        Log.d(TAG, "Episode page isLatino: " + isPageLatino + " for " + episodeUrl);

        // Patrón 1: video[N] = '<iframe src="URL">'
        Pattern p1 = Pattern.compile(
                "video\\[\\d+\\]\\s*=\\s*['\"]<iframe[^>]*src\\s*=\\s*['\"]([^'\"]+)['\"][^>]*>",
                Pattern.CASE_INSENSITIVE);
        Matcher m1 = p1.matcher(html);
        while (m1.find()) {
            String url = m1.group(1);
            if (url != null && !url.isEmpty() && !isDuplicateServer(servers, url)) {
                servers.add(new Server(identifyServer(url), url));
            }
        }

        // Patrón 2: {file:"URL"} o {src:"URL"} en scripts
        Pattern p2 = Pattern.compile(
                "(?:file|src|source)\\s*:\\s*['\"]?(https?://[^'\"\\s,}]+\\.(?:m3u8|mp4)[^'\"\\s,}]*)",
                Pattern.CASE_INSENSITIVE);
        Matcher m2 = p2.matcher(html);
        while (m2.find()) {
            String url = m2.group(1);
            if (url != null && !url.isEmpty() && !isDuplicateServer(servers, url)) {
                servers.add(new Server(identifyServer(url), url));
            }
        }

        // Patrón 3: iframes directos en el HTML
        Elements iframes = doc.select("iframe[src]");
        for (Element iframe : iframes) {
            String src = iframe.absUrl("src");
            if (!src.isEmpty() && isVideoServer(src) && !isDuplicateServer(servers, src)) {
                servers.add(new Server(identifyServer(src), src));
            }
        }

        // Patrón 4: data-src en elementos con atributos de video
        Elements dataSrcEls = doc.select("[data-src],[data-url],[data-embed]");
        for (Element el : dataSrcEls) {
            String src = el.attr("data-src");
            if (src.isEmpty()) src = el.attr("data-url");
            if (src.isEmpty()) src = el.attr("data-embed");
            if (!src.isEmpty() && isVideoServer(src) && !isDuplicateServer(servers, src)) {
                if (!src.startsWith("http")) src = "https:" + src;
                servers.add(new Server(identifyServer(src), src));
            }
        }

        // Patrón 5: Links de servidores en elementos <a>
        Elements serverLinks = doc.select("a[data-url], a[data-embed], li.servidor a, .server-item a, .tab-video a");
        for (Element link : serverLinks) {
            String url = link.attr("data-url");
            if (url.isEmpty()) url = link.attr("data-embed");
            if (url.isEmpty()) url = link.attr("href");
            if (!url.isEmpty() && isVideoServer(url) && !isDuplicateServer(servers, url)) {
                if (!url.startsWith("http")) url = "https:" + url;
                servers.add(new Server(identifyServer(url), url));
            }
        }

        // Patrón 6: URLs sueltas en scripts
        Pattern p6 = Pattern.compile("https?://(?:jkdesu|jkdesa|jkmagi|sfastwish|streamwish|voe|filemoon|mixdrop|mp4upload|streamtape|vidhide|dood)[^\"'\\s\\\\>]+",
                Pattern.CASE_INSENSITIVE);
        Matcher m6 = p6.matcher(html);
        while (m6.find()) {
            String url = m6.group(0);
            if (!isDuplicateServer(servers, url)) {
                servers.add(new Server(identifyServer(url), url));
            }
        }

        // ── Si la página es Latino, relabeling servidores Filemoon/StreamWish ──
        if (isPageLatino) {
            for (Server s : servers) {
                String name = s.getNombre();
                if (name != null) {
                    // Relabel servidores que dicen "(Sub)" a "(Latino)" en contexto latino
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

        // Store in episode cache
        episodeCache.put(episodeUrl, data);
        episodeCacheTime.put(episodeUrl, System.currentTimeMillis());

        return data;
    }

    // ================== EXTRACTOR DE VIDEO DIRECTO ==================

    public static String extractDirectVideoUrl(String embedUrl) {
        try {
            Log.d(TAG, "Extrayendo video directo de: " + embedUrl);

            // Configurar conexión con headers adecuados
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

            // === PATRÓN 1: URLs .m3u8 (HLS) ===
            Pattern m3u8Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.m3u8[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE);
            Matcher matcher = m3u8Pattern.matcher(html);
            if (matcher.find()) {
                String url = matcher.group(1);
                Log.d(TAG, "✓ Encontrado .m3u8: " + url);
                return cleanUrl(url);
            }

            // === PATRÓN 2: URLs .mp4 ===
            Pattern mp4Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.mp4[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE);
            matcher = mp4Pattern.matcher(html);
            if (matcher.find()) {
                String url = matcher.group(1);
                Log.d(TAG, "✓ Encontrado .mp4: " + url);
                return cleanUrl(url);
            }

            // === PATRÓN 3: Objetos JavaScript con propiedad "file" o "src" ===
            Pattern jsPattern = Pattern.compile(
                    "(?:file|src|source|video_url)\\s*[=:]\\s*['\"]([^'\"]+\\.(?:m3u8|mp4|webm)[^'\"]*)['\"]",
                    Pattern.CASE_INSENSITIVE);
            matcher = jsPattern.matcher(html);
            if (matcher.find()) {
                String url = matcher.group(1);
                Log.d(TAG, "✓ Encontrado en JS: " + url);
                return normalizeUrl(url);
            }

            // === PATRÓN 4: FileMoon específico ===
            if (embedUrl.contains("filemoon") || embedUrl.contains("moonplayer")) {
                // Buscar en iframes anidados
                Elements iframes = doc.select("iframe[src]");
                for (Element iframe : iframes) {
                    String src = iframe.attr("src");
                    if (src.contains("filemoon") || src.contains("moonplayer") || src.contains("embed")) {
                        String result = extractDirectVideoUrl(src);
                        if (result != null) return result;
                    }
                }

                // Buscar en scripts con config
                Pattern fmPattern = Pattern.compile(
                        "sources:\\s*\\[\\{file:\\s*['\"]([^'\"]+)['\"]",
                        Pattern.CASE_INSENSITIVE);
                matcher = fmPattern.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    Log.d(TAG, "✓ Encontrado FileMoon: " + url);
                    return normalizeUrl(url);
                }
            }

            // === PATRÓN 5: StreamWish/StreamTape específico ===
            if (embedUrl.contains("streamwish") || embedUrl.contains("streamtape") ||
                    embedUrl.contains("strtape") || embedUrl.contains("sfastwish")) {

                // Buscar enlace directo en script
                Pattern swPattern = Pattern.compile(
                        "video_url\\s*=\\s*['\"]([^'\"]+)['\"]",
                        Pattern.CASE_INSENSITIVE);
                matcher = swPattern.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    Log.d(TAG, "✓ Encontrado StreamWish: " + url);
                    return normalizeUrl(url);
                }

                // Buscar enlace en elemento video
                Elements sources = doc.select("source[src], video source");
                for (Element source : sources) {
                    String src = source.attr("src");
                    if (!src.isEmpty() && (src.contains(".m3u8") || src.contains(".mp4"))) {
                        return normalizeUrl(src);
                    }
                }
            }

            // === PATRÓN 6: VOE específico ===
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

            // === PATRÓN 7: URLs en atributos data-* ===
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

            // === PATRÓN 8: Buscar en meta tags ===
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
        // Check in-memory cache first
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

        // Store in cache
        detailCache.put(detailUrl, detail);
        detailCacheTime.put(detailUrl, System.currentTimeMillis());

        return detail;
    }

    /** Clears both AnimeDetail and EpisodeData in-memory caches (e.g. on pull-to-refresh). */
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
        // URL del detalle — buscar en el enlace principal
        Element linkEl = element.selectFirst("a[href]");
        if (linkEl == null) return null;
        String detailUrl = linkEl.absUrl("href");
        if (detailUrl.isEmpty()) return null;

        // Título — jkanime pone el título en h5 o en atributo title del img
        String titulo = "";
        Element titleEl = element.selectFirst("h5");
        if (titleEl != null) titulo = titleEl.text().trim();
        if (titulo.isEmpty()) {
            titleEl = element.selectFirst("h5 a, h4 a, .anime__item__text h5");
            if (titleEl != null) titulo = titleEl.text().trim();
        }
        if (titulo.isEmpty()) titulo = linkEl.attr("title").trim();
        if (titulo.isEmpty()) titulo = linkEl.text().trim();

        // FIX imagen — jkanime usa div con background-image O img tag con data-setbg
        String imageUrl = "";

        // Método 1: div con style background-image (estructura más común de jkanime)
        Element bgDiv = element.selectFirst(".anime__item__pic, [data-setbg], .set-bg");
        if (bgDiv != null) {
            // Intentar data-setbg primero
            imageUrl = bgDiv.attr("data-setbg");
            if (imageUrl.isEmpty()) {
                // Intentar background-image en style
                String style = bgDiv.attr("style");
                if (style.contains("background-image")) {
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("url\\(['\"]?([^'\"\\)]+)['\"]?\\)")
                            .matcher(style);
                    if (m.find()) imageUrl = m.group(1).trim();
                }
            }
        }

        // Método 2: img tag normal
        if (imageUrl.isEmpty()) {
            Element imgEl = element.selectFirst("img");
            if (imgEl != null) {
                imageUrl = imgEl.absUrl("src");
                if (imageUrl.isEmpty()) imageUrl = imgEl.absUrl("data-src");
                if (imageUrl.isEmpty()) imageUrl = imgEl.attr("src"); // relativo como fallback
            }
        }

        // Normalizar URL relativa
        if (!imageUrl.isEmpty() && !imageUrl.startsWith("http")) {
            imageUrl = "https://jkanime.net" + (imageUrl.startsWith("/") ? "" : "/") + imageUrl;
        }

        Log.d(TAG, "Parsed: titulo=" + titulo + " img=" + imageUrl + " url=" + detailUrl);

        if (titulo.isEmpty() && imageUrl.isEmpty()) return null; // ignorar resultados vacíos

        AnimeItem item = new AnimeItem(titulo, "", imageUrl, detailUrl, 0);
        item.setAnime(true); // Los resultados de búsqueda son animes, no episodios
        return item;
    }


    private static org.jsoup.Connection configureConnection(String url) {
        return Jsoup.connect(url).userAgent(USER_AGENT).timeout(TIMEOUT_MS).followRedirects(true);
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

        // === NUEVOS SERVIDORES CON AUDIO LATINO (prioridad máxima) ===
        if (lower.contains("zoplayer") || lower.contains("zo-player") || lower.contains("zoplay"))
            return "ZOPlayer (Latino)";

        if (lower.contains("earnvids") || lower.contains("earn-vids"))
            return "EARNVIDS (Latino)";

        if (lower.contains("savefiles") || lower.contains("save-files"))
            return "Savefiles (Latino)";

        if (lower.contains("hexupload") || lower.contains("hex-upload"))
            return "HEXUPLOAD (Latino)";

        // === SERVIDORES CON OPCION LATINA (actualizar los existentes) ===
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

        // === SERVIDORES LATINO (que ya tenías) ===
        if (lower.contains("jkdesu") || lower.contains("desudesu") || lower.contains("desuvid") ||
                lower.contains("desu") && lower.contains("jk"))
            return "Desu (Latino)";

        if (lower.contains("jkmagi") || lower.contains("magiplayer") || lower.contains("/magi"))
            return "Magi (Latino)";

        if (lower.contains("jkplayer") || lower.contains("jkfembed") || lower.contains("jkanime.net/jk"))
            return "JKAnime Player (Latino)";

        if (lower.contains("jk-latino") || lower.contains("latino") || lower.contains("jklat") ||
                lower.contains("jklatino") || lower.contains("jk-lat"))
            return "JKLatino (Latino)";

        if (lower.contains("fembed") || lower.contains("femax") || lower.contains("feurl"))
            return "Fembed (Latino/Sub)";

        // === SERVIDORES DE SUBTITULADOS ===
        if (lower.contains("voe.sx") || lower.contains("voe.to") || lower.contains("voe.la") || lower.contains("voesx"))
            return "VOE (Sub)";

        if (lower.contains("vidhide") || lower.contains("vidhidepro") || lower.contains("vid.hide"))
            return "Vidhide (Sub)";

        if (lower.contains("mixdrop") || lower.contains("mixdroop") || lower.contains("mcloud"))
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
        for (Server s : servers) {
            if (s.getEmbedUrl() != null && s.getEmbedUrl().equals(url)) return true;
        }
        return false;
    }

    private static boolean isVideoServer(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return lower.contains("streamwish") || lower.contains("voe") || lower.contains("filemoon") ||
                lower.contains("mixdrop") || lower.contains("mp4upload") || lower.contains("streamtape") ||
                lower.contains("dood") || lower.contains("mega") || lower.contains("ok.ru") ||
                lower.contains("jkdesu") || lower.contains("jkdesa") || lower.contains("jkmagi") ||
                lower.contains("vidhide") || lower.contains("sfastwish") || lower.contains("wishembed") ||
                lower.contains("strwish") || lower.contains("jkplayers") || lower.contains("jkanime");
    }

    private static String cleanUrl(String url) {
        if (url == null) return "";
        return url.replace("\\", "")
                .replace("&amp;", "&")
                .replace("amp;", "")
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