package com.ronaldcolocho.pelirex.repository;

import android.util.Log;

import com.ronaldcolocho.pelirex.model.MovieDetail;
import com.ronaldcolocho.pelirex.network.ApiConstants;
import com.ronaldcolocho.pelirex.network.RetrofitClient;
import com.ronaldcolocho.pelirex.network.TmdbApi;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MovieRepository {
    private static final String TAG = "MovieRepository";
    private static final String TMDB_SORT_BY_POPULARITY = "popularity.desc";
    private static final String DORAMA_ORIGINAL_LANGUAGE = "ko";

    private final TmdbApi tmdbApi;

    public MovieRepository() {
        this(RetrofitClient.getTmdbApi());
    }

    public MovieRepository(TmdbApi tmdbApi) {
        this.tmdbApi = tmdbApi;
    }

    public void getPopularMovies(int page, MovieListCallback callback) {
        Call<TmdbApi.MovieListResponse> call = tmdbApi.getPopularMovies(
                ApiConstants.API_KEY,
                ApiConstants.LANGUAGE_ES,
                page
        );

        executeMovieListCall(call, callback, "getPopularMovies");
    }

    public void getTrendingMovies(MovieListCallback callback) {
        Call<TmdbApi.MovieListResponse> call = tmdbApi.getTrendingMovies(
                ApiConstants.API_KEY,
                ApiConstants.LANGUAGE_ES
        );

        executeMovieListCall(call, callback, "getTrendingMovies");
    }

    public void getTopRatedMovies(int page, MovieListCallback callback) {
        Call<TmdbApi.MovieListResponse> call = tmdbApi.getTopRatedMovies(
                ApiConstants.API_KEY,
                ApiConstants.LANGUAGE_ES,
                page
        );
        executeMovieListCall(call, callback, "getTopRatedMovies");
    }

    public void getMoviesByGenre(int genreId, int page, MovieListCallback callback) {
        Call<TmdbApi.MovieListResponse> call = tmdbApi.discoverMoviesByGenre(
                ApiConstants.API_KEY,
                ApiConstants.LANGUAGE_ES,
                genreId,
                "popularity.desc",
                page
        );
        executeMovieListCall(call, callback, "getMoviesByGenre");
    }

    public void getMoviesByYear(int year, int page, MovieListCallback callback) {
        Call<TmdbApi.MovieListResponse> call = tmdbApi.discoverMoviesByYear(
                ApiConstants.API_KEY,
                ApiConstants.LANGUAGE_ES,
                year,
                "popularity.desc",
                page
        );
        executeMovieListCall(call, callback, "getMoviesByYear");
    }

    public void getPopularTvShows(int page, MovieListCallback callback) {
        Call<TmdbApi.MovieListResponse> call = tmdbApi.getPopularTvShows(
                ApiConstants.API_KEY,
                ApiConstants.LANGUAGE_ES,
                page
        );
        executeMovieListCall(call, callback, "getPopularTvShows");
    }

    public void getDoramas(int page, MovieListCallback callback) {
        Call<TmdbApi.MovieListResponse> call = tmdbApi.discoverDoramas(
                ApiConstants.API_KEY,
                ApiConstants.LANGUAGE_ES,
                DORAMA_ORIGINAL_LANGUAGE,
                TMDB_SORT_BY_POPULARITY,
                page
        );
        executeMovieListCall(call, callback, "getDoramas");
    }

    public void getMovieDetail(int movieId, MovieDetailCallback callback) {
        Call<MovieDetail> call = tmdbApi.getMovieDetail(
                movieId,
                ApiConstants.API_KEY,
                ApiConstants.LANGUAGE_ES
        );

        executeMovieDetailCall(call, callback, "getMovieDetail");
    }

    public void getContentDetail(int contentId, boolean isTvContent, MovieDetailCallback callback) {
        Call<MovieDetail> call;
        String operationName;

        if (isTvContent) {
            call = tmdbApi.getTvDetail(
                    contentId,
                    ApiConstants.API_KEY,
                    ApiConstants.LANGUAGE_ES
            );
            operationName = "getTvDetail";
        } else {
            call = tmdbApi.getMovieDetail(
                    contentId,
                    ApiConstants.API_KEY,
                    ApiConstants.LANGUAGE_ES
            );
            operationName = "getMovieDetail";
        }

        executeMovieDetailCall(call, callback, operationName);
    }

    private void executeMovieDetailCall(Call<MovieDetail> call,
                                        MovieDetailCallback callback,
                                        String operationName) {

        call.enqueue(new Callback<MovieDetail>() {
            @Override
            public void onResponse(Call<MovieDetail> call, Response<MovieDetail> response) {
                if (callback == null) {
                    return;
                }

                if (response.code() != 200) {
                    String errorMessage = buildHttpErrorMessage(operationName, response.code());
                    Log.d(TAG, errorMessage);
                    callback.onError(errorMessage);
                    return;
                }

                MovieDetail movieDetail = response.body();
                if (movieDetail == null) {
                    String errorMessage = operationName + " returned an empty response";
                    Log.d(TAG, errorMessage);
                    callback.onError(errorMessage);
                    return;
                }

                callback.onSuccess(movieDetail);
            }

            @Override
            public void onFailure(Call<MovieDetail> call, Throwable throwable) {
                notifyNetworkError(callback, operationName, throwable);
            }
        });
    }

    private void executeMovieListCall(Call<TmdbApi.MovieListResponse> call,
                                      MovieListCallback callback,
                                      String operationName) {
        call.enqueue(new Callback<TmdbApi.MovieListResponse>() {
            @Override
            public void onResponse(Call<TmdbApi.MovieListResponse> call,
                                   Response<TmdbApi.MovieListResponse> response) {
                if (callback == null) {
                    return;
                }

                if (response.code() != 200) {
                    String errorMessage = buildHttpErrorMessage(operationName, response.code());
                    Log.d(TAG, errorMessage);
                    callback.onError(errorMessage);
                    return;
                }

                TmdbApi.MovieListResponse movieListResponse = response.body();
                if (movieListResponse == null
                        || movieListResponse.getResults() == null
                        || movieListResponse.getResults().isEmpty()) {
                    String errorMessage = operationName + " returned an empty response";
                    Log.d(TAG, errorMessage);
                    callback.onError(errorMessage);
                    return;
                }

                callback.onSuccess(movieListResponse.getResults());
            }

            @Override
            public void onFailure(Call<TmdbApi.MovieListResponse> call, Throwable throwable) {
                notifyNetworkError(callback, operationName, throwable);
            }
        });
    }

    private String buildHttpErrorMessage(String operationName, int statusCode) {
        return operationName + " failed with HTTP status code " + statusCode;
    }

    private void notifyNetworkError(MovieListCallback callback, String operationName, Throwable throwable) {
        if (callback == null) {
            return;
        }

        String errorMessage = buildNetworkErrorMessage(operationName, throwable);
        Log.d(TAG, errorMessage);
        callback.onError(errorMessage);
    }

    private void notifyNetworkError(MovieDetailCallback callback, String operationName, Throwable throwable) {
        if (callback == null) {
            return;
        }

        String errorMessage = buildNetworkErrorMessage(operationName, throwable);
        Log.d(TAG, errorMessage);
        callback.onError(errorMessage);
    }

    private String buildNetworkErrorMessage(String operationName, Throwable throwable) {
        String detail = throwable != null && throwable.getMessage() != null
                ? throwable.getMessage()
                : "Unknown network error";
        return operationName + " failed because of a network error: " + detail;
    }
}
