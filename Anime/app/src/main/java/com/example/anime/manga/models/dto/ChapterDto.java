package com.example.anime.manga.models.dto;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class ChapterDto {
    @SerializedName("id")
    public String id;

    @SerializedName("type")
    public String type;

    @SerializedName("attributes")
    public ChapterAttributes attributes;

    @SerializedName("relationships")
    public List<RelationshipDto> relationships;

    public static class ChapterAttributes {
        @SerializedName("volume")
        public String volume;

        @SerializedName("chapter")
        public String chapter;

        @SerializedName("title")
        public String title;

        @SerializedName("translatedLanguage")
        public String translatedLanguage;

        @SerializedName("externalUrl")
        public String externalUrl;

        @SerializedName("pages")
        public int pages;

        @SerializedName("publishAt")
        public String publishAt;

        @SerializedName("readableAt")
        public String readableAt;
    }
}
