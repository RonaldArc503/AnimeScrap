package com.ronaldcolocho.pelirex.network;

import com.google.gson.JsonElement;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Query;

public interface AllCalidadApi {
    @GET("/api/rest/sliders")
    Call<JsonElement> getSliders(
            @Query("type") String type,
            @Query("posts_per_page") int postsPerPage
    );

    @GET("/api/rest/listing")
    Call<JsonElement> getListing(
            @Query("page") int page,
            @Query("post_type") String postType,
            @Query("posts_per_page") int postsPerPage
    );

    @GET("/api/rest/search")
    Call<JsonElement> getSearch(
            @Query("post_type") String postType,
            @Query("query") String query,
            @Query("posts_per_page") int postsPerPage
    );

    @GET("/api/rest/search")
    Call<JsonElement> getSearchPaged(
            @Query("query") String query,
            @Query("page") int page,
            @Query("post_type") String postType,
            @Query("posts_per_page") int postsPerPage
    );

    @GET("/api/rest/player")
    Call<JsonElement> getPlayerConfig(
            @Query("post_id") long postId,
            @Query("_any") int any
    );

    @GET("/api/rest/episodes")
    Call<JsonElement> getSeriesEpisodes(
            @Query("post_id") long postId
    );

    @GET("/api/rest/rating")
    Call<JsonElement> getRating(
            @Query("post_id") long postId
    );

    @GET("/api/rest/related")
    Call<JsonElement> getRelated(
            @Query("post_id") long postId,
            @Query("post_type") String postType,
            @Query("posts_per_page") int postsPerPage
    );
}
