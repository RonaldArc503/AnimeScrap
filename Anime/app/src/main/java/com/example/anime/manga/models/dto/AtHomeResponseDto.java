package com.example.anime.manga.models.dto;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class AtHomeResponseDto {
    @SerializedName("result")
    public String result;

    @SerializedName("baseUrl")
    public String baseUrl;

    @SerializedName("chapter")
    public AtHomeChapter chapter;

    public static class AtHomeChapter {
        @SerializedName("hash")
        public String hash;

        @SerializedName("data")
        public List<String> data;

        @SerializedName("dataSaver")
        public List<String> dataSaver;
    }
}
