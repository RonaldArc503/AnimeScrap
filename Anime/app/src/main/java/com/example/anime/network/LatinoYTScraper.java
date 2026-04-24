package com.example.anime.network;

import android.util.Log;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.example.anime.models.AnimeItem;

/**
 * Web scraper para latinoyt.com - Animes con doblaje en español latino
 *
 * FIX ERROR 3: Los selectores anteriores eran demasiado genéricos y agarraban
 * links de navegación, categorías y menús. Ahora se usan selectores específicos
 * de la estructura real de latinoyt.com con validaciones estrictas.
 */
public class LatinoYTScraper {
    private static final String TAG = "LatinoYTScraper";
    private static final String BASE_URL = "https://latinoyt.com/";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";
    private static final int TIMEOUT_MS = 15000;

    // Slugs de géneros/categorías que NO son animes individuales
    private static final Set<String> EXCLUDED_SLUGS = new HashSet<>();
    static {
        EXCLUDED_SLUGS.add("accion"); EXCLUDED_SLUGS.add("action");
        EXCLUDED_SLUGS.add("aventura"); EXCLUDED_SLUGS.add("romance");
        EXCLUDED_SLUGS.add("comedia"); EXCLUDED_SLUGS.add("drama");
        EXCLUDED_SLUGS.add("fantasia"); EXCLUDED_SLUGS.add("fantasy");
        EXCLUDED_SLUGS.add("sci-fi"); EXCLUDED_SLUGS.add("scifi");
        EXCLUDED_SLUGS.add("terror"); EXCLUDED_SLUGS.add("horror");
        EXCLUDED_SLUGS.add("misterio"); EXCLUDED_SLUGS.add("mystery");
        EXCLUDED_SLUGS.add("shounen"); EXCLUDED_SLUGS.add("seinen");
        EXCLUDED_SLUGS.add("shoujo"); EXCLUDED_SLUGS.add("isekai");
        EXCLUDED_SLUGS.add("latino"); EXCLUDED_SLUGS.add("doblado");
        EXCLUDED_SLUGS.add("genero"); EXCLUDED_SLUGS.add("categoria");
        EXCLUDED_SLUGS.add("category"); EXCLUDED_SLUGS.add("genre");
        EXCLUDED_SLUGS.add("tipo"); EXCLUDED_SLUGS.add("type");
        EXCLUDED_SLUGS.add("tag"); EXCLUDED_SLUGS.add("page");
        EXCLUDED_SLUGS.add("search"); EXCLUDED_SLUGS.add("buscar");
        EXCLUDED_SLUGS.add("inicio"); EXCLUDED_SLUGS.add("home");
    }

