package com.example.anime.player;

import androidx.annotation.Nullable;

import com.example.anime.models.Server;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Gestor modular de prioridades, selección y ordenamiento de servidores:
 * - Selección de mejor servidor inicial (autoplay) según idioma y fuente (AV1, JK, LatinoYT).
 * - Selección secuencial de siguiente servidor para failover automático.
 * - Prioridad y ordenamiento de servidores para reproducción estable.
 * - Validación de URLs directas reproducibles (ExoPlayer vs WebView).
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 16).
 */
public final class EpisodeServerPriorityManager {

    public static final List<String> LATINO_SERVER_FALLBACK_ORDER = Arrays.asList(
            "alpha", "moon", "your", "descargar", "tera"
    );

    private EpisodeServerPriorityManager() {
        // Utility class
    }

    public static List<Server> sortServersByPriority(
            @Nullable List<Server> servers,
            boolean isAv1Playback,
            @Nullable String langCode) {
        return EpisodeServerResolver.sortServersByPriority(servers, isAv1Playback, langCode);
    }

    public static int getAv1ServerPriority(@Nullable Server server) {
        return EpisodeServerResolver.getAv1ServerPriority(server);
    }

    /** Only for a known JKAnime catalog; keep variants and the remaining entries stable. */
    public static List<Server> sortJkServersByPriority(@Nullable List<Server> servers) {
        List<Server> sorted = servers == null ? new ArrayList<>() : new ArrayList<>(servers);
        sorted.sort((a, b) -> Integer.compare(jkPriority(a), jkPriority(b)));
        return sorted;
    }

    private static int jkPriority(@Nullable Server server) {
        String name = server == null || server.getNombre() == null ? "" : server.getNombre();
        name = name.split("\\(", 2)[0].trim().toLowerCase(Locale.ROOT);
        if ("desu".equals(name)) return 0;
        if ("magi".equals(name)) return 1;
        if ("voe".equals(name)) return 2;
        return 3;
    }

    public static boolean isFastStartPreferredServer(@Nullable Server server, boolean isAv1Playback) {
        return EpisodeServerResolver.isFastStartPreferredServer(server, isAv1Playback);
    }

    public static int findPreferredAv1HlsIndex(@Nullable List<Server> servers, @Nullable String langCode) {
        return EpisodeServerResolver.findPreferredAv1HlsIndex(servers, langCode);
    }

    public static boolean isAv1HlsServer(@Nullable Server server) {
        return EpisodeServerResolver.isAv1HlsServer(server);
    }

    public static int findPreferredLatinoServerIndex(
            @Nullable List<Server> servers,
            @Nullable Set<Integer> excludedIndexes) {
        if (servers == null || servers.isEmpty()) return -1;
        for (String keyword : LATINO_SERVER_FALLBACK_ORDER) {
            for (int i = 0; i < servers.size(); i++) {
                if (excludedIndexes != null && excludedIndexes.contains(i)) continue;
                String name = servers.get(i).getNombre();
                if (name != null && name.toLowerCase().contains(keyword)) {
                    return i;
                }
            }
        }
        return -1;
    }

