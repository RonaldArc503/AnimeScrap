package com.example.anime.models;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class AnimeDetail implements Serializable {
    private String title;
    private String poster;
    private String description;
    private boolean hasLatino = false;
    private List<Season> seasons = new ArrayList<>();
    private List<String> seasonUrls = new ArrayList<>();  // URLs de temporadas adicionales detectadas

    public AnimeDetail() {}

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getPoster() { return poster; }
    public void setPoster(String poster) { this.poster = poster; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public boolean isHasLatino() { return hasLatino; }
    public void setHasLatino(boolean hasLatino) { this.hasLatino = hasLatino; }

    public List<Season> getSeasons() { return seasons; }
    public void setSeasons(List<Season> seasons) { this.seasons = seasons; }

    public List<String> getSeasonUrls() { return seasonUrls; }
    public void setSeasonUrls(List<String> seasonUrls) { this.seasonUrls = seasonUrls != null ? seasonUrls : new ArrayList<>(); }
    public void addSeasonUrl(String url) { if (url != null && !url.isEmpty()) this.seasonUrls.add(url); }
}
