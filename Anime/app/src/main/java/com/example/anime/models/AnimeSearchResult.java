package com.example.anime.models;

public class AnimeSearchResult {
    public String title;
    public String imageUrl;
    public String detailUrl;

    public AnimeSearchResult(String title, String imageUrl, String detailUrl) {
        this.title = title;
        this.imageUrl = imageUrl;
        this.detailUrl = detailUrl;
    }
}
