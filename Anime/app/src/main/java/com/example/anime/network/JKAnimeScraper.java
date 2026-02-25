package com.example.anime.network;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio de scraping para jkanime.net usando Jsoup.
 */
public class JKAnimeScraper {

    private static final String BASE_URL = "https://jkanime.net/";
    private static final String SEARCH_URL = "https://jkanime.net/buscar/";
    private static final String CALENDARIO_URL = "https://jkanime.net/calendario/";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    private static final int TIMEOUT_MS = 20000;
    private static final Random random = new Random();

    // ================== MÉTODO PARA CALENDARIO ==================

    /**
     * Obtiene el calendario completo de emisión por días
     * @return Mapa con días como clave y lista de animes como valor
     */
    // ================== MÉTODO CORREGIDO PARA CALENDARIO (HORARIO REAL) ==================

    /**
     * Obtiene el calendario completo de emisión desde https://jkanime.net/horario
     * @return Mapa con días como clave y lista de animes como valor
     */
    public static Map<String, List<AnimeSchedule>> fetchFullSchedule() {
        Map<String, List<AnimeSchedule>> scheduleMap = new LinkedHashMap<>();
        // Inicializamos el mapa con los días de la semana en orden
        String[] days = {"Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"};
        for (String day : days) {
            scheduleMap.put(day, new ArrayList<>());
        }

        try {
            // 1. Conectar a la página de horario
            Document doc = Jsoup.connect(CALENDARIO_URL)
                    .userAgent(USER_AGENT)
                    .timeout(TIMEOUT_MS)
                    .get();

            // 2. Seleccionar todos los elementos que parecen encabezados (h2, h3, strong, etc.)
            //    y buscar los que contienen nombres de días.
            Elements allHeadings = doc.select("h2, h3, strong, b");
            String currentDay = null;

            for (Element heading : allHeadings) {
                String headingText = heading.text().trim();

                // 3. Comprobar si el texto del encabezado es un día de la semana
                String detectedDay = null;
                String lowerHeading = headingText.toLowerCase();
                if (lowerHeading.contains("lunes")) detectedDay = "Lunes";
                else if (lowerHeading.contains("martes")) detectedDay = "Martes";
                else if (lowerHeading.contains("miércoles") || lowerHeading.contains("miercoles")) detectedDay = "Miércoles";
                else if (lowerHeading.contains("jueves")) detectedDay = "Jueves";
                else if (lowerHeading.contains("viernes")) detectedDay = "Viernes";
                else if (lowerHeading.contains("sábado") || lowerHeading.contains("sabado")) detectedDay = "Sábado";
                else if (lowerHeading.contains("domingo")) detectedDay = "Domingo";

                if (detectedDay != null) {
                    // Hemos encontrado un nuevo día
                    currentDay = detectedDay;
                    continue;
                }

                // 4. Si no es un día, pero estamos dentro de un día, y el texto parece un título de anime...
                if (currentDay != null && !headingText.isEmpty() && headingText.length() < 100) {
                    // Intentamos filtrar para no coger texto basura (como "Último capítulo:")
                    if (!headingText.startsWith("Último") && !headingText.startsWith("Horario") && !headingText.contains("capítulo")) {
                        // Limpiar el título (quitar números de capítulo si los hay al final)
                        String title = headingText.replaceAll("\\s+\\d+$", "").trim(); // Ej: "Eris no Seihai 7" -> "Eris no Seihai"

                        // Construir URL de detalle (asumiendo que es /nombre-del-anime/)
                        // Convertir título a una URL amigable (esto es una simplificación, el sitio puede tener slugs diferentes)
                        String slug = title.toLowerCase()
                                .replaceAll("[^a-z0-9\\s]", "") // Quitar caracteres especiales
                                .replaceAll("\\s+", "-"); // Espacios a guiones
                        String detailUrl = "https://jkanime.net/" + slug + "/";

                        // Buscar una imagen (esto es difícil sin un enlace directo, podrías usar un placeholder)
                        String imageUrl = ""; // O una URL por defecto

                        List<AnimeSchedule> dayAnimes = scheduleMap.get(currentDay);
                        if (dayAnimes != null) {
                            dayAnimes.add(new AnimeSchedule(currentDay, title, imageUrl, detailUrl));
                        }
                    }
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
        }

        return scheduleMap;
    }

    // ================== MÉTODOS EXISTENTES ==================

    public static List<AnimeItem> fetchLatestEpisodes() throws IOException {
        randomDelay();

        Document doc = configureConnection(BASE_URL).get();
        List<AnimeItem> items = new ArrayList<>();

        Elements cards = doc.select("div.trending__anime div.card");

        if (cards.isEmpty()) {
            cards = doc.select("div.card:has(div.d-thumb)");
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

        return items;
    }

    public static List<AnimeItem> searchAnime(String query) throws IOException {
        randomDelay();

        String encodedQuery = URLEncoder.encode(query.trim(), "UTF-8");
        String searchUrl = SEARCH_URL + encodedQuery + "/";

        Document doc = configureConnection(searchUrl).get();
        List<AnimeItem> items = new ArrayList<>();

        Elements results = doc.select("div.anime__item");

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

    public static EpisodeData getEpisodeData(String episodeUrl) throws IOException {
        randomDelay();

        Document doc = configureConnection(episodeUrl).get();
        EpisodeData data = new EpisodeData();

        // Título
        Element titleEl = doc.selectFirst("h1.mb-2, h1");
        if (titleEl != null) {
            data.titulo = titleEl.text().trim();
        }

        // Sinopsis
        Element sinopsisEl = doc.selectFirst("div.video_i p, div.video-info p");
        if (sinopsisEl != null) {
            data.sinopsis = sinopsisEl.text().trim();
        }

        // Servidores
        List<Server> servers = new ArrayList<>();

        // Buscar en scripts
        Elements scripts = doc.select("script");
        for (Element script : scripts) {
            String scriptContent = script.html();
            if (scriptContent.isEmpty()) continue;

            // Patrón para iframes
            Pattern pattern = Pattern.compile(
                    "video\\[\\d+\\]\\s*=\\s*['\"]<iframe[^>]*src\\s*=\\s*['\"]([^'\"]+)['\"][^>]*>",
                    Pattern.CASE_INSENSITIVE
            );
            Matcher matcher = pattern.matcher(scriptContent);
            while (matcher.find()) {
                String url = matcher.group(1);
                if (url != null && !url.isEmpty()) {
                    servers.add(new Server(identifyServer(url), url));
                }
            }
        }

        data.servers = servers;
        return data;
    }

    public static String extractDirectVideoUrl(String embedUrl) {
        try {
            Document doc = configureConnection(embedUrl)
                    .referrer(BASE_URL)
                    .ignoreContentType(true)
                    .get();
            String html = doc.html();

            Pattern m3u8Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.m3u8[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE
            );
            Matcher matcher = m3u8Pattern.matcher(html);
            if (matcher.find()) {
                return matcher.group(1);
            }

            Pattern mp4Pattern = Pattern.compile(
                    "(https?://[^\"'\\s\\\\]+\\.mp4[^\"'\\s\\\\]*)",
                    Pattern.CASE_INSENSITIVE
            );
            matcher = mp4Pattern.matcher(html);
            if (matcher.find()) {
                return matcher.group(1);
            }

        } catch (Exception e) {
            return null;
        }
        return null;
    }

    public static AnimeDetail getAnimeDetail(String detailUrl) throws IOException {
        randomDelay();
        Document doc = configureConnection(detailUrl).get();
        AnimeDetail detail = new AnimeDetail();

        // Poster
        Element img = doc.selectFirst("div.d-thumb img, div.anime__details__pic img");
        if (img != null) {
            String poster = img.hasAttr("data-animepic") ? img.attr("data-animepic") : img.absUrl("src");
            detail.setPoster(poster);
        }

        // Title
        Element titleEl = doc.selectFirst("h1, h2, div.anime__details__text h3");
        if (titleEl != null) detail.setTitle(titleEl.text().trim());

        // Description
        Element descEl = doc.selectFirst("div.anime__details__text p, div.description");
        if (descEl != null) detail.setDescription(descEl.text().trim());

        // Seasons y episodios (simplificado)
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
        return detail;
    }

    // ================== MÉTODOS AUXILIARES ==================

    private static AnimeItem parseHomeCard(Element card) {
        Element linkEl = card.selectFirst("a[href]");
        if (linkEl == null) return null;

        String detailUrl = linkEl.absUrl("href");
        if (detailUrl.isEmpty()) return null;

        String titulo = "";
        Element titleEl = card.selectFirst("h5.card-title");
        if (titleEl != null) {
            titulo = titleEl.text().trim();
        }

        String episodio = "";
        Element epBadge = card.selectFirst("span.badge");
        if (epBadge != null) {
            episodio = epBadge.text().trim();
        }

        String imageUrl = "";
        Element imgEl = card.selectFirst("img");
        if (imgEl != null) {
            imageUrl = imgEl.absUrl("src");
        }

        return new AnimeItem(titulo, episodio, imageUrl, detailUrl, 0);
    }

    private static AnimeItem parseSearchResult(Element element) {
        Element linkEl = element.selectFirst("a[href]");
        if (linkEl == null) return null;

        String detailUrl = linkEl.absUrl("href");
        String titulo = element.select("h5 a, h5").text().trim();

        String imageUrl = "";
        Element imgEl = element.selectFirst("img");
        if (imgEl != null) {
            imageUrl = imgEl.absUrl("src");
        }

        return new AnimeItem(titulo, "", imageUrl, detailUrl, 0);
    }

    private static void randomDelay() {
        try {
            Thread.sleep(1000 + random.nextInt(2000));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static org.jsoup.Connection configureConnection(String url) {
        return Jsoup.connect(url)
                .userAgent(USER_AGENT)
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

        if (lower.contains("streamwish")) return "Streamwish";
        if (lower.contains("voe")) return "VOE";
        if (lower.contains("filemoon")) return "Filemoon";
        if (lower.contains("mixdrop")) return "Mixdrop";
        if (lower.contains("mp4upload")) return "Mp4upload";
        if (lower.contains("streamtape")) return "Streamtape";
        if (lower.contains("dood")) return "Doodstream";
        if (lower.contains("mega")) return "Mega";
        if (lower.contains("ok.ru")) return "OK.ru";
        if (lower.contains("jkdesu")) return "Desu";
        if (lower.contains("jkmagi")) return "Magi";

        return "Servidor";
    }

    // ================== CLASE AUXILIAR ==================

    public static class EpisodeData {
        public String titulo = "";
        public String sinopsis = "";
        public List<Server> servers = new ArrayList<>();
    }
}