    /**
     * Obtiene la lista de animes doblados más recientes de latinoyt.com.
     *
     * FIX: Usa selectores específicos para artículos/posts con imagen y título real,
     * y filtra agresivamente para excluir items de navegación.
     */
    public static List<AnimeItem> fetchLatestDublados() throws Exception {
        List<AnimeItem> animes = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        try {
            Document doc = Jsoup.connect(BASE_URL)
                    .userAgent(USER_AGENT)
                    .timeout(TIMEOUT_MS)
                    .followRedirects(true)
                    .get();

            Log.d(TAG, "HTML length: " + doc.html().length());

            // ── Estrategia 1: artículos/posts con imagen (estructura WordPress típica) ──
            // latinoyt.com es un WordPress, los posts de anime tienen estructura article/div
            Elements articles = doc.select(
                    "article.post, " +
                            "article[class*=anime], " +
                            "div.post-item, " +
                            "div.anime-card, " +
                            "div[class*=item]:has(img):has(a[href*='latinoyt.com']), " +
                            "li[class*=item]:has(img):has(a)"
            );

            Log.d(TAG, "Strategy 1 articles found: " + articles.size());

            for (Element article : articles) {
                AnimeItem item = parseArticleElement(article);
                if (item != null && isValidAnimeItem(item) && !seenUrls.contains(item.getDetailUrl())) {
                    seenUrls.add(item.getDetailUrl());
                    animes.add(item);
                    if (animes.size() >= 40) break;
                }
            }

            // ── Estrategia 2: links directos a animes con thumbnail ──
            // Solo si la estrategia 1 no encontró suficientes
            if (animes.size() < 10) {
                Log.d(TAG, "Strategy 1 insufficient (" + animes.size() + "), trying strategy 2");

                // Buscar contenedores que claramente son grids/listas de animes
                Elements containers = doc.select(
                        "div.anime-grid, div.anime-list, div.posts-grid, " +
                                "div.recent-posts, div.latest-posts, " +
                                "div#content, main#main, div.site-content"
                );

                Element searchArea = containers.isEmpty() ? doc.body() : containers.first();
                if (searchArea == null) searchArea = doc.body();

                // Dentro del área de contenido, buscar links con imagen y texto de título
                Elements links = searchArea.select("a[href]:has(img)");
                for (Element link : links) {
                    String href = normalizeAnimeUrl(link.absUrl("href"));
                    if (href.isEmpty() || seenUrls.contains(href)) continue;
                    if (!isValidAnimeUrl(href)) continue;

                    AnimeItem item = parseLinkWithImage(link, href);
                    if (item != null && isValidAnimeItem(item)) {
                        seenUrls.add(href);
                        animes.add(item);
                        if (animes.size() >= 40) break;
                    }
                }
            }

            // ── Estrategia 3: buscar en página de animes si home no funciona ──
            if (animes.size() < 5) {
                Log.d(TAG, "Trying anime listing page");
                animes.addAll(fetchFromAnimePage(seenUrls));
            }

            Log.d(TAG, "Final: " + animes.size() + " dubbed animes from latinoyt.com");

        } catch (Exception e) {
            Log.e(TAG, "Error fetching latest dubbed animes: " + e.getMessage());
            throw e;
        }
        return animes;
    }

    /**
     * Obtiene animes doblados populares desde el bloque "Popular" del home.
     */
    public static List<AnimeItem> fetchPopularDublados() throws Exception {
        List<AnimeItem> animes = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        Document doc = Jsoup.connect(BASE_URL)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .followRedirects(true)
                .get();

        Elements links = doc.select("#popular_widget_info-2 a.series[href*='/anime/']");
        for (Element link : links) {
            String href = normalizeAnimeUrl(link.absUrl("href"));
            if (href.isEmpty() || seenUrls.contains(href) || !isValidAnimeUrl(href)) continue;

            AnimeItem anime = new AnimeItem();
            anime.setDetailUrl(href);

            String title = cleanAnimeTitle(link.text());
            if (title == null || title.isEmpty()) {
                title = cleanAnimeTitle(link.attr("title"));
            }
            if (title == null || title.length() < 3) continue;
            anime.setTitulo(title);

            Element li = link.closest("li");
            String img = li != null ? extractImage(li) : null;
            if (img == null || img.isEmpty()) continue;
            anime.setPortada(img);

            anime.setDublado(true);
            anime.setAnime(true);
            anime.setFuente("latinoyt");

            if (isValidAnimeItem(anime)) {
                seenUrls.add(href);
                animes.add(anime);
                if (animes.size() >= 40) break;
            }
        }

        Log.d(TAG, "Popular dubbed animes: " + animes.size());
        return animes;
    }

    /**
     * Obtiene lista general de animes doblados desde cards del home y slider.
     * Filtra episodios y normaliza URL al detalle del anime.
     */
    public static List<AnimeItem> fetchGeneralDublados() throws Exception {
        List<AnimeItem> animes = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        Document doc = Jsoup.connect(BASE_URL)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .followRedirects(true)
                .get();

        // Slider principal con animes.
        Elements sliderLinks = doc.select(".slide-item a[href*='/anime/']:has(img)");
        for (Element link : sliderLinks) {
            String href = normalizeAnimeUrl(link.absUrl("href"));
            if (href.isEmpty() || seenUrls.contains(href) || !isValidAnimeUrl(href)) continue;

            AnimeItem item = parseLinkWithImage(link, href);
            if (item != null && isValidAnimeItem(item)) {
                seenUrls.add(href);
                animes.add(item);
            }
        }

        // Lista del home (puede traer episodios): normalizar a anime y deduplicar.
        Elements cards = doc.select(".listupd.normal article.bs a[href*='/anime/']");
        for (Element link : cards) {
            String href = normalizeAnimeUrl(link.absUrl("href"));
            if (href.isEmpty() || seenUrls.contains(href) || !isValidAnimeUrl(href)) continue;

            AnimeItem anime = new AnimeItem();
            anime.setDetailUrl(href);

            Element tt = link.selectFirst(".tt");
            String title = tt != null ? cleanAnimeTitle(tt.ownText()) : "";
            if (title == null || title.isEmpty()) {
                title = cleanAnimeTitle(link.attr("title"));
            }
            if (title == null || title.length() < 3) continue;
            anime.setTitulo(title);

            String img = extractImage(link);
            if (img == null || img.isEmpty()) continue;
            anime.setPortada(img);

            anime.setDublado(true);
            anime.setAnime(true);
            anime.setFuente("latinoyt");

            if (isValidAnimeItem(anime)) {
                seenUrls.add(href);
                animes.add(anime);
                if (animes.size() >= 50) break;
            }
        }

        Log.d(TAG, "General dubbed animes: " + animes.size());
        return animes;
    }

