package com.example.anime.network;

import android.util.Log;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import java.util.ArrayList;
import java.util.List;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.example.anime.models.VideoServer;

/**
 * Extrae URLs de video directo desde páginas de latinoyt.com
 *
 * FIX BUG 1: extractUrlFromDecodedHtml ahora recibe la URL base del episodio
 * para resolver correctamente URLs relativas como "/new/play/one.php?..."
 * que antes generaban "https:///new/play/..." (host vacío → crash en Jsoup).
 */
public class LatinoYTVideoExtractor {
    private static final String TAG = "LatinoYTVideoExtractor";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36";
    private static final int TIMEOUT_MS = 15000;

    private static final Pattern PATTERN_HTTP_FALLBACK = Pattern.compile("https?://[^\\s\"'<>]+");
    private static final Pattern PATTERN_SRC_HREF = Pattern.compile("(?:src|href)\\s*=\\s*[\"']?(https?://[^\"'\\s)]+)");
    private static final Pattern PATTERN_OPTION = Pattern.compile(
            "<option[^>]*value=\"([^\"]+)\"[^>]*>(.*?)</option>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern PATTERN_HTML_TAGS = Pattern.compile("<[^>]+>");
    private static final Pattern PATTERN_WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern PATTERN_SRC = Pattern.compile("src\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_MOON_HREF = Pattern.compile("href\\s*=\\s*[\"']([^\"']*filemoon[^\"']*)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_HREF = Pattern.compile("href\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern[] SCRIPT_PATTERNS = {
            Pattern.compile("\"url\"\\s*:\\s*[\"']([^\"']+\\.mp4[^\"']*)[\"']", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\"src\"\\s*:\\s*[\"']([^\"']+\\.mp4[^\"']*)[\"']", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\"file\"\\s*:\\s*[\"']([^\"']+\\.mp4[^\"']*)[\"']", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\"videoUrl\"\\s*:\\s*[\"']([^\"']+\\.mp4[^\"']*)[\"']", Pattern.CASE_INSENSITIVE),
            Pattern.compile("src\\s*=\\s*[\"']([^\"']+\\.mp4[^\"']*)[\"']", Pattern.CASE_INSENSITIVE),
            Pattern.compile("https?://[^\\s\"'<>]+\\.mp4[^\\s\"'<>]*", Pattern.CASE_INSENSITIVE),
            Pattern.compile("https?://[^\\s\"'<>]+\\.m3u8[^\\s\"'<>]*", Pattern.CASE_INSENSITIVE),
            Pattern.compile("https?://[^\\s\"'<>]*streaming[^\\s\"'<>]*?m3u8", Pattern.CASE_INSENSITIVE)
    };

    /**
     * Extrae la URL de reproducción de un episodio de latinoyt.com
     * Retorna la primera URL disponible
     */
    public static String extractVideoUrl(String episodeUrl) throws Exception {
        List<String> urls = extractAllVideoUrls(episodeUrl);
        return !urls.isEmpty() ? urls.get(0) : null;
    }

    public static String extractVideoUrl(Document doc, String episodeUrl) throws Exception {
        List<String> urls = extractAllVideoUrls(doc, episodeUrl);
        return !urls.isEmpty() ? urls.get(0) : null;
    }

    /**
     * Extrae servidores de video disponibles con nombres para mostrar en UI
     */
    public static List<VideoServer> extractAvailableServers(String episodeUrl) throws Exception {
        Document doc = Jsoup.connect(episodeUrl).get();
        return extractAvailableServers(doc, episodeUrl);
    }

    public static List<VideoServer> extractAvailableServers(Document doc, String episodeUrl) throws Exception {
        List<VideoServer> servers = new ArrayList<>();
        try {
            Log.d(TAG, "Extracting available servers from: " + episodeUrl);
            if (doc == null) {
                doc = Jsoup.connect(episodeUrl).get();
            }

            // Log de diagnóstico para detectar problemas futuros
            Log.d(TAG, "Page title: " + doc.title());
            Log.d(TAG, "Has select.mirror: " + (doc.selectFirst("select.mirror") != null));
            Log.d(TAG, "Iframe count: " + doc.select("iframe").size());
            doc.select("iframe").forEach(f ->
                    Log.d(TAG, "  iframe src: " + f.attr("src")));

            servers.addAll(extractServerListFromSelect(doc, episodeUrl));

            if (servers.isEmpty()) {
                String rawHtml = doc.outerHtml();
                servers.addAll(extractServerListFromRawHtml(rawHtml, episodeUrl));
            }

            if (servers.isEmpty()) {
                Log.w(TAG, "No servers found, trying fallback extraction");
                String iframeUrl = extractFromIframe(doc, episodeUrl);
                if (iframeUrl != null && !iframeUrl.isEmpty()) {
                    servers.add(new VideoServer("Servidor Principal", iframeUrl, 0));
                }
            }

            Log.d(TAG, "Found " + servers.size() + " server(s)");
            for (VideoServer server : servers) {
                Log.d(TAG, "  - " + server.getName() + " → " + server.getUrl());
            }
            return servers;

        } catch (Exception e) {
            Log.e(TAG, "Error extracting servers: " + e.getMessage());
            throw e;
        }
    }

    /**
     * Extrae todas las URLs de video disponibles desde todos los servidores
     */
    public static List<String> extractAllVideoUrls(String episodeUrl) throws Exception {
        Document doc = Jsoup.connect(episodeUrl).get();
        return extractAllVideoUrls(doc, episodeUrl);
    }

    public static List<String> extractAllVideoUrls(Document doc, String episodeUrl) throws Exception {
        List<String> allUrls = new ArrayList<>();
        try {
            Log.d(TAG, "Extracting all video URLs from: " + episodeUrl);
            if (doc == null) {
                doc = Jsoup.connect(episodeUrl).get();
            }

            List<String> base64Urls = extractFromServerSelect(doc, episodeUrl);
            allUrls.addAll(base64Urls);

            String iframeUrl = extractFromIframe(doc, episodeUrl);
            if (iframeUrl != null && !iframeUrl.isEmpty()) allUrls.add(iframeUrl);

            String dataSrcUrl = extractFromDataSrc(doc, episodeUrl);
            if (dataSrcUrl != null && !dataSrcUrl.isEmpty()) allUrls.add(dataSrcUrl);

            String scriptUrl = extractFromScripts(doc);
            if (scriptUrl != null && !scriptUrl.isEmpty()) allUrls.add(scriptUrl);

            String linkUrl = extractFromPlayerLinks(doc, episodeUrl);
            if (linkUrl != null && !linkUrl.isEmpty()) allUrls.add(linkUrl);

            if (allUrls.isEmpty()) {
                Log.w(TAG, "No video URLs found for: " + episodeUrl);
            } else {
                Log.d(TAG, "Found " + allUrls.size() + " video URL(s)");
                for (int i = 0; i < allUrls.size(); i++) {
                    Log.d(TAG, "  URL " + (i + 1) + ": " + allUrls.get(i));
                }
            }
            return allUrls;

        } catch (Exception e) {
            Log.e(TAG, "Error extracting videos: " + e.getMessage());
            throw e;
        }
    }

    /**
     * Extrae URLs desde el select de servidores (decodifica Base64)
     */
    private static List<String> extractFromServerSelect(Document doc, String episodeUrl) {
        List<String> urls = new ArrayList<>();
        try {
            Element select = doc.selectFirst("select.mirror[name='mirror'], select.mirror, select[name='mirror']");
            if (select == null) {
                Log.d(TAG, "No server select found");
                return urls;
            }

            Elements options = select.select("option[value]");
            for (Element option : options) {
                String optionName = option.text() != null ? option.text().trim().toLowerCase() : "";
                String encodedValue = option.attr("value");
                if (encodedValue.isEmpty()) continue;

                String url = null;

                try {
                    String decodedHtml = decodeBase64Safely(encodedValue);
                    if (optionName.contains("descargar")) {
                        url = extractPreferredDownloadUrl(decodedHtml, episodeUrl);
                    } else {
                        url = extractUrlFromDecodedHtml(decodedHtml, episodeUrl);
                    }
                } catch (IllegalArgumentException e) {
                    Log.d(TAG, "Base64 decode failed: " + e.getMessage() + ", trying fallbacks");
                    if (encodedValue.startsWith("http")) {
                        url = encodedValue;
                    } else {
                        java.util.regex.Matcher m = PATTERN_HTTP_FALLBACK.matcher(encodedValue);
                        if (m.find()) url = m.group(0);
                    }
                }

                if (url != null && !url.isEmpty() && !isAdUrl(url)) {
                    urls.add(url);
                    Log.d(TAG, "Added URL from " + option.text() + ": " + url);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extracting from server select: " + e.getMessage());
        }
        return urls;
    }

    /**
     * Extrae lista de servidores disponibles CON NOMBRES para la UI
     */
    private static List<VideoServer> extractServerListFromSelect(Document doc, String episodeUrl) {
        List<VideoServer> servers = new ArrayList<>();
        try {
            Element select = doc.selectFirst("select.mirror[name='mirror'], select.mirror, select[name='mirror']");
            if (select == null) {
                Log.d(TAG, "No server select found");
                return servers;
            }

            Elements options = select.select("option[value]");
            int serverIndex = 0;
            for (Element option : options) {
                String serverName = option.text();
                String serverNameLower = serverName != null ? serverName.trim().toLowerCase() : "";
                String encodedValue = option.attr("value");
                if (encodedValue.isEmpty() || serverName.isEmpty()) continue;
                if (serverName.equalsIgnoreCase("Elige un Servidor")) continue;

                String url = null;
                Exception lastError = null;

                try {
                    String decodedHtml = decodeBase64Safely(encodedValue);
                    // FIX BUG 1: pasar episodeUrl para resolver URLs relativas correctamente
                    if (serverNameLower.contains("descargar")) {
                        url = extractPreferredDownloadUrl(decodedHtml, episodeUrl);
                    } else {
                        url = extractUrlFromDecodedHtml(decodedHtml, episodeUrl);
                    }
                    if (url != null && !url.isEmpty()) {
                        Log.d(TAG, "Base64 decode success for: " + serverName);
                    }
                } catch (IllegalArgumentException e) {
                    lastError = e;
                    Log.d(TAG, "Base64 decode failed for " + serverName + ", trying fallback");

                    if (encodedValue.startsWith("http")) {
                        url = encodedValue;
                        Log.d(TAG, "Using raw URL fallback for: " + serverName);
                    } else if (encodedValue.contains("iframe") || encodedValue.contains("src=")) {
                        java.util.regex.Matcher m = PATTERN_SRC_HREF.matcher(encodedValue);
                        if (m.find()) {
                            url = m.group(1);
                            Log.d(TAG, "Extracted URL from fallback pattern for: " + serverName);
                        }
                    }
                }

                if (url != null && !url.isEmpty() && !isAdUrl(url)) {
                    VideoServer server = new VideoServer(serverName, url, serverIndex);
                    servers.add(server);
                    Log.d(TAG, "Added server " + serverIndex + ": " + serverName + " -> " + url);
                    serverIndex++;
                } else if (lastError != null) {
                    Log.w(TAG, "Failed to decode server " + serverName + ": " + lastError.getMessage());
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extracting server list from select: " + e.getMessage());
        }
        return servers;
    }

    /**
     * Parsea servidores directamente desde HTML crudo.
     * FIX BUG 1: ahora pasa episodeUrl a extractUrlFromDecodedHtml
     */
    private static List<VideoServer> extractServerListFromRawHtml(String rawHtml, String episodeUrl) {
        List<VideoServer> servers = new ArrayList<>();
        if (rawHtml == null || rawHtml.isEmpty()) return servers;

        Matcher matcher = PATTERN_OPTION.matcher(rawHtml);

        int idx = 0;
        while (matcher.find()) {
            String encoded = matcher.group(1);
            String name = matcher.group(2) == null ? "Servidor" : PATTERN_HTML_TAGS.matcher(matcher.group(2))
                    .replaceAll("")
                    .replace("&nbsp;", " ")
                    .trim();
            if (encoded == null || encoded.trim().isEmpty()) continue;
            if (name.isEmpty() || name.equalsIgnoreCase("Elige un Servidor")) continue;

            try {
                String decodedHtml = decodeBase64Safely(encoded);
                // FIX BUG 1: pasar episodeUrl para resolver URLs relativas
                String url = extractUrlFromDecodedHtml(decodedHtml, episodeUrl);
                if (url != null && !url.isEmpty() && !isAdUrl(url)) {
                    servers.add(new VideoServer(name, url, idx++));
                    Log.d(TAG, "Raw HTML server found: " + name + " -> " + url);
                }
            } catch (Exception e) {
                Log.w(TAG, "Raw HTML parse fail for option " + name + ": " + e.getMessage());
            }
        }

        return servers;
    }

    private static String decodeBase64Safely(String value) {
        if (value == null) throw new IllegalArgumentException("Base64 value is null");
        String normalized = value.trim()
                .replace("&#43;", "+")
                .replace("&amp;", "&");
        try {
            return new String(Base64.getDecoder().decode(normalized));
        } catch (IllegalArgumentException e) {
            return new String(Base64.getMimeDecoder().decode(PATTERN_WHITESPACE.matcher(normalized).replaceAll("")));
        }
    }

    /**
     * Extrae URL del HTML decodificado de Base64.
     *
     * FIX BUG 1: Recibe episodeUrl como contexto para resolver URLs relativas.
     *
     * Antes: src="/new/play/one.php?..." → "https:" + "" + "/new/play/..." = "https:///new/play/..."
     * Ahora: src="/new/play/one.php?..." → "https://latinoyt.com/new/play/..." ← correcto
     *
     * Tipos de src que maneja:
     *   - "https://..."       → usar tal cual
     *   - "//dominio/ruta"    → agregar "https:"
     *   - "/ruta/relativa"    → extraer scheme+host de episodeUrl y concatenar
     */
    private static String extractUrlFromDecodedHtml(String html, String episodeUrl) {
        try {
            // Buscar src en iframe
            Matcher matcher = PATTERN_SRC.matcher(html);
            if (matcher.find()) {
                String url = matcher.group(1);
                if (!url.isEmpty() && !isAdUrl(url)) {
                    url = resolveUrl(url, episodeUrl);
                    url = normalizeFileMoonUrl(url);
                    if (url != null) return url;
                }
            }

            // Priorizar FileMoon si existe en bloque HTML (especialmente opción Descargar)
            matcher = PATTERN_MOON_HREF.matcher(html);
            while (matcher.find()) {
                String url = matcher.group(1);
                if (!url.isEmpty() && !isAdUrl(url)) {
                    url = resolveUrl(url, episodeUrl);
                    url = normalizeFileMoonUrl(url);
                    if (url != null) return url;
                }
            }

            // Buscar href en links de descarga/embed
            matcher = PATTERN_HREF.matcher(html);
            while (matcher.find()) {
                String url = matcher.group(1);
                if (!url.isEmpty() && !isAdUrl(url) &&
                        (url.contains(".mp4") || url.contains(".m3u8") || url.contains("embed"))) {
                    url = resolveUrl(url, episodeUrl);
                    url = normalizeFileMoonUrl(url);
                    if (url != null) return url;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extracting URL from decoded HTML: " + e.getMessage());
        }
        return null;
    }

    /**
     * Para bloques de opción "Descargar", prioriza explícitamente el enlace de Moon.
     */
    private static String extractPreferredDownloadUrl(String html, String episodeUrl) {
        try {
            Matcher moonMatcher = PATTERN_MOON_HREF.matcher(html);
            while (moonMatcher.find()) {
                String moonUrl = moonMatcher.group(1);
                if (moonUrl == null || moonUrl.isEmpty() || isAdUrl(moonUrl)) continue;
                moonUrl = resolveUrl(moonUrl, episodeUrl);
                moonUrl = normalizeFileMoonUrl(moonUrl);
                if (moonUrl != null && !moonUrl.isEmpty()) return moonUrl;
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extracting preferred Moon URL: " + e.getMessage());
        }
        return extractUrlFromDecodedHtml(html, episodeUrl);
    }

    /**
     * Convierte enlaces de FileMoon a formato canónico /d/{id} para priorizar
     * extracción estable de media directa y reducir bloqueos por autoplay en embed.
     */
    private static String normalizeFileMoonUrl(String url) {
        if (url == null || url.isEmpty()) return url;
        String lower = url.toLowerCase();
        if (!lower.contains("filemoon") && !lower.contains("moonplayer")) {
            return url;
        }

        try {
            java.net.URI parsed = new java.net.URI(url);
            String path = parsed.getPath() != null ? parsed.getPath() : "";
            if (path.startsWith("/d/") || path.startsWith("/e/")) {
                String afterPrefix = path.substring(3);
                int slashIndex = afterPrefix.indexOf('/');
                String fileId = slashIndex > 0 ? afterPrefix.substring(0, slashIndex) : afterPrefix;
                if (!fileId.isEmpty()) {
                    String scheme = parsed.getScheme() != null ? parsed.getScheme() : "https";
                    String authority = parsed.getAuthority() != null ? parsed.getAuthority() : parsed.getHost();
                    if (authority != null && !authority.isEmpty()) {
                        return scheme + "://" + authority + "/d/" + fileId;
                    }
                }
            }
        } catch (Exception ignored) {
            // Si no se puede normalizar, usar URL original
        }
        return url;
    }

    /**
     * Resuelve una URL que puede ser absoluta, protocol-relative o relativa,
     * usando episodeUrl como base cuando sea necesario.
     *
     * FIX BUG 1: Este método reemplaza el inline "https:" + (url.startsWith("//")...)
     * que producía "https:///ruta" cuando la URL era relativa sin dominio.
     *
     * @param url        URL a resolver (puede ser absoluta, "//" o relativa "/")
     * @param baseUrl    URL del episodio para extraer scheme+host en caso relativo
     * @return URL absoluta válida, o null si no se puede resolver
     */
    private static String resolveUrl(String url, String baseUrl) {
        if (url == null || url.isEmpty()) return null;

        // Ya es absoluta
        if (url.startsWith("http://") || url.startsWith("https://")) {
            return url;
        }

        // Protocol-relative: "//dominio/ruta" → agregar "https:"
        if (url.startsWith("//")) {
            return "https:" + url;
        }

        // Relativa: "/ruta/..." → necesitamos extraer scheme + host de baseUrl
        if (url.startsWith("/")) {
            if (baseUrl == null || baseUrl.isEmpty()) {
                Log.w(TAG, "Cannot resolve relative URL '" + url + "': no baseUrl provided");
                return null;
            }
            try {
                java.net.URI base = new java.net.URI(baseUrl);
                String scheme = base.getScheme();    // "https"
                String host   = base.getHost();      // "latinoyt.com"
                if (scheme == null || host == null) {
                    Log.w(TAG, "Cannot resolve relative URL '" + url + "': invalid baseUrl " + baseUrl);
                    return null;
                }
                String resolved = scheme + "://" + host + url;
                Log.d(TAG, "Resolved relative URL: " + url + " → " + resolved);
                return resolved;
            } catch (java.net.URISyntaxException e) {
                Log.w(TAG, "URISyntaxException resolving '" + url + "' with base '" + baseUrl + "': " + e.getMessage());
                return null;
            }
        }

        // Sin protocolo ni slash → asumir https://
        return "https://" + url;
    }

    /**
     * Extrae URL del iframe de video, priorizando burstcloud.co
     * FIX BUG 1: pasa episodeUrl a resolveUrl para manejar iframes con src relativo
     */
    private static String extractFromIframe(Document doc, String episodeUrl) {
        try {
            // PRIORIDAD 1: burstcloud.co
            Element burstCloudFrame = doc.selectFirst("iframe[src*='burstcloud']");
            if (burstCloudFrame != null) {
                String src = burstCloudFrame.attr("src");
                if (!src.isEmpty()) {
                    src = resolveUrl(src, episodeUrl);
                    if (src != null) {
                        Log.d(TAG, "Found burstcloud iframe: " + src);
                        return src;
                    }
                }
            }

            // PRIORIDAD 2: div#embed_holder
            Element embedHolder = doc.selectFirst("div#embed_holder iframe[src]");
            if (embedHolder != null) {
                String src = embedHolder.attr("src");
                if (!src.isEmpty()) {
                    src = resolveUrl(src, episodeUrl);
                    if (src != null && !isAdUrl(src) && !src.contains("youtube.com")) {
                        Log.d(TAG, "Found iframe in embed_holder: " + src);
                        return src;
                    }
                }
            }

            // PRIORIDAD 3: div.lowvid
            embedHolder = doc.selectFirst("div.lowvid iframe[src]");
            if (embedHolder != null) {
                String src = embedHolder.attr("src");
                if (!src.isEmpty()) {
                    src = resolveUrl(src, episodeUrl);
                    if (src != null && !isAdUrl(src) && !src.contains("youtube.com")) {
                        Log.d(TAG, "Found iframe in lowvid: " + src);
                        return src;
                    }
                }
            }

            // PRIORIDAD 4: div.player-embed
            embedHolder = doc.selectFirst("div.player-embed iframe[src]");
            if (embedHolder != null) {
                String src = embedHolder.attr("src");
                if (!src.isEmpty()) {
                    src = resolveUrl(src, episodeUrl);
                    if (src != null && !isAdUrl(src) && !src.contains("youtube.com")) {
                        Log.d(TAG, "Found iframe in player-embed: " + src);
                        return src;
                    }
                }
            }

            // PRIORIDAD 5: iframes de servidores conocidos
            Elements iframes = doc.select("iframe[src]");
            for (Element iframe : iframes) {
                String src = iframe.attr("src");
                if (!src.isEmpty()) {
                    src = resolveUrl(src, episodeUrl);
                    if (src == null) continue;
                    if (!isAdUrl(src) && !src.contains("youtube.com")) {
                        if (src.contains("burstcloud") || src.contains("filemoon") ||
                                src.contains("streamwish") || src.contains("voe") ||
                                src.contains("moonplayer")) {
                            Log.d(TAG, "Found video hosting iframe: " + src);
                            return src;
                        }
                    }
                }
            }

            // ÚLTIMA OPCIÓN: cualquier iframe no-ad no-youtube
            for (Element iframe : iframes) {
                String src = iframe.attr("src");
                if (!src.isEmpty()) {
                    src = resolveUrl(src, episodeUrl);
                    if (src != null && !isAdUrl(src) && !src.contains("youtube.com")) {
                        Log.d(TAG, "Found fallback iframe: " + src);
                        return src;
                    }
                }
            }

        } catch (Exception e) {
            Log.w(TAG, "Error extracting from iframe: " + e.getMessage());
        }
        return null;
    }

    /**
     * Extrae URLs de data-src (lazy loading)
     * FIX BUG 1: usa resolveUrl en lugar de concatenación manual
     */
    private static String extractFromDataSrc(Document doc, String episodeUrl) {
        try {
            Elements elements = doc.select("[data-src]");
            for (Element el : elements) {
                String dataSrc = el.attr("data-src");
                if (dataSrc.isEmpty()) continue;
                String resolved = resolveUrl(dataSrc, episodeUrl);
                if (resolved != null && !isAdUrl(resolved)) {
                    return resolved;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extracting from data-src: " + e.getMessage());
        }
        return null;
    }

    /**
     * Extrae URLs de scripts (data embebida en JSON o variables)
     */
    private static String extractFromScripts(Document doc) {
        try {
            Elements scripts = doc.select("script");
            for (Element script : scripts) {
                String content = script.html();
                if (content == null || content.isEmpty()) continue;

                for (Pattern p : SCRIPT_PATTERNS) {
                    Matcher m = p.matcher(content);
                    while (m.find()) {
                        String url = m.group(m.groupCount() > 0 ? 1 : 0);
                        if (!url.isEmpty() && !isAdUrl(url)) {
                            if (!url.startsWith("http")) {
                                url = "https:" + (url.startsWith("//") ? "" : "//") + url;
                            }
                            Log.d(TAG, "Found URL in script: " + url);
                            return url;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extracting from scripts: " + e.getMessage());
        }
        return null;
    }

    /**
     * Extrae de links de reproducción/descarga
     * FIX BUG 1: usa resolveUrl
     */
    private static String extractFromPlayerLinks(Document doc, String episodeUrl) {
        try {
            Elements links = doc.select(
                    "a[href*='.mp4'], " +
                            "a[href*='.m3u8'], " +
                            "a[href*='streaming'], " +
                            "a[href*='video'], " +
                            ".play-button[href], " +
                            ".video-link[href], " +
                            "a.download-link"
            );

            for (Element link : links) {
                String href = link.attr("href");
                if (!href.isEmpty() && !isAdUrl(href)) {
                    String resolved = resolveUrl(href, episodeUrl);
                    if (resolved != null &&
                            (resolved.contains(".mp4") || resolved.contains(".m3u8") || resolved.contains("streaming"))) {
                        return resolved;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error extracting from player links: " + e.getMessage());
        }
        return null;
    }

    /**
     * Verifica si una URL es de publicidad.
     * FIX: Lista más precisa — evitar falsos positivos con dominios legítimos de video.
     */
    private static boolean isAdUrl(String url) {
        if (url == null || url.isEmpty()) return true;
        String lower = url.toLowerCase();

        // Whitelist explícita — NUNCA bloquear estos dominios de video
        if (lower.contains("burstcloud.co") || lower.contains("filemoon") ||
                lower.contains("streamwish") || lower.contains("voe.sx") ||
                lower.contains("voe.to") || lower.contains("mp4upload") ||
                lower.contains("streamtape") || lower.contains("doodstream") ||
                lower.contains("dood.") || lower.contains("vidhide") ||
                lower.contains("mixdrop") || lower.contains("upstream.to") ||
                lower.contains("wolfstream") || lower.contains("sendvid") ||
                lower.contains("ok.ru") || lower.contains("mega.nz") ||
                lower.contains("f75s.com") || lower.contains("latinoyt.com") ||
                lower.contains("jkanime.net") || lower.contains("jkdesa.com")) {
            return false;
        }

        // Solo bloquear dominios claramente publicitarios
        return lower.contains("doubleclick.net") ||
                lower.contains("googlesyndication") ||
                lower.contains("googleadservices") ||
                lower.contains("pagead") ||
                lower.contains("adserver.") ||
                lower.contains("popads.net") ||
                lower.contains("exoclick.com") ||
                lower.contains("adsterra.com") ||
                lower.contains("fpjs.io") ||
                lower.contains("antibot.net") ||
                lower.contains("ddos-guard");
    }
}