    public static int resolveBestServerIndex(
            @Nullable List<Server> servers,
            @Nullable Set<Integer> attemptedIndexes,
            int savedSuccessfulIndex,
            boolean isAv1Playback,
            @Nullable String langCode,
            boolean isLatinoYT) {

        if (servers == null || servers.isEmpty()) return -1;

        // 1. Si existe servidor guardado exitoso para este episodio y no ha fallado aún
        if (savedSuccessfulIndex >= 0 && savedSuccessfulIndex < servers.size()
                && (attemptedIndexes == null || !attemptedIndexes.contains(savedSuccessfulIndex))) {
            return savedSuccessfulIndex;
        }

        // 2. Para AnimeAV1: priorizar primero el idioma preferido del usuario
        if (isAv1Playback) {
            String targetLang = langCode != null ? langCode : "es";
            int bestLangIndex = -1;
            int bestLangPriority = Integer.MAX_VALUE;

            for (int i = 0; i < servers.size(); i++) {
                if (attemptedIndexes != null && attemptedIndexes.contains(i)) continue;
                Server s = servers.get(i);
                if (PlayerLanguageManager.serverMatchesLanguage(s, targetLang)) {
                    int p = getAv1ServerPriority(s);
                    if (p < bestLangPriority) {
                        bestLangPriority = p;
                        bestLangIndex = i;
                    }
                }
            }

            if (bestLangIndex >= 0) {
                return bestLangIndex;
            }

            // Si no hay servidores en el idioma preferido, seleccionar el mejor de cualquier idioma
            int bestOverallIndex = -1;
            int bestOverallPriority = Integer.MAX_VALUE;
            for (int i = 0; i < servers.size(); i++) {
                if (attemptedIndexes != null && attemptedIndexes.contains(i)) continue;
                int p = getAv1ServerPriority(servers.get(i));
                if (p < bestOverallPriority) {
                    bestOverallPriority = p;
                    bestOverallIndex = i;
                }
            }
            if (bestOverallIndex >= 0) {
                return bestOverallIndex;
            }
            return 0;
        }

        // 3. Para LatinoYT
        if (isLatinoYT) {
            int preferredIndex = findPreferredLatinoServerIndex(servers, attemptedIndexes);
            return preferredIndex >= 0 ? preferredIndex : 0;
        }

        // 4. Para otras fuentes: primer servidor no intentado
        for (int i = 0; i < servers.size(); i++) {
            if (attemptedIndexes == null || !attemptedIndexes.contains(i)) {
                return i;
            }
        }
        return 0;
    }

    public static int resolveNextServerIndex(
            @Nullable List<Server> servers,
            @Nullable Set<Integer> attemptedIndexes,
            boolean isAv1Playback,
            boolean isLatinoYT) {

        if (servers == null || servers.isEmpty()) return -1;

        if (isLatinoYT) {
            int preferred = findPreferredLatinoServerIndex(servers, attemptedIndexes);
            if (preferred >= 0) return preferred;
        }

        int bestIndex = -1;
        int bestPriority = Integer.MAX_VALUE;
        for (int i = 0; i < servers.size(); i++) {
            if (attemptedIndexes != null && attemptedIndexes.contains(i)) continue;
            int priority = isAv1Playback ? getAv1ServerPriority(servers.get(i)) : i;
            if (priority < bestPriority) {
                bestPriority = priority;
                bestIndex = i;
            }
        }
        return bestIndex;
    }

    public static boolean isDirectPlayableVideoUrl(@Nullable String url) {
        if (url == null || url.trim().isEmpty()) return false;
        String lower = url.trim().toLowerCase();

        if (lower.contains("player.zilla") || lower.contains("zilla-networks")) {
            return false;
        }

        if (lower.contains("pixeldrain.com/api/file/")) {
            return true;
        }

        String base = lower;
        int q = base.indexOf('?');
        if (q >= 0) base = base.substring(0, q);
        int h = base.indexOf('#');
        if (h >= 0) base = base.substring(0, h);

        if (base.endsWith(".css") || base.endsWith(".js") || base.endsWith(".json") ||
                base.endsWith(".png") || base.endsWith(".jpg") || base.endsWith(".jpeg") ||
                base.endsWith(".gif") || base.endsWith(".svg") || base.endsWith(".ico") ||
                base.endsWith(".woff") || base.endsWith(".woff2") || base.endsWith(".ttf") ||
                base.endsWith(".otf") || base.endsWith(".vtt") || base.endsWith(".srt")) {
            return false;
        }

        return base.matches(".*\\.(m3u8|mp4|webm|mkv|mpd)$") ||
                lower.contains("master.m3u8") || lower.contains("index.m3u8") ||
                lower.contains("/hls/") || lower.contains("/m3u8/");
    }
}
