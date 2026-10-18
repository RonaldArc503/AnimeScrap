package com.ronaldcolocho.pelirex.network;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import okhttp3.OkHttpClient;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public final class RetrofitClient {
    private static volatile Retrofit retrofit;
    private static volatile Retrofit allCalidadRetrofit;

    private RetrofitClient() {
    }

    public static Retrofit getInstance() {
        if (retrofit == null) {
            synchronized (RetrofitClient.class) {
                if (retrofit == null) {
                    retrofit = buildRetrofit();
                }
            }
        }

        return retrofit;
    }

    public static TmdbApi getTmdbApi() {
        return getInstance().create(TmdbApi.class);
    }

    public static AllCalidadApi getAllCalidadApi() {
        if (allCalidadRetrofit == null) {
            synchronized (RetrofitClient.class) {
                if (allCalidadRetrofit == null) {
                    allCalidadRetrofit = buildRetrofit(ApiConstants.ALLCALIDAD_BASE_URL);
                }
            }
        }

        return allCalidadRetrofit.create(AllCalidadApi.class);
    }

    private static Retrofit buildRetrofit() {
        return buildRetrofit(ApiConstants.BASE_URL);
    }

    private static Retrofit buildRetrofit(String baseUrl) {
        HttpLoggingInterceptor loggingInterceptor = new HttpLoggingInterceptor();
        loggingInterceptor.setLevel(HttpLoggingInterceptor.Level.BODY);

        OkHttpClient okHttpClient = new OkHttpClient.Builder()
                .addInterceptor(loggingInterceptor)
                .build();

        Gson gson = new GsonBuilder()
                .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
                .create();

        return new Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(okHttpClient)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build();
    }
}
