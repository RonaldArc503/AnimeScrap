package com.example.anime.models;

import java.io.Serializable;

public class Episode implements Serializable {
    private String title;
    private String episodeNumber;
    private String detailUrl;
    private String thumbnail;
    private int episodeNumberInt = -1;

    public Episode() {}

    public Episode(String title, String episodeNumber, String detailUrl, String thumbnail) {
        this.title = title;
        this.episodeNumber = episodeNumber;
        this.detailUrl = detailUrl;
        this.thumbnail = thumbnail;
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getEpisodeNumber() { return episodeNumber; }
    public void setEpisodeNumber(String episodeNumber) { this.episodeNumber = episodeNumber; }

    public String getDetailUrl() { return detailUrl; }
    public void setDetailUrl(String detailUrl) { this.detailUrl = detailUrl; }

    public String getThumbnail() { return thumbnail; }
    public void setThumbnail(String thumbnail) { this.thumbnail = thumbnail; }

    public int getEpisodeNumberInt() { return episodeNumberInt; }
    public void setEpisodeNumberInt(int episodeNumberInt) { this.episodeNumberInt = episodeNumberInt; }
}
