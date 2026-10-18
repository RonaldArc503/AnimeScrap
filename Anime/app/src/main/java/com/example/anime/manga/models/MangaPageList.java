package com.example.anime.manga.models;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Contenedor de páginas de un capítulo listo para ser consumido por el lector.
 */
public class MangaPageList implements Serializable {

    private String chapterId;
    private String baseUrl;
    private String hash;
    private List<String> pageUrls = new ArrayList<>();
    private boolean isDataSaver = true;

    public MangaPageList() {
    }

    public MangaPageList(String chapterId, String baseUrl, String hash, List<String> pageUrls, boolean isDataSaver) {
        this.chapterId = chapterId;
        this.baseUrl = baseUrl;
        this.hash = hash;
        this.pageUrls = pageUrls;
        this.isDataSaver = isDataSaver;
    }

    public String getChapterId() {
        return chapterId;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getHash() {
        return hash;
    }

    public List<String> getPageUrls() {
        return pageUrls != null ? pageUrls : new ArrayList<>();
    }

    public int getPageCount() {
        return pageUrls != null ? pageUrls.size() : 0;
    }

    public boolean isDataSaver() {
        return isDataSaver;
    }
}
