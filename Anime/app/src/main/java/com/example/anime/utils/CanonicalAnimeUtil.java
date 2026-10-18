package com.example.anime.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.WatchedManager;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Utilidad central para calcular la identidad canónica (agnóstica de la fuente)
 * de animes y episodios. Permite unificar AnimeAV1, JKAnime, AnimeV1 y LatinoYT
 * para evitar duplicaciones en "Continuar viendo", "Historial" y estados de "Visto".
 */
public final class CanonicalAnimeUtil {

    private static final Pattern PATTERN_LANGUAGE_TAGS = Pattern.compile(
            "(?i)\\s*[\\[\\(](?:audio\\s+)?(?:latino|castellano|español|espanol|sub(?:\\s+español)?|doblaje(?:\\s+latino)?)[^\\]\\)]*[\\]\\)]"
    );

    private static final Pattern PATTERN_TRAILING_TAGS = Pattern.compile(
            "(?i)\\s*-\\s*(?:audio\\s+)?(?:latino|castellano|español|espanol|sub(?:\\s+español)?|doblaje(?:\\s+latino)?)\\s*$"
    );

    private static final Pattern PATTERN_TRAILING_WORDS = Pattern.compile(
            "(?i)\\s+(?:latino|castellano|doblaje\\s+latino)\\s*$"
    );

    private static final Pattern PATTERN_SEASON_WORD = Pattern.compile(
            "(?i)(?:season|temporada|th season|st season|nd season|rd season)\\s*(\\d+)"
    );

    private static final Pattern PATTERN_PART_WORD = Pattern.compile(
            "(?i)(?:part|parte)\\s*(\\d+)"
    );

    private static final Pattern PATTERN_AV1_SLUG = Pattern.compile("animeav1\\.com/media/([^/]+)(?:/\\d+)?");
    private static final Pattern PATTERN_V1_SLUG = Pattern.compile("animev1\\.com/(?:ver|anime)/([^/]+)");
    private static final Pattern PATTERN_LATINOYT_SLUG = Pattern.compile("latinoyt\\.com/[^/]+/([^/]+)");
    private static final Pattern PATTERN_JK_SLUG = Pattern.compile("jkanime\\.net/([^/]+)(?:/\\d+)?");
    private static final Pattern PATTERN_TRAILING_EP_NUM = Pattern.compile("-\\d+$");
    private static final Pattern PATTERN_LATINOYT_EP_SUFFIX = Pattern.compile("-(?:capitulo|episodio|ep)-\\d+$");
    private static final Pattern PATTERN_SLUG_AUDIO_SUFFIX = Pattern.compile("-(?:audio-)?(?:latino|castellano|sub-espanol|doblaje-latino)$");
    private static final Pattern PATTERN_MULTI_WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern PATTERN_TRAILING_PUNCT = Pattern.compile("[-:;]+$");
    private static final Pattern PATTERN_DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern PATTERN_NON_ALNUM = Pattern.compile("[^a-z0-9]");
    private static final Pattern PATTERN_NON_ALNUM_RUN = Pattern.compile("[^a-z0-9]+");
    private static final Pattern PATTERN_TRIM_UNDERSCORE = Pattern.compile("^_+|_+$");

    private CanonicalAnimeUtil() {}

    /** Tracking must not merge different seasons based on fuzzy title similarity. */
    public static boolean isSameTrackedAnime(@Nullable String titleA, @Nullable String urlA,
                                             @Nullable String titleB, @Nullable String urlB) {
        String baseA = WatchedManager.getAnimeBaseUrl(urlA);
        String baseB = WatchedManager.getAnimeBaseUrl(urlB);
        if (!baseA.isEmpty() && baseA.equalsIgnoreCase(baseB)) return true;
        String a = getCanonicalAnimeId(titleA, urlA);
        String b = getCanonicalAnimeId(titleB, urlB);
        if (!a.isEmpty() && a.equals(b)) return true;
        String slugA = extractSlugFromUrl(urlA);
        String slugB = extractSlugFromUrl(urlB);
        return !slugA.isEmpty() && slugA.equalsIgnoreCase(slugB);
    }

    /**
     * Normaliza el título de un anime eliminando etiquetas de audio/idioma
     * como "(Audio Latino)", "[Sub Español]", "- Latino", etc.
     */
    @NonNull
    public static String normalizeAnimeTitle(@Nullable String rawTitle) {
        if (rawTitle == null) return "";
        String title = rawTitle.trim();
        if (title.isEmpty()) return "";

        // Remover etiquetas entre corchetes o paréntesis
        title = PATTERN_LANGUAGE_TAGS.matcher(title).replaceAll("");
        // Remover sufijos con guion: " - Latino", " - Sub Español"
        title = PATTERN_TRAILING_TAGS.matcher(title).replaceAll("");
        // Remover palabras sueltas al final
        title = PATTERN_TRAILING_WORDS.matcher(title).replaceAll("");

        // Limpiar espacios múltiples y caracteres raros al final
        title = PATTERN_MULTI_WHITESPACE.matcher(title).replaceAll(" ").trim();
        // Quitar guiones o dos puntos huérfanos al final
        title = PATTERN_TRAILING_PUNCT.matcher(title).replaceAll("").trim();

        return title;
    }

