package com.example.anime.network;

import android.util.Log;

import com.example.anime.models.AnimeSchedule;

import org.jsoup.Connection;

import java.util.List;
import java.util.Map;

/**
 * Scraper para el horario semanal de JKAnime.
 * Descarga el HTML via HumanRequestExecutor y delega el parseo en ScheduleParser.
 */
public class ScheduleScraper {
    private static final String TAG = "ScheduleScraper";
    private static final String URL = "https://jkanime.net/horario";
    private static final String USER_AGENT = "Mozilla/5.0 (Android) Chrome/120.0.6099.230 Mobile Safari/537.36";
    private static final String REFERRER = "https://jkanime.net/";
    private static final int TIMEOUT_MS = 20000;

    public static Map<String, List<AnimeSchedule>> fetchSchedule() throws Exception {
        Log.d(TAG, "Starting fetchSchedule -> " + URL);

        Connection.Response resp = HumanRequestExecutor.executeJsoup(URL, () ->
            HumanRequestExecutor.buildConnection(URL, USER_AGENT, TIMEOUT_MS, REFERRER)
                .ignoreHttpErrors(true));

        int status = resp.statusCode();
        if (status == 403) {
            Log.w(TAG, "Received 403 from server (Cloudflare?)");
            throw new Exception("HTTP 403: acceso bloqueado por el servidor");
        }

        String html = resp.body();
        if (html == null || html.isEmpty()) {
            throw new Exception("Empty response body from " + URL);
        }

        return ScheduleParser.parseHtml(html);
    }
}
