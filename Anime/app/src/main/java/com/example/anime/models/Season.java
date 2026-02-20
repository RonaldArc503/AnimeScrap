package com.example.anime.models;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class Season implements Serializable {
    private String name;
    private List<Episode> episodes = new ArrayList<>();

    public Season() {}

    public Season(String name) { this.name = name; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public List<Episode> getEpisodes() { return episodes; }
    public void setEpisodes(List<Episode> episodes) { this.episodes = episodes; }
}
