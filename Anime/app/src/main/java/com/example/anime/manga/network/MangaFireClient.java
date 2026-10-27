package com.example.anime.manga.network;

import com.example.anime.manga.models.ExternalMangaMatcher;
import com.example.anime.manga.models.MangaChapter;
import com.google.gson.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;
import okhttp3.*;

/** Public MangaFire title/chapter reader. A verification response is surfaced, never auto-solved. */
public final class MangaFireClient {
    public static final String BASE_URL = "https://mangafire.to";
    static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .addInterceptor(new MangaRateLimitInterceptor(550))
            .connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS).build();
    private static final Pattern UUID = Pattern.compile("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}");
    private MangaFireClient() {}
    public static final class Title {
        public final String hid, title, mangaDexId;
        public final List<String> aliases;
        Title(String hid, String title, String mangaDexId, List<String> aliases) {
            this.hid = hid; this.title = title; this.mangaDexId = mangaDexId; this.aliases = aliases;
        }
    }
    public static Title findTitle(String mangaId, String name, List<String> aliases) throws IOException {
        return findTitle(mangaId, name, aliases, () -> true);
    }
    static Title findTitle(String mangaId, String name, List<String> aliases, java.util.function.BooleanSupplier current) throws IOException {
        ensureCurrent(current);
        for (String query : ExternalMangaMatcher.queries(name, aliases)) {
            ensureCurrent(current);
            HttpUrl url = api("/titles").newBuilder().addQueryParameter("keyword", query)
                    .addQueryParameter("languages[]", "en").addQueryParameter("limit", "10")
                    .addQueryParameter("page", "1").build();
            JsonArray results = items(get(url));
            List<Title> matches = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            int inspected = 0;
            for (JsonElement element : results) {
                ensureCurrent(current);
                if (!element.isJsonObject()) continue;
                JsonObject item = element.getAsJsonObject(); String hid = text(item, "hid");
                if (!hid.matches("[a-zA-Z0-9]+") || !seen.add(hid)) continue;
                String candidate = text(item, "title");
                boolean exact = matchesName(candidate, Collections.emptyList(), name, aliases);
                // Search is fuzzy. Only inspect nonexact top results when a catalog ID can verify them.
                if (!exact && (!UUID.matcher(mangaId == null ? "" : mangaId).matches() || inspected >= 3)) continue;
                if (++inspected > 5) break;
                Title detail = parseTitle(get(api("/titles/" + hid)).getAsJsonObject("data"));
                if (matches(detail, mangaId, name, aliases)) matches.add(detail);
                if (UUID.matcher(mangaId == null ? "" : mangaId).matches() && mangaId.equalsIgnoreCase(detail.mangaDexId)) return detail;
            }
            if (matches.size() == 1) return matches.get(0);
            // Two editions with the same name are not an automatic association.
            if (matches.size() > 1) return null;
        }
        return null;
    }
    static boolean matches(Title candidate, String mangaId, String title, List<String> aliases) {
        if (candidate == null) return false;
        if (UUID.matcher(mangaId == null ? "" : mangaId).matches() && !candidate.mangaDexId.isEmpty()) {
            return mangaId.equalsIgnoreCase(candidate.mangaDexId);
        }
        return matchesName(candidate.title, candidate.aliases, title, aliases);
    }
    private static boolean matchesName(String candidate, List<String> candidateAliases, String title, List<String> aliases) {
        Set<String> targets = new HashSet<>(); targets.add(ExternalMangaMatcher.normalize(title));
        if (aliases != null) for (String alias : aliases) targets.add(ExternalMangaMatcher.normalize(alias));
        targets.remove("");
        if (targets.contains(ExternalMangaMatcher.normalize(candidate))) return true;
        for (String alias : candidateAliases) if (targets.contains(ExternalMangaMatcher.normalize(alias))) return true;
        return false;
    }
    static Title parseTitle(JsonObject object) throws IOException {
        if (object == null || !text(object, "hid").matches("[a-zA-Z0-9]+")) throw new IOException("Ficha MangaFire inválida");
        String md = "";
        if (object.has("links") && object.get("links").isJsonObject()) {
            Matcher matcher = UUID.matcher(text(object.getAsJsonObject("links"), "md"));
            if (matcher.find()) md = matcher.group();
        }
        List<String> aliases = new ArrayList<>();
        if (object.has("altTitles") && object.get("altTitles").isJsonArray()) {
            for (JsonElement alias : object.getAsJsonArray("altTitles")) if (alias.isJsonPrimitive()) aliases.add(alias.getAsString());
        }
        return new Title(text(object, "hid"), text(object, "title"), md, aliases);
    }
    public static List<MangaChapter> chapters(String hid) throws IOException {
        return chapters(hid, () -> true);
    }
    static List<MangaChapter> chapters(String hid, java.util.function.BooleanSupplier current) throws IOException {
        ensureCurrent(current);
        if (hid == null || !hid.matches("[a-zA-Z0-9]+")) throw new IOException("Identificador MangaFire inválido");
        List<MangaChapter> all = new ArrayList<>(); int lastPage = 1;
        for (int page = 1; page <= lastPage; page++) {
            ensureCurrent(current);
            HttpUrl url = api("/titles/" + hid + "/chapters").newBuilder()
                    .addQueryParameter("language", "en").addQueryParameter("sort", "number")
                    .addQueryParameter("order", "desc").addQueryParameter("page", String.valueOf(page))
                    .addQueryParameter("limit", "200").build();
            JsonObject response = get(url);
            all.addAll(parseChapters(hid, items(response)));
            if (response.has("meta") && response.get("meta").isJsonObject()) {
                JsonObject meta = response.getAsJsonObject("meta");
                lastPage = meta.has("lastPage") ? meta.get("lastPage").getAsInt() : page;
                if (lastPage < page || lastPage > 50) throw new IOException("Paginación MangaFire no válida");
            }
        }
        return deduplicate(all);
    }
    static List<MangaChapter> parseChapters(String hid, JsonArray data) {
        List<MangaChapter> chapters = new ArrayList<>();
        for (JsonElement element : data) {
            if (!element.isJsonObject()) continue;
            JsonObject object = element.getAsJsonObject();
            if (!"en".equals(text(object, "language"))) continue;
            String id = text(object, "id"), number = text(object, "number");
            if (!id.matches("[0-9]+")) continue;
            try { number = new BigDecimal(number).stripTrailingZeros().toPlainString(); }
            catch (NumberFormatException ignored) { continue; }
            MangaChapter chapter = new MangaChapter();
            chapter.setId("mf_" + hid + "_ch_" + id); chapter.setChapterNumber(number);
            String name = text(object, "name");
            chapter.setTitle(name.isEmpty() ? "Chapter " + number : name);
            chapter.setExternalUrl(BASE_URL + "/title/" + hid + "/chapter/" + id);
            chapter.setSource(MangaChapter.SOURCE_MANGAFIRE); chapter.setTranslatedLanguage("en");
            chapter.setFallbackEnglish(true); chapter.setExternal(false);
            chapter.setScanlationGroup("MangaFire · " + text(object, "type"));
            chapter.setReadableAt(text(object, "createdAt")); chapters.add(chapter);
        }
        return chapters;
    }
    static List<MangaChapter> deduplicate(List<MangaChapter> chapters) {
        Map<String, MangaChapter> unique = new LinkedHashMap<>();
        for (MangaChapter chapter : chapters) {
            MangaChapter previous = unique.get(chapter.getChapterNumber());
            boolean official = chapter.getScanlationGroup().endsWith("· official");
            boolean previousOfficial = previous != null && previous.getScanlationGroup().endsWith("· official");
            if (previous == null || official && !previousOfficial) unique.put(chapter.getChapterNumber(), chapter);
        }
        List<MangaChapter> result = new ArrayList<>(unique.values());
        result.sort(Comparator.comparing(chapter -> new BigDecimal(chapter.getChapterNumber())));
        return result;
    }
    public static List<String> pages(String chapterId) throws IOException {
        Matcher matcher = Pattern.compile("^mf_[a-zA-Z0-9]+_ch_([0-9]+)$").matcher(chapterId == null ? "" : chapterId);
        if (!matcher.matches()) throw new IOException("Capítulo MangaFire inválido");
        JsonObject response = get(api("/chapters/" + matcher.group(1)));
        if (!response.has("data") || !response.get("data").isJsonObject()) throw new IOException("Capítulo sin datos");
        return parsePages(response.getAsJsonObject("data"));
    }
    static List<String> parsePages(JsonObject data) throws IOException {
        if (!data.has("pages") || !data.get("pages").isJsonArray()) throw new IOException("Capítulo sin páginas");
        Set<String> pages = new LinkedHashSet<>();
        for (JsonElement element : data.getAsJsonArray("pages")) {
            if (!element.isJsonObject()) continue;
            HttpUrl url = HttpUrl.parse(text(element.getAsJsonObject(), "url"));
            if (url != null && url.isHttps()) pages.add(url.toString());
        }
        if (pages.isEmpty()) throw new IOException("No se encontraron imágenes del capítulo");
        return new ArrayList<>(pages);
    }
    static HttpUrl api(String path) { return HttpUrl.get(BASE_URL + "/api" + path); }
    private static JsonArray items(JsonObject data) throws IOException {
        if (!data.has("items") || !data.get("items").isJsonArray()) throw new IOException("Listado MangaFire inválido");
        return data.getAsJsonArray("items");
    }
    private static JsonObject get(HttpUrl url) throws IOException {
        Request request = new Request.Builder().url(MangaFireRequestSigner.signed(url))
                .header("User-Agent", USER_AGENT).header("Referer", BASE_URL + "/")
                .header("Accept", "application/json").build();
        try (Response response = HTTP.newCall(request).execute()) {
            if (response.code() == 403 || response.code() == 401) throw new IOException("MangaFire requiere verificación o cambió su acceso. El español sigue disponible.");
            if (!response.isSuccessful() || response.body() == null) throw new IOException("MangaFire HTTP " + response.code());
            try { return JsonParser.parseString(response.body().string()).getAsJsonObject(); }
            catch (RuntimeException error) { throw new IOException("Respuesta MangaFire no válida", error); }
        }
    }
    private static void ensureCurrent(java.util.function.BooleanSupplier current) throws java.io.InterruptedIOException {
        if (!current.getAsBoolean()) throw new java.io.InterruptedIOException("Consulta de manga cancelada");
    }
    private static String text(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }
}
