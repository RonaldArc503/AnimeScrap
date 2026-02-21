package com.example.anime.network;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.example.anime.models.Season;
import com.example.anime.models.Episode;
import com.example.anime.models.AnimeDetail;

/**
 * Servicio de scraping para jkanime.net usando Jsoup.
 * Selectores actualizados a la estructura HTML real del sitio (Febrero 2026).
 *
 * Estructura de la página principal:
 * - div.trending__anime > div.tab-content > div.tab-pane > div.row > div.card
 * - Cada card: a[href] > div.d-thumb > img.card-img-top + span.badge.badge-primary
 * - Título: h5.card-title
 *
 * Estructura de búsqueda:
 * - div.row.page_directorio > div.col-lg-2 > div.anime__item
 * - Imagen: div.anime__item__pic[data-setbg]
 * - Título: div.anime__item__text h5 a
 *
 * Estructura de episodio:
 * - Servidores: a.servers.btn-show (en HTML)
 * - Videos: video[N] = '<iframe src="...">' (en JavaScript)
 * - Servidores descarga: var servers = [{...}] (JSON en JavaScript)
 */
public class JKAnimeScraper {

    private static final String BASE_URL = "https://jkanime.net/";
    private static final String SEARCH_URL = "https://jkanime.net/buscar/";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    private static final int TIMEOUT_MS = 20000;
    private static final Random random = new Random();

    // ================== Métodos públicos ==================

    /**
     * Obtiene los últimos episodios desde la página principal.
     * Estructura real: div.trending__anime contiene cards con clase "card ml-2 mr-2"
     * dentro de div.tab-pane#animes > div.row
     */
    public static List<AnimeItem> fetchLatestEpisodes() throws IOException {
        randomDelay();

        Document doc = configureConnection(BASE_URL).get();
        List<AnimeItem> items = new ArrayList<>();

        // Selector principal: cards dentro de la sección trending/programación
        // Estructura: div.trending__anime div.card a[href]
        Elements cards = doc.select("div.trending__anime div.card");

        if (cards.isEmpty()) {
            // Fallback: buscar cualquier div.card con estructura d-thumb
            cards = doc.select("div.card:has(div.d-thumb)");
        }

        if (cards.isEmpty()) {
            // Fallback 2: buscar por la estructura de filas con imágenes
            cards = doc.select("div.row div.mb-4 div.card");
        }

        for (Element card : cards) {
            try {
                AnimeItem item = parseHomeCard(card);
                if (item != null) {
                    items.add(item);
                }
            } catch (Exception e) {
                continue;
            }
            if (items.size() >= 30) break;
        }

        // Último fallback: buscar enlaces con patrón de episodio
        if (items.isEmpty()) {
            items = fallbackExtractEpisodes(doc);
        }

        return items;
    }

    /**
     * Busca anime por nombre en jkanime.net/buscar/{query}/
     * Estructura real: div.row.page_directorio > div.col-lg-2 > div.anime__item
     */
    public static List<AnimeItem> searchAnime(String query) throws IOException {
        randomDelay();

        String encodedQuery = URLEncoder.encode(query.trim(), "UTF-8");
        String searchUrl = SEARCH_URL + encodedQuery + "/";

        Document doc = configureConnection(searchUrl).get();
        List<AnimeItem> items = new ArrayList<>();

        // Selector principal para resultados de búsqueda
        Elements results = doc.select("div.anime__item");

        if (results.isEmpty()) {
            // Fallback: buscar en page_directorio
            results = doc.select("div.page_directorio div[class*=col]");
        }

        for (Element result : results) {
            try {
                AnimeItem item = parseSearchResult(result);
                if (item != null) {
                    items.add(item);
                }
            } catch (Exception e) {
                continue;
            }
            if (items.size() >= 30) break;
        }

        return items;
    }

