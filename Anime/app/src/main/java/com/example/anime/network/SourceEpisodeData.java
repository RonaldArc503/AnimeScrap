package com.example.anime.network;

import com.example.anime.models.AudioLanguage;
import com.example.anime.models.Server;

import java.util.ArrayList;
import java.util.List;

public class SourceEpisodeData {
    public String titulo;
    public List<Server> servers;
    public List<AudioLanguage> availableLanguages;

    public SourceEpisodeData() {
        this.servers = new ArrayList<>();
        this.availableLanguages = new ArrayList<>();
    }
}
