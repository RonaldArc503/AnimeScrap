package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.models.AnimeItem;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class EpisodeNavigator {

    private static final String TAG = "EpisodeNavigator";

    // USER_AGENT inline para evitar acceso a campo privado de EpisodeDetailActivity
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    private final Context context;
    private final EpisodeDetailActivity activity;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int currentEpisodeNumber = -1;
    private String animeBaseUrl = "";
    private AnimeItem animeItem;

    public EpisodeNavigator(EpisodeDetailActivity activity, AnimeItem animeItem) {
        this.activity = activity;
        this.context = activity;
        this.animeItem = animeItem;
        parseEpisodeUrl();
    }

    public int getCurrentEpisodeNumber() {
        return currentEpisodeNumber;
    }

    public String getAnimeBaseUrl() {
        return animeBaseUrl;
    }

    public void setAnimeItem(AnimeItem animeItem) {
        this.animeItem = animeItem;
        parseEpisodeUrl();
    }

    public void parseEpisodeUrl() {
        if (animeItem == null) return;
        String url = animeItem.getDetailUrl();
        try {
            String trimmed = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
            int lastSlash = trimmed.lastIndexOf('/');
            String epStr = trimmed.substring(lastSlash + 1);
            currentEpisodeNumber = Integer.parseInt(epStr);
            animeBaseUrl = trimmed.substring(0, lastSlash + 1);
        } catch (Exception e) {
            currentEpisodeNumber = -1;
            animeBaseUrl = "";
            Log.e(TAG, "Could not parse URL: " + url);
        }
    }

    public void openAnimeDetail() {
        if (animeItem == null) {
            Toast.makeText(context, "Error: No se pudo determinar el anime.", Toast.LENGTH_SHORT).show();
            return;
        }
        String url = normalizeAnimeDetailUrl(animeItem.getDetailUrl(), animeBaseUrl);
        if (url == null || url.isEmpty()) {
            Toast.makeText(context, "No se pudo abrir el detalle del anime.", Toast.LENGTH_SHORT).show();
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

    public void navigateToEpisode(int episodeNumber) {
        if (animeBaseUrl.isEmpty()) return;

        String newUrl = animeBaseUrl + episodeNumber + "/";
        AnimeItem newItem = new AnimeItem(
                animeItem.getTitulo(),
                "Episodio " + episodeNumber,
                animeItem.getImagenUrl(),
                newUrl,
                animeItem.getDayOfWeek()
        );

        activity.reloadForNewEpisode(newItem);
    }

    public void checkAndNavigateNext(boolean isAutomatic) {
        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) return;
        int nextEp = currentEpisodeNumber + 1;
        String nextUrl = animeBaseUrl + nextEp + "/";

        if (!isAutomatic && activity.getBtnNextEpisode() != null) {
            activity.getBtnNextEpisode().setEnabled(false);
        }

        executor.execute(() -> {
            boolean exists = episodeExists(nextUrl);
            mainHandler.post(() -> {
                if (activity.isFinishing()) return;

                if (exists) {
                    if (isAutomatic) {
                        Toast.makeText(context, "Cargando siguiente episodio...", Toast.LENGTH_SHORT).show();
                    }
                    navigateToEpisode(nextEp);
                } else {
                    if (isAutomatic) {
                        Toast.makeText(context, "Has llegado al final de la serie.", Toast.LENGTH_LONG).show();
                        activity.finish();
                    } else {
                        Toast.makeText(context, "No hay más episodios disponibles.", Toast.LENGTH_SHORT).show();
                    }
                }
                if (activity.getBtnNextEpisode() != null) {
                    activity.getBtnNextEpisode().setEnabled(true);
                }
            });
        });
    }

    private boolean episodeExists(String url) {
        try {
            org.jsoup.nodes.Document doc = org.jsoup.Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .timeout(15000)
                    .get();
            String html = doc.html();
            return html.contains("video[") || html.contains("iframe") || doc.select("script").size() > 3;
        } catch (Exception e) {
            Log.w(TAG, "episodeExists check failed for: " + url, e);
            return false;
        }
    }
}