package com.example.anime.models;

/**
 * Representa un servidor de video disponible con su nombre y URL
 */
public class VideoServer {
    private String name;
    private String url;
    private int index;

    public VideoServer(String name, String url, int index) {
        this.name = name;
        this.url = url;
        this.index = index;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public int getIndex() {
        return index;
    }

    public void setIndex(int index) {
        this.index = index;
    }

    @Override
    public String toString() {
        return name != null ? name : "Servidor " + (index + 1);
    }
}
