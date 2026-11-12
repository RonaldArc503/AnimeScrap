package com.example.anime.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.network.AniListApiClient;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Motor de resolución inteligente de búsquedas de anime:
 * 1. Expansión instantánea de siglas y abreviaciones (SAO, SNK, MHA, KNY, etc.).
 * 2. Mapeo bilingüe bidireccional Inglés <-> Japonés (Romaji).
 * 3. Fallback dinámico usando AniList GraphQL (fetchTitleAliases).
 * 4. Normalización y coincidencia de prefijos para palabras cortas ("juju", "hero", "frier").
 */
public final class SmartSearchQueryResolver {

    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern SPECIAL_CHARS_PATTERN = Pattern.compile("[^\\p{L}\\p{N}\\s]");

    // Diccionario de Siglas y Acrónimos -> Título expandido
    private static final Map<String, String> ACRONYM_MAP = new LinkedHashMap<>();

    // Diccionario Bidireccional de Títulos Populares: Inglés <-> Japonés
    private static final Map<String, List<String>> BILINGUAL_TITLES_MAP = new LinkedHashMap<>();

    static {
        // --- 1. SIGLAS Y ACRÓNIMOS COMUNES ---
        addAcronym("sao", "Sword Art Online");
        addAcronym("snk", "Shingeki no Kyojin");
        addAcronym("aot", "Shingeki no Kyojin");
        addAcronym("kny", "Kimetsu no Yaiba");
        addAcronym("ds", "Kimetsu no Yaiba");
        addAcronym("mha", "Boku no Hero Academia");
        addAcronym("bnha", "Boku no Hero Academia");
        addAcronym("jjk", "Jujutsu Kaisen");
        addAcronym("opm", "One Punch Man");
        addAcronym("op", "One Piece");
        addAcronym("csm", "Chainsaw Man");
        addAcronym("fma", "Fullmetal Alchemist");
        addAcronym("fmab", "Fullmetal Alchemist Brotherhood");
        addAcronym("dbz", "Dragon Ball Z");
        addAcronym("dbs", "Dragon Ball Super");
        addAcronym("hxh", "Hunter x Hunter");
        addAcronym("cote", "Classroom of the Elite");
        addAcronym("sxf", "Spy x Family");
        addAcronym("sl", "Solo Leveling");
        addAcronym("cpa", "Cyberpunk Edgerunners");
        addAcronym("eva", "Neon Genesis Evangelion");
        addAcronym("nga", "Neon Genesis Evangelion");
        addAcronym("orv", "Omniscient Reader");

        // --- 2. TÍTULOS BILINGÜES POPULARES (Inglés / Español / Japonés Romaji) ---
        addBilingualPair("attack on titan", "shingeki no kyojin");
        addBilingualPair("demon slayer", "kimetsu no yaiba");
        addBilingualPair("my hero academia", "boku no hero academia");
        addBilingualPair("the seven deadly sins", "nanatsu no taizai");
        addBilingualPair("seven deadly sins", "nanatsu no taizai");
        addBilingualPair("los siete pecados capitales", "nanatsu no taizai");
        addBilingualPair("that time i got reincarnated as a slime", "tensei shitara slime datta ken");
        addBilingualPair("slime isekai", "tensei shitara slime datta ken");
        addBilingualPair("jobless reincarnation", "mushoku tensei");
        addBilingualPair("the eminence in shadow", "kage no jitsuryokusha ni naritakute");
        addBilingualPair("eminence in shadow", "kage no jitsuryokusha ni naritakute");
        addBilingualPair("is it wrong to try to pick up girls in a dungeon", "dungeon ni deai o motomeru no wa machigatteiru darou ka");
        addBilingualPair("danmachi", "dungeon ni deai o motomeru no wa machigatteiru darou ka");
        addBilingualPair("frieren beyond journeys end", "sousou no frieren");
        addBilingualPair("frieren beyond journey's end", "sousou no frieren");
        addBilingualPair("frieren", "sousou no frieren");
        addBilingualPair("solo leveling", "ore dake level up na ken");
        addBilingualPair("the rising of the shield hero", "tate no yuusha no nariagari");
        addBilingualPair("shield hero", "tate no yuusha no nariagari");
        addBilingualPair("chainsaw man", "chainsaw man");
        addBilingualPair("el hombre motosierra", "chainsaw man");
        addBilingualPair("jujutsu kaisen", "jujutsu kaisen");
        addBilingualPair("hells paradise", "jigokuraku");
        addBilingualPair("hell's paradise", "jigokuraku");
        addBilingualPair("classroom of the elite", "youkoso jitsuryoku shijou shugi no kyoushitsu e");
        addBilingualPair("konosuba", "kono subarashii sekai ni shukufuku o");
        addBilingualPair("god's blessing on this wonderful world", "kono subarashii sekai ni shukufuku o");
        addBilingualPair("re zero", "re:zero kara hajimeru isekai seikatsu");
        addBilingualPair("rezero", "re:zero kara hajimeru isekai seikatsu");
        addBilingualPair("fire force", "enen no shouboutai");
        addBilingualPair("assassination classroom", "ansatsu kyoushitsu");
        addBilingualPair("your lie in april", "shigatsu wa kimi no uso");
        addBilingualPair("a silent voice", "koi no katachi");
        addBilingualPair("your name", "kimi no na wa");
        addBilingualPair("weathering with you", "tenki no ko");
        addBilingualPair("suzume", "suzume no tojimari");
        addBilingualPair("erased", "boku dake ga inai machi");
        addBilingualPair("parasyte", "kiseijuu");
        addBilingualPair("the apothecary diaries", "kusuriya no hitorigoto");
        addBilingualPair("apothecary diaries", "kusuriya no hitorigoto");
        addBilingualPair("delicious in dungeon", "dungeon meshi");
        addBilingualPair("kaiju no 8", "kaijuu 8-gou");
        addBilingualPair("kaiju no. 8", "kaijuu 8-gou");
        addBilingualPair("blue exorcist", "ao no exorcist");
        addBilingualPair("food wars", "shokugeki no souma");
        addBilingualPair("rent a girlfriend", "kanojo okarishimasu");
    }

