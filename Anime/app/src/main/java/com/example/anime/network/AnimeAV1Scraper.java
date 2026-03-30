package com.example.anime.network;

import android.util.Log;

import com.example.anime.models.AnimeItem;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AnimeAV1Scraper {

    private static final String TAG = "AnimeAV1Scraper";
    private static final String BASE_URL = "https://animeav1.com/";
    private static final String CATALOGO_URL = "https://animeav1.com/catalogo";
    private static final String FUENTE = "animeav1";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final int TIMEOUT_MS = 15_000;

    // 1. Obtener animes por género
    public static List<AnimeItem> fetchByGenre(String genreSlug, int page, int maxItems) throws IOException {
        List<AnimeItem> items = new ArrayList<>();

        String url = CATALOGO_URL;
        if (genreSlug != null && !genreSlug.isEmpty()) {
            url += "?genre=" + genreSlug;
            if (page > 1) url += "&page=" + page;
        } else if (page > 1) {
            url += "?page=" + page;
        }

        Log.d(TAG, "fetchByGenre: " + url);

        Document doc = Jsoup.connect(url)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .get();

        Elements articles = doc.select("article.group\\/item");

        for (Element article : articles) {
            if (items.size() >= maxItems) break;

            Element link = article.selectFirst("a.absolute.inset-0");
            if (link == null) continue;

            String detailUrl = link.absUrl("href");
            if (detailUrl.isEmpty()) continue;

            Element img = article.selectFirst("img.aspect-poster");
            String imageUrl = null;
            if (img != null) {
                imageUrl = img.attr("src");
                if (imageUrl.isEmpty()) imageUrl = img.attr("data-src");
            }

            Element titleEl = article.selectFirst("h3.line-clamp-2");
            String titulo = titleEl != null ? titleEl.text().trim() : "";
            if (titulo.isEmpty()) continue;

            AnimeItem item = new AnimeItem(titulo, "", imageUrl, detailUrl, 0);
            item.setAnime(true);
            item.setFuente(FUENTE);
            items.add(item);

            Log.d(TAG, "Found: " + titulo);
        }

        Log.d(TAG, "fetchByGenre total: " + items.size());
        return items;
    }

    public static List<AnimeItem> fetchLatinoAnimes(int maxItems) throws IOException {
        List<AnimeItem> allItems = fetchByGenre("", 1, maxItems * 2);
        List<AnimeItem> latinoItems = new ArrayList<>();
        for (AnimeItem item : allItems) {
            if (latinoItems.size() >= maxItems) break;
            try {
                if (hasSpanishAudio(item.getDetailUrl())) {
                    item.setDublado(true);
                    latinoItems.add(item);
                }
            } catch (Exception e) {
                Log.w(TAG, "Error checking audio for " + item.getTitulo());
            }
        }
        return latinoItems;
    }

    // 2. Detalle del anime
    public static AnimeDetail getAnimeDetail(String animeUrl) throws IOException {
        Log.d(TAG, "getAnimeDetail: " + animeUrl);

        Document doc = Jsoup.connect(animeUrl)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .get();

        AnimeDetail detail = new AnimeDetail();

        Element titleEl = doc.selectFirst("h1.text-2xl.font-bold");
        if (titleEl != null) {
            detail.setTitle(titleEl.text().trim());
        } else {
            Element titleEl2 = doc.selectFirst(".text-lead.text-2xl.font-bold");
            if (titleEl2 != null) detail.setTitle(titleEl2.text().trim());
        }

        Element synopsisEl = doc.selectFirst(".entry.text-lead");
        if (synopsisEl != null) {
            detail.setDescription(synopsisEl.text().trim());
        }

        Element posterImg = doc.selectFirst("img.aspect-poster");
        if (posterImg != null) {
            String poster = posterImg.attr("src");
            if (poster.isEmpty()) poster = posterImg.attr("data-src");
            detail.setPoster(poster);
        }

        List<Episode> episodes = new ArrayList<>();
        Element episodesContainer = doc.selectFirst("#episodes-list");
        if (episodesContainer != null) {
            Elements episodeLinks = episodesContainer.select("a[href*='/media/']");
            for (Element epLink : episodeLinks) {
                String href = epLink.absUrl("href");
                String epNumber = epLink.text().trim();
                Episode ep = new Episode();
                ep.setDetailUrl(href);
                ep.setEpisodeNumber(epNumber);
                ep.setTitle("Episodio " + epNumber);
                try {
                    ep.setEpisodeNumberInt(Integer.parseInt(epNumber));
                } catch (Exception ignored) {}
                episodes.add(ep);
            }
        }

        if (episodes.isEmpty()) {
            Elements allLinks = doc.select("a[href*='/media/']");
            Set<String> seen = new HashSet<>();
            for (Element link : allLinks) {
                String href = link.absUrl("href");
                if (href.contains("/media/") && !href.contains("/catalogo") && !seen.contains(href)) {
                    seen.add(href);
                    String text = link.text().trim();
                    String epNum = text.replaceAll("[^0-9]", "");
                    if (!epNum.isEmpty()) {
                        Episode ep = new Episode();
                        ep.setDetailUrl(href);
                        ep.setEpisodeNumber(epNum);
                        ep.setTitle("Episodio " + epNum);
                        try {
                            ep.setEpisodeNumberInt(Integer.parseInt(epNum));
                        } catch (Exception ignored) {}
                        episodes.add(ep);
                    }
                }
            }
        }

        episodes.sort((a, b) -> Integer.compare(a.getEpisodeNumberInt(), b.getEpisodeNumberInt()));

        Season season = new Season("Episodios");
        season.setEpisodes(episodes);
        List<Season> seasons = new ArrayList<>();
        seasons.add(season);
        detail.setSeasons(seasons);

        boolean hasDub = doc.html().contains("ic-dub") || doc.html().contains("DUB");
        detail.setHasLatino(hasDub);

        Log.d(TAG, "getAnimeDetail: " + episodes.size() + " episodes");
        return detail;
    }

    // 3. Datos del episodio
    public static JKAnimeScraper.EpisodeData getEpisodeData(String episodeUrl) throws IOException {
        Log.d(TAG, "getEpisodeData: " + episodeUrl);

        Document doc = Jsoup.connect(episodeUrl)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .get();

        JKAnimeScraper.EpisodeData data = new JKAnimeScraper.EpisodeData();

        Element titleEl = doc.selectFirst("h1.text-lead");
        if (titleEl != null) data.titulo = titleEl.text().trim();

        List<Server> servers = new ArrayList<>();

        Element iframe = doc.selectFirst("iframe[src*='player']");
        if (iframe != null) {
            String src = iframe.absUrl("src");
            if (!src.isEmpty()) {
                servers.add(new Server("Reproductor", src));
                Log.d(TAG, "Found player iframe: " + src);
            }
        }

        // Parsear servidores del script (contiene SUB/DUB)
        parseServersFromScript(doc.html(), servers);

        // Si no hay servidores del script, parsear del HTML
        if (servers.size() <= 1) { // Solo el reproductor o ninguno
            parseServersFromHTML(doc.html(), servers);
        }

        data.servers = servers;
        data.isLatino = hasSpanishAudioFromHTML(doc.html());

        Log.d(TAG, "getEpisodeData: Found " + servers.size() + " servers");
        return data;
    }

    // 4. Búsqueda
    public static List<AnimeItem> searchAnime(String query) throws IOException {
        List<AnimeItem> results = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        String encoded = URLEncoder.encode(query.trim(), "UTF-8");
        String searchUrl = CATALOGO_URL + "?search=" + encoded;

        Document doc = Jsoup.connect(searchUrl)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .get();

        Elements articles = doc.select("article.group\\/item");

        for (Element article : articles) {
            if (results.size() >= 30) break;
            Element link = article.selectFirst("a.absolute.inset-0");
            if (link == null) continue;
            String url = link.absUrl("href");
            if (url.isEmpty() || seen.contains(url)) continue;
            seen.add(url);
            Element img = article.selectFirst("img.aspect-poster");
            String image = img != null ? img.attr("src") : "";
            Element titleEl = article.selectFirst("h3.line-clamp-2");
            String titulo = titleEl != null ? titleEl.text().trim() : "";
            if (titulo.isEmpty()) continue;
            AnimeItem item = new AnimeItem(titulo, "", image, url, 0);
            item.setAnime(true);
            item.setFuente(FUENTE);
            results.add(item);
        }

        return results;
    }

    // 5. Helpers
    private static void parseServersFromHTML(String html, List<Server> servers) {
        Pattern urlPattern = Pattern.compile(
                "(?:https?://[^\"'\\s]*?(?:streamtape|mp4upload|pixeldrain|mega\\.nz|zilla-networks|player\\.zilla)[^\"'\\s<>]+)",
                Pattern.CASE_INSENSITIVE);
        Matcher urlMatcher = urlPattern.matcher(html);
        Set<String> seenUrls = new HashSet<>();

        while (urlMatcher.find()) {
            String url = urlMatcher.group();
            if (!seenUrls.contains(url)) {
                seenUrls.add(url);
                String serverName = getServerName(url);
                if (!serverName.equals("Servidor")) {
                    servers.add(new Server(serverName, url));
                    Log.d(TAG, "Found server URL: " + serverName + " -> " + url);
                }
            }
        }
    }

    private static void parseServersFromScript(String html, List<Server> servers) {
        // Patrón CORREGIDO para encontrar los embeds
        Pattern jsonPattern = Pattern.compile(
                "embeds:\\{SUB:\\[(.*?)\\],DUB:\\[(.*?)\\]\\}",
                Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        Matcher m = jsonPattern.matcher(html);

        if (m.find()) {
            String subEmbeds = m.group(1);
            String dubEmbeds = m.group(2);
            Log.d(TAG, "========== FOUND EMBEDS ==========");
            Log.d(TAG, "SUB embeds length: " + (subEmbeds != null ? subEmbeds.length() : 0));
            Log.d(TAG, "DUB embeds length: " + (dubEmbeds != null ? dubEmbeds.length() : 0));

            // Parsear SUB embeds (japonés)
            if (subEmbeds != null && !subEmbeds.isEmpty()) {
                parseEmbedsFromString(subEmbeds, servers, "SUB");
            }
            // Parsear DUB embeds (español latino)
            if (dubEmbeds != null && !dubEmbeds.isEmpty()) {
                parseEmbedsFromString(dubEmbeds, servers, "DUB");
            }
            Log.d(TAG, "==================================");
        } else {
            Log.d(TAG, "No embeds found in script - trying alternative pattern");
            // Patrón alternativo para cuando los embeds están en otro formato
            parseServersFromAlternativePattern(html, servers);
        }
    }

    private static void parseServersFromAlternativePattern(String html, List<Server> servers) {
        // Buscar patrones como: {server:"HLS",url:"https://..."}
        Pattern altPattern = Pattern.compile(
                "\\{server:\"([^\"]+)\",url:\"([^\"]+)\"\\}",
                Pattern.CASE_INSENSITIVE);
        Matcher m = altPattern.matcher(html);

        Set<String> seenUrls = new HashSet<>();
        int count = 0;

        while (m.find()) {
            String server = m.group(1);
            String url = m.group(2);
            if (url != null && !url.isEmpty() && !seenUrls.contains(url)) {
                seenUrls.add(url);
                count++;
                // Intentar detectar si es DUB o SUB por el contexto
                String context = html.substring(Math.max(0, m.start() - 200), Math.min(html.length(), m.end() + 200));
                boolean isDub = context.contains("DUB") || context.contains("ic-dub");
                boolean isSub = context.contains("SUB") || context.contains("ic-sub");

                String serverName;
                if (isDub) {
                    serverName = server + " (Español Latino)";
                    Log.d(TAG, "✅ Found DUB server (alt): " + server + " -> " + url);
                } else if (isSub) {
                    serverName = server + " (Japonés Subtitulado)";
                    Log.d(TAG, "✅ Found SUB server (alt): " + server + " -> " + url);
                } else {
                    // Si no se puede determinar, lo dejamos sin etiqueta
                    serverName = server;
                    Log.d(TAG, "Found server (alt): " + server + " -> " + url);
                }
                servers.add(new Server(serverName, url));
            }
        }
        Log.d(TAG, "Found " + count + " servers via alternative pattern");
    }

    private static void parseEmbedsFromString(String embedStr, List<Server> servers, String lang) {
        // Patrón CORREGIDO para extraer server y url de los embeds
        Pattern embedPattern = Pattern.compile(
                "server:\"([^\"]+)\",url:\"([^\"]+)\"",
                Pattern.CASE_INSENSITIVE);
        Matcher m = embedPattern.matcher(embedStr);

        int count = 0;
        while (m.find()) {
            String server = m.group(1);
            String url = m.group(2);
            if (url != null && !url.isEmpty()) {
                count++;
                String serverName;
                if ("DUB".equalsIgnoreCase(lang)) {
                    serverName = server + " (Español Latino)";
                    Log.d(TAG, "✅ Found DUB server: " + server + " -> " + url);
                } else {
                    serverName = server + " (Japonés Subtitulado)";
                    Log.d(TAG, "✅ Found SUB server: " + server + " -> " + url);
                }
                servers.add(new Server(serverName, url));
            }
        }
        Log.d(TAG, "Parsed " + count + " servers from " + lang + " embeds");
    }

    private static String getServerName(String url) {
        if (url == null) return "Servidor";
        String lower = url.toLowerCase();

        if (lower.contains("zilla-networks") || lower.contains("player.zilla")) return "Zilla Player";
        if (lower.contains("pixeldrain")) return "PixelDrain";
        if (lower.contains("mega.nz")) return "Mega";
        if (lower.contains("mp4upload")) return "MP4Upload";
        if (lower.contains("streamtape")) return "StreamTape";
        if (lower.contains("dood")) return "DoodStream";

        return "Servidor";
    }

    private static boolean hasSpanishAudio(String detailUrl) throws IOException {
        Document doc = Jsoup.connect(detailUrl)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .get();
        return hasSpanishAudioFromHTML(doc.html());
    }

    private static boolean hasSpanishAudioFromHTML(String html) {
        return html.contains("ic-dub") || html.contains("DUB") ||
                html.toLowerCase().contains("español latino") ||
                html.toLowerCase().contains("doblaje");
    }




    public static int getTotalPages(String genreSlug) throws IOException {
        String url = CATALOGO_URL;
        if (genreSlug != null && !genreSlug.isEmpty()) {
            url += "?genre=" + genreSlug;
        }

        Document doc = Jsoup.connect(url)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .get();

        int maxPage = 1;

        Elements pageLinks = doc.select("a[href*='page=']");
        for (Element link : pageLinks) {
            String href = link.attr("href");
            Matcher m = Pattern.compile("page=(\\d+)").matcher(href);
            if (m.find()) {
                try {
                    int page = Integer.parseInt(m.group(1));
                    if (page > maxPage) maxPage = page;
                } catch (Exception ignored) {}
            }
        }

        Element paginationText = doc.selectFirst(".flex.flex-wrap.gap-2");
        if (paginationText != null) {
            Matcher m = Pattern.compile("de (\\d+)").matcher(paginationText.text());
            if (m.find()) {
                try {
                    int totalRecords = Integer.parseInt(m.group(1));
                    int totalPages = (int) Math.ceil(totalRecords / 20.0);
                    if (totalPages > maxPage) maxPage = totalPages;
                } catch (Exception ignored) {}
            }
        }

        return maxPage;
    }



}