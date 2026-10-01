package com.example.anime.manga.models.dto;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class ChapterListResponseDto {
    @SerializedName("result")
    public String result;

    @SerializedName("response")
    public String response;

    @SerializedName("data")
    public List<ChapterDto> data;

    @SerializedName("limit")
    public int limit;

    @SerializedName("offset")
    public int offset;

    @SerializedName("total")
    public int total;
}