    private SmartSearchQueryResolver() {}

    private static void addAcronym(String acronym, String fullName) {
        ACRONYM_MAP.put(acronym.toLowerCase(Locale.ROOT), fullName);
    }

    private static void addBilingualPair(String englishOrSpanish, String japaneseRomaji) {
        String cleanEng = normalizeText(englishOrSpanish);
        String cleanJap = normalizeText(japaneseRomaji);

        if (!cleanEng.isEmpty() && !cleanJap.isEmpty()) {
            putBilingual(cleanEng, cleanJap);
            putBilingual(cleanJap, cleanEng);
        }
    }

    private static void putBilingual(String key, String value) {
        List<String> list = BILINGUAL_TITLES_MAP.get(key);
        if (list == null) {
            list = new ArrayList<>();
            BILINGUAL_TITLES_MAP.put(key, list);
        }
        if (!list.contains(value)) {
            list.add(value);
        }
    }

    /**
     * Limpia y normaliza texto eliminando acentos, caracteres especiales y espacios sobrantes.
     */
    @NonNull
    public static String normalizeText(@Nullable String input) {
        if (input == null) return "";
        String lower = input.toLowerCase(Locale.ROOT).trim();
        String normalized = Normalizer.normalize(lower, Normalizer.Form.NFD);
        String withoutDiacritics = DIACRITICS_PATTERN.matcher(normalized).replaceAll("");
        String clean = SPECIAL_CHARS_PATTERN.matcher(withoutDiacritics).replaceAll(" ");
        return clean.replaceAll("\\s+", " ").trim();
    }

