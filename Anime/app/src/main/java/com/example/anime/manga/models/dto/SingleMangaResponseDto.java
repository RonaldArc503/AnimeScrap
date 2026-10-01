package com.example.anime.manga.models.dto;

import com.google.gson.annotations.SerializedName;

public class SingleMangaResponseDto {
    @SerializedName("result")
    public String result;

    @SerializedName("response")
    public String response;

    @SerializedName("data")
    public MangaDto data;
}
