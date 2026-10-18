package com.ronaldcolocho.pelirex.network;

import com.ronaldcolocho.pelirex.BuildConfig;

public final class ApiConstants {
    public static final String BASE_URL = "https://api.themoviedb.org/3/";
    public static final String ALLCALIDAD_BASE_URL = "https://allcalidad.re/";
    public static final String IMAGE_BASE_URL = "https://image.tmdb.org/t/p/w500/";
    public static final String API_KEY = BuildConfig.TMDB_API_KEY;
    public static final String LANGUAGE_ES = "es-ES";

    private ApiConstants() {
    }
}
