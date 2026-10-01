package com.example.anime.manga.models;

import java.io.Serializable;

/**
 * Modelo para rastrear el progreso de lectura de un manga.
 */
public class MangaProgress implements Serializable {

    private String mangaId;
    private String mangaTitle;
    private String coverUrl;
    private String chapterId;
    private String chapterNumber;
    private String chapterTitle;
    private int currentPage = 1;
    private int totalPages = 1;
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

    public long getLastReadTimestamp() {
        return lastReadTimestamp;
    }

    public void setLastReadTimestamp(long lastReadTimestamp) {
        this.lastReadTimestamp = lastReadTimestamp;
    }

    public int getProgressPercent() {
        if (totalPages <= 0) return 0;
        int pct = (int) Math.round(((double) currentPage / totalPages) * 100);
        return Math.min(Math.max(pct, 0), 100);
    }
}
