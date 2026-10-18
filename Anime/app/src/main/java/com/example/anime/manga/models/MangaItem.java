package com.example.anime.manga.models;

import androidx.annotation.Keep;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Modelo ligero de Manga para tarjetas, carruseles y resultados de búsqueda.
 */
@Keep
public class MangaItem implements Serializable {

    private String id;
    private String title;
    private String description;
    private String coverUrl;
    private String status;
    private String year;
    private List<String> tags = new ArrayList<>();

    public MangaItem() {
    }

    public MangaItem(String id, String title, String coverUrl, String status) {
        this.id = id;
        this.title = title;
        this.coverUrl = coverUrl;
        this.status = status;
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

    public List<String> getTags() {
        return tags;
    }

    public void setTags(List<String> tags) {
        this.tags = tags != null ? tags : new ArrayList<>();
    }
}