    /**
     * Obtiene datos del episodio: título, sinopsis y servidores de video.
     *
     * Los servidores se extraen de:
     * 1. JavaScript: video[N] = '<iframe src="...">' (players inline)
     * 2. JavaScript: var servers = [{remote, server, slug, ...}] (descarga)
     * 3. HTML: a.servers.btn-show (botones de servidor)
     */
    public static EpisodeData getEpisodeData(String episodeUrl) throws IOException {
        randomDelay();

        Document doc = configureConnection(episodeUrl).get();
        EpisodeData data = new EpisodeData();

        // --- Extraer título ---
        // Estructura real: <h1 class="mb-2">Episodio 8 ... - Champignon no Majo</h1>
        Element titleEl = doc.selectFirst("h1.mb-2, h1");
        if (titleEl != null) {
            data.titulo = titleEl.text().trim();
        }

        // --- Extraer sinopsis ---
        // Estructura real: div.video_i p (dentro de div.video-info)
        Element sinopsisEl = doc.selectFirst("div.video_i p, div.video-info p");
        if (sinopsisEl != null) {
            data.sinopsis = sinopsisEl.text().trim();
        }
        // Fallback sinopsis
        if (data.sinopsis.isEmpty()) {
            sinopsisEl = doc.selectFirst("p.sinopsis, div.sinopsis p, div.description p");
            if (sinopsisEl != null) {
                data.sinopsis = sinopsisEl.text().trim();
            }
        }

        // --- Extraer servidores ---
        List<Server> servers = new ArrayList<>();

        // Recoger nombres de botones de servidor del HTML primero
        // Estructura: <a class="servers btn-show" data-id="0" href="#option0">Desu</a>
        // Servidores conocidos: Desu, Magi, Mega, Streamwish, VOE, Vidhide,
        //                       Filemoon, Mixdrop, Mp4upload, Streamtape, Doodstream
        Elements serverButtons = doc.select("a.servers.btn-show, a.bg-servers, li[data-video] a, ul.TPlayerNv li a");
        List<String> serverNames = new ArrayList<>();
        java.util.Map<Integer, String> serverNameMap = new java.util.LinkedHashMap<>();
        for (Element btn : serverButtons) {
            String name = btn.text().trim();
            serverNames.add(name);
            // Extraer data-id para mapeo preciso
            String dataId = btn.attr("data-id");
            if (!dataId.isEmpty()) {
                try {
                    serverNameMap.put(Integer.parseInt(dataId), name);
                } catch (NumberFormatException ignored) {}
            }
        }

        // MÉTODO 1: Extraer iframes de video desde JavaScript
        // Patrones posibles en JKAnime:
        //   video[0] = '<iframe src="URL">';
        //   video[0] = '<iframe src=\'URL\'>';
        //   video.push('<iframe src="URL">');
        //   video[0] = '<source src="URL">';
        Elements scripts = doc.select("script");
        int pushIndex = 0; // Contador para video.push()
        for (Element script : scripts) {
            String scriptContent = script.html();
            if (scriptContent.isEmpty()) continue;

            // --- Patrón 1: video[N] = '<iframe src="URL">' ---
            Pattern videoArrayPattern = Pattern.compile(
                    "video\\[(\\d+)\\]\\s*=\\s*['\"]<(?:iframe|source)[^>]*src\\s*=\\s*['\\\\'\"]+([^'\\\\'\"\\s>]+)['\\\\'\"]+[^>]*>['\"];",
                    Pattern.CASE_INSENSITIVE
            );
            Matcher matcher = videoArrayPattern.matcher(scriptContent);
            while (matcher.find()) {
                String iframeSrc = matcher.group(2);
                int index = Integer.parseInt(matcher.group(1));
                if (iframeSrc != null && !iframeSrc.isEmpty()) {
                    iframeSrc = cleanUrl(normalizeUrl(iframeSrc));
                    String serverName;
                    if (serverNameMap.containsKey(index)) {
                        serverName = serverNameMap.get(index);
                    } else if (index < serverNames.size() && !serverNames.get(index).isEmpty()) {
                        serverName = serverNames.get(index);
                    } else {
                        serverName = identifyServer(iframeSrc);
                    }
                    addServerIfNotExists(servers, new Server(serverName, iframeSrc));
                }
            }

            // --- Patrón 2: video.push('<iframe src="URL">') ---
            Pattern videoPushPattern = Pattern.compile(
                    "video\\.push\\(\\s*['\"]<(?:iframe|source)[^>]*src\\s*=\\s*['\\\\'\"]+([^'\\\\'\"\\s>]+)['\\\\'\"]+[^>]*>['\"]\\)",
                    Pattern.CASE_INSENSITIVE
            );
            Matcher pushMatcher = videoPushPattern.matcher(scriptContent);
            while (pushMatcher.find()) {
                String iframeSrc = pushMatcher.group(1);
                if (iframeSrc != null && !iframeSrc.isEmpty()) {
                    iframeSrc = cleanUrl(normalizeUrl(iframeSrc));
                    String serverName;
                    if (pushIndex < serverNames.size() && !serverNames.get(pushIndex).isEmpty()) {
                        serverName = serverNames.get(pushIndex);
                    } else {
                        serverName = identifyServer(iframeSrc);
                    }
                    addServerIfNotExists(servers, new Server(serverName, iframeSrc));
                    pushIndex++;
                }
            }

            // --- Patrón 3: URLs directas de servidores en asignaciones ---
            // video[N] = 'https://...' o video[N] = "https://..."
            Pattern videoDirectUrl = Pattern.compile(
                    "video\\[(\\d+)\\]\\s*=\\s*['\"]\\s*(https?://[^'\"\\s]+)\\s*['\"];",
                    Pattern.CASE_INSENSITIVE
            );
            Matcher directMatcher = videoDirectUrl.matcher(scriptContent);
            while (directMatcher.find()) {
                String url = directMatcher.group(2);
                int index = Integer.parseInt(directMatcher.group(1));
                if (url != null && !url.isEmpty() && !url.endsWith(".js") && !url.endsWith(".css")) {
                    url = cleanUrl(normalizeUrl(url));
                    String serverName;
                    if (serverNameMap.containsKey(index)) {
                        serverName = serverNameMap.get(index);
                    } else if (index < serverNames.size() && !serverNames.get(index).isEmpty()) {
                        serverName = serverNames.get(index);
                    } else {
                        serverName = identifyServer(url);
                    }
                    addServerIfNotExists(servers, new Server(serverName, url));
                }
            }

            // --- Patrón 4: var servers = [{...}] (servidores de descarga con URLs base64) ---
            Pattern serversJsonPattern = Pattern.compile(
                    "var\\s+servers\\s*=\\s*(\\[\\{.*?\\}\\])",
                    Pattern.DOTALL
            );
            Matcher jsonMatcher = serversJsonPattern.matcher(scriptContent);
            if (jsonMatcher.find()) {
                String jsonStr = jsonMatcher.group(1);
                parseDownloadServers(jsonStr, servers);
            }

            // --- Patrón 5: Buscar URLs de embed sueltas en el script ---
            // Captura URLs de servidores conocidos mencionados directamente
            Pattern knownServerUrls = Pattern.compile(
                    "['\"]\\s*(https?://(?:" +
                    "[\\w.-]*(?:streamwish|sfastwish|wishembed|strwish)[\\w.-]*|" +
                    "[\\w.-]*(?:filemoon|moonplayer)[\\w.-]*|" +
                    "[\\w.-]*(?:voe\\.sx|voe\\.to|voe\\.)[\\w.-]*|" +
                    "[\\w.-]*(?:vidhide|vidhidepro)[\\w.-]*|" +
                    "[\\w.-]*(?:mp4upload)[\\w.-]*|" +
                    "[\\w.-]*(?:mixdrop|mixdroop)[\\w.-]*|" +
                    "[\\w.-]*(?:doodstream|dood\\.)[\\w.-]*|" +
                    "[\\w.-]*(?:streamtape|strtape|stape)[\\w.-]*|" +
                    "[\\w.-]*(?:mega\\.nz|mega\\.co)[\\w.-]*|" +
                    "[\\w.-]*(?:desudesu|desuvid|jkanime\\.net/jkdesu)[\\w.-]*|" +
                    "[\\w.-]*(?:magi|jkanime\\.net/jkmagi)[\\w.-]*" +
                    ")/[^'\"\\s]*)\\s*['\"];",
                    Pattern.CASE_INSENSITIVE
            );
            Matcher knownMatcher = knownServerUrls.matcher(scriptContent);
            while (knownMatcher.find()) {
                String url = cleanUrl(knownMatcher.group(1));
                if (!url.endsWith(".js") && !url.endsWith(".css")) {
                    addServerIfNotExists(servers, new Server(identifyServer(url), url));
                }
            }
        }

        // MÉTODO 2: Buscar iframes directos en el HTML (captura servidores inline)
        if (servers.isEmpty()) {
            Elements iframes = doc.select("iframe[src]:not([src*=about]):not([src*=googleads]):not([src*=facebook])");
            for (Element iframe : iframes) {
                String src = iframe.attr("src");
                if (!src.isEmpty()) {
                    src = normalizeUrl(src);
                    addServerIfNotExists(servers, new Server(identifyServer(src), src));
                }
            }
        }

        // MÉTODO 3: Buscar div con data-video o data-src (estructura alternativa)
        Elements videoContainers = doc.select("div[data-video], div[data-src], li[data-video]");
        for (Element container : videoContainers) {
            String videoUrl = container.attr("data-video");
            if (videoUrl.isEmpty()) videoUrl = container.attr("data-src");
            if (!videoUrl.isEmpty()) {
                videoUrl = normalizeUrl(videoUrl);
                addServerIfNotExists(servers, new Server(identifyServer(videoUrl), videoUrl));
            }
        }

        // MÉTODO 4: Buscar URLs de embed en scripts (fallback amplio)
        if (servers.isEmpty()) {
            for (Element script : scripts) {
                String content = script.html();
                if (content.isEmpty()) continue;

                Pattern embedPattern = Pattern.compile(
                        "(https?://[^\"'\\s\\\\]+(?:embed|player|jkplayer|jkdesu|jkmagi|jkfembed)[^\"'\\s\\\\]*)",
                        Pattern.CASE_INSENSITIVE
                );
                Matcher m = embedPattern.matcher(content);
                while (m.find()) {
                    String url = cleanUrl(m.group(1));
                    if (!url.contains(".js") && !url.contains(".css") && !url.contains("assets")) {
                        addServerIfNotExists(servers, new Server(identifyServer(url), url));
                    }
                }
            }
        }

        data.servers = servers;
        return data;
    }

