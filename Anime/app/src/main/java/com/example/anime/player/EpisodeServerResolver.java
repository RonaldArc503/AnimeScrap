package com.example.anime.player;

import androidx.annotation.Nullable;

import com.example.anime.models.Server;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Lógica modular para clasificación, filtrado y ordenamiento por prioridad de servidores de video.
 * Extraído de EpisodeDetailActivity para modularizar y desacoplar la resolución de fuentes.
 */
public final class EpisodeServerResolver {

    public static final List<String> SERVER_PRIORITY = Arrays.asList(
            "ZOPlayer (Latino)",
            "STREAMWISH (Latino)",
            "EARNVIDS (Latino)",
            "Savefiles (Latino)",
            "STREAMTAPE (Latino)",
            "HEXUPLOAD (Latino)",
            "FILEMOON (Latino)",
            "JKLatino (Latino)",
            "Desu (Latino)",
            "Magi (Latino)",
            "JKAnime Player (Latino)",
            "Fembed (Latino/Sub)",
            "Streamwish (Sub)",
            "Filemoon (Sub)",
            "VOE (Sub)",
            "Vidhide (Sub)",
            "Mp4upload (Sub)",
            "Mixdrop (Sub)",
            "Streamtape (Sub)",
            "Doodstream (Sub)",
            "Mega (Sub)",
            "OK.ru (Sub)"
    );

    private EpisodeServerResolver() {
        // Utility class
    }

    public static List<Server> sortServersByPriority(List<Server> servers, boolean isAv1Playback, @Nullable String langCode) {
        if (servers == null) return new ArrayList<>();
        List<Server> sorted = new ArrayList<>();
        List<Server> remaining = new ArrayList<>(servers);

        // Para AnimeAV1: ordenar según preferencia de idioma
        if (isAv1Playback) {
            List<Server> preferred = new ArrayList<>();
            List<Server> other = new ArrayList<>();
            String targetLang = langCode != null ? langCode : "es";
            for (Server s : servers) {
                if (PlayerLanguageManager.serverMatchesLanguage(s, targetLang)) {
                    preferred.add(s);
                } else {
                    other.add(s);
                }
            }
            preferred.sort((a, b) -> Integer.compare(getAv1ServerPriority(a), getAv1ServerPriority(b)));
            other.sort((a, b) -> Integer.compare(getAv1ServerPriority(a), getAv1ServerPriority(b)));
            sorted.addAll(preferred);
            sorted.addAll(other);
            return sorted;
        }

        // Para otras fuentes, usar la prioridad predeterminada
        for (String priority : SERVER_PRIORITY) {
            for (int i = remaining.size() - 1; i >= 0; i--) {
                Server s = remaining.get(i);
                if (s.getNombre() != null && s.getNombre().equalsIgnoreCase(priority)) {
                    sorted.add(s);
                    remaining.remove(i);
                }
            }
        }
        sorted.addAll(remaining);
        return sorted;
    }

    public static int getAv1ServerPriority(@Nullable Server server) {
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

    public static boolean isAv1HlsServer(@Nullable Server server) {
        if (server == null) return false;
        String name = server.getNombre() == null ? "" : server.getNombre().toLowerCase();
        String url = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();
        return name.contains("hls")
                || url.contains(".m3u8")
                || url.contains("master.m3u8")
                || url.contains("index.m3u8")
                || url.contains("/hls/")
                || url.contains("zilla-networks")
                || url.contains("player.zilla");
    }

    public static int findPreferredAv1HlsIndex(List<Server> servers, @Nullable String langCode) {
        if (servers == null || servers.isEmpty()) return -1;

        if (langCode != null) {
            for (int i = 0; i < servers.size(); i++) {
                Server server = servers.get(i);
                if (isAv1HlsServer(server) && PlayerLanguageManager.serverMatchesLanguage(server, langCode)) {
                    return i;
                }
            }
        }

        for (int i = 0; i < servers.size(); i++) {
            if (isAv1HlsServer(servers.get(i))) return i;
        }
        return -1;
    }

    public static boolean isJkLikeServer(@Nullable Server server) {
        if (server == null) return false;
        try {
            String name = server.getNombre() == null ? "" : server.getNombre().toLowerCase();
            String url = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();
            return name.contains("desu") || name.contains("magi") || name.contains("jklatino")
                    || name.contains("jkanime player") || name.contains("jkplayer")
                    || url.contains("jkdesu.com") || url.contains("jkdesa.com")
                    || url.contains("jkplayers.com") || url.contains("playmudos.com");
        } catch (Exception e) { return false; }
    }

    public static boolean isJKAnimeDirectUrl(@Nullable String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return lower.contains("jkanime.net") || lower.contains("jkdesu.com")
                || lower.contains("jkdesa.com") || lower.contains("jkplayers.com")
                || lower.contains("playmudos.com");
    }

    public static boolean isMoonLikeServer(@Nullable Server server) {
        if (server == null) return false;
        try {
            String name = server.getNombre() == null ? "" : server.getNombre().toLowerCase();
            String url = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();
            return name.contains("moon") || name.contains("descargar") || url.contains("filemoon") || url.contains("moonplayer") || url.contains("f75s.com");
        } catch (Exception e) { return false; }
    }

    public static boolean isVoeLikeServer(@Nullable Server server) {
        if (server == null) return false;
        try {
            String name = server.getNombre() == null ? "" : server.getNombre().toLowerCase();
            String url = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();
            return name.contains("voe") || url.contains("voe") || url.contains("jamesbornmain");
        } catch (Exception e) { return false; }
    }

    public static boolean isFastStartPreferredServer(@Nullable Server server, boolean isAv1Playback) {
        if (server == null) return false;
        if (isAv1Playback) {
            return isAv1HlsServer(server);
        }
        return isJkLikeServer(server);
    }
}
