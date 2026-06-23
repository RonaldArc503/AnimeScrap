package com.ronaldcolocho.pelirex.model;

import java.io.Serializable;

public class Movie implements Serializable {
    private static final long serialVersionUID = 1L;
    public static final String MEDIA_TYPE_MOVIE = "movie";
    public static final String MEDIA_TYPE_TV = "tv";

    private int id;
    private String title;
    private String name;
    private String posterPath;
    private String backdropPath;
    private double voteAverage;
    private String releaseDate;
    private String firstAirDate;
    private String mediaType;

    public Movie() {
    }

    public Movie(int id, String title, String posterPath, String backdropPath,
                 double voteAverage, String releaseDate) {
        this.id = id;
        this.title = title;
        this.posterPath = posterPath;
        this.backdropPath = backdropPath;
        this.voteAverage = voteAverage;
        this.releaseDate = releaseDate;
    }

    public Movie(int id, String title, String genre, String overview, int releaseYear, float rating) {
        this.id = id;
        this.title = title;
        this.posterPath = "";
        this.backdropPath = "";
        this.voteAverage = rating;
        this.releaseDate = String.valueOf(releaseYear);
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getTitle() {
        return (title != null && !title.isEmpty()) ? title : name;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPosterPath() {
        return posterPath;
    }

    public void setPosterPath(String posterPath) {
        this.posterPath = posterPath;
    }

    public String getBackdropPath() {
        return backdropPath;
    }

    public void setBackdropPath(String backdropPath) {
        this.backdropPath = backdropPath;
    }

    public double getVoteAverage() {
        return voteAverage;
    }

    public void setVoteAverage(double voteAverage) {
        this.voteAverage = voteAverage;
    }

    public String getReleaseDate() {
        return (releaseDate != null && !releaseDate.isEmpty()) ? releaseDate : firstAirDate;
    }

    public void setReleaseDate(String releaseDate) {
        this.releaseDate = releaseDate;
    }

    public String getFirstAirDate() {
        return firstAirDate;
    }

    public void setFirstAirDate(String firstAirDate) {
        this.firstAirDate = firstAirDate;
    }

    public String getMediaType() {
        if (mediaType != null && !mediaType.trim().isEmpty()) {
            return mediaType;
        }

        if (firstAirDate != null && !firstAirDate.trim().isEmpty()
                && (releaseDate == null || releaseDate.trim().isEmpty())) {
            return MEDIA_TYPE_TV;
        }

        return MEDIA_TYPE_MOVIE;
    }

    public void setMediaType(String mediaType) {
        this.mediaType = mediaType;
    }

    public boolean isTvContent() {
        return MEDIA_TYPE_TV.equalsIgnoreCase(getMediaType());
    }

    public String getGenre() {
        return "";
    }

    public String getOverview() {
        return "";
    }

    public int getReleaseYear() {
        if (releaseDate == null || releaseDate.length() < 4) {
            return 0;
        }

        try {
            return Integer.parseInt(releaseDate.substring(0, 4));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    public float getRating() {
        return (float) voteAverage;
    }
}