    /**
     * Intenta extraer la URL directa del video (.m3u8 o .mp4) desde una URL de embed.
     * Si el embed requiere JavaScript (lo más común con jkplayer), retorna null
     * y se debe usar WebView como fallback.
     */
    public static String extractDirectVideoUrl(String embedUrl) {
        try {
            randomDelay();

            Document doc = configureConnection(embedUrl)
                    .referrer(BASE_URL)
                    .ignoreContentType(true)
                    .get();
            String html = doc.html();

            // Buscar URLs .m3u8 (HLS streaming)
            Pattern m3u8Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.m3u8[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE
            );
            Matcher matcher = m3u8Pattern.matcher(html);
            if (matcher.find()) {
                return cleanUrl(matcher.group(1));
            }

            // Buscar URLs .mp4
            Pattern mp4Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.mp4[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE
            );
            matcher = mp4Pattern.matcher(html);
            if (matcher.find()) {
                return cleanUrl(matcher.group(1));
            }

            // Buscar en tags <source> y <video>
            Elements sources = doc.select("source[src], video[src]");
            for (Element source : sources) {
                String src = source.attr("src");
                if (!src.isEmpty()) {
                    return normalizeUrl(src);
                }
            }

            // Buscar file: "url" (JWPlayer, etc.)
            Pattern filePattern = Pattern.compile(
                    "(?:file|source|src|url|video_url)\\s*[=:]\\s*['\"]([^'\"]+\\.(?:m3u8|mp4)[^'\"]*)['\"]",
                    Pattern.CASE_INSENSITIVE
            );
            matcher = filePattern.matcher(html);
            if (matcher.find()) {
                return normalizeUrl(matcher.group(1));
            }

        } catch (Exception e) {
            return null;
        }

        return null;
    }

