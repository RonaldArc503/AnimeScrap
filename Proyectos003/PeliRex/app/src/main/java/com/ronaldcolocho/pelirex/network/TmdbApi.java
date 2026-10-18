package com.ronaldcolocho.pelirex.network;

import com.ronaldcolocho.pelirex.model.Movie;
import com.ronaldcolocho.pelirex.model.MovieDetail;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface TmdbApi {
    @GET("movie/popular")
    Call<MovieListResponse> getPopularMovies(
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("page") int page
    );

    @GET("trending/movie/week")
    Call<MovieListResponse> getTrendingMovies(
            @Query("api_key") String apiKey,
            @Query("language") String language
    );

    @GET("movie/{movie_id}")
    Call<MovieDetail> getMovieDetail(
            @Path("movie_id") int movieId,
            @Query("api_key") String apiKey,
            @Query("language") String language
    );

        @GET("tv/{tv_id}")
        Call<MovieDetail> getTvDetail(
            @Path("tv_id") int tvId,
            @Query("api_key") String apiKey,
            @Query("language") String language
        );

    @GET("discover/movie")
    Call<MovieListResponse> discoverMoviesByGenre(
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("with_genres") int genreId,
            @Query("sort_by") String sortBy,
            @Query("page") int page
    );

    @GET("discover/movie")
    Call<MovieListResponse> discoverMoviesByYear(
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("primary_release_year") int year,
            @Query("sort_by") String sortBy,
            @Query("page") int page
    );

    @GET("movie/top_rated")
    Call<MovieListResponse> getTopRatedMovies(
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("page") int page
    );

    @GET("tv/popular")
    Call<MovieListResponse> getPopularTvShows(
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("page") int page
    );

        @GET("discover/tv")
        Call<MovieListResponse> discoverDoramas(
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("with_original_language") String originalLanguage,
            @Query("sort_by") String sortBy,
            @Query("page") int page
        );

    class MovieListResponse {
        private int page;
        private List<Movie> results;
        private int totalPages;
        private int totalResults;

        public int getPage() {
            return page;
        }

        public void setPage(int page) {
            this.page = page;
        }

        public List<Movie> getResults() {
            return results;
        }

        public void setResults(List<Movie> results) {
            this.results = results;
        }

        public int getTotalPages() {
            return totalPages;
        }

        public void setTotalPages(int totalPages) {
            this.totalPages = totalPages;
        }

        public int getTotalResults() {
            return totalResults;
        }

        public void setTotalResults(int totalResults) {
            this.totalResults = totalResults;
        }
    }
}
