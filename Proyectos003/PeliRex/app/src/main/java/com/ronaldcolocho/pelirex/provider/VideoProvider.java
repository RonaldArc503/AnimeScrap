package com.ronaldcolocho.pelirex.provider;

import java.util.List;

public interface VideoProvider {
    void getMovieSources(long postId, SourcesCallback callback);

    default void getMovieSources(long postId, String movieTitle, SourcesCallback callback) {
        getMovieSources(postId, callback);
    }

    default void getMovieSources(long postId,
                                 String movieTitle,
                                 String movieOverview,
                                 String originalTitle,
                                 SourcesCallback callback) {
        getMovieSources(postId, movieTitle, callback);
    }

    void getSeriesEpisodes(long postId, SourcesCallback callback);

    void getPlayerConfig(long postId, PlayerConfigCallback callback);

    interface SourcesCallback {
        void onSuccess(List<VideoSource> sources);

        void onError(String errorMessage);
    }

    interface PlayerConfigCallback {
        void onSuccess(PlayerResponse playerResponse);

        void onError(String errorMessage);
    }
}