    // ================== Parseo específico por tipo de página ==================

    /**
     * Parsea una card de la página principal (Programación/trending).
     *
     * Estructura HTML real:
     * <div class="card ml-2 mr-2">
     *   <a href="/anime-name/8/">
     *     <div class="d-thumb">
     *       <img class="card-img-top" src="thumbnail.jpg" data-animepic="full.jpg" alt="...">
     *       <div class="badges badges-top">
     *         <span class="badge badge-primary">Ep 8</span>
     *       </div>
     *     </div>
     *     <div class="card-body">
     *       <h5 class="strlimit card-title">Anime Name</h5>
     *     </div>
     *   </a>
     * </div>
     */
    private static AnimeItem parseHomeCard(Element card) {
        // Buscar el link principal
        Element linkEl = card.selectFirst("a[href]");
        if (linkEl == null) return null;

        String detailUrl = linkEl.absUrl("href");
        if (detailUrl.isEmpty() || !detailUrl.contains("jkanime")) return null;

        // Extraer título desde h5.card-title
        String titulo = "";
        Element titleEl = card.selectFirst("h5.card-title, h5.strlimit");
        if (titleEl != null) {
            titulo = titleEl.text().trim();
        }
        if (titulo.isEmpty()) {
            // Fallback: usar el atributo alt de la imagen
            Element imgEl = card.selectFirst("img");
            if (imgEl != null) {
                titulo = imgEl.attr("alt").trim();
            }
        }
        if (titulo.isEmpty()) return null;

        // Extraer número de episodio desde span.badge.badge-primary
        String episodio = "";
        Element epBadge = card.selectFirst("span.badge.badge-primary, span.badge-primary");
        if (epBadge != null) {
            episodio = epBadge.text().trim(); // "Ep 8"
        }
        if (episodio.isEmpty()) {
            episodio = extractEpisodeNumber(detailUrl);
        }

        // Extraer imagen
        String imageUrl = "";
        Element imgEl = card.selectFirst("img.card-img-top, img");
        if (imgEl != null) {
            // Primero intentar data-animepic (imagen completa del anime)
            imageUrl = imgEl.attr("data-animepic");
            if (imageUrl.isEmpty()) {
                imageUrl = imgEl.absUrl("src");
            }
            // Ignorar placeholders
            if (imageUrl.contains("data:image") || imageUrl.contains("placeholder")) {
                imageUrl = imgEl.absUrl("data-src");
            }
        }

        return new AnimeItem(titulo, episodio, imageUrl, detailUrl);
    }

