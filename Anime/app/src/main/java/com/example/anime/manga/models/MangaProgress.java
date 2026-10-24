package com.example.anime.manga.models;

import androidx.annotation.Keep;
import com.google.firebase.firestore.Exclude;
import com.google.firebase.firestore.IgnoreExtraProperties;
import com.google.gson.annotations.SerializedName;
import java.io.Serializable;

/**
 * Modelo para rastrear el progreso de lectura de un manga.
 */
@Keep
@IgnoreExtraProperties
public class MangaProgress implements Serializable {

    @SerializedName("mangaId")
    private String mangaId;

    @SerializedName("mangaTitle")
    private String mangaTitle;

    @SerializedName("coverUrl")
    private String coverUrl;

    @SerializedName("chapterId")
    private String chapterId;

    @SerializedName("chapterNumber")
    private String chapterNumber;

    @SerializedName("chapterTitle")
    private String chapterTitle;

    @SerializedName("currentPage")
    private int currentPage = 1;

    @SerializedName("totalPages")
    private int totalPages = 1;

    // Fraction of the vertical image above the viewport, independent of screen width.
    @SerializedName("verticalPageOffset")
    private double verticalPageOffset;

    @SerializedName("lastReadTimestamp")
    private long lastReadTimestamp;

    public MangaProgress() {
    }

    public MangaProgress(String mangaId, String mangaTitle, String coverUrl, String chapterId,
                         String chapterNumber, String chapterTitle, int currentPage, int totalPages) {
        this.mangaId = mangaId;
        this.mangaTitle = mangaTitle;
        this.coverUrl = coverUrl;
        this.chapterId = chapterId;
        this.chapterNumber = chapterNumber;
        this.chapterTitle = chapterTitle;
        this.currentPage = currentPage;
        this.totalPages = totalPages;
        this.lastReadTimestamp = System.currentTimeMillis();
    }

    public String getMangaId() {
        return mangaId;
    }

    public void setMangaId(String mangaId) {
        this.mangaId = mangaId;
    }

    public String getMangaTitle() {
        return mangaTitle != null ? mangaTitle : "";
    }

    public void setMangaTitle(String mangaTitle) {
        this.mangaTitle = mangaTitle;
    }

    public String getCoverUrl() {
        return coverUrl;
    }

    public void setCoverUrl(String coverUrl) {
        this.coverUrl = coverUrl;
    }

    public String getChapterId() {
        return chapterId;
    }

    public void setChapterId(String chapterId) {
        this.chapterId = chapterId;
    }

    public String getChapterNumber() {
        return chapterNumber != null ? chapterNumber : "";
    }

    public void setChapterNumber(String chapterNumber) {
        this.chapterNumber = chapterNumber;
    }

    public String getChapterTitle() {
        return chapterTitle != null ? chapterTitle : "";
    }

    public void setChapterTitle(String chapterTitle) {
        this.chapterTitle = chapterTitle;
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public void setCurrentPage(int currentPage) {
        this.currentPage = currentPage;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public void setTotalPages(int totalPages) {
        this.totalPages = totalPages;
    }

    public double getVerticalPageOffset() {
        return MangaReadingPosition.clampOffset(verticalPageOffset);
    }

    public void setVerticalPageOffset(double verticalPageOffset) {
        this.verticalPageOffset = MangaReadingPosition.clampOffset(verticalPageOffset);
    }

    public long getLastReadTimestamp() {
        return lastReadTimestamp;
    }

    public void setLastReadTimestamp(long lastReadTimestamp) {
        this.lastReadTimestamp = lastReadTimestamp;
    }

    @Exclude
    public int getProgressPercent() {
        if (totalPages <= 0) return 0;
        int pct = (int) Math.round(((double) currentPage / totalPages) * 100);
        return Math.min(Math.max(pct, 0), 100);
    }

    public void setProgressPercent(int progressPercent) {
        // Compatibilidad con Firestore si el campo ya fue persistido
    }
}
