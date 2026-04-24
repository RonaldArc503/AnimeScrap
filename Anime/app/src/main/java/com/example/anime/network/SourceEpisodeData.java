package com.example.anime.network;

import com.example.anime.models.Server;

import java.util.ArrayList;
import java.util.List;

/**
 * Modelo neutral de episodio para unificar múltiples fuentes.
 */
public class SourceEpisodeData {
    public String titulo;
    public List<Server> servers;
    public boolean isLatino;

    public SourceEpisodeData() {
        this.servers = new ArrayList<>();
    }
}
