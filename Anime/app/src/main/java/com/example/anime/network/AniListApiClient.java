package com.example.anime.network;

import android.util.Log;

import androidx.annotation.Nullable;
import com.example.anime.utils.ArtworkUrls;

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
    private static final Map<String, TitleAliases> ALIASES_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, AniListAnimeMetadata> METADATA_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, GenreTag> GENRE_MAP = new ConcurrentHashMap<>();

    static {
        GENRE_MAP.put("action", new GenreTag("Acción", "accion"));
        GENRE_MAP.put("adventure", new GenreTag("Aventura", "aventura"));
        GENRE_MAP.put("comedy", new GenreTag("Comedia", "comedia"));
        GENRE_MAP.put("drama", new GenreTag("Drama", "drama"));
        GENRE_MAP.put("ecchi", new GenreTag("Ecchi", "ecchi"));
        GENRE_MAP.put("fantasy", new GenreTag("Fantasía", "fantasia"));
        GENRE_MAP.put("horror", new GenreTag("Terror", "terror"));
        GENRE_MAP.put("mahou shoujo", new GenreTag("Magia", "magia"));
        GENRE_MAP.put("mecha", new GenreTag("Mecha", "mecha"));
        GENRE_MAP.put("music", new GenreTag("Música", "musica"));
        GENRE_MAP.put("mystery", new GenreTag("Misterio", "misterio"));
        GENRE_MAP.put("psychological", new GenreTag("Psicológico", "psicologico"));
        GENRE_MAP.put("romance", new GenreTag("Romance", "romance"));
        GENRE_MAP.put("sci-fi", new GenreTag("Sci-Fi", "sci-fi"));
        GENRE_MAP.put("slice of life", new GenreTag("Recuentos de la vida", "recuentos-de-la-vida"));
        GENRE_MAP.put("sports", new GenreTag("Deportes", "deportes"));
        GENRE_MAP.put("supernatural", new GenreTag("Sobrenatural", "sobrenatural"));
        GENRE_MAP.put("thriller", new GenreTag("Suspenso", "suspenso"));
        GENRE_MAP.put("isekai", new GenreTag("Isekai", "isekai"));
    }

    public static class GenreTag implements java.io.Serializable {
        public String displayName = "";
        public String slug = "";

        public GenreTag() {}

        public GenreTag(String displayName, String slug) {
            this.displayName = displayName != null ? displayName : "";
            this.slug = slug != null ? slug : "";
        }
    }

    public static class AniListAnimeMetadata implements java.io.Serializable {
        public float score = 0f;
        public String scoreText = "";
        public String studio = "";
        public String status = "";
        public String format = "";
        public List<GenreTag> genres = new ArrayList<>();
    }

    public static class TitleAliases {
        public String romaji = "";
        public String english = "";
        public List<String> synonyms = new ArrayList<>();

        public List<String> getAllTitles() {
            List<String> list = new ArrayList<>();
            if (romaji != null && !romaji.trim().isEmpty()) list.add(romaji.trim());
            if (english != null && !english.trim().isEmpty() && !list.contains(english.trim())) list.add(english.trim());
            if (synonyms != null) {
                for (String s : synonyms) {
                    if (s != null && !s.trim().isEmpty() && !list.contains(s.trim())) list.add(s.trim());
                }
            }
            return list;
        }
    }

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
            return coverExtraLarge;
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
            return coverExtraLarge != null ? coverExtraLarge : "";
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

        try (Response response = CatalogHttp.execute(CLIENT, request)) {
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
        Artwork cached = MEM_CACHE.get(cacheKey);
        if (cached != null) {
            if ((cached.coverExtraLarge.isEmpty() || ArtworkUrls.isUsable(cached.coverExtraLarge))
                    && (cached.bannerImage.isEmpty() || ArtworkUrls.isUsable(cached.bannerImage))) return cached;
            MEM_CACHE.remove(cacheKey, cached);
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

        // 3. Si tiene subtítulo o comas (ej. "Kimetsu no Yaiba: ...", "Yowaki Max Reijou nanoni, ..."), intentar por el prefijo
        if (art == null && (cleanTitle.contains(":") || cleanTitle.contains("-") || cleanTitle.contains(","))) {
            String prefix;
            if (cleanTitle.contains(":")) {
                prefix = cleanTitle.substring(0, cleanTitle.indexOf(':')).trim();
            } else if (cleanTitle.contains(",")) {
                prefix = cleanTitle.substring(0, cleanTitle.indexOf(',')).trim();
            } else {
                prefix = cleanTitle.substring(0, cleanTitle.indexOf('-')).trim();
            }
            if (prefix.length() >= 4) {
                art = executeAniListQuery("query ($search: String) { Media (search: $search, type: ANIME) { bannerImage coverImage { extraLarge large } } }", 0, prefix);
            }
        }

        // 3b. Fallback adicional por palabras (ej. "Yowaki Max Reijou" para AniList "Yowaki MAX Reijou Nano ni...")
        if (art == null) {
            String[] words = cleanTitle.split("\\s+");
            if (words.length >= 3) {
                String threeWords = (words[0] + " " + words[1] + " " + words[2]).replaceAll("[,:-]+$", "").trim();
                if (threeWords.length() >= 6) {
                    art = executeAniListQuery("query ($search: String) { Media (search: $search, type: ANIME) { bannerImage coverImage { extraLarge large } } }", 0, threeWords);
                }
            }
            if (art == null && words.length >= 2) {
                String twoWords = (words[0] + " " + words[1]).replaceAll("[,:-]+$", "").trim();
                if (twoWords.length() >= 6) {
                    art = executeAniListQuery("query ($search: String) { Media (search: $search, type: ANIME) { bannerImage coverImage { extraLarge large } } }", 0, twoWords);
                }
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

    public static void rejectArtworkUrl(String failedUrl) {
        if (failedUrl == null || failedUrl.isEmpty()) return;
        MEM_CACHE.entrySet().removeIf(entry -> failedUrl.equals(entry.getValue().coverExtraLarge)
                || failedUrl.equals(entry.getValue().bannerImage));
    }

    /**
     * Consulta títulos alternativos (Romaji, Inglés y sinónimos) desde AniList.
     * Permite mapear animes entre fuentes que usan nombres en japonés vs inglés.
     */
    @Nullable
    public static TitleAliases fetchTitleAliases(@Nullable String title) {
        String cleanTitle = cleanTitleForSearch(title);
        if (cleanTitle.isEmpty()) return null;
        String cacheKey = cleanTitle.toLowerCase();
        if (ALIASES_CACHE.containsKey(cacheKey)) {
            return ALIASES_CACHE.get(cacheKey);
        }

        String query = "query ($search: String) { Media (search: $search, type: ANIME) { title { romaji english } synonyms } }";
        JsonObject variables = new JsonObject();
        variables.addProperty("search", cleanTitle);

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

        try (Response response = CatalogHttp.execute(CLIENT, request)) {
            if (response.isSuccessful()) {
                String respBody = response.body() != null ? response.body().string() : "";
                if (!respBody.isEmpty()) {
                    JsonObject root = JsonParser.parseString(respBody).getAsJsonObject();
                    if (root.has("data") && root.get("data").isJsonObject()) {
                        JsonObject data = root.getAsJsonObject("data");
                        if (data.has("Media") && !data.get("Media").isJsonNull() && data.get("Media").isJsonObject()) {
                            JsonObject media = data.getAsJsonObject("Media");
                            TitleAliases aliases = new TitleAliases();
                            if (media.has("title") && media.get("title").isJsonObject()) {
                                JsonObject t = media.getAsJsonObject("title");
                                if (t.has("romaji") && !t.get("romaji").isJsonNull()) {
                                    aliases.romaji = t.get("romaji").getAsString().trim();
                                }
                                if (t.has("english") && !t.get("english").isJsonNull()) {
                                    aliases.english = t.get("english").getAsString().trim();
                                }
                            }
                            if (media.has("synonyms") && media.get("synonyms").isJsonArray()) {
                                JsonArray synArr = media.getAsJsonArray("synonyms");
                                for (int i = 0; i < synArr.size(); i++) {
                                    String syn = synArr.get(i).getAsString().trim();
                                    if (!syn.isEmpty()) aliases.synonyms.add(syn);
                                }
                            }
                            ALIASES_CACHE.put(cacheKey, aliases);
                            return aliases;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error fetching AniList aliases for " + cleanTitle + ": " + e.getMessage());
        }

        return null;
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

        try (Response response = CatalogHttp.execute(CLIENT, request)) {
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

            try (Response response = CatalogHttp.execute(CLIENT, request)) {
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
                    poster = usableKitsuImage(p);
                }

                String cover = "";
                if (attr.has("coverImage") && attr.get("coverImage").isJsonObject()) {
                    JsonObject c = attr.getAsJsonObject("coverImage");
                    cover = usableKitsuImage(c);
                }

                if (!poster.isEmpty() || !cover.isEmpty()) {
                    return new Artwork(cover, poster);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String usableKitsuImage(JsonObject image) {
        for (String size : new String[]{"original", "large", "medium", "small"}) {
            if (image.has(size) && !image.get(size).isJsonNull()) {
                String url = image.get(size).getAsString();
                if (ArtworkUrls.isUsable(url)) return url;
            }
        }
        return "";
    }

    @Nullable
    public static GenreTag mapGenre(String rawGenre) {
        if (rawGenre == null || rawGenre.trim().isEmpty()) return null;
        String key = rawGenre.trim().toLowerCase();
        if (GENRE_MAP.containsKey(key)) {
            GenreTag tag = GENRE_MAP.get(key);
            return new GenreTag(tag.displayName, tag.slug);
        }
        String cleanSlug = key.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return new GenreTag(rawGenre.trim(), cleanSlug);
    }

    private static String mapStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.trim().isEmpty()) return "";
        switch (rawStatus.trim().toUpperCase()) {
            case "FINISHED": return "Finalizado";
            case "RELEASING": return "En emisión";
            case "NOT_YET_RELEASED": return "Próximamente";
            case "CANCELLED": return "Cancelado";
            case "HIATUS": return "En pausa";
            default: return rawStatus;
        }
    }

    /**
     * Consulta metadatos oficiales en AniList (puntuación promedio, estudio de animación y géneros).
     * Mapea géneros a español con sus slugs correspondientes y formatea la puntuación a base 10 (ej. ⭐ 8.0).
     */
    @Nullable
    public static AniListAnimeMetadata fetchAnimeMetadata(@Nullable String title) {
        String cleanTitle = cleanTitleForSearch(title);
        if (cleanTitle.isEmpty()) return null;
        String cacheKey = cleanTitle.toLowerCase();
        if (METADATA_CACHE.containsKey(cacheKey)) {
            return METADATA_CACHE.get(cacheKey);
        }

        AniListAnimeMetadata meta = executeMetadataQuery(cleanTitle);

        // Fallback si tiene subtítulos o comas ej. "Solo Leveling: Arise" o "Yowaki Max Reijou nanoni, Ratsuwan..."
        if (meta == null && (cleanTitle.contains(":") || cleanTitle.contains("-") || cleanTitle.contains(","))) {
            String prefix;
            if (cleanTitle.contains(":")) {
                prefix = cleanTitle.substring(0, cleanTitle.indexOf(':')).trim();
            } else if (cleanTitle.contains(",")) {
                prefix = cleanTitle.substring(0, cleanTitle.indexOf(',')).trim();
            } else {
                prefix = cleanTitle.substring(0, cleanTitle.indexOf('-')).trim();
            }
            if (prefix.length() >= 4) {
                meta = executeMetadataQuery(prefix);
            }
        }

        // Fallback adicional por palabras si el título largo aún no encuentra match
        // (por ejemplo si AniList separa palabras compuestas como "Nano ni" vs "nanoni")
        if (meta == null) {
            String[] words = cleanTitle.split("\\s+");
            if (words.length >= 3) {
                String threeWords = (words[0] + " " + words[1] + " " + words[2]).replaceAll("[,:-]+$", "").trim();
                if (threeWords.length() >= 6) {
                    meta = executeMetadataQuery(threeWords);
                }
            }
            if (meta == null && words.length >= 2) {
                String twoWords = (words[0] + " " + words[1]).replaceAll("[,:-]+$", "").trim();
                if (twoWords.length() >= 6) {
                    meta = executeMetadataQuery(twoWords);
                }
            }
        }

        if (meta != null) {
            METADATA_CACHE.put(cacheKey, meta);
        }
        return meta;
    }

    @Nullable
    private static AniListAnimeMetadata executeMetadataQuery(String searchTitle) {
        String query =
                "query ($search: String) {" +
                "  Media (search: $search, type: ANIME) {" +
                "    averageScore\n" +
                "    genres\n" +
                "    studios(isMain: true) { nodes { name } }\n" +
                "    status\n" +
                "    format\n" +
                "  }" +
                "}";

        JsonObject variables = new JsonObject();
        variables.addProperty("search", searchTitle);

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

        try (Response response = CatalogHttp.execute(CLIENT, request)) {
            if (!response.isSuccessful()) return null;
            String respBody = response.body() != null ? response.body().string() : "";
            if (respBody.isEmpty()) return null;

            JsonObject root = JsonParser.parseString(respBody).getAsJsonObject();
            if (!root.has("data") || !root.get("data").isJsonObject()) return null;

            JsonObject data = root.getAsJsonObject("data");
            if (!data.has("Media") || data.get("Media").isJsonNull() || !data.get("Media").isJsonObject()) return null;

            JsonObject media = data.getAsJsonObject("Media");
            AniListAnimeMetadata meta = new AniListAnimeMetadata();

            if (media.has("averageScore") && !media.get("averageScore").isJsonNull()) {
                int avg = media.get("averageScore").getAsInt();
                meta.score = avg / 10f;
                meta.scoreText = String.format(java.util.Locale.US, "⭐ %.1f", meta.score);
            } else {
                meta.scoreText = "⭐ N/A";
            }

            if (media.has("status") && !media.get("status").isJsonNull()) {
                meta.status = mapStatus(media.get("status").getAsString());
            }

            if (media.has("format") && !media.get("format").isJsonNull()) {
                meta.format = media.get("format").getAsString();
            }

            if (media.has("studios") && media.get("studios").isJsonObject()) {
                JsonObject studiosObj = media.getAsJsonObject("studios");
                if (studiosObj.has("nodes") && studiosObj.get("nodes").isJsonArray()) {
                    JsonArray nodes = studiosObj.getAsJsonArray("nodes");
                    if (nodes.size() > 0 && nodes.get(0).isJsonObject()) {
                        JsonObject studioNode = nodes.get(0).getAsJsonObject();
                        if (studioNode.has("name") && !studioNode.get("name").isJsonNull()) {
                            meta.studio = studioNode.get("name").getAsString().trim();
                        }
                    }
                }
            }
            if (meta.studio.isEmpty()) {
                meta.studio = "—";
            }

            if (media.has("genres") && media.get("genres").isJsonArray()) {
                JsonArray gArr = media.getAsJsonArray("genres");
                for (int i = 0; i < gArr.size(); i++) {
                    String g = gArr.get(i).getAsString();
                    GenreTag tag = mapGenre(g);
                    if (tag != null) {
                        meta.genres.add(tag);
                    }
                }
            }

            return meta;
        } catch (Exception e) {
            Log.w(TAG, "Error consultando metadata de AniList para '" + searchTitle + "': " + e.getMessage());
        }
        return null;
    }
}
