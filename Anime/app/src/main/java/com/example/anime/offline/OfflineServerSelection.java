package com.example.anime.offline;

import com.example.anime.models.Server;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A download never changes its requested language when a server fails. */
public final class OfflineServerSelection {
    private OfflineServerSelection() {}

    public static List<Server> select(List<Server> servers, String language) {
        List<Server> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (servers == null || !("es".equals(language) || "ja".equals(language))) return result;
        for (Server server : servers) {
            if (server == null || server.getEmbedUrl() == null || server.getEmbedUrl().trim().isEmpty()
                    || server.getLanguage() == null || !language.equals(server.getLanguage().getCode())) continue;
            if (seen.add(server.getEmbedUrl().trim())) result.add(server);
        }
        return result;
    }
}