    /**
     * Determina si un título o URL contiene explícitamente etiquetas de audio latino o doblaje.
     */
    public static boolean hasExplicitLatinoAudioTag(@Nullable String text) {
        if (text == null || text.trim().isEmpty()) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("latino") || lower.contains("doblaje");
    }

    /**
     * Extrae el slug representativo del anime de una URL, eliminando dominios
     * y números de episodio.
     * Ejemplos:
     * - "https://animeav1.com/media/shingeki-no-kyojin/4/" -> "shingeki-no-kyojin"
     * - "https://jkanime.net/shingeki-no-kyojin/4/" -> "shingeki-no-kyojin"
     * - "https://animev1.com/ver/shingeki-no-kyojin-4/" -> "shingeki-no-kyojin"
     * - "https://latinoyt.com/ver/shingeki-no-kyojin-capitulo-4/" -> "shingeki-no-kyojin"
     */
    @NonNull
    public static String extractSlugFromUrl(@Nullable String url) {
        if (url == null || url.trim().isEmpty()) return "";
        String clean = WatchedManager.cleanUrl(url).trim();
        if (clean.isEmpty()) return "";

        // Quitar query y hash
        int q = clean.indexOf('?'); if (q >= 0) clean = clean.substring(0, q);
        int h = clean.indexOf('#'); if (h >= 0) clean = clean.substring(0, h);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);

        String lower = clean.toLowerCase(Locale.ROOT);

        // AnimeAV1: https://animeav1.com/media/slug(/episode)?
        Matcher av1Matcher = PATTERN_AV1_SLUG.matcher(lower);
        if (av1Matcher.find()) {
            return cleanSlug(av1Matcher.group(1));
        }

        // AnimeV1: https://animev1.com/ver/slug-episode o animev1.com/anime/slug
        Matcher v1Matcher = PATTERN_V1_SLUG.matcher(lower);
        if (v1Matcher.find()) {
            String slugWithEp = v1Matcher.group(1);
            String slugOnly = PATTERN_TRAILING_EP_NUM.matcher(slugWithEp).replaceAll("");
            return cleanSlug(slugOnly);
        }

        // LatinoYT: latinoyt.com/.../slug-capitulo-N o slug-episodio-N
        Matcher latMatcher = PATTERN_LATINOYT_SLUG.matcher(lower);
        if (latMatcher.find()) {
            String slugWithEp = latMatcher.group(1);
            String slugOnly = PATTERN_LATINOYT_EP_SUFFIX.matcher(slugWithEp).replaceAll("");
            return cleanSlug(slugOnly);
        }

        // JKAnime: https://jkanime.net/slug(/episode)?
        Matcher jkMatcher = PATTERN_JK_SLUG.matcher(lower);
        if (jkMatcher.find()) {
            return cleanSlug(jkMatcher.group(1));
        }

        // Fallback genérico: extraer el penúltimo o último segmento antes de dígitos
        try {
            int lastSlash = lower.lastIndexOf('/');
            if (lastSlash >= 0) {
                String tail = lower.substring(lastSlash + 1);
                if (tail.matches("\\d+")) {
                    // El último segmento era el número de episodio
                    int prevSlash = lower.lastIndexOf('/', lastSlash - 1);
                    if (prevSlash >= 0) {
                        return cleanSlug(lower.substring(prevSlash + 1, lastSlash));
                    }
                } else {
                    return cleanSlug(PATTERN_TRAILING_EP_NUM.matcher(tail).replaceAll(""));
                }
            }
        } catch (Exception ignored) {}

