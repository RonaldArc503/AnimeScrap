package com.example.anime.manga.models;

import androidx.annotation.Keep;
import com.google.firebase.firestore.IgnoreExtraProperties;
import com.google.gson.annotations.SerializedName;

import java.io.Serializable;

@Keep
@IgnoreExtraProperties
public class MangaFavorite implements Serializable {

    @SerializedName("mangaId")
    private String mangaId;

    @SerializedName("title")
    private String title;

    @SerializedName("coverUrl")
    private String coverUrl;

    @SerializedName("status")
    private String status;

    @SerializedName("year")
    private String year;

    @SerializedName("addedAt")
    private long addedAt;

    public MangaFavorite() {
    }

    public MangaFavorite(String mangaId, String title, String coverUrl, String status, String year) {
        this.mangaId = mangaId;
        this.title = title;
        this.coverUrl = coverUrl;
        this.status = status;
        this.year = year;
        this.addedAt = System.currentTimeMillis();
    }

    public String getMangaId() {
        return mangaId != null ? mangaId : "";
    }

    public void setMangaId(String mangaId) {
        this.mangaId = mangaId;
    }

    public String getTitle() {
        return title != null ? title : "";
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getCoverUrl() {
        return coverUrl != null ? coverUrl : "";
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

    public long getAddedAt() {
        return addedAt;
    }

    public void setAddedAt(long addedAt) {
        this.addedAt = addedAt;
    }

    public MangaItem toMangaItem() {
        MangaItem item = new MangaItem();
        item.setId(this.mangaId);
        item.setTitle(this.title);
        item.setCoverUrl(this.coverUrl);
        item.setStatus(this.status);
        item.setYear(this.year);
        return item;
    }
}
