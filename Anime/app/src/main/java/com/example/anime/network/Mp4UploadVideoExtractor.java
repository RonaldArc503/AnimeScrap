package com.example.anime.network;

import android.util.Log;
import org.jsoup.nodes.Document;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Mp4UploadVideoExtractor {
    private static final String TAG = "Mp4UploadVideoExtractor";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36";
    private static final int TIMEOUT_MS = 15000;

    public static String extractVideoUrl(String mp4uploadUrl) throws Exception {
        return extractVideoUrl(mp4uploadUrl, null);
    }

    public static String extractVideoUrl(String mp4uploadUrl, String referer) throws Exception {
        List<String> urls = extractAllVideoUrls(mp4uploadUrl, referer);
        return !urls.isEmpty() ? urls.get(0) : null;
    }

    public static List<String> extractAllVideoUrls(String mp4uploadUrl) throws Exception {
        return extractAllVideoUrls(mp4uploadUrl, null);
    }

    public static List<String> extractAllVideoUrls(String mp4uploadUrl, String referer) throws Exception {
        List<String> allUrls = new ArrayList<>();
        try {
            Log.d(TAG, "Extracting video URLs from mp4upload: " + mp4uploadUrl);

            // Asegurar que sea URL embed
            String fetchUrl = mp4uploadUrl;
            if (!fetchUrl.contains("/embed-")) {
                if (fetchUrl.contains("/")) {
                    String id = fetchUrl.substring(fetchUrl.lastIndexOf('/') + 1);
                    String host = fetchUrl.contains("//") ?
                            fetchUrl.substring(0, fetchUrl.indexOf('/', 8)) : "https://www.mp4upload.com";
                    fetchUrl = host + "/embed-" + id + ".html";
                }
            }
            final String finalFetchUrl = fetchUrl;
            final String finalReferer = (referer != null && !referer.trim().isEmpty())
                    ? referer.trim()
                    : ((mp4uploadUrl != null && mp4uploadUrl.toLowerCase().contains("animeav1"))
                            ? "https://animeav1.com/"
                            : "https://jkanime.net/");

            Document doc = HumanRequestExecutor.executeJsoup(finalFetchUrl, () ->
                    HumanRequestExecutor.buildConnection(finalFetchUrl, USER_AGENT, TIMEOUT_MS, finalFetchUrl)
                            .header("Referer", finalReferer))
                    .parse();

            String html = doc.html();

            // Estrategia 1: src de videojs player.src({type:"video/mp4",src:"..."})
            Pattern srcPattern = Pattern.compile(
                    "src\\s*:\\s*\"(https?://[^\"]+\\.mp4[^\"]*)\"",
                    Pattern.CASE_INSENSITIVE);
            Matcher matcher = srcPattern.matcher(html);
            if (matcher.find()) {
                String url = matcher.group(1);
                if (isVideoUrl(url)) {
                    allUrls.add(url);
                    Log.d(TAG, "Found video URL from player.src: " + url);
                }
            }

            // Estrategia 2: src directo en atributo
            Pattern attrPattern = Pattern.compile(
                    "src\\s*=\\s*\"(https?://[^\"]+\\.mp4[^\"]*)\"",
                    Pattern.CASE_INSENSITIVE);
            matcher = attrPattern.matcher(html);
            while (matcher.find()) {
                String url = matcher.group(1);
                if (isVideoUrl(url) && !allUrls.contains(url)) {
                    allUrls.add(url);
                    Log.d(TAG, "Found video URL from src attr: " + url);
                }
            }

            // Estrategia 3: cualquier URL .mp4 en scripts
            Pattern mp4Pattern = Pattern.compile(
                    "(https?://[^\"'\\s<>]+\\.mp4[^\"'\\s<>]*)",
                    Pattern.CASE_INSENSITIVE);
            matcher = mp4Pattern.matcher(html);
            while (matcher.find()) {
                String url = matcher.group(1);
                if (isVideoUrl(url) && !allUrls.contains(url) && !url.contains("analytics") &&
                        !url.contains("doubleclick") && !url.contains("google")) {
                    allUrls.add(url);
                    Log.d(TAG, "Found video URL from regex: " + url);
                }
            }

            if (allUrls.isEmpty()) {
                Log.w(TAG, "No video URLs found in mp4upload page");
            }

            return allUrls;

        } catch (Exception e) {
            Log.e(TAG, "Error extracting mp4upload video URLs: " + e.getMessage());
            throw e;
        }
    }

    private static boolean isVideoUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase();
        return lower.contains(".mp4") || lower.contains("video");
    }
}
