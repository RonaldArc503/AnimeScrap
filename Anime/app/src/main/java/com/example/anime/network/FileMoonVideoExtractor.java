package com.example.anime.network;

import android.util.Log;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extrae URLs de video directo desde URLs de descarga FileMoon (/d/)
 * 
 * Convierte URLs de descarga /d/ a URLs de video MP4/HLS directo
 * sin necesidad de pasar por el reproductor web
 */
public class FileMoonVideoExtractor {
    private static final String TAG = "FileMoonVideoExtractor";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36";
    private static final int TIMEOUT_MS = 15000;

    /**
     * Extrae la URL de video directo desde una URL de descarga FileMoon (/d/)
     * Retorna la primera URL disponible
     */
    public static String extractVideoUrl(String filemoonUrl) throws Exception {
        List<String> urls = extractAllVideoUrls(filemoonUrl);
        return !urls.isEmpty() ? urls.get(0) : null;
    }

    /**
     * Extrae todas las URLs de video disponibles desde descarga FileMoon
     */
    public static List<String> extractAllVideoUrls(String filemoonUrl) throws Exception {
        List<String> allUrls = new ArrayList<>();
        try {
            Log.d(TAG, "Extracting video URLs from FileMoon: " + filemoonUrl);

            // Si no es /d/, convertir a /d/ para obtener versión sin ads
            if (!filemoonUrl.contains("/d/")) {
                filemoonUrl = convertToDownloadMode(filemoonUrl);
            }
            final String finalFilemoonUrl = filemoonUrl;

                org.jsoup.Connection.Response fmResp = HumanRequestExecutor.executeJsoup(finalFilemoonUrl, () ->
                        HumanRequestExecutor.buildConnection(finalFilemoonUrl, USER_AGENT, TIMEOUT_MS, finalFilemoonUrl)
                            .header("Referer", finalFilemoonUrl));
                Document doc;
                try {
                    doc = fmResp.parse();
                } finally {
                    ((java.io.Closeable) fmResp).close();
                }

            // Estrategia 1: Buscar iframes (reproductor embebido)
            String iframeUrl = extractFromIframe(doc, filemoonUrl);
            if (iframeUrl != null && !iframeUrl.isEmpty()) {
                allUrls.add(iframeUrl);
                Log.d(TAG, "Found iframe: " + iframeUrl);
            }

            // Estrategia 2: Buscar enlaces de descarga directo
            String downloadUrl = extractFromDownloadLink(doc);
            if (downloadUrl != null && !downloadUrl.isEmpty()) {
                allUrls.add(downloadUrl);
                Log.d(TAG, "Found download link: " + downloadUrl);
            }

            // Estrategia 3: Buscar en scripts JavaScript
            String scriptUrl = extractFromScripts(doc);
            if (scriptUrl != null && !scriptUrl.isEmpty() && !allUrls.contains(scriptUrl)) {
                allUrls.add(scriptUrl);
                Log.d(TAG, "Found in scripts: " + scriptUrl);
            }

            // Estrategia 4: Buscar atributos data-* 
            String dataUrl = extractFromDataAttributes(doc);
            if (dataUrl != null && !dataUrl.isEmpty() && !allUrls.contains(dataUrl)) {
                allUrls.add(dataUrl);
                Log.d(TAG, "Found in data attributes: " + dataUrl);
            }

            // Estrategia 5: Regex amplio para URLs de video
            List<String> regexUrls = extractFromRegex(doc.outerHtml());
            for (String url : regexUrls) {
                if (!allUrls.contains(url)) {
                    allUrls.add(url);
                    Log.d(TAG, "Found via regex: " + url);
                }
            }

            if (allUrls.isEmpty()) {
                Log.w(TAG, "No video URLs found in FileMoon download page");
            } else {
                Log.d(TAG, "Total URLs found: " + allUrls.size());
            }

            return allUrls;

        } catch (Exception e) {
            Log.e(TAG, "Error extracting FileMoon video URLs: " + e.getMessage());
            throw e;
        }
    }

    /**
     * Convierte URL embed /e/ a descarga /d/
     */
    private static String convertToDownloadMode(String filemoonUrl) {
        if (filemoonUrl.contains("/e/")) {
            return filemoonUrl.replace("/e/", "/d/");
        }
        return filemoonUrl;
    }

    /**
     * Extrae URL desde iframe (puede ser reproductor o página de descarga)
     */
    private static String extractFromIframe(Document doc, String pageUrl) {
        Elements iframes = doc.select("iframe");
        for (Element iframe : iframes) {
            String src = iframe.attr("src");
            if (src.isEmpty()) src = iframe.attr("data-src");
            
            if (!src.isEmpty()) {
                // Resolver URL relativa
                if (!src.startsWith("http")) {
                    src = resolveUrl(pageUrl, src);
                }
                // Si es iframe de filemoon en modo /e/, usarlo directamente
                if (src.contains("filemoon") && src.contains("/e/")) {
                    return src;
                }
            }
        }
        return null;
    }