    /**
     * Parsea un resultado de búsqueda.
     *
     * Estructura HTML real:
     * <div class="anime__item">
     *   <a href="/anime-name/">
     *     <div class="anime__item__pic set-bg" data-setbg="image.jpg">
     *     </div>
     *   </a>
     *   <div class="anime__item__text">
     *     <ul><li>Concluido</li><li>Serie</li></ul>
     *     <h5><a href="/anime-name/">Anime Name</a></h5>
     *   </div>
     * </div>
     */
    private static AnimeItem parseSearchResult(Element element) {
        // Si el elemento es un col wrapper, buscar anime__item dentro
        Element item = element;
        if (!element.hasClass("anime__item")) {
            item = element.selectFirst("div.anime__item");
            if (item == null) return null;
        }

        // Extraer título
        String titulo = "";
        Element titleEl = item.selectFirst("div.anime__item__text h5 a");
        if (titleEl != null) {
            titulo = titleEl.text().trim();
        }
        if (titulo.isEmpty()) {
            titleEl = item.selectFirst("h5 a, h5, h4 a");
            if (titleEl != null) {
                titulo = titleEl.text().trim();
            }
        }
        if (titulo.isEmpty()) return null;

        // Extraer URL del detalle
        String detailUrl = "";
        Element linkEl = item.selectFirst("a[href]");
        if (linkEl != null) {
            detailUrl = linkEl.absUrl("href");
        }
        if (detailUrl.isEmpty() || !detailUrl.contains("jkanime")) return null;

        // Extraer imagen desde data-setbg (background image)
        String imageUrl = "";
        Element picEl = item.selectFirst("div.anime__item__pic[data-setbg], div.set-bg[data-setbg]");
        if (picEl != null) {
            imageUrl = picEl.attr("data-setbg");
        }
        // Fallback: buscar style background-image
        if (imageUrl.isEmpty() && picEl != null) {
            String style = picEl.attr("style");
            Pattern urlPattern = Pattern.compile("url\\(['\"]?([^)'\"]+)['\"]?\\)");
            Matcher matcher = urlPattern.matcher(style);
            if (matcher.find()) {
                imageUrl = matcher.group(1).replace("&quot;", "");
            }
        }
        // Fallback: buscar img tag
        if (imageUrl.isEmpty()) {
            Element imgEl = item.selectFirst("img");
            if (imgEl != null) {
                imageUrl = imgEl.absUrl("src");
                if (imageUrl.isEmpty()) imageUrl = imgEl.absUrl("data-src");
            }
        }

        // Extraer tipo/estado desde anime__item__text ul li
        String episodio = "";
        Element statusEl = item.selectFirst("div.anime__item__text ul li");
        if (statusEl != null) {
            episodio = statusEl.text().trim(); // "Concluido", "En emision"
        }

        return new AnimeItem(titulo, episodio, imageUrl, detailUrl);
    }

    /**
     * Fallback: extrae episodios buscando enlaces con patrón /anime/numero/
     */
    private static List<AnimeItem> fallbackExtractEpisodes(Document doc) {
        List<AnimeItem> items = new ArrayList<>();

        Elements links = doc.select("a[href]");
        for (Element link : links) {
            String href = link.absUrl("href");
            // URLs de episodios: https://jkanime.net/anime-name/numero/
            if (href.matches("https?://jkanime\\.net/[^/]+/\\d+/?")) {
                Element img = link.selectFirst("img");
                String imageUrl = "";
                if (img != null) {
                    imageUrl = img.attr("data-animepic");
                    if (imageUrl.isEmpty()) imageUrl = img.absUrl("src");
                }

                String titulo = link.attr("title").trim();
                if (titulo.isEmpty()) {
                    // Buscar h5 o texto dentro del link
                    Element h5 = link.selectFirst("h5");
                    if (h5 != null) titulo = h5.text().trim();
                }
                if (titulo.isEmpty()) {
                    // Usar alt de imagen
                    if (img != null) titulo = img.attr("alt").trim();
                }
                if (titulo.isEmpty()) continue;

                String episodio = extractEpisodeNumber(href);

                items.add(new AnimeItem(titulo, episodio, imageUrl, href));
                if (items.size() >= 24) break;
            }
        }
        return items;
    }

    // ================== Métodos auxiliares ==================

