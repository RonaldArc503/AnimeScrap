package com.example.anime.network;

import android.util.Log;

import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Cliente de consulta de alta fidelidad hacia las APIs GraphQL de AniList (https://graphql.anilist.co)
 * y Kitsu API (fallback). Provee arte oficial en Ultra HD (1000x1500 px y 1080p).
 */
public final class AniListApiClient {

    private static final String TAG = "AniListApiClient";
    private static final String ANILIST_GRAPHQL_URL = "https://graphql.anilist.co";
    private static final String KITSU_API_URL = "https://kitsu.io/api/edge/anime";
    private static final MediaType JSON_MEDIA_TYPE = MediaType.parse("application/json; charset=utf-8");

    private static final Pattern CLEAN_TAGS_PATTERN = Pattern.compile(
            "(?i)\\[.*?\\]|\\(.*?\\)|\\s*-\\s*(?:audio\\s+)?(?:latino|castellano|español|espanol|sub).*|\\s+(?:temporada|season|parte|part)\\s*\\d+.*|\\s*\\d+(?:st|nd|rd|th)\\s+season.*|\\s*final\\s+season.*|\\s+(?:latino|castellano)"
    );

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build();

    private static final Map<String, Artwork> MEM_CACHE = new ConcurrentHashMap<>();

    public static class Artwork {
        public final String bannerImage;
        public final String coverExtraLarge;

        public Artwork(String bannerImage, String coverExtraLarge) {
            this.bannerImage = bannerImage != null ? bannerImage : "";
            this.coverExtraLarge = coverExtraLarge != null ? coverExtraLarge : "";
        }

        /**
         * Devuelve la mejor imagen Ultra HD para el carrusel de inicio.
         * En pantallas móviles (formato vertical), coverExtraLarge (1000x1500 px)
         * ofrece la mayor definición sin distorsión ni zoom agresivo.
         */
        public String getBestCarouselImage() {
            if (!coverExtraLarge.isEmpty()) return coverExtraLarge;
            if (!bannerImage.isEmpty()) return bannerImage;
            return "";
        }
    }

    public static class AniListMedia {
        public int id = 0;
        public int malId = 0;
        public String titleRomaji = "";
        public String titleEnglish = "";
        public String bannerImage = "";
        public String coverExtraLarge = "";
        public String synopsis = "";
        public List<String> genres = new ArrayList<>();

        public String getBestCarouselImage() {
            if (coverExtraLarge != null && !coverExtraLarge.isEmpty()) return coverExtraLarge;
            if (bannerImage != null && !bannerImage.isEmpty()) return bannerImage;
            return "";
        }

        public String getPreferredTitle() {
            if (titleEnglish != null && !titleEnglish.trim().isEmpty()) return titleEnglish.trim();
            return titleRomaji != null ? titleRomaji.trim() : "";
        }
    }

    private AniListApiClient() {
    }

    /**
     * Limpia un título de anime quitando sufijos de idioma o temporada para maximizar
     * la tasa de acierto en las búsquedas de AniList / Kitsu.
     */
    public static String cleanTitleForSearch(@Nullable String rawTitle) {
        if (rawTitle == null) return "";
        String clean = CLEAN_TAGS_PATTERN.matcher(rawTitle).replaceAll("").trim();
        clean = clean.replaceAll("\\s+", " ").trim();
        return clean;
    }

    /**
     * Obtiene los animes en tendencia más populares de la temporada directamente desde AniList
     * con sus portadas oficiales en Ultra HD (1000x1500 px).
     */
    public static List<AniListMedia> fetchTrending(int limit) {
        List<AniListMedia> result = new ArrayList<>();
        int perPage = Math.max(1, Math.min(limit, 20));

        String query =
                "query ($perPage: Int) {" +
                "  Page(page: 1, perPage: $perPage) {" +
                "    media(type: ANIME, sort: [TRENDING_DESC, POPULARITY_DESC]) {" +
                "      id\n" +
                "      idMal\n" +
                "      title { romaji english }\n" +
                "      bannerImage\n" +
                "      coverImage { extraLarge large }\n" +
                "      description(asHtml: false)\n" +
                "      genres\n" +
                "    }" +
                "  }" +
                "}";

        JsonObject variables = new JsonObject();
        variables.addProperty("perPage", perPage);

        JsonObject payload = new JsonObject();
        payload.addProperty("query", query);
        payload.add("variables", variables);

        RequestBody body = RequestBody.create(JSON_MEDIA_TYPE, payload.toString());
        Request request = new Request.Builder()
                .url(ANILIST_GRAPHQL_URL)
                .post(body)
                .header("Accept", "application/json")
                .header("User-Agent", "AnimeApp/2.0 (Android)")
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                Log.w(TAG, "AniList fetchTrending HTTP " + response.code());
                return result;
            }

            String respBody = response.body() != null ? response.body().string() : "";
            if (respBody.isEmpty()) return result;

            JsonObject root = JsonParser.parseString(respBody).getAsJsonObject();
            if (!root.has("data") || !root.get("data").isJsonObject()) return result;

            JsonObject data = root.getAsJsonObject("data");
            if (!data.has("Page") || !data.get("Page").isJsonObject()) return result;

            JsonObject page = data.getAsJsonObject("Page");
            if (!page.has("media") || !page.get("media").isJsonArray()) return result;

            JsonArray mediaArray = page.getAsJsonArray("media");
            for (int i = 0; i < mediaArray.size(); i++) {
                if (!mediaArray.get(i).isJsonObject()) continue;
                JsonObject m = mediaArray.get(i).getAsJsonObject();

                AniListMedia media = new AniListMedia();
                media.id = m.has("id") && !m.get("id").isJsonNull() ? m.get("id").getAsInt() : 0;
                media.malId = m.has("idMal") && !m.get("idMal").isJsonNull() ? m.get("idMal").getAsInt() : 0;

                if (m.has("title") && m.get("title").isJsonObject()) {
                    JsonObject t = m.getAsJsonObject("title");
                    if (t.has("romaji") && !t.get("romaji").isJsonNull()) media.titleRomaji = t.get("romaji").getAsString();
                    if (t.has("english") && !t.get("english").isJsonNull()) media.titleEnglish = t.get("english").getAsString();
                }

                if (m.has("bannerImage") && !m.get("bannerImage").isJsonNull()) {
                    media.bannerImage = m.get("bannerImage").getAsString();
                }

                if (m.has("coverImage") && m.get("coverImage").isJsonObject()) {
                    JsonObject cov = m.getAsJsonObject("coverImage");
                    if (cov.has("extraLarge") && !cov.get("extraLarge").isJsonNull()) {
                        media.coverExtraLarge = cov.get("extraLarge").getAsString();
                    } else if (cov.has("large") && !cov.get("large").isJsonNull()) {
                        media.coverExtraLarge = cov.get("large").getAsString();
                    }
                }

                if (m.has("description") && !m.get("description").isJsonNull()) {
                    String desc = m.get("description").getAsString();
                    desc = desc.replaceAll("<[^>]*>", "").trim();
                    media.synopsis = desc;
                }

                if (m.has("genres") && m.get("genres").isJsonArray()) {
                    JsonArray gArr = m.getAsJsonArray("genres");
                    for (int g = 0; g < gArr.size(); g++) {
                        media.genres.add(gArr.get(g).getAsString());
                    }
                }

                result.add(media);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error consultando trending de AniList", e);
        }

        return result;
    }

    /**
     * Consulta arte oficial en Ultra HD para un anime (por malId o por título).
     * Incluye normalización de título, búsqueda por prefijo y fallback secundario a Kitsu.
     */
    @Nullable
    public static Artwork fetchArtwork(int malId, @Nullable String title) {
        String cleanTitle = cleanTitleForSearch(title);
        String cacheKey = (malId > 0 ? "id:" + malId : "") + "|" + cleanTitle.toLowerCase();
        if (MEM_CACHE.containsKey(cacheKey)) {
            return MEM_CACHE.get(cacheKey);
        }

        Artwork art = null;

        // 1. Intentar por malId en AniList (máxima precisión)
        if (malId > 0) {
            art = executeAniListQuery("query ($idMal: Int) { Media (idMal: $idMal, type: ANIME) { bannerImage coverImage { extraLarge large } } }", malId, null);
        }

        // 2. Si no hubo resultado, intentar por título limpio en AniList
        if (art == null && !cleanTitle.isEmpty()) {
            art = executeAniListQuery("query ($search: String) { Media (search: $search, type: ANIME) { bannerImage coverImage { extraLarge large } } }", 0, cleanTitle);
        }

        // 3. Si tiene subtítulo (ej. "Kimetsu no Yaiba: ..."), intentar por el prefijo
        if (art == null && (cleanTitle.contains(":") || cleanTitle.contains("-"))) {
            String prefix = cleanTitle.contains(":")
                    ? cleanTitle.substring(0, cleanTitle.indexOf(':')).trim()
                    : cleanTitle.substring(0, cleanTitle.indexOf('-')).trim();
            if (prefix.length() >= 4) {
                art = executeAniListQuery("query ($search: String) { Media (search: $search, type: ANIME) { bannerImage coverImage { extraLarge large } } }", 0, prefix);
            }
        }

        // 4. Fallback a Kitsu API (Ultra HD 2000x3000 px)
        if (art == null && !cleanTitle.isEmpty()) {
            art = fetchFromKitsu(cleanTitle);
        }

        if (art != null) {
            MEM_CACHE.put(cacheKey, art);
        }

        return art;
    }

    @Nullable
    private static Artwork executeAniListQuery(String query, int malId, @Nullable String search) {
        JsonObject variables = new JsonObject();
        if (malId > 0) {
            variables.addProperty("idMal", malId);
        }
        if (search != null && !search.trim().isEmpty()) {
            variables.addProperty("search", search.trim());
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("query", query);
        payload.add("variables", variables);

        RequestBody body = RequestBody.create(JSON_MEDIA_TYPE, payload.toString());
        Request request = new Request.Builder()
                .url(ANILIST_GRAPHQL_URL)
                .post(body)
                .header("Accept", "application/json")
                .header("User-Agent", "AnimeApp/2.0 (Android)")
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful()) return null;

            String respBody = response.body() != null ? response.body().string() : "";
            if (respBody.isEmpty()) return null;

            JsonObject root = JsonParser.parseString(respBody).getAsJsonObject();
            if (!root.has("data") || !root.get("data").isJsonObject()) return null;

            JsonObject data = root.getAsJsonObject("data");
            if (!data.has("Media") || data.get("Media").isJsonNull() || !data.get("Media").isJsonObject()) return null;

            JsonObject media = data.getAsJsonObject("Media");
            String banner = "";
            if (media.has("bannerImage") && !media.get("bannerImage").isJsonNull()) {
                banner = media.get("bannerImage").getAsString();
            }

            String extraLarge = "";
            if (media.has("coverImage") && media.get("coverImage").isJsonObject()) {
                JsonObject cover = media.getAsJsonObject("coverImage");
                if (cover.has("extraLarge") && !cover.get("extraLarge").isJsonNull()) {
                    extraLarge = cover.get("extraLarge").getAsString();
                } else if (cover.has("large") && !cover.get("large").isJsonNull()) {
                    extraLarge = cover.get("large").getAsString();
                }
            }

            if (!extraLarge.isEmpty() || !banner.isEmpty()) {
                return new Artwork(banner, extraLarge);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @Nullable
    private static Artwork fetchFromKitsu(String cleanTitle) {
        try {
            String encoded = URLEncoder.encode(cleanTitle, StandardCharsets.UTF_8.name());
            String url = KITSU_API_URL + "?filter[text]=" + encoded + "&page[limit]=1";
            Request request = new Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.api+json")
                    .header("User-Agent", "AnimeApp/2.0 (Android)")
                    .build();

            try (Response response = CLIENT.newCall(request).execute()) {
                if (!response.isSuccessful()) return null;
                String respBody = response.body() != null ? response.body().string() : "";
                if (respBody.isEmpty()) return null;

                JsonObject root = JsonParser.parseString(respBody).getAsJsonObject();
                if (!root.has("data") || !root.get("data").isJsonArray()) return null;

                JsonArray dataArr = root.getAsJsonArray("data");
                if (dataArr.isEmpty() || !dataArr.get(0).isJsonObject()) return null;

                JsonObject item = dataArr.get(0).getAsJsonObject();
                if (!item.has("attributes") || !item.get("attributes").isJsonObject()) return null;

                JsonObject attr = item.getAsJsonObject("attributes");
                String poster = "";
                if (attr.has("posterImage") && attr.get("posterImage").isJsonObject()) {
                    JsonObject p = attr.getAsJsonObject("posterImage");
                    if (p.has("original") && !p.get("original").isJsonNull()) poster = p.get("original").getAsString();
                    else if (p.has("large") && !p.get("large").isJsonNull()) poster = p.get("large").getAsString();
                }

                String cover = "";
                if (attr.has("coverImage") && attr.get("coverImage").isJsonObject()) {
                    JsonObject c = attr.getAsJsonObject("coverImage");
                    if (c.has("original") && !c.get("original").isJsonNull()) cover = c.get("original").getAsString();
                    else if (c.has("large") && !c.get("large").isJsonNull()) cover = c.get("large").getAsString();
                }

                if (!poster.isEmpty() || !cover.isEmpty()) {
                    return new Artwork(cover, poster);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
