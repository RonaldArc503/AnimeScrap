package com.ronaldcolocho.pelirex.provider;

import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ronaldcolocho.pelirex.network.AllCalidadApi;
import com.ronaldcolocho.pelirex.network.RetrofitClient;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AllCalidadProvider implements VideoProvider {
    private static final String TAG = "AllCalidadProvider";
    private static final String PROVIDER_NAME = "AllCalidad";
    private static final String CATALOG_POST_TYPE_MOVIES = "movies";
    private static final String SEARCH_POST_TYPES_FALLBACK = "movies,tvshows,animes";
    private static final String[] SEARCH_POST_TYPE_PRIORITY = new String[]{
            CATALOG_POST_TYPE_MOVIES,
            SEARCH_POST_TYPES_FALLBACK
    };
    private static final int SEARCH_PAGE_SIZE = 16;
    private static final int SEARCH_MAX_PAGES = 3;
    private static final int CATALOG_SLIDER_SIZE = 8;
    private static final int CATALOG_PAGE_SIZE = 16;
    private static final int CATALOG_MAX_PAGES = 40;
    private static final int QUERY_TOKEN_MIN_LENGTH = 4;
    private static final int GENERIC_QUERY_TOKEN_MIN_LENGTH = 3;
    private static final Set<String> OVERVIEW_STOP_WORDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "para", "como", "desde", "hasta", "entre", "sobre", "tras", "ante", "bajo", "cabe",
            "con", "sin", "por", "que", "una", "uno", "unos", "unas", "esta", "este", "estas", "estos",
            "cuando", "donde", "quien", "quienes", "cual", "cuales", "pero", "porque", "aunque", "mismo",
            "mismos", "misma", "mismas", "todo", "toda", "todos", "todas", "del", "los", "las", "the",
            "and", "for", "with", "into", "from", "that", "this", "these", "those", "your", "their"
        )));

    private final AllCalidadApi allCalidadApi;
    private final Gson gson;

    public AllCalidadProvider() {
        this(RetrofitClient.getAllCalidadApi(), new Gson());
    }

    public AllCalidadProvider(AllCalidadApi allCalidadApi, Gson gson) {
        this.allCalidadApi = allCalidadApi;
        this.gson = gson;
    }

    @Override
    public void getMovieSources(long postId, SourcesCallback callback) {
        getMovieSources(postId, "", "", "", callback);
    }

    @Override
    public void getMovieSources(long postId, String movieTitle, SourcesCallback callback) {
        getMovieSources(postId, movieTitle, "", "", callback);
    }

    @Override
    public void getMovieSources(long postId,
                                String movieTitle,
                                String movieOverview,
                                String originalTitle,
                                SourcesCallback callback) {
        if (callback == null) {
            return;
        }

        String safeTitle = movieTitle != null ? movieTitle.trim() : "";
        String safeOverview = movieOverview != null ? movieOverview.trim() : "";
        String safeOriginalTitle = originalTitle != null ? originalTitle.trim() : "";

        if (safeTitle.isEmpty()) {
            callback.onError("No se puede reproducir sin titulo de pelicula");
            return;
        }

        Log.d(TAG, "Se ignora postId externo y se resuelve _id de AllCalidad por titulo: " + safeTitle);

        resolvePostIdByContent(safeTitle, safeOverview, safeOriginalTitle, new PostIdCallback() {
            @Override
            public void onSuccess(long resolvedPostId) {
                fetchSourcesByPostId(resolvedPostId, new SourceResolutionCallback() {
                    @Override
                    public void onSuccess(List<VideoSource> sources) {
                        callback.onSuccess(sources);
                    }

                    @Override
                    public void onError(String errorMessage) {
                        callback.onError(errorMessage);
                    }
                });
            }

            @Override
            public void onError(String errorMessage) {
                callback.onError(errorMessage);
            }
        });
    }

    private void fetchSourcesByPostId(long postId, SourceResolutionCallback callback) {
        String endpoint = "/api/rest/player?post_id=" + postId + "&_any=1";
        Log.d(TAG, "Consultando endpoint: " + endpoint);

        allCalidadApi.getPlayerConfig(postId, 1).enqueue(new Callback<JsonElement>() {
            @Override
            public void onResponse(Call<JsonElement> call, Response<JsonElement> response) {
                if (callback == null) {
                    return;
                }

                if (!response.isSuccessful()) {
                    String errorMessage = "AllCalidad player error HTTP " + response.code();
                    Log.d(TAG, errorMessage);
                    callback.onError(errorMessage);
                    return;
                }

                JsonElement json = response.body();
                Log.d(TAG, "JSON recibido: " + (json != null ? json.toString() : "null"));

                if (json == null || json.isJsonNull()) {
                    callback.onError("AllCalidad player response empty");
                    return;
                }

                if (hasApiError(json)) {
                    callback.onError(getApiMessage(json, "AllCalidad player error"));
                    return;
                }

                List<VideoSource> sources = parseVideoSources(json);
                if (sources.isEmpty()) {
                    callback.onError("No hay fuentes disponibles.");
                    return;
                }

                callback.onSuccess(sources);
            }

            @Override
            public void onFailure(Call<JsonElement> call, Throwable throwable) {
                notifyError(callback, "AllCalidad player network error", throwable);
            }
        });
    }

    @Override
    public void getSeriesEpisodes(long postId, SourcesCallback callback) {
        String endpoint = "/api/rest/episodes?post_id=" + postId;
        Log.d(TAG, "Consultando endpoint: " + endpoint);

        allCalidadApi.getSeriesEpisodes(postId).enqueue(new Callback<JsonElement>() {
            @Override
            public void onResponse(Call<JsonElement> call, Response<JsonElement> response) {
                if (callback == null) {
                    return;
                }

                if (!response.isSuccessful()) {
                    String errorMessage = "AllCalidad episodes error HTTP " + response.code();
                    Log.d(TAG, errorMessage);
                    callback.onError(errorMessage);
                    return;
                }

                JsonElement json = response.body();
                Log.d(TAG, "JSON recibido: " + (json != null ? json.toString() : "null"));

                if (json == null || json.isJsonNull()) {
                    callback.onError("AllCalidad episodes response empty");
                    return;
                }

                callback.onSuccess(parseVideoSources(json));
            }

            @Override
            public void onFailure(Call<JsonElement> call, Throwable throwable) {
                notifyError(callback, "AllCalidad episodes network error", throwable);
            }
        });
    }

    @Override
    public void getPlayerConfig(long postId, PlayerConfigCallback callback) {
        String endpoint = "/api/rest/player?post_id=" + postId + "&_any=1";
        Log.d(TAG, "Consultando endpoint: " + endpoint);

        allCalidadApi.getPlayerConfig(postId, 1).enqueue(new Callback<JsonElement>() {
            @Override
            public void onResponse(Call<JsonElement> call, Response<JsonElement> response) {
                if (callback == null) {
                    return;
                }

                if (!response.isSuccessful()) {
                    String errorMessage = "AllCalidad config error HTTP " + response.code();
                    Log.d(TAG, errorMessage);
                    callback.onError(errorMessage);
                    return;
                }

                JsonElement json = response.body();
                Log.d(TAG, "JSON recibido: " + (json != null ? json.toString() : "null"));

                if (json == null || json.isJsonNull()) {
                    callback.onError("AllCalidad config response empty");
                    return;
                }

                if (hasApiError(json)) {
                    callback.onError(getApiMessage(json, "AllCalidad config error"));
                    return;
                }

                PlayerResponse playerResponse = parsePlayerResponse(json);
                callback.onSuccess(playerResponse);
            }

            @Override
            public void onFailure(Call<JsonElement> call, Throwable throwable) {
                if (callback == null) {
                    return;
                }

                String errorMessage = buildThrowableMessage("AllCalidad config network error", throwable);
                Log.d(TAG, errorMessage);
                callback.onError(errorMessage);
            }
        });
    }

    private PlayerResponse parsePlayerResponse(JsonElement json) {
        PlayerResponse playerResponse;
        try {
            playerResponse = gson.fromJson(json, PlayerResponse.class);
        } catch (RuntimeException exception) {
            playerResponse = new PlayerResponse();
        }

        if (playerResponse == null) {
            playerResponse = new PlayerResponse();
        }

        if (json.isJsonObject()) {
            JsonObject object = json.getAsJsonObject();
            playerResponse.setSuccess(!isTrue(getMember(object, "error")));
            playerResponse.setServers(getMember(object, "servers"));
            playerResponse.setEmbeds(getMember(object, "embeds"));
            playerResponse.setSources(getMember(object, "sources"));
        } else {
            playerResponse.setSuccess(true);
        }
        playerResponse.setRaw(json);
        return playerResponse;
    }

    private void resolvePostIdByContent(String movieTitle,
                                        String movieOverview,
                                        String originalTitle,
                                        PostIdCallback callback) {
        SearchContext searchContext = new SearchContext(movieTitle, movieOverview, originalTitle);
        if (searchContext.normalizedTitle.isEmpty()) {
            callback.onError("No se pudo resolver ID de AllCalidad por titulo");
            return;
        }

        Log.d(TAG, "Resolviendo ID AllCalidad. title=" + movieTitle
                + ", original=" + originalTitle
                + ", overview=" + (!searchContext.normalizedOverview.isEmpty()));

        List<String> searchQueries = buildSearchQueries(movieTitle, originalTitle, searchContext);
        trySearchQueries(searchQueries, 0, searchContext, new PostIdCallback() {
            @Override
            public void onSuccess(long postId) {
                callback.onSuccess(postId);
            }

            @Override
            public void onError(String errorMessage) {
                searchMovieInSliders(searchContext, callback);
            }
        });
    }

    private void trySearchQueries(List<String> queries,
                                  int index,
                                  SearchContext searchContext,
                                  PostIdCallback callback) {
        if (queries == null || index >= queries.size()) {
            callback.onError("No se encontro la pelicula en AllCalidad");
            return;
        }

        String query = queries.get(index);
        if (query == null || query.trim().isEmpty()) {
            trySearchQueries(queries, index + 1, searchContext, callback);
            return;
        }

        searchMovieByQuery(query, 1, searchContext, new PostIdCallback() {
            @Override
            public void onSuccess(long postId) {
                callback.onSuccess(postId);
            }

            @Override
            public void onError(String errorMessage) {
                trySearchQueries(queries, index + 1, searchContext, callback);
            }
        });
    }

    private void searchMovieByQuery(String query,
                                    int page,
                                    SearchContext searchContext,
                                    PostIdCallback callback) {
        searchMovieByQuery(query, page, 0, searchContext, callback);
    }

    private void searchMovieByQuery(String query,
                                    int page,
                                    int postTypeIndex,
                                    SearchContext searchContext,
                                    PostIdCallback callback) {
        if (postTypeIndex < 0 || postTypeIndex >= SEARCH_POST_TYPE_PRIORITY.length) {
            callback.onError("No se encontro por search");
            return;
        }

        if (page > SEARCH_MAX_PAGES) {
            if (tryNextSearchPostType(query, postTypeIndex, searchContext, callback)) {
                return;
            }
            callback.onError("No se encontro por search");
            return;
        }

        String currentPostType = SEARCH_POST_TYPE_PRIORITY[postTypeIndex];

        String endpoint = "/api/rest/search?query=" + query
                + "&page=" + page
                + "&post_type=" + currentPostType
                + "&posts_per_page=" + SEARCH_PAGE_SIZE;
        Log.d(TAG, "Consultando endpoint: " + endpoint);

        allCalidadApi.getSearchPaged(query, page, currentPostType, SEARCH_PAGE_SIZE)
                .enqueue(new Callback<JsonElement>() {
                    @Override
                    public void onResponse(Call<JsonElement> call, Response<JsonElement> response) {
                        if (!response.isSuccessful()) {
                            if (tryNextSearchPostType(query, postTypeIndex, searchContext, callback)) {
                                return;
                            }
                            callback.onError("AllCalidad search error HTTP " + response.code());
                            return;
                        }

                        JsonElement json = response.body();
                        Log.d(TAG, "JSON search recibido: " + (json != null ? json.toString() : "null"));

                        double minSearchScore = calculateSearchMinScore(query, searchContext);
                        CatalogMatch bestMatch = findBestCatalogMatch(json, searchContext, minSearchScore);
                        if (bestMatch != null) {
                            Log.d(TAG, "Match en search query='" + query + "': " + bestMatch.matchedTitle
                                    + " (score=" + bestMatch.score + ")");
                            callback.onSuccess(bestMatch.postId);
                            return;
                        }

                        if (isLikelyGenericSearchResult(json, query)) {
                            Log.d(TAG, "Search query='" + query + "' devolvio resultados genericos. Se prueba siguiente query.");
                            if (tryNextSearchPostType(query, postTypeIndex, searchContext, callback)) {
                                return;
                            }
                            callback.onError("Search generico");
                            return;
                        }

                        if (isCatalogDataEmpty(json)) {
                            if (tryNextSearchPostType(query, postTypeIndex, searchContext, callback)) {
                                return;
                            }
                            callback.onError("No se encontro por search");
                            return;
                        }

                        searchMovieByQuery(query, page + 1, postTypeIndex, searchContext, callback);
                    }

                    @Override
                    public void onFailure(Call<JsonElement> call, Throwable throwable) {
                        String errorMessage = buildThrowableMessage("AllCalidad search network error", throwable);
                        callback.onError(errorMessage);
                    }
                });
    }

    private boolean tryNextSearchPostType(String query,
                                          int currentPostTypeIndex,
                                          SearchContext searchContext,
                                          PostIdCallback callback) {
        int nextPostTypeIndex = currentPostTypeIndex + 1;
        if (nextPostTypeIndex >= SEARCH_POST_TYPE_PRIORITY.length) {
            return false;
        }

        searchMovieByQuery(query, 1, nextPostTypeIndex, searchContext, callback);
        return true;
    }

    private void searchMovieInSliders(SearchContext searchContext, PostIdCallback callback) {
        String endpoint = "/api/rest/sliders?type=movies&posts_per_page=" + CATALOG_SLIDER_SIZE;
        Log.d(TAG, "Consultando endpoint: " + endpoint);

        allCalidadApi.getSliders(CATALOG_POST_TYPE_MOVIES, CATALOG_SLIDER_SIZE)
                .enqueue(new Callback<JsonElement>() {
                    @Override
                    public void onResponse(Call<JsonElement> call, Response<JsonElement> response) {
                        if (!response.isSuccessful()) {
                            callback.onError("AllCalidad sliders error HTTP " + response.code());
                            return;
                        }

                        JsonElement json = response.body();
                        Log.d(TAG, "JSON recibido: " + (json != null ? json.toString() : "null"));

                        CatalogMatch bestMatch = findBestCatalogMatch(json, searchContext);
                        if (bestMatch != null) {
                            Log.d(TAG, "Match en sliders: " + bestMatch.matchedTitle
                                    + " (score=" + bestMatch.score + ")");
                            callback.onSuccess(bestMatch.postId);
                            return;
                        }

                        searchMovieInListing(searchContext, 1, callback);
                    }

                    @Override
                    public void onFailure(Call<JsonElement> call, Throwable throwable) {
                        String errorMessage = buildThrowableMessage("AllCalidad sliders network error", throwable);
                        callback.onError(errorMessage);
                    }
                });
    }

    private void searchMovieInListing(SearchContext searchContext, int page, PostIdCallback callback) {
        if (page > CATALOG_MAX_PAGES) {
            callback.onError("No se encontro la pelicula en AllCalidad");
            return;
        }

        String endpoint = "/api/rest/listing?page=" + page
                + "&post_type=movies&posts_per_page=" + CATALOG_PAGE_SIZE;
        Log.d(TAG, "Consultando endpoint: " + endpoint);

        allCalidadApi.getListing(page, CATALOG_POST_TYPE_MOVIES, CATALOG_PAGE_SIZE)
                .enqueue(new Callback<JsonElement>() {
                    @Override
                    public void onResponse(Call<JsonElement> call, Response<JsonElement> response) {
                        if (!response.isSuccessful()) {
                            callback.onError("AllCalidad listing error HTTP " + response.code());
                            return;
                        }

                        JsonElement json = response.body();
                        Log.d(TAG, "JSON recibido: " + (json != null ? json.toString() : "null"));

                        CatalogMatch bestMatch = findBestCatalogMatch(json, searchContext);
                        if (bestMatch != null) {
                            Log.d(TAG, "Match en listing page=" + page + ": " + bestMatch.matchedTitle
                                    + " (score=" + bestMatch.score + ")");
                            callback.onSuccess(bestMatch.postId);
                            return;
                        }

                        if (isCatalogDataEmpty(json)) {
                            callback.onError("No se encontro la pelicula en AllCalidad");
                            return;
                        }

                        searchMovieInListing(searchContext, page + 1, callback);
                    }

                    @Override
                    public void onFailure(Call<JsonElement> call, Throwable throwable) {
                        String errorMessage = buildThrowableMessage("AllCalidad listing network error", throwable);
                        callback.onError(errorMessage);
                    }
                });
    }

    private CatalogMatch findBestCatalogMatch(JsonElement json, SearchContext searchContext) {
        double minScore = searchContext.hasOverview() ? 0.42d : 0.62d;
        return findBestCatalogMatch(json, searchContext, minScore);
    }

    private CatalogMatch findBestCatalogMatch(JsonElement json,
                                              SearchContext searchContext,
                                              double minScore) {
        JsonArray data = getCatalogDataArray(json);
        if (data == null) {
            return null;
        }

        double bestScore = 0d;
        long bestPostId = -1L;
        String bestTitle = "";

        for (JsonElement item : data) {
            if (!item.isJsonObject()) {
                continue;
            }

            JsonObject object = item.getAsJsonObject();
            long resolvedId = extractPostId(object);
            if (resolvedId <= 0) {
                continue;
            }

            String candidateTitle = getText(object, "title", "name");
            String candidateOriginalTitle = getText(object, "original_title");
            String candidateOverview = getText(object, "overview", "description", "plot");

            double score = calculateCatalogScore(searchContext, candidateTitle, candidateOriginalTitle, candidateOverview);
            if (score > bestScore) {
                bestScore = score;
                bestPostId = resolvedId;
                bestTitle = candidateTitle;
            }
        }

        if (bestPostId <= 0) {
            return null;
        }

        if (bestScore < minScore) {
            return null;
        }

        return new CatalogMatch(bestPostId, bestScore, bestTitle);
    }

    private List<String> buildSearchQueries(String movieTitle,
                                            String originalTitle,
                                            SearchContext searchContext) {
        LinkedHashSet<String> ordered = new LinkedHashSet<>();

        String normalizedTitle = normalizeText(movieTitle);
        String normalizedTitleNoYear = stripTrailingYear(normalizedTitle);
        String normalizedOriginal = normalizeText(originalTitle);
        String normalizedOriginalNoYear = stripTrailingYear(normalizedOriginal);

        addQueryCandidate(ordered, normalizedTitle, 6);
        addQueryCandidate(ordered, normalizedTitleNoYear, 6);
        addQueryCandidate(ordered, normalizedOriginal, 6);
        addQueryCandidate(ordered, normalizedOriginalNoYear, 6);

        addFirstWordsQuery(ordered, normalizedTitleNoYear, 3);
        addFirstWordsQuery(ordered, normalizedOriginalNoYear, 3);
        addFirstWordQuery(ordered, normalizedTitleNoYear);
        addFirstWordQuery(ordered, normalizedOriginalNoYear);

        if (searchContext.hasOverview()) {
            addOverviewKeywordsQuery(ordered, searchContext.normalizedOverview);
        }

        return new ArrayList<>(ordered);
    }

    private void addQueryCandidate(Set<String> target, String normalizedValue, int minLength) {
        if (target == null || normalizedValue == null) {
            return;
        }

        String cleaned = normalizedValue.trim();
        if (cleaned.length() >= minLength) {
            target.add(cleaned);
        }
    }

    private void addFirstWordsQuery(Set<String> target, String normalizedValue, int maxWords) {
        if (target == null || normalizedValue == null || normalizedValue.isEmpty()) {
            return;
        }

        String[] tokens = normalizedValue.split(" ");
        StringBuilder builder = new StringBuilder();
        int count = 0;
        for (String token : tokens) {
            if (token == null || token.length() < 2) {
                continue;
            }

            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(token);
            count++;

            if (count >= maxWords) {
                break;
            }
        }

        String query = builder.toString().trim();
        if (query.length() >= 6) {
            target.add(query);
        }
    }

    private void addFirstWordQuery(Set<String> target, String normalizedValue) {
        if (target == null || normalizedValue == null || normalizedValue.isEmpty()) {
            return;
        }

        String[] tokens = normalizedValue.split(" ");
        for (String token : tokens) {
            String word = token != null ? token.trim() : "";
            if (word.length() >= 5) {
                target.add(word);
                return;
            }
        }
    }

    private void addOverviewKeywordsQuery(Set<String> target, String normalizedOverview) {
        if (target == null || normalizedOverview == null || normalizedOverview.isEmpty()) {
            return;
        }

        Set<String> tokens = extractTokens(normalizedOverview, 5, true);
        if (tokens.isEmpty()) {
            return;
        }

        StringBuilder builder = new StringBuilder();
        int count = 0;
        for (String token : tokens) {
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(token);
            count++;

            if (count >= 3) {
                break;
            }
        }

        String query = builder.toString().trim();
        if (query.length() >= 8) {
            target.add(query);
        }
    }

    private long extractPostId(JsonObject object) {
        if (object == null) {
            return -1;
        }

        String[] candidateKeys = new String[]{"_id", "id", "post_id"};
        for (String key : candidateKeys) {
            JsonElement member = getMember(object, key);
            if (member == null || member.isJsonNull()) {
                continue;
            }

            if (member.isJsonPrimitive()) {
                if (member.getAsJsonPrimitive().isNumber()) {
                    return member.getAsLong();
                }
                if (member.getAsJsonPrimitive().isString()) {
                    try {
                        return Long.parseLong(member.getAsString());
                    } catch (NumberFormatException ignored) {
                        // Keep trying next key.
                    }
                }
            }
        }

        return -1;
    }

    private JsonArray getCatalogDataArray(JsonElement json) {
        if (json == null || json.isJsonNull()) {
            return null;
        }

        if (json.isJsonArray()) {
            return json.getAsJsonArray();
        }

        if (!json.isJsonObject()) {
            return null;
        }

        JsonObject root = json.getAsJsonObject();

        JsonElement postsElement = getMember(root, "posts");
        if (postsElement != null && postsElement.isJsonArray()) {
            return postsElement.getAsJsonArray();
        }

        JsonElement dataElement = getMember(root, "data");
        if (dataElement != null && dataElement.isJsonArray()) {
            return dataElement.getAsJsonArray();
        }

        if (dataElement != null && dataElement.isJsonObject()) {
            JsonElement nestedPosts = getMember(dataElement.getAsJsonObject(), "posts");
            if (nestedPosts != null && nestedPosts.isJsonArray()) {
                return nestedPosts.getAsJsonArray();
            }
        }

        return null;
    }

    private double calculateSearchMinScore(String query, SearchContext searchContext) {
        Set<String> queryTokens = extractTokens(normalizeText(query), QUERY_TOKEN_MIN_LENGTH, false);
        int tokenCount = queryTokens.size();

        if (tokenCount <= 1) {
            return searchContext.hasOverview() ? 0.56d : 0.62d;
        }
        if (tokenCount == 2) {
            return searchContext.hasOverview() ? 0.52d : 0.60d;
        }
        if (tokenCount == 3) {
            return searchContext.hasOverview() ? 0.50d : 0.58d;
        }
        if (tokenCount >= 4) {
            return searchContext.hasOverview() ? 0.48d : 0.56d;
        }
        return searchContext.hasOverview() ? 0.52d : 0.60d;
    }

    private boolean isLikelyGenericSearchResult(JsonElement json, String query) {
        JsonArray data = getCatalogDataArray(json);
        if (data == null || data.size() == 0) {
            return false;
        }

        Set<String> queryTokens = extractTokens(normalizeText(query), GENERIC_QUERY_TOKEN_MIN_LENGTH, false);
        if (queryTokens.isEmpty()) {
            return false;
        }

        int relatedItems = 0;
        int inspected = 0;
        int maxInspect = Math.min(data.size(), 10);

        for (JsonElement item : data) {
            if (inspected >= maxInspect) {
                break;
            }
            inspected++;

            if (!item.isJsonObject()) {
                continue;
            }

            JsonObject object = item.getAsJsonObject();
            String candidateTitle = normalizeTitle(getText(object, "title", "name"));
            String candidateOriginalTitle = normalizeTitle(getText(object, "original_title"));

            if (hasTokenIntersection(queryTokens, extractTokens(candidateTitle, GENERIC_QUERY_TOKEN_MIN_LENGTH, false))
                    || hasTokenIntersection(queryTokens, extractTokens(candidateOriginalTitle, GENERIC_QUERY_TOKEN_MIN_LENGTH, false))) {
                relatedItems++;
            }
        }

        return inspected > 0 && relatedItems == 0;
    }

    private boolean hasTokenIntersection(Set<String> left, Set<String> right) {
        if (left == null || right == null || left.isEmpty() || right.isEmpty()) {
            return false;
        }

        for (String token : left) {
            if (right.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private boolean isCatalogDataEmpty(JsonElement json) {
        JsonArray data = getCatalogDataArray(json);
        return data == null || data.size() == 0;
    }

    private double calculateCatalogScore(SearchContext searchContext,
                                         String candidateTitle,
                                         String candidateOriginalTitle,
                                         String candidateOverview) {
        double titleSignal = calculateTitleSignal(searchContext, candidateTitle, candidateOriginalTitle);
        double overviewSignal = calculateOverviewSignal(searchContext, candidateOverview);

        if (searchContext.hasOverview()) {
            if (overviewSignal >= 0.62d && titleSignal >= 0.20d) {
                return Math.max(0.78d, (0.55d * titleSignal) + (0.45d * overviewSignal));
            }
            return (0.72d * titleSignal) + (0.28d * overviewSignal);
        }

        return titleSignal;
    }

    private double calculateTitleSignal(SearchContext searchContext,
                                        String candidateTitle,
                                        String candidateOriginalTitle) {
        double titleToCandidate = calculateTitleSimilarity(searchContext.normalizedTitle, normalizeTitle(candidateTitle));
        double titleToCandidateOriginal = calculateTitleSimilarity(searchContext.normalizedTitle, normalizeTitle(candidateOriginalTitle));

        double best = Math.max(titleToCandidate, titleToCandidateOriginal);
        if (!searchContext.normalizedOriginalTitle.isEmpty()) {
            double originalToCandidate = calculateTitleSimilarity(searchContext.normalizedOriginalTitle, normalizeTitle(candidateTitle));
            double originalToCandidateOriginal = calculateTitleSimilarity(searchContext.normalizedOriginalTitle, normalizeTitle(candidateOriginalTitle));
            best = Math.max(best, Math.max(originalToCandidate, originalToCandidateOriginal));
        }

        return best;
    }

    private double calculateTitleSimilarity(String normalizedTarget, String normalizedCandidate) {
        if (normalizedTarget == null || normalizedTarget.isEmpty()
                || normalizedCandidate == null || normalizedCandidate.isEmpty()) {
            return 0d;
        }

        if (normalizedTarget.equals(normalizedCandidate)) {
            return 1d;
        }

        String targetNoYear = stripTrailingYear(normalizedTarget);
        String candidateNoYear = stripTrailingYear(normalizedCandidate);
        if (!targetNoYear.isEmpty() && targetNoYear.equals(candidateNoYear)) {
            return 0.96d;
        }

        if (hasStrongWordOverlap(targetNoYear, candidateNoYear)) {
            return 0.88d;
        }

        if (targetNoYear.length() >= 6 && candidateNoYear.length() >= 6
                && (targetNoYear.contains(candidateNoYear) || candidateNoYear.contains(targetNoYear))) {
            return 0.82d;
        }

        Set<String> targetTokens = extractTokens(targetNoYear, 2, false);
        Set<String> candidateTokens = extractTokens(candidateNoYear, 2, false);
        double tokenScore = tokenOverlapScore(targetTokens, candidateTokens);
        return Math.min(0.86d, tokenScore);
    }

    private double calculateOverviewSignal(SearchContext searchContext, String candidateOverview) {
        if (!searchContext.hasOverview()) {
            return 0d;
        }

        String normalizedCandidateOverview = normalizeText(candidateOverview);
        if (normalizedCandidateOverview.isEmpty()) {
            return 0d;
        }

        Set<String> sourceTokens = extractTokens(searchContext.normalizedOverview, 4, true);
        Set<String> candidateTokens = extractTokens(normalizedCandidateOverview, 4, true);
        return tokenOverlapScore(sourceTokens, candidateTokens);
    }

    private boolean hasStrongWordOverlap(String left, String right) {
        if (left == null || right == null || left.isEmpty() || right.isEmpty()) {
            return false;
        }

        String[] leftTokens = left.split(" ");
        String[] rightTokens = right.split(" ");
        int leftCount = countMeaningfulTokens(leftTokens);
        int rightCount = countMeaningfulTokens(rightTokens);

        if (leftCount < 2 || rightCount < 2) {
            return false;
        }

        int common = 0;
        for (String token : leftTokens) {
            if (token == null || token.length() < 2) {
                continue;
            }

            if (containsEquivalentToken(token, rightTokens)) {
                common++;
            }
        }

        int min = Math.min(leftCount, rightCount);
        if (min >= 3) {
            return common >= (min - 1);
        }

        return common >= min;
    }

    private int countMeaningfulTokens(String[] tokens) {
        if (tokens == null || tokens.length == 0) {
            return 0;
        }

        int count = 0;
        for (String token : tokens) {
            if (token != null && token.length() >= 2) {
                count++;
            }
        }
        return count;
    }

    private boolean containsEquivalentToken(String token, String[] tokens) {
        if (token == null || tokens == null) {
            return false;
        }

        for (String candidate : tokens) {
            if (candidate == null || candidate.length() < 1) {
                continue;
            }

            if (token.equals(candidate) || areEquivalentSequels(token, candidate)) {
                return true;
            }
        }

        return false;
    }

    private boolean areEquivalentSequels(String left, String right) {
        Integer leftNumber = sequelTokenToNumber(left);
        Integer rightNumber = sequelTokenToNumber(right);
        return leftNumber != null && rightNumber != null && leftNumber.equals(rightNumber);
    }

    private Integer sequelTokenToNumber(String token) {
        if (token == null || token.isEmpty()) {
            return null;
        }

        if (token.matches("\\d+")) {
            try {
                return Integer.parseInt(token);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        switch (token) {
            case "i":
                return 1;
            case "ii":
                return 2;
            case "iii":
                return 3;
            case "iv":
                return 4;
            case "v":
                return 5;
            case "vi":
                return 6;
            case "vii":
                return 7;
            case "viii":
                return 8;
            case "ix":
                return 9;
            case "x":
                return 10;
            default:
                return null;
        }
    }

    private String normalizeTitle(String value) {
        return normalizeText(value)
                .replaceAll("\\(\\d{4}\\)", " ")
                .trim();
    }

    private String normalizeText(String value) {
        if (value == null) {
            return "";
        }

        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");

        return normalized
                .toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private Set<String> extractTokens(String value, int minLength, boolean ignoreOverviewStopWords) {
        if (value == null || value.isEmpty()) {
            return Collections.emptySet();
        }

        String[] tokens = value.split(" ");
        Set<String> output = new HashSet<>();
        for (String token : tokens) {
            if (token == null || token.length() < minLength) {
                continue;
            }

            if (ignoreOverviewStopWords && OVERVIEW_STOP_WORDS.contains(token)) {
                continue;
            }

            output.add(token);
        }

        return output;
    }

    private double tokenOverlapScore(Set<String> leftTokens, Set<String> rightTokens) {
        if (leftTokens == null || rightTokens == null || leftTokens.isEmpty() || rightTokens.isEmpty()) {
            return 0d;
        }

        int common = 0;
        for (String token : leftTokens) {
            if (rightTokens.contains(token)) {
                common++;
            }
        }

        if (common == 0) {
            return 0d;
        }

        double minRatio = common / (double) Math.min(leftTokens.size(), rightTokens.size());
        double maxRatio = common / (double) Math.max(leftTokens.size(), rightTokens.size());
        return (0.65d * minRatio) + (0.35d * maxRatio);
    }

    private String stripTrailingYear(String value) {
        if (value == null) {
            return "";
        }

        return value.replaceAll("\\b\\d{4}$", "").trim();
    }

    private boolean hasApiError(JsonElement json) {
        if (json == null || !json.isJsonObject()) {
            return false;
        }

        return isTrue(getMember(json.getAsJsonObject(), "error"));
    }

    private String getApiMessage(JsonElement json, String fallback) {
        if (json == null || !json.isJsonObject()) {
            return fallback;
        }

        String message = getText(json.getAsJsonObject(), "message");
        if (message == null || message.trim().isEmpty()) {
            return fallback;
        }

        return message;
    }

    private boolean isTrue(JsonElement element) {
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return false;
        }

        if (element.getAsJsonPrimitive().isBoolean()) {
            return element.getAsBoolean();
        }

        if (element.getAsJsonPrimitive().isString()) {
            String value = element.getAsString();
            return "true".equalsIgnoreCase(value) || "1".equals(value);
        }

        if (element.getAsJsonPrimitive().isNumber()) {
            return element.getAsInt() != 0;
        }

        return false;
    }

    private List<VideoSource> parseVideoSources(JsonElement json) {
        List<VideoSource> sources = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        if (json != null && json.isJsonObject()) {
            JsonObject root = json.getAsJsonObject();
            collectPreferredSources(getMember(root, "servers"), sources, seenUrls);
            collectPreferredSources(getMember(root, "embeds"), sources, seenUrls);
            collectPreferredSources(getMember(root, "sources"), sources, seenUrls);
        }

        collectVideoSources(json, null, sources, seenUrls);

        return sources;
    }

    private void collectPreferredSources(JsonElement element,
                                         List<VideoSource> sources,
                                         Set<String> seenUrls) {
        if (element == null || element.isJsonNull()) {
            return;
        }

        if (element.isJsonArray()) {
            for (JsonElement item : element.getAsJsonArray()) {
                collectPreferredSources(item, sources, seenUrls);
            }
            return;
        }

        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            addSourceFromObject(object, sources, seenUrls);

            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                JsonElement value = entry.getValue();
                if (value != null && (value.isJsonObject() || value.isJsonArray())) {
                    collectPreferredSources(value, sources, seenUrls);
                }
            }
            return;
        }

        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            String value = element.getAsString();
            if (isValidUrl(value)) {
                addSource(PROVIDER_NAME, "Disponible", value, "", sources, seenUrls);
            }
        }
    }

    private void collectVideoSources(JsonElement element,
                                     JsonObject parentObject,
                                     List<VideoSource> sources,
                                     Set<String> seenUrls) {
        if (element == null || element.isJsonNull()) {
            return;
        }

        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            addSourceFromObject(object, sources, seenUrls);

            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                collectVideoSources(entry.getValue(), object, sources, seenUrls);
            }
            return;
        }

        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (JsonElement item : array) {
                collectVideoSources(item, parentObject, sources, seenUrls);
            }
            return;
        }

        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            String value = element.getAsString();
            if (isValidUrl(value)) {
                addSource(PROVIDER_NAME, getText(parentObject, "quality", "label", "name"), value,
                        getText(parentObject, "language", "lang", "audio"), sources, seenUrls);
            }
        }
    }

    private void addSourceFromObject(JsonObject object, List<VideoSource> sources, Set<String> seenUrls) {
        String url = getText(object, "url", "file", "src", "source", "link", "embed");
        if (!isValidUrl(url)) {
            return;
        }

        String quality = getText(object, "quality", "label", "name", "server", "title");
        String language = getText(object, "language", "lang", "audio", "type");
        addSource(PROVIDER_NAME, quality, url, language, sources, seenUrls);
    }

    private void addSource(String provider,
                           String quality,
                           String url,
                           String language,
                           List<VideoSource> sources,
                           Set<String> seenUrls) {
        if (!isValidUrl(url) || seenUrls.contains(url)) {
            return;
        }

        seenUrls.add(url);
        sources.add(new VideoSource(
                provider,
                valueOrDefault(quality, "Disponible"),
                url,
                valueOrDefault(language, "")
        ));
    }

    private boolean isValidUrl(String value) {
        return value != null
                && !value.trim().isEmpty()
                && (value.startsWith("http://") || value.startsWith("https://"));
    }

    private String getText(JsonObject object, String... keys) {
        if (object == null) {
            return "";
        }

        for (String key : keys) {
            JsonElement member = getMember(object, key);
            if (member != null && member.isJsonPrimitive()) {
                String value = member.getAsString();
                if (value != null && !value.trim().isEmpty()) {
                    return value;
                }
            }
        }

        return "";
    }

    private JsonElement getMember(JsonObject object, String key) {
        if (object == null || key == null) {
            return null;
        }

        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            if (key.equalsIgnoreCase(entry.getKey())) {
                return entry.getValue();
            }
        }

        return null;
    }

    private String valueOrDefault(String value, String fallback) {
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }

        return value;
    }

    private void notifyError(SourceResolutionCallback callback, String prefix, Throwable throwable) {
        if (callback == null) {
            return;
        }

        String errorMessage = buildThrowableMessage(prefix, throwable);
        Log.d(TAG, errorMessage);
        callback.onError(errorMessage);
    }

    private void notifyError(SourcesCallback callback, String prefix, Throwable throwable) {
        if (callback == null) {
            return;
        }

        String errorMessage = buildThrowableMessage(prefix, throwable);
        Log.d(TAG, errorMessage);
        callback.onError(errorMessage);
    }

    private String buildThrowableMessage(String prefix, Throwable throwable) {
        String detail = throwable != null && throwable.getMessage() != null
                ? throwable.getMessage()
                : "Unknown error";
        return prefix + ": " + detail;
    }

    private static class SearchContext {
        private final String normalizedTitle;
        private final String normalizedOverview;
        private final String normalizedOriginalTitle;

        private SearchContext(String title, String overview, String originalTitle) {
            this.normalizedTitle = normalizeStaticTitle(title);
            this.normalizedOverview = normalizeStaticText(overview);
            this.normalizedOriginalTitle = normalizeStaticTitle(originalTitle);
        }

        private boolean hasOverview() {
            return normalizedOverview != null && !normalizedOverview.isEmpty();
        }

        private static String normalizeStaticTitle(String value) {
            return normalizeStaticText(value)
                    .replaceAll("\\(\\d{4}\\)", " ")
                    .trim();
        }

        private static String normalizeStaticText(String value) {
            if (value == null) {
                return "";
            }

            String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                    .replaceAll("\\p{M}+", "");

            return normalized
                    .toLowerCase(Locale.US)
                    .replaceAll("[^a-z0-9]+", " ")
                    .replaceAll("\\s+", " ")
                    .trim();
        }
    }

    private static class CatalogMatch {
        private final long postId;
        private final double score;
        private final String matchedTitle;

        private CatalogMatch(long postId, double score, String matchedTitle) {
            this.postId = postId;
            this.score = score;
            this.matchedTitle = matchedTitle != null ? matchedTitle : "";
        }
    }

    private interface SourceResolutionCallback {
        void onSuccess(List<VideoSource> sources);

        void onError(String errorMessage);
    }

    private interface PostIdCallback {
        void onSuccess(long postId);

        void onError(String errorMessage);
    }
}