    /**
     * Resuelve los términos de búsqueda ordenados por prioridad:
     * 1. Consulta original limpia.
     * 2. Si es una sigla (ej. "SAO"), su expansión completa ("Sword Art Online").
     * 3. Si tiene equivalente en el diccionario bilingüe (ej. "Attack on Titan" -> "Shingeki no Kyojin").
     */
    @NonNull
    public static List<String> resolveSearchCandidates(@Nullable String rawQuery) {
        if (rawQuery == null || rawQuery.trim().isEmpty()) {
            return Collections.emptyList();
        }

        Set<String> candidates = new LinkedHashSet<>();
        String cleanQuery = normalizeText(rawQuery);
        if (cleanQuery.isEmpty()) {
            return Collections.emptyList();
        }

        // 1. Siempre incluir la consulta tal como la escribió el usuario
        candidates.add(cleanQuery);

        // 2. Verificar si es una sigla exacta
        String acronymExpansion = ACRONYM_MAP.get(cleanQuery);
        if (acronymExpansion != null && !acronymExpansion.isEmpty()) {
            candidates.add(normalizeText(acronymExpansion));
            // También expandir el título bilingüe de la sigla si existe
            List<String> fromAcronymBilingual = BILINGUAL_TITLES_MAP.get(normalizeText(acronymExpansion));
            if (fromAcronymBilingual != null) {
                for (String t : fromAcronymBilingual) {
                    candidates.add(normalizeText(t));
                }
            }
        }

        // 3. Verificar si está en el diccionario bilingüe
        List<String> bilingual = BILINGUAL_TITLES_MAP.get(cleanQuery);
        if (bilingual != null) {
            for (String alt : bilingual) {
                candidates.add(normalizeText(alt));
            }
        }

        return new ArrayList<>(candidates);
    }

    /**
     * Consulta dinámica en AniList para obtener títulos en Romaji y sinónimos
     * cuando una búsqueda no encuentra resultados directos en los scrapers.
     */
    @NonNull
    public static List<String> resolveDynamicAniListAliases(@Nullable String query) {
        if (query == null || query.trim().length() < 3) {
            return Collections.emptyList();
        }
        try {
            AniListApiClient.TitleAliases aliases = AniListApiClient.fetchTitleAliases(query);
            if (aliases != null && aliasesMatch(query, aliases.getAllTitles())) {
                Set<String> result = new LinkedHashSet<>();
                if (aliases.romaji != null && !aliases.romaji.trim().isEmpty()) {
                    result.add(normalizeText(aliases.romaji));
                }
                if (aliases.english != null && !aliases.english.trim().isEmpty()) {
                    result.add(normalizeText(aliases.english));
                }
                if (aliases.nativeTitle != null && !aliases.nativeTitle.trim().isEmpty()) result.add(normalizeText(aliases.nativeTitle));
                if (aliases.synonyms != null) {
                    for (String syn : aliases.synonyms) {
                        String cleanSyn = normalizeText(syn);
                        if (!cleanSyn.isEmpty() && cleanSyn.length() >= 3) {
                            result.add(cleanSyn);
                        }
                    }
                }
                result.remove("");
                return new ArrayList<>(result).subList(0, Math.min(5, result.size()));
            }
        } catch (Exception ignored) {}
        return Collections.emptyList();
    }

    /** A fuzzy API's first hit is not proof that two unrelated titles are translations. */
    public static boolean aliasesMatch(String query, List<String> titles) {
        String normalized = normalizeText(query);
        if (normalized.length() < 3) return false;
        for (String title : titles) {
            String candidate = normalizeText(title);
            if (candidate.equals(normalized) || candidate.startsWith(normalized + " ") || candidate.endsWith(" " + normalized)
                    || SearchFuzzyMatcher.getSimilarity(normalized, candidate) >= 75f) return true;
        }
        return false;
    }

    /**
     * Determina si el texto del título coincide por prefijo con alguna de las palabras de la consulta.
     * Útil para palabras cortas como "juju" para "Jujutsu Kaisen", "hero" para "Boku no Hero Academia".
     */
    public static boolean matchesPrefixOrToken(@NonNull String normalizedTitle, @NonNull String queryToken) {
        if (queryToken.length() < 3) return false;
        String[] titleWords = normalizedTitle.split(" ");
        for (String word : titleWords) {
            if (word.startsWith(queryToken)) {
                return true;
            }
        }
        return false;
    }
}