    /**
     * Intenta obtener animes desde páginas de listado específicas de latinoyt.
     */
    private static List<AnimeItem> fetchFromAnimePage(Set<String> seenUrls) {
        List<AnimeItem> results = new ArrayList<>();
        String[] listingUrls = {
                BASE_URL + "anime/",
                BASE_URL + "animes/",
                BASE_URL + "series/",
                BASE_URL + "lista/",
                BASE_URL + "directorio/",
                BASE_URL + "?cat=anime"
        };

        for (String listUrl : listingUrls) {
            try {
                Document doc = Jsoup.connect(listUrl)
                        .userAgent(USER_AGENT)
                        .timeout(TIMEOUT_MS)
                        .followRedirects(true)
                        .ignoreHttpErrors(true)
                        .get();

                // Solo procesar si la página devuelve contenido válido
                if (doc.html().length() < 1000) continue;

                Elements links = doc.select("a[href]:has(img)");
                for (Element link : links) {
                    String href = normalizeAnimeUrl(link.absUrl("href"));
                    if (href.isEmpty() || seenUrls.contains(href)) continue;
                    if (!isValidAnimeUrl(href)) continue;

                    AnimeItem item = parseLinkWithImage(link, href);
                    if (item != null && isValidAnimeItem(item)) {
                        seenUrls.add(href);
                        results.add(item);
                        if (results.size() >= 30) break;
                    }
                }

                if (!results.isEmpty()) {
                    Log.d(TAG, "Found " + results.size() + " animes from: " + listUrl);
                    break;
                }
            } catch (Exception e) {
                Log.d(TAG, "Failed listing URL " + listUrl + ": " + e.getMessage());
            }
        }
        return results;
    }

    /**
     * Parsea un elemento article/div completo de un post de anime.
     */
    private static AnimeItem parseArticleElement(Element article) {
        try {
            // Buscar el link principal
            Element linkEl = article.selectFirst("a[href]");
            if (linkEl == null) return null;

            String href = normalizeAnimeUrl(linkEl.absUrl("href"));
            if (href.isEmpty() || !isValidAnimeUrl(href)) return null;

            AnimeItem anime = new AnimeItem();
            anime.setDetailUrl(href);

            // Título — buscar en heading, link title, o alt de imagen
            String titulo = cleanAnimeTitle(extractTitle(article));
            if (titulo == null || titulo.isEmpty()) return null;
            anime.setTitulo(titulo);

            // Imagen — buscar img dentro del article
            String imgUrl = extractImage(article);
            anime.setPortada(imgUrl != null ? imgUrl : "");

            anime.setDublado(true);
            anime.setAnime(true);
            anime.setFuente("latinoyt");

            return anime;
        } catch (Exception e) {
            Log.w(TAG, "Error parsing article: " + e.getMessage());
            return null;
        }
    }