    /**
     * Parsea el JSON de servidores de descarga del JavaScript.
     * En el sitio real, cada servidor se envuelve en un iframe jkplayer:
     * video.push('<iframe src="https://jkanime.net/jkplayer/c1?u=BASE64&s=SERVER">');
     * Replicamos ese comportamiento para que todo se reproduzca vía jkplayer WebView.
     */
    private static void parseDownloadServers(String jsonStr, List<Server> servers) {
        try {
            Pattern serverPattern = Pattern.compile(
                    "\"server\"\\s*:\\s*\"([^\"]+)\"",
                    Pattern.CASE_INSENSITIVE
            );
            Pattern remotePattern = Pattern.compile(
                    "\"remote\"\\s*:\\s*\"([^\"]+)\"",
                    Pattern.CASE_INSENSITIVE
            );

            Pattern entryPattern = Pattern.compile("\\{([^}]+)\\}");
            Matcher entryMatcher = entryPattern.matcher(jsonStr);

            while (entryMatcher.find()) {
                String entry = entryMatcher.group(1);

                Matcher serverMatcher = serverPattern.matcher(entry);
                Matcher remoteMatcher = remotePattern.matcher(entry);

                if (serverMatcher.find() && remoteMatcher.find()) {
                    String serverName = serverMatcher.group(1);
                    String remoteBase64 = remoteMatcher.group(1);

                    // Construir URL de jkplayer como lo hace el sitio real
                    // Esto envuelve el servidor externo en el reproductor de jkanime
                    String jkplayerUrl = "https://jkanime.net/jkplayer/c1?u="
                            + remoteBase64 + "&s=" + serverName.toLowerCase();
                    addServerIfNotExists(servers, new Server(serverName, jkplayerUrl));
                }
            }
        } catch (Exception e) {
            // Error parseando JSON de servers
        }
    }

