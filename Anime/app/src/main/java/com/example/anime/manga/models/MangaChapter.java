package com.example.anime.manga.models;

import androidx.annotation.Keep;
import java.io.Serializable;

/**
 * Modelo de dominio para un capítulo de Manga.
 */
@Keep
public class MangaChapter implements Serializable {

    public static final String SOURCE_MANGADEX = "mangadex";
    public static final String SOURCE_MANGAFIRE = "mangafire";
    public static final String SOURCE_MANHUATOP = "manhuatop";
    public static final String SOURCE_LECTORTMO = "lectortmo";
    public static final String SOURCE_LECTORMANGAS_LAT = "lectormangas_lat";
    public static final String SOURCE_ONFMANGAS = "onfmangas";

    private String id;
    private String chapterNumber;
    private String title;
    private String scanlationGroup;
    private String translatedLanguage;
    private int pagesCount;
    private String externalUrl;
    private boolean isExternal;
    private String readableAt;
    private boolean isRead = false;
    private String source = SOURCE_MANGADEX;
    private boolean isFallbackEnglish = false;

    public MangaChapter() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getChapterNumber() {
        return chapterNumber != null ? chapterNumber : "";
    }

    public void setChapterNumber(String chapterNumber) {
        this.chapterNumber = chapterNumber;
    }

    public String getTitle() {
        return title != null ? title : "";
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getScanlationGroup() {
        return scanlationGroup != null ? scanlationGroup : "Scan";
    }

    public void setScanlationGroup(String scanlationGroup) {
        this.scanlationGroup = scanlationGroup;
    }

    public String getTranslatedLanguage() {
        return translatedLanguage != null ? translatedLanguage : "es";
    }

    public void setTranslatedLanguage(String translatedLanguage) {
        this.translatedLanguage = translatedLanguage;
    }

    public int getPagesCount() {
        return pagesCount;
    }

    public void setPagesCount(int pagesCount) {
        this.pagesCount = pagesCount;
    }

    public String getExternalUrl() {
        return externalUrl;
    }

    public void setExternalUrl(String externalUrl) {
        this.externalUrl = externalUrl;
    }

    public boolean isExternal() {
        return isExternal;
    }

    public void setExternal(boolean external) {
        isExternal = external;
    }

    public String getReadableAt() {
        return readableAt;
    }

    public void setReadableAt(String readableAt) {
        this.readableAt = readableAt;
    }

    public boolean isRead() {
        return isRead;
    }

    public void setRead(boolean read) {
        isRead = read;
    }

    public String getSource() {
        return source != null ? source : SOURCE_MANGADEX;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public boolean isFallbackEnglish() {
        return isFallbackEnglish;
    }

    public void setFallbackEnglish(boolean fallbackEnglish) {
        isFallbackEnglish = fallbackEnglish;
    }
}
