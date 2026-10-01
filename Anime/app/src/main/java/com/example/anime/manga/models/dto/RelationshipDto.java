package com.example.anime.manga.models.dto;

import com.google.gson.annotations.SerializedName;

public class RelationshipDto {
    @SerializedName("id")
    public String id;

    @SerializedName("type")
    public String type;

    @SerializedName("attributes")
    public RelationshipAttributesDto attributes;

    public static class RelationshipAttributesDto {
        @SerializedName("fileName")
        public String fileName;

        @SerializedName("name")
        public String name;
    }
}
