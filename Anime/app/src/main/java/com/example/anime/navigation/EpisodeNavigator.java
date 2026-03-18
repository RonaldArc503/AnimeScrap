package com.example.anime.navigation;

import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.Toast;

import com.example.anime.AnimeDetailActivity;
import com.example.anime.HomeFragment;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;

import androidx.media3.exoplayer.ExoPlayer;

import android.webkit.WebView;
import android.os.Handler;

/**
 * Manages episode navigation and URL parsing.
 * Handles: openAnimeDetail, parseEpisodeUrl, navigateToEpisode, checkAndNavigateNext
 */
public class EpisodeNavigator {
    private static final String TAG = "EpisodeNavigator";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    private Context context;
    private EpisodeNavigationListener listener;
    private Handler executor;
    private ExoPlayer exoPlayer;
    private WebView webViewPlayer;

    public interface EpisodeNavigationListener {
        void onNavigateToEpisode(int episodeNumber);
        void onCheckAndNavigateNext(boolean isAutomatic);
        void onParseEpisodeUrl();
        void hideNextEpisodeOverlay();
        void cancelTimeout();
        void displayAnimeInfo();
        void loadEpisodeData();
        void applyFullscreenLayout();
    }

    public EpisodeNavigator(Context context, EpisodeNavigationListener listener) {
        this.context = context;
        this.listener = listener;
    }

    public int getCurrentEpisodeNumber() {
        return -1; // Override if needed
    }

    public String getAnimeBaseUrl() {
        return ""; // Override if needed
    }

    /**
     * Navigate to anime detail page
     */
    public void openAnimeDetail(AnimeItem animeItem, String animeBaseUrl) {
        if (animeItem == null) return;
        String url = normalizeAnimeDetailUrl(animeItem.getDetailUrl(), animeBaseUrl);
        if (url == null || url.isEmpty()) {
            Toast.makeText(context, R.string.error_connection, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(context, AnimeDetailActivity.class);
        intent.putExtra("detailUrl", url);
        context.startActivity(intent);
    }

    private String normalizeAnimeDetailUrl(String episodeUrl, String parsedBaseUrl) {
        if (parsedBaseUrl != null && !parsedBaseUrl.isEmpty()) return parsedBaseUrl;
        if (episodeUrl == null || episodeUrl.isEmpty()) return "";

        String normalized = episodeUrl.trim();
        if (!normalized.endsWith("/")) normalized += "/";

        if (normalized.contains("latinoyt.com/anime/")) {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile("(https?://[^/]+/anime/)([^/]+)/?", java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher m = p.matcher(normalized);
            if (m.find()) {
                String slug = m.group(2)
                        .replaceAll("-capitulo-[0-9]+$", "")
                        .replaceAll("-episodio-[0-9]+$", "");
                return m.group(1) + slug + "/";
            }
        }

        try {
            String trimmed = normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
            int lastSlash = trimmed.lastIndexOf('/');
            if (lastSlash > 0) {
                String tail = trimmed.substring(lastSlash + 1);
                if (tail.matches("\\d+")) return trimmed.substring(0, lastSlash + 1);
            }
        } catch (Exception ignored) { }

        return normalized;
    }

    /**
     * Parse episode number and base URL from detail URL
     */
    public EpisodeUrlInfo parseEpisodeUrl(AnimeItem animeItem) {
        EpisodeUrlInfo info = new EpisodeUrlInfo();
        if (animeItem == null) return info;

        String url = animeItem.getDetailUrl();
        try {
            String trimmed = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
            int lastSlash = trimmed.lastIndexOf('/');
            String epStr = trimmed.substring(lastSlash + 1);
            info.episodeNumber = Integer.parseInt(epStr);
            info.baseUrl = trimmed.substring(0, lastSlash + 1);
        } catch (Exception e) {
            info.episodeNumber = -1;
            info.baseUrl = "";
            Log.e(TAG, "Could not parse URL: " + url);
        }
        return info;
    }

    /**
     * Check if next episode exists
     */
    public boolean episodeExists(String url) {
        try {
            org.jsoup.nodes.Document doc = org.jsoup.Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .timeout(8000)
                    .followRedirects(true)
                    .get();
            String html = doc.html();
            return html.contains("video[") || html.contains("iframe") || doc.select("script").size() > 3;
        } catch (Exception e) {
            Log.w(TAG, "episodeExists false for: " + url);
            return false;
        }
    }

    /**
     * Data class to hold parsed episode information
     */
    public static class EpisodeUrlInfo {
        public int episodeNumber = -1;
        public String baseUrl = "";
    }
}
