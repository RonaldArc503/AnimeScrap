package com.example.anime.manga.models;

import androidx.annotation.Keep;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Modelo detallado con metadatos completos de un Manga.
 */
@Keep
public class MangaDetail implements Serializable {

    private String id;
    private String title;
    private String altTitle;
    private String description;
    private String coverUrl;
    private String status;
    private String year;
    private List<String> authors = new ArrayList<>();
    private List<String> tags = new ArrayList<>();
    private List<String> allAltTitles = new ArrayList<>();

    public MangaDetail() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTitle() {
        return title != null ? title : "";
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getAltTitle() {
        return altTitle != null ? altTitle : "";
    }

    public void setAltTitle(String altTitle) {
        this.altTitle = altTitle;
    }

    public String getDescription() {
        return description != null ? description : "";
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCoverUrl() {
        return coverUrl;
    }

    public void setCoverUrl(String coverUrl) {
        this.coverUrl = coverUrl;
    }

    public String getStatus() {
        return status != null ? status : "";
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getYear() {
        return year != null ? year : "";
    }

    public void setYear(String year) {
        this.year = year;
    }

    public List<String> getAuthors() {
        return authors;
    }

    public void setAuthors(List<String> authors) {
        this.authors = authors != null ? authors : new ArrayList<>();
    }

    public List<String> getTags() {
        return tags;
    }

    public void setTags(List<String> tags) {
        this.tags = tags != null ? tags : new ArrayList<>();
    }

    public List<String> getAllAltTitles() {
        return allAltTitles != null ? allAltTitles : new ArrayList<>();
    }

    public void setAllAltTitles(List<String> allAltTitles) {
        this.allAltTitles = allAltTitles != null ? allAltTitles : new ArrayList<>();
    }
}
