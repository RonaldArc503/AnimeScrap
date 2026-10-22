package com.example.anime.models;

public class AnimeSchedule {
    public int anilistId;
    public int malId;
    public long airingAt;
    public int episode;
    public java.util.List<String> titles = new java.util.ArrayList<>();
    public String day;
    public String title;
    public String imageUrl;
    public String detailUrl;

    public AnimeSchedule(String day, String title, String imageUrl, String detailUrl) {
        this.day = day;
        this.title = title;
        this.imageUrl = imageUrl;
        this.detailUrl = detailUrl;
    }
}
