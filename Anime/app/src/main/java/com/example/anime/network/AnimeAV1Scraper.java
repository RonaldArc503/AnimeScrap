package com.example.anime.network;

import android.util.Log;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AudioLanguage;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.models.Server;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.io.Serializable;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AnimeAV1Scraper implements AnimeSource {

    private static final String TAG = "AnimeAV1Scraper";
    private static final String BASE_URL = "https://animeav1.com/";
    private static final String CATALOGO_URL = "https://animeav1.com/catalogo";
    private static final String FUENTE = "animeav1";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final int TIMEOUT_MS = 15_000;

    private static final Pattern PATTERN_PROBE_DUB = Pattern.compile("\"?DUB\"?\\s*:\\s*\\[([^\\]]+)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_PROBE_SUB = Pattern.compile("\"?SUB\"?\\s*:\\s*\\[([^\\]]+)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_STATUS = Pattern.compile("status\\s*:\\s*(\\d+)");
    private static final Pattern PATTERN_EPISODE_URL_NUM = Pattern.compile("/(\\d+)$");
    private static final Pattern PATTERN_EPISODE_START = Pattern.compile("\"?episode\"?\\s*:\\s*\\{", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_EMBEDS_START = Pattern.compile("\"?embeds\"?\\s*:\\s*\\{", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_LANG_ARRAY = Pattern.compile("\"?(SUB|DUB)\"?\\s*:\\s*\\[", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_SERVER_OBJ = Pattern.compile(
            "(?:\"?server\"?\\s*:\\s*\"([^\"]+)\"\\s*[,:]\\s*\"?url\"?\\s*:\\s*\"([^\"]+)\")|" +
            "(?:\"?url\"?\\s*:\\s*\"([^\"]+)\"\\s*[,:]\\s*\"?server\"?\\s*:\\s*\"([^\"]+)\")",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_SERVERS_HTML = Pattern.compile(
            "(?:(?:https?:)?//[^\"'\\s]*?(?:streamtape|mp4upload|pixeldrain|mega\\.nz|zilla-networks|player\\.zilla)[^\"'\\s<>]+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_EMBEDS_BLOCK = Pattern.compile("embeds\\s*:\\s*\\{(.*?)\\}", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_LANG_BLOCK = Pattern.compile("(SUB|DUB)\\s*:\\s*\\[(.*?)\\]", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_EMBED_ITEM = Pattern.compile("server:\"([^\"]+)\",\\s*url:\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_PAGE_NUM = Pattern.compile("page=(\\d+)");
    private static final Pattern PATTERN_EPISODES_ARRAY = Pattern.compile("\"?episodes\"?\\s*:\\s*\\[(.*?)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_EPISODE_NUMBER_ITEM = Pattern.compile("\\{[^}]*?\"?number\"?\\s*:\\s*(\\d+)[^}]*?\\}", Pattern.CASE_INSENSITIVE);

    public static class AudioProbeResult implements Serializable {
        public final boolean hasDub;
        public final boolean hasSub;
        public final String badgeText; // "Dob | Sub", "Dob", "Sub"

        public AudioProbeResult(boolean hasDub, boolean hasSub) {
            this.hasDub = hasDub;
            this.hasSub = hasSub;
            if (hasDub && hasSub) {
                this.badgeText = "Dob | Sub";
            } else if (hasDub) {
                this.badgeText = "Dob";
            } else {
                this.badgeText = "Sub";
            }
        }
    }

    /**
     * Inspecciona rápidamente el primer episodio de un anime para determinar si cuenta con
     * doblaje (DUB), subtítulos (SUB) o ambos.
     */
    public static AudioProbeResult probeAudioForAnime(String animeOrEpisodeUrl) {
        if (animeOrEpisodeUrl == null || animeOrEpisodeUrl.trim().isEmpty()) {
            return new AudioProbeResult(false, true);
        }
        String targetUrl = animeOrEpisodeUrl.trim();
        if (!targetUrl.matches(".*/\\d+/?$")) {
            targetUrl = targetUrl.replaceAll("/+$", "") + "/1";
        }

        try {
            Document doc = connect(targetUrl).timeout(7000).get();
            String html = doc.html();
            if (html == null || html.isEmpty()) {
                return new AudioProbeResult(false, true);
            }

            boolean hasDub = false;
            boolean hasSub = false;

            Matcher dubMatcher = PATTERN_PROBE_DUB.matcher(html);
            if (dubMatcher.find()) {
                String dubContent = dubMatcher.group(1).trim();
                if (dubContent.length() > 5 && dubContent.contains("url")) {
                    hasDub = true;
                }
            }

            Matcher subMatcher = PATTERN_PROBE_SUB.matcher(html);
            if (subMatcher.find()) {
                String subContent = subMatcher.group(1).trim();
                if (subContent.length() > 5 && subContent.contains("url")) {
                    hasSub = true;
                }
            }

            if (!hasDub && !hasSub) {
                if (html.contains("DUB:[") || html.contains("\"DUB\":[")) hasDub = true;
                if (html.contains("SUB:[") || html.contains("\"SUB\":[")) hasSub = true;
            }

            if (!hasDub && !hasSub) {
                hasSub = true;
            }

            Log.d(TAG, "probeAudioForAnime [" + targetUrl + "]: hasDub=" + hasDub + ", hasSub=" + hasSub);
            return new AudioProbeResult(hasDub, hasSub);
        } catch (Exception e) {
            Log.w(TAG, "Error probing audio for " + targetUrl + ": " + e.getMessage());
            return new AudioProbeResult(false, true);
        }
    }

    /**
     * Modelo propio de episodio para desacoplar este scraper de JKAnime.
     */
    public static class EpisodeData {
        public String titulo;
        public List<Server> servers;
        public List<AudioLanguage> availableLanguages = new ArrayList<>();
        public int dubServerCount = 0;
        public int subServerCount = 0;
    }

    @Override
    public List<AnimeItem> fetchByGenre(String genre, int page) throws IOException {
        return fetchByGenre(genre, page, 30);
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
            mapped.availableLanguages = data.availableLanguages != null ? data.availableLanguages : mapped.availableLanguages;
        }
        return mapped;
    }

    @Override
    public List<AnimeItem> search(String query) throws IOException {
        return searchAnime(query);
    }

    // ================================================================
    //  1. Fetch por genero
    // ================================================================
    public static List<AnimeItem> fetchByGenre(String genreSlug, int page, int maxItems) throws IOException {
        return fetchCatalog(catalogUrl(genreSlug, null, page), maxItems);
    }

    public static List<AnimeItem> fetchByCategory(String categorySlug, int page, int maxItems) throws IOException {
        return fetchCatalog(catalogUrl(null, categorySlug, page), maxItems);
    }

    static String catalogUrl(String genreSlug, String categorySlug, int page) {
        okhttp3.HttpUrl.Builder url = okhttp3.HttpUrl.get(CATALOGO_URL).newBuilder();
        if (genreSlug != null && !genreSlug.isEmpty()) url.addQueryParameter("genre", genreSlug);
        if (categorySlug != null && !categorySlug.isEmpty()) url.addQueryParameter("category", categorySlug);
        if (page > 1) url.addQueryParameter("page", String.valueOf(page));
        return url.build().toString();
    }

    private static List<AnimeItem> fetchCatalog(String url, int maxItems) throws IOException {
        return parseCatalogItems(connect(url).ignoreHttpErrors(false).get(), maxItems);
    }

    static List<AnimeItem> parseCatalogItems(Document doc, int maxItems) {
        List<AnimeItem> items = new ArrayList<>();
        for (Element article : doc.select("article.group\\/item")) {
            if (items.size() >= maxItems) break;
            AnimeItem item = parseCatalogItem(article);
            if (item != null) items.add(item);
        }
        return items;
    }

    public static List<AnimeItem> fetchLatinoAnimes(int maxItems) throws IOException {
        List<AnimeItem> latinoItems = new ArrayList<>();

        Document doc = connect(CATALOGO_URL).get();

        Elements articles = doc.select("article.group\\/item");
        List<AnimeItem> uncertainItems = new ArrayList<>();

        for (Element article : articles) {
            if (latinoItems.size() >= maxItems) break;

            AnimeItem item = parseCatalogItem(article);
            if (item == null) continue;

            if (hasSpanishAudioFromHTML(article.html())) {
                item.setDublado(true);
                latinoItems.add(item);
            } else {
                uncertainItems.add(item);
            }
        }

        for (AnimeItem item : uncertainItems) {
            if (latinoItems.size() >= maxItems) break;
            try {
                if (hasSpanishAudio(item.getDetailUrl())) {
                    item.setDublado(true);
                    latinoItems.add(item);
                }
            } catch (Exception e) {
                Log.w(TAG, "Error checking audio for " + item.getTitulo(), e);
            }
        }

        Log.d(TAG, "fetchLatinoAnimes total: " + latinoItems.size());
        return latinoItems;
    }

    // ================================================================
    //  2. Detalle del anime (con relacionados)
    // ================================================================
    public static String fetchPoster(String animeUrl) throws IOException {
        Document doc = connect(animeUrl).get();
        Element image = doc.selectFirst("img.aspect-poster");
        if (image == null) return "";
        String poster = image.absUrl("src");
        return poster.isEmpty() ? image.absUrl("data-src") : poster;
    }

    public static AnimeDetail getAnimeDetail(String animeUrl) throws IOException {
        Log.d(TAG, "getAnimeDetail: " + animeUrl);

        Document doc = connect(animeUrl).get();
        return parseAnimeDetail(doc, animeUrl);
    }

    static AnimeDetail parseAnimeDetail(Document doc, String animeUrl) {
        String mediaScript = "";
        com.google.gson.JsonObject mediaPayload = null;

        AnimeDetail detail = new AnimeDetail();

        Element titleEl = doc.selectFirst("h1.text-2xl.font-bold");
        if (titleEl != null) {
            detail.setTitle(titleEl.text().trim());
        } else {
            Element titleEl2 = doc.selectFirst(".text-lead.text-2xl.font-bold");
            if (titleEl2 != null) detail.setTitle(titleEl2.text().trim());
        }

        Matcher mediaStart = Pattern.compile("\\bmedia\\s*:\\s*\\{").matcher(doc.html());
        while (mediaStart.find()) {
            try {
                String body = extractBalancedBraces(doc.html(), mediaStart.end() - 1);
                com.google.gson.JsonObject payload = com.google.gson.JsonParser.parseString("{" + body + "}").getAsJsonObject();
                if (!payload.has("title") || !com.example.anime.completion.AnimeSeasonIdentity.matches(detail.getTitle(), payload.get("title").getAsString())) continue;
                if (payload.has("slug") && !animeUrl.replaceAll("/+$", "").endsWith("/" + payload.get("slug").getAsString())) continue;
                mediaScript = body;
                mediaPayload = payload;
                break;
            } catch (RuntimeException invalidPayload) { /* Ignore unrelated or unsupported script objects. */ }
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

        // Extraer estado del anime (En emisión / Finalizado)
        try {
            String status = null;
            // 1. Del script de SvelteKit: "status": 2 (En emisión), 1 (Finalizado)
            if (mediaPayload != null && mediaPayload.has("status") && !mediaPayload.get("status").isJsonNull()) {
                String code = mediaPayload.get("status").getAsString();
                if ("2".equals(code)) {
                    status = "En emisión";
                } else if ("1".equals(code)) {
                    status = "Finalizado";
                }
            }
            // 2. Del HTML / badges visuales
            if (status == null) {
                Element badge = doc.selectFirst("span:matchesOwn((?i)En emisi[oó]n), span:matchesOwn((?i)Finalizado)");
                if (badge != null) {
                    String badgeText = badge.text().toLowerCase();
                    if (badgeText.contains("emisi")) {
                        status = "En emisión";
                    } else if (badgeText.contains("finaliz")) {
                        status = "Finalizado";
                    }
                }
            }
            if (status != null) {
                detail.setStatusText(status);
                detail.setProviderStatus(status);
                Log.d(TAG, "AnimeAV1 status extraído: " + status);
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extrayendo status en AnimeAV1: " + e.getMessage());
        }

        List<AnimeDetail.RelatedAnime> relatedList = new ArrayList<>();
        Element relatedSection = null;
        Elements sections = doc.select("section");
        for (Element section : sections) {
            Element header = section.selectFirst("header h2");
            if (header != null && header.text().trim().equalsIgnoreCase("Relacionados")) {
                relatedSection = section;
                break;
            }
        }

        if (relatedSection != null) {
            Elements relatedDivs = relatedSection.select("div.group\\/item");
            Log.d(TAG, "Found " + relatedDivs.size() + " related divs");
            
            for (Element div : relatedDivs) {
                Element article = div.selectFirst("article");
                if (article == null) continue;
                Element link = article.selectFirst("a");
                if (link == null) continue;
                String relUrl = link.absUrl("href");
                if (relUrl.isEmpty()) continue;
                Element yearEl = div.selectFirst(".bg-edge\\/80, .rounded.px-2");
                int relYear = 0;
                if (yearEl != null) {
                    try {
                        relYear = Integer.parseInt(yearEl.text().trim());
                    } catch (Exception e) {
                        Log.w(TAG, "No se pudo parsear ano relacionado: " + yearEl.text(), e);
                    }
                }
                Element relTitleEl = article.selectFirst("h3");
                String relTitle = relTitleEl != null ? relTitleEl.text().trim() : "";
                if (relTitle.isEmpty()) continue;
                Element typeEl = article.selectFirst("span.text-xs");
                String relType = typeEl != null ? mapRelationType(typeEl.text().trim()) : "other";
                Element relImg = article.selectFirst("img");
                String relPoster = relImg != null ? relImg.attr("src") : "";
                if (relPoster.isEmpty() && relImg != null) relPoster = relImg.attr("data-src");
                AnimeDetail.RelatedAnime related = new AnimeDetail.RelatedAnime(relTitle, relType, relPoster, relUrl);
                related.setYear(relYear);
                relatedList.add(related);
                Log.d(TAG, "Related found: " + relTitle + " [" + relType + "] (" + relYear + ") -> " + relUrl);
            }
        }

        detail.setRelated(relatedList);
        Log.d(TAG, "Total related: " + relatedList.size());

        List<Episode> episodes = new ArrayList<>();
        parseEpisodesFromSvelteKitScript(mediaScript, animeUrl, detail.getPoster(), episodes);
        if (mediaPayload != null && mediaPayload.has("episodesCount") && !mediaPayload.get("episodesCount").isJsonNull()) {
            detail.setDeclaredEpisodeCount(mediaPayload.get("episodesCount").getAsInt());
        }

        if (episodes.isEmpty()) {
            Element episodesContainer = doc.selectFirst("#episodes-list");
        if (episodesContainer != null) {
            Elements episodeLinks = episodesContainer.select("a[href*='/media/']");
            for (Element epLink : episodeLinks) {
                String href = epLink.absUrl("href");
                String epNumber = epLink.text().trim();
                Episode ep = new Episode();
                ep.setDetailUrl(href);
                try {
                    ep.setEpisodeNumberInt(Integer.parseInt(epNumber));
                } catch (Exception e) {
                    Log.w(TAG, "No se pudo parsear numero de episodio: " + epNumber, e);
                }
                episodes.add(ep);
            }
        }

        } // close if episodesContainer

        if (episodes.isEmpty()) {
            Elements allLinks = doc.select("a[href*='/media/']");
            Set<String> seen = new HashSet<>();
            for (Element link : allLinks) {
                String href = link.absUrl("href");
                if (href.contains("/media/") && !href.contains("/catalogo") && !seen.contains(href)) {
                    seen.add(href);
                    Matcher m = PATTERN_EPISODE_URL_NUM.matcher(href.replaceAll("/$", ""));
                    String epNum = "";
                    if (m.find()) epNum = m.group(1);
                    if (epNum.isEmpty()) {
                        epNum = link.text().trim().replaceAll("[^0-9]", "");
                    }
                    if (!epNum.isEmpty()) {
                        Episode ep = new Episode();
                        ep.setDetailUrl(href);
                        ep.setEpisodeNumber(epNum);
                        ep.setTitle("Episodio " + epNum);
                        ep.setThumbnail(resolveEpisodeThumbnail(link, detail.getPoster()));
                        try {
                            ep.setEpisodeNumberInt(Integer.parseInt(epNum));
                        } catch (Exception e) {
                            Log.w(TAG, "No se pudo parsear numero de episodio fallback: " + epNum, e);
                        }
                        episodes.add(ep);
                    }
                }
            }
        }

        episodes.sort((a, b) -> Integer.compare(a.getEpisodeNumberInt(), b.getEpisodeNumberInt()));
        applyEpisodeThumbnailFallback(episodes, detail.getPoster());

        Season season = new Season("Episodios");
        season.setEpisodes(episodes);
        List<Season> seasons = new ArrayList<>();
        seasons.add(season);
        detail.setSeasons(seasons);
        detail.setCatalogFetchedAt(System.currentTimeMillis());

        boolean hasDub = doc.html().contains("ic-dub") || doc.html().contains("DUB");
        detail.setHasLatino(hasDub);

        Log.d(TAG, "getAnimeDetail done: " + episodes.size() + " eps, " + relatedList.size() + " related");
        return detail;
    }

    private static String mapRelationType(String text) {
        if (text == null) return "other";
        switch (text.toLowerCase().trim()) {
            case "precuela":             return "prequel";
            case "secuela":              return "sequel";
            case "historia alternativa": return "side_story";
            case "spin-off":             return "spin_off";
            case "resumen":              return "summary";
            default:                     return text.toLowerCase();
        }
    }

    // ================================================================
    //  3. Datos del episodio
    // ================================================================
    public static EpisodeData getEpisodeData(String episodeUrl) throws IOException {
        Log.d(TAG, "getEpisodeData: " + episodeUrl);

        Document doc = HumanRequestExecutor.getDocument(connect(episodeUrl));

        EpisodeData data = new EpisodeData();

        Element titleEl = doc.selectFirst("h1.text-lead");
        if (titleEl != null) data.titulo = titleEl.text().trim();

        List<Server> servers = new ArrayList<>();

        String html = doc.html();
        parseServersFromScriptImproved(html, servers);
        if (servers.isEmpty()) {
            parseServersFromHTML(html, servers);
        }

        if (servers.isEmpty()) {
            Element iframe = doc.selectFirst("iframe[src*='player']");
            if (iframe != null) {
                String src = normalizeServerUrl(iframe.absUrl("src"));
                if (src.isEmpty()) {
                    src = normalizeServerUrl(iframe.attr("src"));
                }
                if (!src.isEmpty()) {
                    servers.add(new Server("Reproductor", src));
                }
            }
        }

        data.servers = dedupeAndSortServers(servers);
        data.availableLanguages = detectLanguages(html, data.servers);

        int dubCount = 0, subCount = 0;
        for (Server s : data.servers) {
            String n = s.getNombre() != null ? s.getNombre().toLowerCase() : "";
            if (n.contains("latino") || n.contains("doblado") || n.contains("espanol") || n.contains("dub")) dubCount++;
            else subCount++;
        }
        data.dubServerCount = dubCount;
        data.subServerCount = subCount;

        Log.d(TAG, "getEpisodeData: Found " + data.servers.size() + " servers (DUB=" + dubCount + ", SUB=" + subCount + ")");
        return data;
    }

    private static void parseServersFromScriptImproved(String html, List<Server> servers) {
        Matcher epMatcher = PATTERN_EPISODE_START.matcher(html);
        if (!epMatcher.find()) {
            Log.d(TAG, "parseServersImproved: no 'episode' data found, trying fallback");
            parseServersFromScript(html, servers);
            return;
        }

        int searchStart = epMatcher.start();
        Matcher embedsMatcher = PATTERN_EMBEDS_START.matcher(html);
        if (!embedsMatcher.find(searchStart)) {
            embedsMatcher = PATTERN_EMBEDS_START.matcher(html);
            if (!embedsMatcher.find()) {
                Log.d(TAG, "parseServersImproved: no embeds found, trying fallback");
                parseServersFromScript(html, servers);
                return;
            }
        }

        int braceStart = embedsMatcher.end() - 1;
        String embedsContent = extractBalancedBraces(html, braceStart);
        if (embedsContent == null || embedsContent.length() < 10) {
            Log.d(TAG, "parseServersImproved: invalid embeds content, trying fallback");
            parseServersFromScript(html, servers);
            return;
        }

        Log.d(TAG, "parseServersImproved: embedsContent length=" + embedsContent.length());

        Matcher langMatcher = PATTERN_LANG_ARRAY.matcher(embedsContent);

        while (langMatcher.find()) {
            String lang = langMatcher.group(1);
            int arrayStart = langMatcher.end() - 1;
            String arrayContent = extractBalancedBrackets(embedsContent, arrayStart);
            if (arrayContent == null) continue;

            Log.d(TAG, "parseServersImproved: found " + lang + " array, length=" + arrayContent.length());

            Matcher serverMatcher = PATTERN_SERVER_OBJ.matcher(arrayContent);

            int count = 0;
            while (serverMatcher.find()) {
                String serverName = serverMatcher.group(1) != null ? serverMatcher.group(1) : serverMatcher.group(4);
                String rawUrl = serverMatcher.group(2) != null ? serverMatcher.group(2) : serverMatcher.group(3);
                String url = normalizeServerUrl(rawUrl);
                if (url == null || url.isEmpty()) continue;

                if (serverName == null || serverName.trim().isEmpty() || "Servidor".equalsIgnoreCase(serverName.trim())) {
                    serverName = getServerName(url);
                }

                String displayName = "DUB".equalsIgnoreCase(lang)
                        ? serverName + " (Espanol Latino)"
                        : serverName + " (Japones Subtitulado)";
                servers.add(new Server(displayName, url));
                count++;
            }
            Log.d(TAG, "parseServersImproved: parsed " + count + " servers from " + lang);
        }
        
        if (!servers.isEmpty()) {
            Log.d(TAG, "parseServersImproved: DUB count=" +
                    servers.stream().filter(s -> s.getNombre() != null && s.getNombre().toLowerCase().contains("latino")).count() +
                    ", SUB count=" +
                    servers.stream().filter(s -> s.getNombre() != null && s.getNombre().toLowerCase().contains("subtitulado")).count());
        }
    }

    private static String extractBalancedBraces(String text, int braceStart) {
        if (braceStart < 0 || braceStart >= text.length() || text.charAt(braceStart) != '{') return null;
        return extractBalanced(text, braceStart, '{', '}');
    }

    private static String extractBalancedBrackets(String text, int bracketStart) {
        if (bracketStart < 0 || bracketStart >= text.length() || text.charAt(bracketStart) != '[') return null;
        return extractBalanced(text, bracketStart, '[', ']');
    }

    private static String extractBalanced(String text, int start, char open, char close) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        int i = start;

        for (; i < text.length(); i++) {
            char c = text.charAt(i);

            if (escaped) {
                escaped = false;
                continue;
            }

            if (c == '\\') {
                escaped = true;
                continue;
            }

            if (c == '"' && !escaped) {
                inString = !inString;
                continue;
            }

            if (inString) continue;

            if (c == open) depth++;
            else if (c == close) {
                depth--;
                if (depth == 0) {
                    return text.substring(start + 1, i);
                }
            }
        }

        return null;
    }

    // ================================================================
    //  4. Busqueda
    // ================================================================
    public static List<AnimeItem> searchAnime(String query) throws IOException {
        List<AnimeItem> results = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        String encoded = URLEncoder.encode(query.trim(), "UTF-8");
        String searchUrl = CATALOGO_URL + "?search=" + encoded;

        Document doc = connect(searchUrl).get();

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

    // ================================================================
    //  5. Helpers de servidores
    // ================================================================
    private static void parseServersFromHTML(String html, List<Server> servers) {
        Matcher urlMatcher = PATTERN_SERVERS_HTML.matcher(html);
        Set<String> seenUrls = new HashSet<>();

        while (urlMatcher.find()) {
            String url = normalizeServerUrl(urlMatcher.group());
            if (!seenUrls.contains(url)) {
                seenUrls.add(url);
                String serverName = getServerName(url);
                if (!serverName.equals("Servidor")) {
                    servers.add(new Server(serverName, url));
                }
            }
        }
    }

    private static void parseServersFromScript(String html, List<Server> servers) {
        Matcher m = PATTERN_EMBEDS_BLOCK.matcher(html);

        while (m.find()) {
            String block = m.group(1);
            Matcher langMatcher = PATTERN_LANG_BLOCK.matcher(block);
            while (langMatcher.find()) {
                String lang = langMatcher.group(1);
                String embeds = langMatcher.group(2);
                if (embeds != null && !embeds.isEmpty()) {
                    parseEmbedsFromString(embeds, servers, lang.toUpperCase());
                }
            }
        }
    }

    private static void parseEmbedsFromString(String embedStr, List<Server> servers, String lang) {
        Matcher m = PATTERN_EMBED_ITEM.matcher(embedStr);

        while (m.find()) {
            String server = m.group(1);
            String url = normalizeServerUrl(m.group(2));
            if (url != null && !url.isEmpty()) {
                String serverName = "DUB".equalsIgnoreCase(lang)
                        ? server + " (Espanol Latino)"
                        : server + " (Japones Subtitulado)";
                servers.add(new Server(serverName, url));
            }
        }
    }

    public static String getServerName(String url) {
        if (url == null) return "Servidor";
        String lower = url.toLowerCase();
        if (lower.contains("zilla-networks") || lower.contains("player.zilla") || lower.contains(".m3u8")) return "Zilla Player";
        if (lower.contains("voe") || lower.contains("jamesbornmain")) return "Voe";
        if (lower.contains("mp4upload")) return "MP4Upload";
        if (lower.contains("pixeldrain") || lower.contains("pdrain")) return "PixelDrain";
        if (lower.contains("uns.bio") || lower.contains("upnshare")) return "UPNShare";
        if (lower.contains("mega.nz") || lower.contains("mega.io") || lower.contains("mega.co")) return "Mega";
        if (lower.contains("byselapuix") || lower.contains("byse")) return "Byse";
        if (lower.contains("streamtape")) return "StreamTape";
        if (lower.contains("dood")) return "DoodStream";
        if (lower.contains("streamwish") || lower.contains("wishembed")) return "Streamwish";
        if (lower.contains("filemoon") || lower.contains("moonplayer")) return "Filemoon";
        return "Servidor";
    }

    private static boolean hasSpanishAudio(String detailUrl) throws IOException {
        Document doc = connect(detailUrl).get();
        return hasSpanishAudioFromHTML(doc.html());
    }

    private static boolean hasSpanishAudioFromHTML(String html) {
        String lower = html != null ? html.toLowerCase() : "";
        return lower.contains("ic-dub") || lower.contains("dub") ||
                lower.contains("espanol latino") || lower.contains("espanol latino") ||
                lower.contains("doblaje");
    }

    private static List<AudioLanguage> detectLanguages(String html, List<Server> servers) {
        List<AudioLanguage> languages = new ArrayList<>();
        boolean hasSub = false;
        boolean hasDub = false;

        String lower = html != null ? html.toLowerCase() : "";
        if (lower.contains("ic-sub") || lower.contains("sub espanol") || lower.contains("subtitulado")) {
            hasSub = true;
        }

        if (hasSpanishAudioFromHTML(html)) {
            hasDub = true;
        }

        for (Server s : servers) {
            String n = s.getNombre() != null ? s.getNombre().toLowerCase() : "";
            String u = s.getEmbedUrl() != null ? s.getEmbedUrl().toLowerCase() : "";
            if (n.contains("latino") || n.contains("doblado") || n.contains("espanol") || n.contains("dub") || u.contains("dub") || u.contains("latino")) {
                hasDub = true;
            }
            if (n.contains("sub") && !n.contains("latino") && !n.contains("doblado") && !n.contains("espanol") && !n.contains("dub")) {
                hasSub = true;
            }
        }

        if (!hasSub && !hasDub) {
            hasSub = true;
        }

        if (hasSub) {
            languages.add(new AudioLanguage(
                    "ja", "\u65E5\u672C\u8A9E", "Japon\u00E9s (Subtitulado)",
                    com.example.anime.R.drawable.ic_flag_jp,
                    AudioLanguage.Type.SUBBED
            ));
        }
        if (hasDub) {
            languages.add(new AudioLanguage(
                    "es", "Espa\u00F1ol", "Espa\u00F1ol Latino (Doblado)",
                    com.example.anime.R.drawable.ic_flag_mx,
                    AudioLanguage.Type.LATINO
            ));
        }

        return languages;
    }

    private static AnimeItem parseCatalogItem(Element article) {
        Element link = article.selectFirst("a.absolute.inset-0");
        if (link == null) return null;

        String detailUrl = link.absUrl("href");
        if (detailUrl.isEmpty()) return null;

        Element img = article.selectFirst("img.aspect-poster");
        String imageUrl = null;
        if (img != null) {
            imageUrl = img.attr("src");
            if (imageUrl.isEmpty()) imageUrl = img.attr("data-src");
        }

        Element titleEl = article.selectFirst("h3.line-clamp-2");
        String titulo = titleEl != null ? titleEl.text().trim() : "";
        if (titulo.isEmpty()) return null;

        AnimeItem item = new AnimeItem(titulo, "", imageUrl, detailUrl, 0);
        item.setAnime(true);
        item.setFuente(FUENTE);
        return item;
    }

    private static List<Server> dedupeAndSortServers(List<Server> servers) {
        Map<String, Server> byUrl = new LinkedHashMap<>();
        for (Server server : servers) {
            if (server == null) continue;
            String normalizedUrl = normalizeServerUrl(server.getEmbedUrl());
            if (normalizedUrl.isEmpty()) continue;

            byUrl.putIfAbsent(normalizedUrl, new Server(server.getNombre(), normalizedUrl));
        }

        List<Server> sorted = new ArrayList<>(byUrl.values());
        sorted.sort((a, b) -> Integer.compare(getServerPriority(a), getServerPriority(b)));
        return sorted;
    }

    public static int getServerPriority(Server server) {
        if (server == null) return Integer.MAX_VALUE;
        String name = server.getNombre() == null ? "" : server.getNombre().toLowerCase();
        String url = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();

        // 0: HLS / Zilla
        if (name.contains("hls") || url.contains(".m3u8") || url.contains("zilla-networks") || url.contains("player.zilla")) return 0;
        // 1: VOE (secundario - reproducción fluida)
        if (name.contains("voe") || url.contains("voe") || url.contains("jamesbornmain")) return 1;
        // 2: Mp4Upload (tercero)
        if (name.contains("mp4upload") || url.contains("mp4upload")) return 2;
        // 3: PixelDrain
        if (name.contains("pixel") || name.contains("pdrain") || url.contains("pixeldrain")) return 3;
        // 4: UPNShare
        if (name.contains("upnshare") || url.contains("upnshare") || url.contains("uns.bio")) return 4;
        // 5: Mega
        if (name.contains("mega") || url.contains("mega.nz") || url.contains("mega.co") || url.contains("mega.io")) return 5;
        // 10: Otros (Byse, etc.)
        return 10;
    }

    private static String normalizeServerUrl(String url) {
        if (url == null) return "";
        String normalized = url.trim().replace("\\/", "/")
                .replace("player.zilla-networks.com/play/", "player.zilla-networks.com/m3u8/");
        if (normalized.isEmpty()) return "";
        if (normalized.startsWith("//")) {
            normalized = "https:" + normalized;
        }
        return normalized;
    }

    private static void applyEpisodeThumbnailFallback(List<Episode> episodes, String fallbackPoster) {
        if (episodes == null || episodes.isEmpty()) return;
        if (fallbackPoster == null || fallbackPoster.trim().isEmpty()) return;

        String safeFallback = fallbackPoster.trim();
        for (Episode episode : episodes) {
            if (episode == null) continue;
            if (episode.getThumbnail() == null || episode.getThumbnail().trim().isEmpty()) {
                episode.setThumbnail(safeFallback);
            }
        }
    }

    private static String resolveEpisodeThumbnail(Element link, String fallbackPoster) {
        if (link != null) {
            String direct = extractImageFromElement(link);
            if (direct != null && !direct.isEmpty()) return direct;

            Element parent = link.parent();
            int depth = 0;
            while (parent != null && depth < 4) {
                String parentImage = extractImageFromElement(parent);
                if (parentImage != null && !parentImage.isEmpty()) return parentImage;
                parent = parent.parent();
                depth++;
            }
        }

        if (fallbackPoster != null && !fallbackPoster.trim().isEmpty()) {
            return fallbackPoster.trim();
        }
        return null;
    }

    private static String extractImageFromElement(Element element) {
        if (element == null) return null;
        Element img = element.selectFirst("img");
        if (img == null) return null;

        String image = img.absUrl("src");
        if (image.isEmpty()) image = img.absUrl("data-src");
        if (image.isEmpty()) image = img.absUrl("data-lazy-src");
        if (image.isEmpty()) image = img.attr("src");
        if (image.isEmpty()) image = img.attr("data-src");
        if (image.isEmpty()) image = img.attr("data-lazy-src");
        return image.isEmpty() ? null : image;
    }

    public static int getTotalPages(String genreSlug) throws IOException {
        return parseTotalPages(connect(catalogUrl(genreSlug, null, 1)).ignoreHttpErrors(false).get());
    }

    public static int getCategoryTotalPages(String categorySlug) throws IOException {
        return parseTotalPages(connect(catalogUrl(null, categorySlug, 1)).ignoreHttpErrors(false).get());
    }

    static int parseTotalPages(Document doc) {
        int maxPage = 1;
        Elements pageLinks = doc.select("a[href*='page=']");
        for (Element link : pageLinks) {
            Matcher m = PATTERN_PAGE_NUM.matcher(link.attr("href"));
            if (m.find()) {
                try {
                    int page = Integer.parseInt(m.group(1));
                    if (page > maxPage) maxPage = page;
                } catch (Exception e) {
                    Log.w(TAG, "No se pudo parsear page index en: " + link.attr("href"), e);
                }
            }
        }
        return maxPage;
    }

    
    private static void parseEpisodesFromSvelteKitScript(String html, String animeUrl, String posterUrl, List<Episode> episodes) {
        if (html == null || html.isEmpty()) return;
        try {
            Matcher m = PATTERN_EPISODES_ARRAY.matcher(html);
            if (!m.find()) return;

            String arrayContent = m.group(1);
            Matcher itemMatcher = PATTERN_EPISODE_NUMBER_ITEM.matcher(arrayContent);

            String baseUrl = animeUrl != null ? animeUrl.trim().replaceAll("/+$", "") : "";
            Set<Integer> seen = new HashSet<>();

            while (itemMatcher.find()) {
                int epNum = Integer.parseInt(itemMatcher.group(1));
                if (seen.contains(epNum)) continue;
                seen.add(epNum);

                Episode ep = new Episode();
                ep.setEpisodeNumber(String.valueOf(epNum));
                ep.setEpisodeNumberInt(epNum);
                ep.setTitle("Episodio " + epNum);
                ep.setDetailUrl(baseUrl + "/" + epNum);
                if (posterUrl != null && !posterUrl.isEmpty()) {
                    ep.setThumbnail(posterUrl);
                }
                episodes.add(ep);
            }
            Log.d(TAG, "parseEpisodesFromSvelteKitScript: found " + episodes.size() + " episodes from script");
        } catch (Exception e) {
            Log.w(TAG, "Error parsing episodes from script: " + e.getMessage());
        }
    }
    private static org.jsoup.Connection connect(String url) {
        return HumanRequestExecutor.buildConnection(url, USER_AGENT, TIMEOUT_MS, BASE_URL);
    }
}
