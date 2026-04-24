package com.example.anime.models;

public class AnimeSchedule {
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