    /**
     * Parsea un link <a href> que contiene una imagen (para estructura sin article).
     */
    private static AnimeItem parseLinkWithImage(Element linkEl, String href) {
        try {
            href = normalizeAnimeUrl(href);
            if (href.isEmpty() || !isValidAnimeUrl(href)) return null;

            AnimeItem anime = new AnimeItem();
            anime.setDetailUrl(href);

            // Título: del atributo title del link, del alt de la imagen,
            // o del texto del link (si no es muy corto)
            String titulo = linkEl.attr("title").trim();

            if (titulo.isEmpty()) {
                Element img = linkEl.selectFirst("img");
                if (img != null) {
                    titulo = img.attr("alt").trim();
                    if (titulo.isEmpty()) titulo = img.attr("title").trim();
                }
            }

            // Buscar título en elemento hermano cercano (heading)
            if (titulo.isEmpty()) {
                Element parent = linkEl.parent();
                if (parent != null) {
                    Element heading = parent.selectFirst("h1, h2, h3, h4, .title, .post-title, .entry-title");
                    if (heading != null) titulo = heading.text().trim();
                }
            }

            // Usar texto del link como último recurso (solo si es suficientemente largo)
            if (titulo.isEmpty()) {
                titulo = linkEl.text().trim();
            }

            titulo = cleanAnimeTitle(titulo);

            if (titulo.isEmpty() || titulo.length() < 3) return null;

            anime.setTitulo(titulo);

            // Imagen
            String imgUrl = extractImage(linkEl);
            anime.setPortada(imgUrl != null ? imgUrl : "");

            anime.setDublado(true);
            anime.setAnime(true);
            anime.setFuente("latinoyt");

            return anime;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Extrae el título del anime desde un elemento contenedor.
     */
    private static String extractTitle(Element container) {
        // Orden de prioridad para encontrar el título
        String[] titleSelectors = {
                "h1.entry-title", "h2.entry-title", "h3.entry-title",
                ".post-title", ".entry-title", ".anime-title",
                "h1", "h2", "h3", "h4"
        };

        for (String sel : titleSelectors) {
            Element el = container.selectFirst(sel);
            if (el != null) {
                String text = el.text().trim();
                if (!text.isEmpty() && text.length() > 2) return text;
            }
        }

        // Del atributo title del primer link
        Element link = container.selectFirst("a[href][title]");
        if (link != null) {
            String title = link.attr("title").trim();
            if (!title.isEmpty() && title.length() > 2) return title;
        }

        // Del alt de imagen
        Element img = container.selectFirst("img[alt]");
        if (img != null) {
            String alt = img.attr("alt").trim();
            if (!alt.isEmpty() && alt.length() > 2 && !alt.equalsIgnoreCase("thumbnail")) {
                return alt;
            }
        }

        return null;
    }

    /**
     * Extrae la URL de imagen de un elemento.
     */
    private static String extractImage(Element container) {
        Element img = container.selectFirst("img");
        if (img == null) return null;

        // Prioridad: src > data-src > data-lazy-src > data-original
        String src = img.absUrl("src");
        if (src.isEmpty()) src = img.absUrl("data-src");
        if (src.isEmpty()) src = img.absUrl("data-lazy-src");
        if (src.isEmpty()) src = img.absUrl("data-original");
        if (src.isEmpty()) src = img.attr("src"); // relativo

        // Excluir placeholders/spinners/logos pequeños
        if (src.contains("placeholder") || src.contains("spinner") ||
                src.contains("loading") || src.contains("blank.gif") ||
                src.endsWith("/logo.png") || src.endsWith("/favicon")) {
            return null;
        }

        return src.isEmpty() ? null : src;
    }

    /**
     * Valida que una URL sea un anime individual válido, no una categoría o página especial.
     *
     * FIX CRÍTICO: Este método es la clave para filtrar la basura.
     * Solo acepta URLs que parecen páginas de anime individual.
     */
    private static boolean isValidAnimeUrl(String url) {
        if (url == null || url.isEmpty()) return false;

        // Debe ser de latinoyt.com
        if (!url.contains("latinoyt.com")) return false;

        String lower = url.toLowerCase();

        // Evitar episodios sueltos (queremos solo páginas de anime en Home > Doblaje Latino)
        if (lower.matches(".*-(capitulo|episodio|episode|ep)-\\d+/?$")) return false;
        if (lower.contains("/capitulo/") || lower.contains("/episodio/") || lower.contains("/episode/")) return false;

        // Excluir URLs de géneros/categorías/navegación
        if (lower.contains("/genero/") || lower.contains("/categoria/") ||
                lower.contains("/category/") || lower.contains("/tag/") ||
                lower.contains("/tipo/") || lower.contains("/type/") ||
                lower.contains("/page/") || lower.contains("/?") ||
                lower.contains("/search") || lower.contains("/buscar") ||
                lower.contains("/author/") || lower.contains("/usuario/") ||
                lower.contains("#")) {
            return false;
        }

        // Excluir la página principal exacta
        if (url.equals(BASE_URL) || url.equals("https://latinoyt.com")) {
            return false;
        }

        // Extraer el último segmento de la URL
        String path = url.replaceAll("https?://latinoyt\\.com/?", "");
        if (path.isEmpty()) return false;

        // Quitar trailing slash y obtener segmentos
        if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        String[] segments = path.split("/");

        // Si solo tiene 1 segmento, podría ser un slug de anime
        // Si tiene más de 3, probablemente es navegación profunda
        if (segments.length > 3) return false;

        // Verificar que el primer segmento no sea una categoría conocida
        if (segments.length > 0) {
            String firstSegment = segments[0].toLowerCase();
            if (EXCLUDED_SLUGS.contains(firstSegment)) return false;

            if ("anime".equals(firstSegment) && segments.length >= 2) {
                String slug = segments[1].toLowerCase();
                if (slug.matches(".*-(capitulo|episodio|episode|ep)-\\d+$")) return false;
            }

            // Los slugs de anime tienen guiones y letras, no son palabras sueltas cortas
            // (ej: "dragon-ball-super" es anime, "accion" es categoría)
            if (firstSegment.length() < 3) return false;
        }

        return true;
    }

    /**
     * Valida que un AnimeItem sea un anime real y no basura de navegación.
     */
    private static boolean isValidAnimeItem(AnimeItem item) {
        if (item == null) return false;

        // Debe tener URL válida
        if (item.getDetailUrl() == null || !isValidAnimeUrl(item.getDetailUrl())) return false;

        // Debe tener título de longitud razonable
        String titulo = item.getTitulo();
        if (titulo == null || titulo.trim().length() < 3) return false;

        // El título no debe ser un nombre de género/categoría conocido
        String tituloLower = titulo.toLowerCase().trim();
        if (EXCLUDED_SLUGS.contains(tituloLower)) return false;

        // Títulos muy cortos (menos de 3 chars) o muy largos (más de 200) son sospechosos
        if (titulo.trim().length() > 200) return false;

        // Debe tener imagen (los items de navegación raramente tienen imagen)
        if (item.getImagenUrl() == null || item.getImagenUrl().isEmpty()) return false;

        return true;
    }

    /**
     * Detecta si una URL es probable que sea contenido Latino/Doblado.
     * Busca indicadores comunes en URLs de LatinoYT que tienden a indicar contenido latino.
     */
    private static boolean isLatinoUrl(String url) {
        if (url == null) return false;
        String urlLower = url.toLowerCase();
        
        // Indicadores de contenido LATINO/DOBLADO
        // Palabras que típicamente aparecen en URLs de versiones latino
        boolean hasLatinoIndicator = 
                urlLower.contains("latino") ||
                urlLower.contains("doblado") ||
                urlLower.contains("doblaje") ||
                urlLower.contains("spanish") ||
                urlLower.contains("españa") ||
                urlLower.contains("es-es");
        
        // Indicadores de contenido CASTELLANO/NO LATINO
        // Estos típicamente aparecen en versiones no-latino o españolas
        boolean hasCastellanoIndicator = 
                urlLower.contains("castellano") ||
                urlLower.contains("cast") && urlLower.contains("-") ||
                urlLower.contains("españa-cast");
        
        // Si tiene indicador castellano claro, definitivamente no es latino
        if (hasCastellanoIndicator) return false;
        
        // Si tiene indicador latino, es latino
        if (hasLatinoIndicator) return true;
        
        // Si no tiene indicadores claros, asumir que es latino
        // (porque estamos en LatinoYT que es para contenido latino)
        return true;
    }

    private static String cleanAnimeTitle(String raw) {
        if (raw == null) return "";
        String t = raw.replace('\u00A0', ' ').trim();
        t = t.replaceAll("(?i)\\bcap[íi]tulo\\s*\\d+.*$", "").trim();
        t = t.replaceAll("(?i)\\bepisodio\\s*\\d+.*$", "").trim();
        t = t.replaceAll("\\s{2,}", " ").trim();
        if (t.endsWith("·")) t = t.substring(0, t.length() - 1).trim();
        return t;
    }

    /**
     * Busca un anime específico por título en latinoyt.com
     */
    public static AnimeItem searchAnime(String query) throws Exception {
        try {
            String[] searchUrls = {
                    BASE_URL + "?s=" + query.replace(" ", "+"),
                    BASE_URL + "search/" + query.replace(" ", "+"),
                    BASE_URL + "buscar/" + query.replace(" ", "+")
            };

            for (String searchUrl : searchUrls) {
                try {
                    Document doc = Jsoup.connect(searchUrl)
                            .userAgent(USER_AGENT)
                            .timeout(TIMEOUT_MS)
                            .followRedirects(true)
                            .get();

                    Elements articles = doc.select("article.post, article[class*=anime], div.post-item");
                    for (Element article : articles) {
                        AnimeItem item = parseArticleElement(article);
                        if (item != null && isValidAnimeItem(item)) {
                            Log.d(TAG, "Found dubbed anime: " + item.getTitulo());
                            return item;
                        }
                    }

                    // Fallback: buscar en links con imagen
                    Elements links = doc.select("a[href]:has(img)");
                    for (Element link : links) {
                        String href = normalizeAnimeUrl(link.absUrl("href"));
                        if (!isValidAnimeUrl(href)) continue;
                        AnimeItem item = parseLinkWithImage(link, href);
                        if (item != null && isValidAnimeItem(item)) {
                            return item;
                        }
                    }

                } catch (Exception e) {
                    Log.w(TAG, "Error with search URL " + searchUrl + ": " + e.getMessage());
                }
            }

            Log.d(TAG, "No dubbed anime found for: " + query);
            return null;
        } catch (Exception e) {
            Log.e(TAG, "Error searching anime: " + e.getMessage());
            throw e;
        }
    }
    
    /**
     * Busca TODOS los resultados agrupados por título (sin duplicados por temporada)
     * Si hay múltiples temporadas del mismo anime, las agrupa en seasonUrls
     */
    public static List<AnimeItem> searchAnimeAllResults(String query) throws Exception {
        List<AnimeItem> allResults = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();
        
        try {
            String[] searchUrls = {
                    BASE_URL + "?s=" + query.replace(" ", "+"),
                    BASE_URL + "search/" + query.replace(" ", "+"),
                    BASE_URL + "buscar/" + query.replace(" ", "+")
            };

            for (String searchUrl : searchUrls) {
                try {
                    Document doc = Jsoup.connect(searchUrl)
                            .userAgent(USER_AGENT)
                            .timeout(TIMEOUT_MS)
                            .followRedirects(true)
                            .get();

                    // Buscar todos los artículos
                    Elements articles = doc.select("article.post, article[class*=anime], div.post-item");
                    for (Element article : articles) {
                        AnimeItem item = parseArticleElement(article);
                        if (item != null && isValidAnimeItem(item)) {
                            String itemUrl = item.getDetailUrl();
                            if (itemUrl != null && !seenUrls.contains(itemUrl)) {
                                seenUrls.add(itemUrl);
                                allResults.add(item);
                                if (allResults.size() >= 50) break;
                            }
                        }
                    }

                    // Fallback: buscar en links con imagen
                    if (allResults.size() < 50) {
                        Elements links = doc.select("a[href]:has(img)");
                        for (Element link : links) {
                            String href = normalizeAnimeUrl(link.absUrl("href"));
                            if (!isValidAnimeUrl(href)) continue;
                            
                            if (!seenUrls.contains(href)) {
                                AnimeItem item = parseLinkWithImage(link, href);
                                if (item != null && isValidAnimeItem(item)) {
                                    seenUrls.add(href);
                                    allResults.add(item);
                                    if (allResults.size() >= 50) break;
                                }
                            }
                        }
                    }
                    
                    if (!allResults.isEmpty()) break;

                } catch (Exception e) {
                    Log.w(TAG, "Error with search URL " + searchUrl + ": " + e.getMessage());
                }
            }

            // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            // AGRUPAR POR TÍTULO (eliminar duplicados por temporada)
            // PRIORIZAR URLs LATINO sobre URLs CASTELLANO
            // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            Map<String, AnimeItem> groupedByTitle = new LinkedHashMap<>();
            for (AnimeItem item : allResults) {
                String baseTitle = getBaseAnimeTitle(item.getTitulo());
                if (groupedByTitle.containsKey(baseTitle)) {
                    // Ya existe este título
                    AnimeItem existing = groupedByTitle.get(baseTitle);
                    String existingUrl = existing.getDetailUrl();
                    String newUrl = item.getDetailUrl();
                    
                    // PRIORIDAD: Si la nueva URL parece más latino que la existente, cambiar
                    if (isLatinoUrl(newUrl) && !isLatinoUrl(existingUrl)) {
                        // La nueva URL es más latina que la existente - cambiar
                        // Agregar la URL existente como temporada adicional
                        existing.addSeasonUrl(existingUrl);
                        groupedByTitle.put(baseTitle, item);
                        Log.d(TAG, "Prioritized Latino URL over Castellano for " + baseTitle);
                    } else {
                        // La existente es igual o más latina - agregar como temporada adicional
                        existing.addSeasonUrl(newUrl);
                        Log.d(TAG, "Added season URL for " + baseTitle + ": " + newUrl);
                    }
                } else {
                    // Nuevo título
                    groupedByTitle.put(baseTitle, item);
                }
            }
            
            List<AnimeItem> results = new ArrayList<>(groupedByTitle.values());
            Log.d(TAG, "Found " + results.size() + " unique titles (grouped from " + allResults.size() + " results)");
            return results;
        } catch (Exception e) {
            Log.e(TAG, "Error searching anime: " + e.getMessage());
            throw e;
        }
    }
    
    /**
     * Extrae el título base removiendo sufijos de temporada
     */
    private static String getBaseAnimeTitle(String title) {
        if (title == null) return "";
        // Remover suffixes comunes de temporada
        String base = title
            .replaceAll("(?i)\\s*(?:Temporada|Season|Temporada|Saison)\\s*\\d+.*$", "")
            .replaceAll("(?i)\\s*(?:T|S)\\d+.*$", "")
            .replaceAll("(?i)\\s*Part\\s*\\d+.*$", "")
            .trim();
        return base.isEmpty() ? title : base;
    }

    /**
     * Obtiene la lista de episodios de un anime doblado
     */
    public static List<String> fetchEpisodes(String animeUrl) throws Exception {
        List<String> episodes = new ArrayList<>();
        try {
            Document doc = Jsoup.connect(animeUrl)
                    .userAgent(USER_AGENT)
                    .timeout(TIMEOUT_MS)
                    .get();

            Elements episodeLinks = doc.select(
                    "a[href*='/episodio/'], " +
                            "a[href*='/capitulo/'], " +
                            "a[href*='/ep/'], " +
                            ".episode-link, " +
                            ".capitulo a"
            );

            for (Element link : episodeLinks) {
                String episodeUrl = link.absUrl("href");
                if (!episodeUrl.isEmpty()) {
                    episodes.add(episodeUrl);
                }
            }

            Log.d(TAG, "Found " + episodes.size() + " episodes for anime");
        } catch (Exception e) {
            Log.e(TAG, "Error fetching episodes: " + e.getMessage());
            throw e;
        }
        return episodes;
    }

    private static String normalizeAnimeUrl(String rawUrl) {
        if (rawUrl == null) return "";
        String url = rawUrl.trim();
        if (url.isEmpty()) return "";

        int hashIdx = url.indexOf('#');
        if (hashIdx >= 0) url = url.substring(0, hashIdx);
        int queryIdx = url.indexOf('?');
        if (queryIdx >= 0) url = url.substring(0, queryIdx);

        java.util.regex.Matcher latinoytMatcher = java.util.regex.Pattern
                .compile("(https?://(?:www\\.)?latinoyt\\.com/anime/)([^/]+)", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(url);
        if (latinoytMatcher.find()) {
            String slug = latinoytMatcher.group(2)
                    .replaceAll("-(capitulo|episodio|episode|ep)-\\d+$", "")
                    .trim();
            if (slug.isEmpty()) return "";
            return latinoytMatcher.group(1) + slug + "/";
        }

        if (!url.endsWith("/")) url += "/";
        return url;
    }
}