    /**
     * Extrae URL desde botón/enlace de descarga directo
     */
    private static String extractFromDownloadLink(Document doc) {
        // Buscar "Descargar", "Download", "Download File", etc.
        Elements links = doc.select(
                "a[href*='.mp4'], a[href*='.mkv'], a[href*='.m3u8']," +
                "a:contains(Descargar), a:contains(Download), " +
                "a:contains(download), button:contains(Download)" +
                "[href], .download-btn[href]"
        );

        for (Element link : links) {
            String href = link.attr("href");
            if (href.isEmpty()) {
                href = link.attr("data-href");
            }
            
            if (isVideoUrl(href)) {
                if (!href.startsWith("http")) {
                    href = resolveUrl(doc.location(), href);
                }
                return href;
            }
        }
        return null;
    }

    /**
     * Extrae desde scripts JavaScript (busca URLs de video en variables/funciones)
     */
    private static String extractFromScripts(Document doc) {
        Elements scripts = doc.select("script");
        for (Element script : scripts) {
            String content = script.html();
            if (content.isEmpty()) continue;

            // Buscar patrones comunes de URLs
            Pattern patterns[] = {
                    // src="https://..."
                    Pattern.compile("src\\s*[:=]\\s*[\"'](https?://[^\"']+\\.mp4[^\"']*)"),
                    // url="https://..."
                    Pattern.compile("url\\s*[:=]\\s*[\"'](https?://[^\"']+\\.mp4[^\"']*)"),
                    // file:"https://..."
                    Pattern.compile("['\"]?file['\"]?\\s*[:=]\\s*[\"'](https?://[^\"']+)[\"']"),
                    // direct URLs
                    Pattern.compile("(https?://[^\\s\"'<>]+\\.(?:mp4|m3u8|mkv)[^\\s\"'<>]*)")
            };

            for (Pattern p : patterns) {
                Matcher m = p.matcher(content);
                if (m.find()) {
                    String url = m.group(1);
                    if (isVideoUrl(url)) {
                        return url;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Extrae desde atributos data-* 
     */
    private static String extractFromDataAttributes(Document doc) {
        Elements els = doc.select("[data-video], [data-src], [data-url], [data-file]");
        for (Element el : els) {
            String url = el.attr("data-video");
            if (url.isEmpty()) url = el.attr("data-src");
            if (url.isEmpty()) url = el.attr("data-url");
            if (url.isEmpty()) url = el.attr("data-file");
            
            if (isVideoUrl(url)) {
                if (!url.startsWith("http")) {
                    url = resolveUrl(doc.location(), url);
                }
                return url;
            }
        }
        return null;
    }

    /**
     * Extrae URLs usando regex en el HTML completo
     */
    private static List<String> extractFromRegex(String html) {
        List<String> urls = new ArrayList<>();
        
        // Buscar cualquier URL que termine en .mp4, .m3u8, .mkv con https
        Pattern p = Pattern.compile(
                "(https?://[^\\s\"'<>]+\\.(?:mp4|m3u8|mkv|webm)[^\\s\"'<>]*)",
                Pattern.CASE_INSENSITIVE
        );
        Matcher m = p.matcher(html);
        
        while (m.find()) {
            String url = m.group(1);
            // Filtrar URLs de ads/tracking
            if (!url.contains("analytics") && !url.contains("doubleclick") && 
                !url.contains("google") && !url.toLowerCase().contains("ad")) {
                urls.add(url);
            }
        }
        
        return urls;
    }

    /**
     * Verifica si una URL es de video
     */
    private static boolean isVideoUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        
        String lower = url.toLowerCase();
        return lower.contains(".mp4") || lower.contains(".m3u8") || 
               lower.contains(".mkv") || lower.contains(".webm") ||
               lower.contains("video") || lower.contains("stream");
    }

    /**
     * Resuelve URLs relativas
     */
    private static String resolveUrl(String baseUrl, String relativeUrl) {
        if (relativeUrl.startsWith("http")) return relativeUrl;
        if (relativeUrl.startsWith("//")) return "https:" + relativeUrl;
        
        try {
            // Extraer protocolo y dominio de la URL base
            if (baseUrl.startsWith("http://")) {
                if (relativeUrl.startsWith("/")) {
                    URI baseUri = new URI(baseUrl);
                    return baseUri.getScheme() + "://" + baseUri.getHost() + relativeUrl;
                }
            } else if (baseUrl.startsWith("https://")) {
                if (relativeUrl.startsWith("/")) {
                    URI baseUri = new URI(baseUrl);
                    return baseUri.getScheme() + "://" + baseUri.getHost() + relativeUrl;
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "Error resolving URL: " + e.getMessage());
        }
        
        return relativeUrl;
    }
}
