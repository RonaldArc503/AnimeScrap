package com.example.anime.manga.models.dto;

import com.google.gson.annotations.SerializedName;
import java.util.List;
import java.util.Map;

public class MangaDto {
    @SerializedName("id")
    public String id;

    @SerializedName("type")
    public String type;

    @SerializedName("attributes")
    public MangaAttributes attributes;

    @SerializedName("relationships")
    public List<RelationshipDto> relationships;

    public static class MangaAttributes {
        @SerializedName("title")
        public Map<String, String> title;

        @SerializedName("altTitles")
        public List<Map<String, String>> altTitles;

        @SerializedName("description")
        public Map<String, String> description;

        @SerializedName("status")
        public String status;

        @SerializedName("year")
        public Integer year;

        @SerializedName("contentRating")
        public String contentRating;

        @SerializedName("tags")
        public List<TagDto> tags;

        @SerializedName("latestUploadedChapter")
        public String latestUploadedChapter;
    }

    public static class TagDto {
        @SerializedName("id")
        public String id;

        @SerializedName("type")
        public String type;

        @SerializedName("attributes")
        public TagAttributes attributes;

        public static class TagAttributes {
            @SerializedName("name")
            public Map<String, String> name;

            @SerializedName("group")
            public String group;
        }
    }
}