    private static void randomDelay() {
        try {
            int delay = 1000 + random.nextInt(2001); // 1-3 segundos
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static org.jsoup.Connection configureConnection(String url) {
        return Jsoup.connect(url)
                .userAgent(USER_AGENT)
                .referrer(BASE_URL)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                .header("Accept-Encoding", "gzip, deflate")
                .header("Connection", "keep-alive")
                .header("Sec-Fetch-Dest", "document")
                .header("Sec-Fetch-Mode", "navigate")
                .timeout(TIMEOUT_MS)
                .followRedirects(true);
    }

    private static String extractEpisodeNumber(String url) {
        Pattern pattern = Pattern.compile("/(\\d+)/?$");
        Matcher matcher = pattern.matcher(url);
        if (matcher.find()) {
            return "Episodio " + matcher.group(1);
        }
        return "";
    }

    private static String identifyServer(String url) {
        if (url == null) return "Servidor";
        String lower = url.toLowerCase();

        // === Servidores principales de JKAnime ===
        // Desu - Reproductor propio de JKAnime
        if (lower.contains("jkdesu") || lower.contains("desudesu") || lower.contains("desuvid"))
            return "Desu";
        // Magi - Reproductor propio de JKAnime
        if (lower.contains("jkmagi") || lower.contains("magiplayer") || lower.contains("/magi"))
            return "Magi";
        // JKAnime Player genérico (jkplayer, jkfembed, etc.)
        if (lower.contains("jkplayer") || lower.contains("jkfembed") || lower.contains("jkanime.net/jk"))
            return "JKAnime Player";

        // === Servidores externos ===
        // Streamwish
        if (lower.contains("streamwish") || lower.contains("sfastwish") ||
            lower.contains("wishembed") || lower.contains("strwish") ||
            lower.contains("awish") || lower.contains("dwish"))
            return "Streamwish";
        // VOE
        if (lower.contains("voe.sx") || lower.contains("voe.to") ||
            lower.contains("voe.la") || lower.contains("voesx") ||
            lower.contains("/voe"))
            return "VOE";
        // Vidhide
        if (lower.contains("vidhide") || lower.contains("vidhidepro") ||
            lower.contains("vid.hide"))
            return "Vidhide";
        // Filemoon
        if (lower.contains("filemoon") || lower.contains("moonplayer") ||
            lower.contains("fmoon"))
            return "Filemoon";
        // Mixdrop
        if (lower.contains("mixdrop") || lower.contains("mixdroop") ||
            lower.contains("mcloud"))
            return "Mixdrop";
        // Mp4upload
        if (lower.contains("mp4upload")) return "Mp4upload";
        // Streamtape
        if (lower.contains("streamtape") || lower.contains("strtape") ||
            lower.contains("stape.") || lower.contains("scloud"))
            return "Streamtape";
        // Doodstream
        if (lower.contains("doodstream") || lower.contains("dood.") ||
            lower.contains("dood.watch") || lower.contains("ds2play") ||
            lower.contains("doods."))
            return "Doodstream";
        // Mega
        if (lower.contains("mega.nz") || lower.contains("mega.co") ||
            lower.contains("mega.io"))
            return "Mega";

        // === Servidores adicionales ===
        if (lower.contains("ok.ru") || lower.contains("odnoklassniki")) return "OK.ru";
        if (lower.contains("vidstreaming") || lower.contains("vidstream")) return "VidStreaming";
        if (lower.contains("fembed") || lower.contains("femax") || lower.contains("feurl")) return "Fembed";
        if (lower.contains("netu") || lower.contains("hqq")) return "Netu/HQQ";
        if (lower.contains("yourupload")) return "YourUpload";
        if (lower.contains("sendvid")) return "SendVid";
        if (lower.contains("mediafire")) return "Mediafire";
        if (lower.contains("gofile")) return "GoFile";
        if (lower.contains("vidguard") || lower.contains("vgfplay")) return "VidGuard";
        if (lower.contains("upstream")) return "Upstream";
        if (lower.contains("burstcloud") || lower.contains("burst")) return "BurstCloud";
        if (lower.contains("uqload")) return "Uqload";
        if (lower.contains("vtube")) return "Vtube";
        if (lower.contains("wolfstream")) return "WolfStream";
        if (lower.contains("stream")) return "Stream";
        if (lower.contains("player")) return "Player";

        return "Servidor";
    }

    private static String normalizeUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        url = url.trim();
        if (url.startsWith("//")) return "https:" + url;
        if (!url.startsWith("http")) return "https://" + url;
        return url;
    }

    private static String cleanUrl(String url) {
        if (url == null) return "";
        return url.replace("\\", "")
                  .replace("&amp;", "&")
                  .trim();
    }

    private static void addServerIfNotExists(List<Server> servers, Server newServer) {
        for (Server s : servers) {
            if (s.getEmbedUrl().equals(newServer.getEmbedUrl())) {
                return;
            }
        }
        servers.add(newServer);
    }

    // ================== Clase auxiliar ==================

    public static class EpisodeData {
        public String titulo = "";
        public String sinopsis = "";
        public List<Server> servers = new ArrayList<>();
    }

    /**
     * Obtiene detalle del anime (poster, titulo, descripcion) y lista de temporadas/episodios.
     * Agrupa por pestañas/season blocks cuando están disponibles; si no, devuelve una lista plana
     * con agrupación por rangos de 12 episodios como fallback.
     */
    public static AnimeDetail getAnimeDetail(String detailUrl) throws IOException {
        randomDelay();
        Document doc = configureConnection(detailUrl).get();
        AnimeDetail detail = new AnimeDetail();

        // Poster
        Element img = doc.selectFirst("div.d-thumb img, div.anime__details__pic img, img.poster, img.card-img-top, img[itemprop=image]");
        if (img != null) {
            String poster = img.hasAttr("data-animepic") ? img.attr("data-animepic") : img.absUrl("src");
            detail.setPoster(poster);
        }

        // Title
        Element titleEl = doc.selectFirst("h1, h2, div.anime__details__text h3, div.anime__details__text h2");
        if (titleEl != null) detail.setTitle(titleEl.text().trim());

        // Description / sinopsis
        Element descEl = doc.selectFirst("div.anime__details__text p, div.description, div.sinopsis, div#sinopsis p, p.summary");
        if (descEl != null) detail.setDescription(descEl.text().trim());

        // Buscar pestañas de temporadas (nav tabs)
        Elements tabs = doc.select("ul.nav-tabs li a");
        Elements tabPanes = doc.select("div.tab-content div.tab-pane");

        List<Season> seasons = new ArrayList<>();

        if (!tabs.isEmpty() && !tabPanes.isEmpty()) {
            // Map each tab to its pane by href -> id
            for (Element tab : tabs) {
                String href = tab.attr("href");
                String name = tab.text().trim();
                if (href.startsWith("#")) {
                    String id = href.substring(1);
                    Element pane = doc.getElementById(id);
                    if (pane != null) {
                        Season s = new Season(name.isEmpty() ? "Temporada" : name);
                        // find episode links inside pane
                        Elements links = pane.select("a[href]");
                        for (Element l : links) {
                            String hrefAbs = l.absUrl("href");
                            if (hrefAbs.matches("https?://jkanime\\.net/[^/]+/\\d+/?")) {
                                Episode ep = new Episode();
                                ep.setDetailUrl(hrefAbs);
                                String text = l.text().trim();
                                ep.setTitle(text);
                                ep.setEpisodeNumber(extractEpisodeNumber(hrefAbs));
                                s.getEpisodes().add(ep);
                            }
                        }
                        if (!s.getEpisodes().isEmpty()) seasons.add(s);
                    }
                }
            }
        }

        if (seasons.isEmpty()) {
            java.util.LinkedHashSet<Element> candidates = new java.util.LinkedHashSet<>();
            candidates.addAll(doc.select("a[href]"));
            candidates.addAll(doc.select("a:matches((?i)capitulo\\s*\\d+), a:matches((?i)^ep\\s*\\d+), a:matches((?i)episodio\\s*\\d+)"));
            candidates.addAll(doc.select(".episodes a[href], .episode-list a[href], .list-episodios a[href], .episodios a[href], div.episode a[href], li.episode a[href], #capitulos a[href], #caps a[href]"));

            java.util.Set<String> seen = new java.util.HashSet<>();
            List<Episode> all = new ArrayList<>();

            Pattern episodePattern = Pattern.compile(".*/[^/]+/(?:episodio-|capitulo-|cap-|episode-|ep-|)(\\d+)/?$", Pattern.CASE_INSENSITIVE);
            Pattern simpleNumPattern = Pattern.compile(".*/(\\d+)/?$");

            for (Element l : candidates) {
                String hrefAbs = l.absUrl("href");
                if (hrefAbs == null || hrefAbs.isEmpty()) continue;
                Matcher m = episodePattern.matcher(hrefAbs);
                boolean matched = m.find();
                if (!matched) {
                    m = simpleNumPattern.matcher(hrefAbs);
                    matched = m.find();
                }
                if (matched) {
                    if (seen.contains(hrefAbs)) continue;
                    seen.add(hrefAbs);
                    Episode ep = new Episode();
                    ep.setDetailUrl(hrefAbs);
                    String text = l.text().trim();
                    String epNum = "";
                    try { epNum = m.group(1); } catch (Exception ignored) {}
                    if (text == null || text.isEmpty()) {
                        text = epNum.isEmpty() ? hrefAbs : "Episodio " + epNum;
                    }
                    ep.setTitle(text);
                    ep.setEpisodeNumber(epNum.isEmpty() ? extractEpisodeNumber(hrefAbs) : "Episodio " + epNum);
                    all.add(ep);
                }
            }

            if (all.isEmpty()) {
                String base = detailUrl.endsWith("/") ? detailUrl : detailUrl + "/";
                java.util.Set<String> seenNums = new java.util.HashSet<>();
                Pattern numPattern = Pattern.compile("(?i)(?:capitulo|episodio|ep)\\s*(\\d+)");
                Elements numElements = doc.select("[data-episode], [data-ep], [data-capitulo], [data-episodio]");
                for (Element el : numElements) {
                    String n = el.attr("data-episode");
                    if (n.isEmpty()) n = el.attr("data-ep");
                    if (n.isEmpty()) n = el.attr("data-capitulo");
                    if (n.isEmpty()) n = el.attr("data-episodio");
                    if (!n.isEmpty() && seenNums.add(n)) {
                        Episode ep = new Episode();
                        ep.setDetailUrl(base + n + "/");
                        ep.setEpisodeNumber("Episodio " + n);
                        ep.setTitle("Episodio " + n);
                        all.add(ep);
                    }
                }
                Elements textElements = doc.select("*:matches((?i)capitulo\\s*\\d+|episodio\\s*\\d+|ep\\s*\\d+)");
                for (Element el : textElements) {
                    Matcher mm = numPattern.matcher(el.text());
                    if (mm.find()) {
                        String n = mm.group(1);
                        if (seenNums.add(n)) {
                            Episode ep = new Episode();
                            ep.setDetailUrl(base + n + "/");
                            ep.setEpisodeNumber("Episodio " + n);
                            ep.setTitle("Episodio " + n);
                            all.add(ep);
                        }
                    }
                }
                if (all.isEmpty()) {
                    Pattern rangePattern = Pattern.compile("(?i)(?:ep|episodio|capitulo)\\s*(\\d+)\\s*[-–]\\s*(\\d+)");
                    Matcher rm = rangePattern.matcher(doc.text());
                    if (rm.find()) {
                        int start = Integer.parseInt(rm.group(1));
                        int end = Integer.parseInt(rm.group(2));
                        for (int n = start; n <= end; n++) {
                            if (seenNums.add(String.valueOf(n))) {
                                Episode ep = new Episode();
                                ep.setDetailUrl(base + n + "/");
                                ep.setEpisodeNumber("Episodio " + n);
                                ep.setTitle("Episodio " + n);
                                all.add(ep);
                            }
                        }
                    }
                }
            }

            all.sort((a,b) -> {
                try {
                    Integer na = Integer.parseInt(a.getEpisodeNumber().replaceAll("\\D+",""));
                    Integer nb = Integer.parseInt(b.getEpisodeNumber().replaceAll("\\D+",""));
                    return na.compareTo(nb);
                } catch (Exception e){ return 0; }
            });

            if (!all.isEmpty()) {
                int perSeason = 12;
                int seasonIndex = 0;
                while (seasonIndex * perSeason < all.size()) {
                    int start = seasonIndex * perSeason;
                    int end = Math.min(start + perSeason, all.size());
                    Season s = new Season("Temporada " + (seasonIndex + 1));
                    s.setEpisodes(new ArrayList<>(all.subList(start, end)));
                    seasons.add(s);
                    seasonIndex++;
                }
            }
        }

        detail.setSeasons(seasons);
        return detail;
    }
}
