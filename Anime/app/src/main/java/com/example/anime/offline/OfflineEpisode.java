package com.example.anime.offline;

import com.example.anime.models.AnimeItem;
import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import com.example.anime.models.Server;
import java.util.List;

public final class OfflineEpisode {
    public AnimeItem item;
    public String owner;
    public String serverUrl;
    public String serverName;
    public String language;
    public int maxHeight;
    public boolean automatic;
    public List<Server> candidates;
    public int serverIndex;
    public String packageId;
    public String packageLabel;
    public boolean isolatedCache;

    public byte[] encode() { return new Gson().toJson(this).getBytes(StandardCharsets.UTF_8); }

    public static OfflineEpisode decode(byte[] data) {
        try {
            OfflineEpisode episode = new Gson().fromJson(new String(data, StandardCharsets.UTF_8), OfflineEpisode.class);
            return episode != null && episode.item != null && episode.item.getDetailUrl() != null
                    && episode.owner != null && episode.serverUrl != null ? episode : null;
        } catch (RuntimeException ignored) { return null; }
    }
}