        return "";
    }

    private static String cleanSlug(String slug) {
        if (slug == null) return "";
        String s = slug.trim().toLowerCase(Locale.ROOT);
        // Quitar sufijos de audio del slug: -audio-latino, -latino, -sub-espanol
        s = PATTERN_SLUG_AUDIO_SUFFIX.matcher(s).replaceAll("");
        return s;
    }

    /**
     * Genera un identificador canónico único y persistente para el anime,
     * consistente entre diferentes fuentes (AnimeAV1 y JKAnime).
     */
    @NonNull
    public static String getCanonicalAnimeId(@Nullable String title, @Nullable String url) {
        String cleanTitle = normalizeAnimeTitle(title);
        if (isValidTitle(cleanTitle)) {
            String id = slugify(cleanTitle);
            if (!id.isEmpty()) return "canon_" + id;
        }

        String slug = extractSlugFromUrl(url);
        if (!slug.isEmpty()) {
            String id = slugify(slug);
            if (!id.isEmpty()) return "canon_" + id;
        }

        if (url != null && !url.trim().isEmpty()) {
            String base = WatchedManager.getAnimeBaseUrl(url);
            String id = slugify(base);
            if (!id.isEmpty()) return "canon_" + id;
        }

        return "";
    }

    /**
     * Clave canónica única para un episodio de un anime.
     * Ejemplo: "canon_shingeki_no_kyojin#ep_4"
     */
    @NonNull
    public static String getCanonicalEpisodeKey(@NonNull String canonicalAnimeId, int episodeNumber) {
        if (canonicalAnimeId.isEmpty()) return "";
        if (episodeNumber > 0) {
            return canonicalAnimeId + "#ep_" + episodeNumber;
        }
        return canonicalAnimeId;
    }

    /**
     * Determina si dos registros representan el mismo anime, independientemente
     * de si provienen de AnimeAV1 o JKAnime.
     */
    public static boolean isSameAnime(@Nullable String titleA, @Nullable String urlA,
                                      @Nullable String titleB, @Nullable String urlB) {
        // 1. Coincidencia directa por URL base de la misma fuente
        if (urlA != null && urlB != null) {
            String baseA = WatchedManager.getAnimeBaseUrl(urlA);
            String baseB = WatchedManager.getAnimeBaseUrl(urlB);
            if (!baseA.isEmpty() && baseA.equalsIgnoreCase(baseB)) {
                return true;
            }
        }

        // 2. Coincidencia por ID Canónico
        String canonA = getCanonicalAnimeId(titleA, urlA);
        String canonB = getCanonicalAnimeId(titleB, urlB);
        if (!canonA.isEmpty() && !canonB.isEmpty() && canonA.equals(canonB)) {
            return true;
        }

        // 3. Coincidencia por slug de URL
        String slugA = extractSlugFromUrl(urlA);
        String slugB = extractSlugFromUrl(urlB);
        if (!slugA.isEmpty() && !slugB.isEmpty() && slugA.equalsIgnoreCase(slugB)) {
            return true;
        }

        // 4. Coincidencia por título normalizado
        String normTitleA = normalizeAnimeTitle(titleA);
        String normTitleB = normalizeAnimeTitle(titleB);
        if (isValidTitle(normTitleA) && isValidTitle(normTitleB)) {
            String simplifiedA = simplifyForComparison(normTitleA);
            String simplifiedB = simplifyForComparison(normTitleB);

            if (simplifiedA.equals(simplifiedB)) {
                return true;
            }

            // Si tienen longitudes muy cercanas y uno contiene al otro (ej. prefijo/sufijo mínimo)
            if (simplifiedA.length() >= 6 && simplifiedB.length() >= 6) {
                float lengthRatio = (float) Math.min(simplifiedA.length(), simplifiedB.length())
                        / (float) Math.max(simplifiedA.length(), simplifiedB.length());
                if (lengthRatio >= 0.85f && (simplifiedA.contains(simplifiedB) || simplifiedB.contains(simplifiedA))) {
                    return true;
                }
            }

            // Comparación de similitud difusa (Levenshtein porcentual 0-100)
            float similarity = SearchFuzzyMatcher.getSimilarity(simplifiedA, simplifiedB);
            if (similarity >= 88.0f) {
                return true;
            }
        }

        return false;
    }

    private static boolean isValidTitle(@Nullable String title) {
        if (title == null) return false;
        String t = title.trim();
        if (t.length() < 2) return false;
        String lower = t.toLowerCase(Locale.ROOT);
        if (lower.equals("animeav1") || lower.equals("jkanime")
                || lower.equals("animev1") || lower.equals("latinoyt")
                || lower.startsWith("http://") || lower.startsWith("https://")
                || lower.matches("^(?:episodio|capitulo|ep)\\s*\\d+$")) {
            return false;
        }
        return true;
    }

    private static String simplifyForComparison(String text) {
        if (text == null) return "";
        // Descomponer acentos (á -> a, etc.)
        String normalized = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        normalized = PATTERN_DIACRITICS.matcher(normalized).replaceAll("");
        // Normalizar expresiones de temporada ("season 2" -> "s2", "temporada 2" -> "s2")
        normalized = PATTERN_SEASON_WORD.matcher(normalized).replaceAll("s$1");
        normalized = PATTERN_PART_WORD.matcher(normalized).replaceAll("p$1");
        // Dejar solo letras y números
        return PATTERN_NON_ALNUM.matcher(normalized).replaceAll("");
    }

    public static String slugify(String text) {
        if (text == null) return "";
        String normalized = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        normalized = PATTERN_DIACRITICS.matcher(normalized).replaceAll("");
        String slug = PATTERN_NON_ALNUM_RUN.matcher(normalized).replaceAll("_");
        slug = PATTERN_TRIM_UNDERSCORE.matcher(slug).replaceAll("");
        if (slug.length() > 100) slug = slug.substring(0, 100);
        return slug;
    }
}
