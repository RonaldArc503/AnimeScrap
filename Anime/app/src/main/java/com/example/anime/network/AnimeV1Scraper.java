package com.example.anime.network;

import android.util.Log;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AudioLanguage;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.models.Server;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scraper para animev1.com
 *
 * Estructura del sitio:
 *  - Home:       https://animev1.com/
 *  - Directorio: https://animev1.com/directorio/anime
 *  - Idioma Latino (filtro): ?idioma=2  (parámetro de query de directorio)
 *  - Detalle:    https://animev1.com/{slug}
 *  - Episodio:   https://animev1.com/ver/{slug}-{num}
 *  - Búsqueda:   https://animev1.com/buscar?q={query}  (fallback: /?s={query})
 *
 * IMPORTANTE: Este scraper es completamente independiente.
 * No modifica ni depende de JKAnimeScraper ni LatinoYTScraper.
 */
public class AnimeV1Scraper {

    private static final String TAG          = "AnimeV1Scraper";
    private static final String BASE_URL     = "https://animev1.com/";
    private static final String DIRECTORIO   = "https://animev1.com/directorio/anime";
    private static final String FUENTE       = "animev1";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";
    private static final int TIMEOUT_MS = 20_000;

    // ────────────────────────────────────────────────────
    // 1.  ÚLTIMOS EPISODIOS (home)
    // ────────────────────────────────────────────────────

    /**
     * Obtiene los últimos episodios publicados desde el home de animev1.com.
     * Cada AnimeItem apunta a la URL del episodio (/ver/...) con su portada y título.
     *
     * @param maxItems Máximo de items a retornar (recomendado: 40–80).
     */
    public static List<AnimeItem> fetchLatestEpisodes(int maxItems) throws IOException {
        List<AnimeItem> items   = new ArrayList<>();
        Set<String>    seen    = new HashSet<>();

        Document doc = connect(BASE_URL).get();

        // El home tiene una sección "Recientemente Actualizado" con tarjetas de episodio.
        // Cada tarjeta es un <a href="/ver/slug-num"> que contiene <img> y texto con título + ep.
        //
        // Selectores observados en el HTML real:
        //   - <a href="/ver/...">  con img y texto interno
        //   - Puede estar dentro de div sin clase fija, así que usamos selector amplio
        Elements cards = doc.select("a[href*='/ver/']:has(img)");

        for (Element card : cards) {
            if (items.size() >= maxItems) break;

            String url = card.absUrl("href");
            if (url.isEmpty() || seen.contains(url)) continue;
            seen.add(url);

            String image = extractImg(card);
            if (image == null || image.isEmpty()) continue;

            // Título: del atributo title, del alt de img, o del texto del link
            String titulo = card.attr("title").trim();
            if (titulo.isEmpty()) {
                Element img = card.selectFirst("img");
                if (img != null) titulo = img.attr("alt").trim();
            }
            if (titulo.isEmpty()) titulo = card.text().trim();
            if (titulo.isEmpty()) continue;

            // Número de episodio si viene en la tarjeta
            String episodio = extractEpNumberFromUrl(url);

            AnimeItem item = new AnimeItem(titulo, episodio, image, url, 0);
            item.setAnime(true);
            item.setFuente(FUENTE);
            items.add(item);
        }

        Log.d(TAG, "fetchLatestEpisodes: " + items.size() + " items");
        return items;
    }

    // ================== CARRUSEL DE ANIMES DESTACADOS (home de animev1.com) ==================
    // Agregar este método en AnimeV1Scraper.java, junto a los demás métodos públicos.
    //
    // La web animev1.com muestra en su home un carrusel de animes destacados con:
    //   - Banner horizontal (de cdn.pandrama.online)
    //   - Título, año, estado (En emisión), géneros y sinopsis
    //   - Botón "Ver Anime" que apunta a https://animev1.com/{slug}
    //
    // El HTML relevante es:
    //   <article class="relative grid w-full shrink-0 ...">
    //     <div class="z-20 ...">
    //       <h1>Título</h1>
    //       <p>Sinopsis...</p>
    //       <a href="../{slug}">Ver Anime</a>
    //     </div>
    //     <img src="https://cdn.pandrama.online/banner/..." alt="Título">
    //   </article>

    /**
     * Scrappea el carrusel de animes destacados del home de animev1.com.
     *
     * Cada AnimeItem devuelto tiene:
     *   - titulo:     nombre del anime
     *   - imagenUrl:  banner horizontal (cdn.pandrama.online) — ideal para el carrusel
     *   - detailUrl:  URL del anime en animev1.com (/{slug}) — abre AnimeDetailActivity
     *   - sinopsis:   descripción corta del anime
     *   - anime=true: garantiza que el click va a detalle, no a reproductor
     *
     * @return Lista de hasta 10 AnimeItem listos para el carrusel de HomeFragment.
     */
    public static List<AnimeItem> fetchCarouselAnimes() throws IOException {
        List<AnimeItem> items = new ArrayList<>();
        Set<String>    seen  = new HashSet<>();

        Document doc = connect(BASE_URL).get();

        // El carrusel está compuesto por <article> dentro de un div con clase "flex transform-gpu"
        // Cada article tiene el banner en un <img> y el link "Ver Anime" en un <a href="../slug">
        // Seleccionar solo los articles dentro del carrusel (más preciso)
        Elements articles = doc.select("div.dark.overflow-hidden article.relative");

        // Fallback 1: por el contenedor flex del carrusel
        if (articles.isEmpty()) {
            articles = doc.select("div.flex.transform-gpu.gap-7 article");
        }
        // Fallback 2: solo articles con imagen de pandrama (exclusivo del carrusel)
        if (articles.isEmpty()) {
            articles = doc.select("article:has(img[src*='pandrama.online'])");
        }

        Log.d(TAG, "fetchCarouselAnimes: found " + articles.size() + " articles");

        for (Element article : articles) {
            if (items.size() >= 10) break;

            // ── URL del anime (buscar link "Ver Anime") ──
            String detailUrl = "";
            Element verLink = article.selectFirst("a[href]:contains(Ver Anime), a[href*='ver-anime'], a.btn-lead");
            if (verLink != null) {
                detailUrl = verLink.absUrl("href");
            }
            // Fallback: primer link del article que apunte a un slug (no a #)
            if (detailUrl.isEmpty()) {
                for (Element link : article.select("a[href]")) {
                    String href = link.absUrl("href");
                    if (!href.isEmpty() && !href.contains("#") && !href.contains("/ver/")
                            && href.contains("animev1.com")) {
                        detailUrl = href;
                        break;
                    }
                }
            }
            if (detailUrl.isEmpty() || seen.contains(detailUrl)) continue;
            seen.add(detailUrl);

            // ── Título ──
            String titulo = "";
            Element h1 = article.selectFirst("h1");
            if (h1 != null) titulo = h1.text().trim();
            if (titulo.isEmpty()) {
                Element h2 = article.selectFirst("h2");
                if (h2 != null) titulo = h2.text().trim();
            }
            if (titulo.isEmpty()) {
                // Intentar desde el alt de la imagen o del link
                Element img = article.selectFirst("img");
                if (img != null) titulo = img.attr("alt").trim();
            }
            if (titulo.isEmpty()) continue;

            // ── Imagen banner (preferir la de cdn.pandrama.online) ──
            String imageUrl = "";
            // Primero buscar imagen con banner en la URL
            for (Element img : article.select("img[src]")) {
                String src = img.absUrl("src");
                if (src.isEmpty()) src = img.attr("src");
                if (src.contains("pandrama") || src.contains("banner") || src.contains("cdn")) {
                    imageUrl = src;
                    break;
                }
            }
            // Fallback: cualquier imagen del article
            if (imageUrl.isEmpty()) {
                Element img = article.selectFirst("img[src]");
                if (img != null) {
                    imageUrl = img.absUrl("src");
                    if (imageUrl.isEmpty()) imageUrl = img.attr("src");
                }
            }
            if (imageUrl.isEmpty()) continue;

            // ── Sinopsis ──
            String sinopsis = "";
            Element pDesc = article.selectFirst("div.entry p, p");
            if (pDesc != null) {
                sinopsis = pDesc.text().trim();
                // Quitar el "..." final si viene truncado del servidor
                if (sinopsis.endsWith("...")) sinopsis = sinopsis.substring(0, sinopsis.length() - 3).trim();
            }

            // ── Construir AnimeItem ──
            // Convertir la URL de animev1.com a la ruta de detalle en animeav1.com
            // Extraer slug: https://animev1.com/{slug} -> {slug}
            String slug = detailUrl.replace("https://animev1.com/", "").replaceAll("/$", "");
            String av1Url = "https://animeav1.com/media/" + slug;

            AnimeItem item = new AnimeItem(titulo, "", imageUrl, av1Url, 0);
            item.setAnime(true);
            item.setFuente("animeav1");  // detalle con AnimeAV1Scraper
            if (!sinopsis.isEmpty()) item.setSinopsis(sinopsis);

            items.add(item);
            Log.d(TAG, "Carousel item: " + titulo + " → " + detailUrl + " | img: " + imageUrl);
        }

        Log.d(TAG, "fetchCarouselAnimes total: " + items.size());
        return items;
    }

    // ────────────────────────────────────────────────────
    // 2.  ANIMES EN EMISIÓN (directorio filtrado)
    // ────────────────────────────────────────────────────

    /**
     * Devuelve los animes actualmente en emisión desde el directorio.
     * URL: /directorio/anime?estado=2
     */
    public static List<AnimeItem> fetchOnAir(int maxItems) throws IOException {
        return fetchFromDirectorio(DIRECTORIO + "?estado=2", maxItems);
    }

    /**
     * Devuelve animes filtrados por idioma Latino desde el directorio.
     * URL: /directorio/anime?idioma=2
     * Nota: este parámetro aparece en el menú desplegable "Idioma > Latino".
     */
    public static List<AnimeItem> fetchLatinoAnimes(int maxItems) throws IOException {
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        String[] urlsToTry = {
            DIRECTORIO + "?idioma=2",
            DIRECTORIO + "?idioma=latino",
            DIRECTORIO
        };

        Document doc = null;
        for (String url : urlsToTry) {
            try {
                try { Thread.sleep(800); } catch (InterruptedException ignored) {}
                Log.d(TAG, "fetchLatinoAnimes trying: " + url);
                doc = connect(url).get();
                Log.d(TAG, "fetchLatinoAnimes OK: " + url);
                break;
            } catch (Exception e) {
                Log.w(TAG, "fetchLatinoAnimes failed [" + url + "]: " + e.getMessage());
            }
        }

        // Si todos los endpoints del directorio fallan, usar el home como fallback
        if (doc == null) {
            Log.w(TAG, "Directorio inaccesible, usando home como fallback");
            return fetchLatestEpisodes(maxItems);
        }

        Elements cards = doc.select("a[href]:has(img)");
        Log.d(TAG, "fetchLatinoAnimes raw cards: " + cards.size());

        for (Element card : cards) {
            if (items.size() >= maxItems) break;

            String href = card.absUrl("href");
            if (href.isEmpty() || seen.contains(href)) continue;
            if (href.contains("/ver/") || href.contains("/directorio")
                    || href.contains("/user/") || href.contains("/page/")
                    || href.contains("#")) continue;
            if (!href.contains("animev1.com")) continue;
            seen.add(href);

            String image = extractImg(card);
            if (image == null || image.isEmpty()) continue;

            String titulo = card.attr("title").trim();
            if (titulo.isEmpty()) {
                Element img = card.selectFirst("img");
                if (img != null) titulo = img.attr("alt").trim();
            }
            if (titulo.isEmpty()) titulo = card.text().trim();
            if (titulo.isEmpty() || titulo.length() < 2) continue;

            titulo = titulo.replaceAll("\\s*\\([^)]*\\)", "").trim();

            AnimeItem item = new AnimeItem(titulo, "", image, href, 0);
            item.setAnime(true);
            item.setFuente(FUENTE);
            items.add(item);
        }

        Log.d(TAG, "fetchLatinoAnimes total: " + items.size());
        return items;
    }

    /**
     * Devuelve todos los animes del directorio (sin filtro de idioma).
     * Paginado: /directorio/anime?page={page}
     *
     * @param page Página (1-based).
     */
    public static List<AnimeItem> fetchDirectorio(int page, int maxItems) throws IOException {
        String url = (page <= 1)
                ? DIRECTORIO
                : DIRECTORIO + "?page=" + page;
        return fetchFromDirectorio(url, maxItems);
    }

    /**
     * Devuelve animes filtrados por ID de género desde el directorio.
     * URL: /directorio/anime?genero={generoId}
     *
     * IDs de género observados en animev1.com:
     *   1=Acción, 3=Romance, 6=Drama, 12=Sobrenatural, 13=Fantasía,
     *   20=Ciencia Ficción, 23=Aventura, etc.
     *
     * @param generoId ID numérico del género según animev1.com
     * @param maxItems Máximo de items a retornar
     */
    public static List<AnimeItem> fetchByGenreSlug(String generoSlug, int page, int maxItems) throws IOException {
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        String url = DIRECTORIO + "?genero=" + generoSlug;
        if (page > 1) url += "&p=" + page;

        String[] urlsToTry = { url, DIRECTORIO + "?genero=" + generoSlug };
        Document doc = null;
        for (String u : urlsToTry) {
            try {
                try { Thread.sleep(600); } catch (InterruptedException ignored) {}
                Log.d(TAG, "fetchByGenreSlug: " + u);
                doc = connect(u).get();
                break;
            } catch (Exception e) {
                Log.w(TAG, "fetchByGenreSlug failed [" + u + "]: " + e.getMessage());
            }
        }
        if (doc == null) return items;

        Elements cards = doc.select("a[href]:has(img)");
        Log.d(TAG, "fetchByGenreSlug cards: " + cards.size());

        for (Element card : cards) {
            if (items.size() >= maxItems) break;
            String href = card.absUrl("href");
            if (href.isEmpty() || seen.contains(href)) continue;
            if (href.contains("/ver/") || href.contains("/directorio")
                    || href.contains("/user/") || href.contains("/page/")
                    || href.contains("#")) continue;
            if (!href.contains("animev1.com")) continue;
            seen.add(href);

            String image = extractImg(card);
            if (image == null || image.isEmpty()) continue;

            String titulo = card.attr("title").trim();
            if (titulo.isEmpty()) {
                Element img = card.selectFirst("img");
                if (img != null) titulo = img.attr("alt").trim();
            }
            if (titulo.isEmpty()) titulo = card.text().trim();
            if (titulo.isEmpty() || titulo.length() < 2) continue;

            titulo = titulo.replaceAll("\\s*\\([^)]*\\)", "").trim();
            AnimeItem item = new AnimeItem(titulo, "", image, href, 0);
            item.setAnime(true);
            item.setFuente(FUENTE);
            items.add(item);
        }

        Log.d(TAG, "fetchByGenreSlug total: " + items.size() + " page=" + page);
        return items;
    }

    // Obtener total de páginas de un género
    public static int fetchGenreTotalPages(String generoSlug) {
        try {
            Document doc = connect(DIRECTORIO + "?genero=" + generoSlug).get();
            // Buscar el número de página más alto en la paginación
            Elements pageLinks = doc.select("a[href*='p=']");
            int max = 1;
            for (Element link : pageLinks) {
                String href = link.attr("href");
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("[?&]p=(\\d+)").matcher(href);
                if (m.find()) {
                    try {
                        int n = Integer.parseInt(m.group(1));
                        if (n > max) max = n;
                    } catch (Exception ignored) {}
                }
            }
            // También buscar en el texto de paginación
            String html = doc.html();
            java.util.regex.Matcher m2 = java.util.regex.Pattern
                    .compile("p=(\\d+)").matcher(html);
            while (m2.find()) {
                try {
                    int n = Integer.parseInt(m2.group(1));
                    if (n > max && n < 500) max = n;
                } catch (Exception ignored) {}
            }
            Log.d(TAG, "fetchGenreTotalPages " + generoSlug + ": " + max);
            return max;
        } catch (Exception e) {
            Log.w(TAG, "fetchGenreTotalPages failed: " + e.getMessage());
            return 1;
        }
    }

    // ────────────────────────────────────────────────────
    // 3.  BÚSQUEDA
    // ────────────────────────────────────────────────────

    /**
     * Busca animes por título en animev1.com.
     * Prueba múltiples endpoints de búsqueda en orden de prioridad.
     */
    public static List<AnimeItem> searchAnime(String query) throws IOException {
        List<AnimeItem> results = new ArrayList<>();
        Set<String>    seen   = new HashSet<>();

        String encoded;
        try { encoded = URLEncoder.encode(query.trim(), "UTF-8"); }
        catch (Exception e) { encoded = query.trim().replace(" ", "+"); }

        // animev1 usa /buscar?q= como endpoint de búsqueda
        String[] endpoints = {
                BASE_URL + "buscar?q=" + encoded,
                BASE_URL + "?s=" + encoded,
                BASE_URL + "buscar/" + encoded + "/"
        };

        for (String searchUrl : endpoints) {
            try {
                try { Thread.sleep(800); } catch (InterruptedException ignored) {}
                Document doc = connect(searchUrl).get();
                parseDirectorioCards(doc, results, seen, 30);
                if (!results.isEmpty()) {
                    Log.d(TAG, "searchAnime found " + results.size() + " via " + searchUrl);
                    break;
                }
            } catch (Exception e) {
                Log.w(TAG, "Search endpoint failed: " + searchUrl + " — " + e.getMessage());
            }
        }

        return results;
    }

    // ────────────────────────────────────────────────────
    // 4.  DETALLE DEL ANIME
    // ────────────────────────────────────────────────────

    /**
     * Obtiene el detalle de un anime: portada, sinopsis, géneros, y lista de episodios.
     * URL del anime: https://animev1.com/{slug}
     */
    public static AnimeDetail getAnimeDetail(String animeUrl) throws IOException {
        Document doc = connect(animeUrl).get();
        AnimeDetail detail = new AnimeDetail();

        // ── Poster ──
        // La portada suele estar en un <img> destacado al inicio de la página,
        // a menudo dentro de un div de presentación.
        Element posterImg = doc.selectFirst(
                ".anime-poster img, .cover img, .d-thumb img, " +
                        ".anime-info img, .info-img img, .poster img, " +
                        "img[src*='portadas'], img[src*='cdn.animemovil']");
        if (posterImg != null) {
            String src = posterImg.absUrl("src");
            if (src.isEmpty()) src = posterImg.attr("src");
            detail.setPoster(src);
        }

        // ── Título ──
        Element titleEl = doc.selectFirst("h1, h2, .anime-title, .title");
        if (titleEl != null) detail.setTitle(titleEl.text().trim());

        // ── Descripción / Sinopsis ──
        Element descEl = doc.selectFirst(
                ".anime-description p, .sinopsis p, .description p, " +
                        ".synopsis, .resumen, p.description");
        if (descEl != null) detail.setDescription(descEl.text().trim());

        // ── Estado (En emisión / Finalizado) ──
        try {
            Element statusEl = doc.selectFirst(".badge, .status, .anime-status, span:matchesOwn((?i)En emisi[oó]n|Finalizado)");
            if (statusEl != null) {
                String raw = statusEl.text().toLowerCase();
                if (raw.contains("emision") || raw.contains("emisión")) {
                    detail.setStatusText("En emisión");
                } else if (raw.contains("finalizado") || raw.contains("concluido") || raw.contains("terminado")) {
                    detail.setStatusText("Finalizado");
                }
            }
        } catch (Exception ignored) {}

        // ── Episodios ──
        // animev1 lista los episodios como links /ver/{slug}-{num}
        List<Episode> episodes = new ArrayList<>();
        Set<String>   seenEp  = new HashSet<>();

        Elements epLinks = doc.select("a[href*='/ver/']");
        for (Element link : epLinks) {
            String href = link.absUrl("href");
            if (href.isEmpty() || seenEp.contains(href)) continue;
            seenEp.add(href);

            Episode ep = new Episode();
            ep.setDetailUrl(href);
            String epNum = extractEpNumberFromUrl(href);
            ep.setEpisodeNumber(epNum.isEmpty() ? link.text().trim() : epNum);
            ep.setTitle(link.text().trim());
            ep.setEpisodeNumberInt(parseEpNumber(ep.getEpisodeNumber()));
            ep.setThumbnail(resolveEpisodeThumbnail(link, detail.getPoster()));
            episodes.add(ep);
        }

        // Ordenar por número de episodio
        episodes.sort((a, b) -> {
            int na = parseEpNumber(a.getEpisodeNumber());
            int nb = parseEpNumber(b.getEpisodeNumber());
            return Integer.compare(na, nb);
        });

        Season season = new Season("Episodios");
        season.setEpisodes(episodes);
        List<Season> seasons = new ArrayList<>();
        seasons.add(season);
        detail.setSeasons(seasons);

        Log.d(TAG, "getAnimeDetail: " + episodes.size() + " eps for " + animeUrl);
        return detail;
    }

    // ────────────────────────────────────────────────────
    // 5.  DATOS DEL EPISODIO (servidores de reproducción)
    // ────────────────────────────────────────────────────

    /**
     * Obtiene los servidores de reproducción de un episodio.
     *
     * En animev1.com la estructura del episodio es:
     *   <a href="#vid1" title="PremiunVIP">PremiunVIP</a>
     *   <a href="#vid2" title="StreamTape">StreamTape</a>
     *   ...
     * y los iframes están en elementos con id="vid1", id="vid2", etc.
     *
     * Cuando los iframes se cargan de forma dinámica (JS), se intenta
     * extraer las URLs directamente del HTML/scripts mediante regex.
     *
     * @param episodeUrl URL completa del episodio (/ver/...)
     */
    public static JKAnimeScraper.EpisodeData getEpisodeData(String episodeUrl) throws IOException {
        try { Thread.sleep(800); } catch (InterruptedException ignored) {}
        Document doc = connect(episodeUrl).header("Referer", BASE_URL).get();

        JKAnimeScraper.EpisodeData data = new JKAnimeScraper.EpisodeData();

        Element titleEl = doc.selectFirst("h1, h2");
        if (titleEl != null) data.titulo = titleEl.text().trim();
        data.availableLanguages.add(new AudioLanguage(
                "ja", "\u65E5\u672C\u8A9E", "Japon\u00E9s (Subtitulado)",
                com.example.anime.R.drawable.ic_flag_jp,
                AudioLanguage.Type.SUBBED
        ));

        List<Server> servers = new ArrayList<>();
        String html = doc.html();

        // ── ESTRATEGIA 1: iframes con id="vidN" (carga estática) ──
        for (int i = 1; i <= 10; i++) {
            Element vidDiv = doc.getElementById("vid" + i);
            if (vidDiv == null) break;
            Element iframe = vidDiv.selectFirst("iframe[src]");
            if (iframe != null) {
                String src = iframe.absUrl("src");
                if (src.isEmpty()) src = iframe.attr("src");
                src = cleanUrl(src);
                if (!src.isEmpty() && isEmbedUrl(src) && !isDuplicate(servers, src)) {
                    servers.add(new Server(getServerButtonName(doc, i), src));
                    Log.d(TAG, "vid" + i + " iframe → " + src);
                }
            }
        }

        // ── ESTRATEGIA 2: iframes directos en el DOM ──
        if (servers.isEmpty()) {
            Elements iframes = doc.select("iframe[src]");
            for (Element iframe : iframes) {
                String src = iframe.absUrl("src");
                if (src.isEmpty()) src = iframe.attr("src");
                src = cleanUrl(src);
                if (!src.isEmpty() && isEmbedUrl(src) && !isDuplicate(servers, src)) {
                    servers.add(new Server(identifyServer(src), src));
                    Log.d(TAG, "IFRAME: " + src);
                }
            }
        }

        // ── ESTRATEGIA 3: regex sobre el HTML buscando URLs de embed ──
        // IMPORTANTE: preferimos /e/ (embed) sobre /v/ (descarga) para cada servidor.
        // El regex captura ambas pero deduplicamos por slug del servidor.
        {
            Pattern pKnown = Pattern.compile(
                    "https?://(?:" +
                            "streamtape\\.com|strtape\\.cloud|stape\\.fun|" +
                            "www\\.mp4upload\\.com|mp4upload\\.com|" +
                            "voe\\.sx|voe\\.to|voe\\.la|voe\\.pm|voex\\.net|" +
                            // VOE puede redirigir a dominios alias — los incluimos
                            "[a-z0-9-]+\\.voe\\.sx|[a-z0-9-]+\\.voe\\.to|" +
                            "uqload\\.com|uqload\\.co|" +
                            "sfastwish\\.com|streamwish\\.com|wishembed\\.com|" +
                            "filemoon\\.sx|filemoon\\.to|moonplayer\\.com|" +
                            "mixdrop\\.co|mixdrop\\.to|" +
                            "doodstream\\.com|dood\\.[a-z]+|" +
                            "ok\\.ru|mega\\.nz|" +
                            "premiunvip\\.com|animepelix\\.net" +
                            ")/(?:e|embed|v|player|d)/[^\"'\\s\\\\<>]+",
                    Pattern.CASE_INSENSITIVE);
            Matcher m = pKnown.matcher(html);
            while (m.find()) {
                String url = cleanUrl(m.group(0));
                if (url.isEmpty()) continue;
                // Preferir embed /e/ sobre descarga /v/ — si ya existe el mismo slug, ignorar
                if (!isDuplicateBySlug(servers, url)) {
                    servers.add(new Server(identifyServer(url), url));
                    Log.d(TAG, "REGEX embed: " + url);
                }
            }
        }

        // ── ESTRATEGIA 4: links de descarga via re.animepelix.net ──
        // animev1 incluye links de descarga en el HTML. Los extraemos como fallback.
        {
            Elements downloadLinks = doc.select("a[href*='re.animepelix.net/smart.php']");
            for (Element link : downloadLinks) {
                String href = link.absUrl("href");
                Pattern pUrl = Pattern.compile("[?&]url=([^&]+)");
                Matcher mUrl = pUrl.matcher(href);
                if (mUrl.find()) {
                    try {
                        String realUrl = cleanUrl(java.net.URLDecoder.decode(mUrl.group(1), "UTF-8").trim());
                        // Solo agregar si NO duplica un servidor ya encontrado
                        if (!realUrl.isEmpty() && !isDuplicateBySlug(servers, realUrl)) {
                            servers.add(new Server(identifyServer(realUrl) + " (DL)", realUrl));
                            Log.d(TAG, "DOWNLOAD link: " + realUrl);
                        }
                    } catch (Exception ignored) {}
                }
            }
        }

        // ── POST-PROCESO: convertir URLs /v/ de StreamTape a /e/ ──
        // StreamTape /v/ es la página de descarga; /e/ es el embed reproducible.
        for (int i = 0; i < servers.size(); i++) {
            Server s = servers.get(i);
            String url = s.getEmbedUrl();
            if (url != null && url.toLowerCase().contains("streamtape") && url.contains("/v/")) {
                String embedUrl2 = url.replace("/v/", "/e/");
                servers.set(i, new Server(s.getNombre(), embedUrl2));
                Log.d(TAG, "StreamTape /v/ → /e/: " + embedUrl2);
            }
        }

        data.servers = servers;
        Log.d(TAG, "getEpisodeData: " + servers.size() + " servers for " + episodeUrl);
        return data;
    }

    /**
     * Devuelve true si la URL parece ser una URL de embed/reproductor
     * (no una URL de descarga directa de archivo o de página de admin).
     */
    private static boolean isEmbedUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase();
        // Excluir archivos directos y páginas de sistema
        if (lower.endsWith(".css") || lower.endsWith(".js") || lower.endsWith(".png")
                || lower.endsWith(".jpg") || lower.endsWith(".gif") || lower.endsWith(".svg")
                || lower.contains("/admin") || lower.contains("/login")) return false;
        // Debe ser de un dominio conocido de video
        return lower.contains("streamtape") || lower.contains("mp4upload")
                || lower.contains("voe.") || lower.contains("voex")
                || lower.contains("streamwish") || lower.contains("sfastwish")
                || lower.contains("filemoon") || lower.contains("moonplayer")
                || lower.contains("mixdrop") || lower.contains("dood")
                || lower.contains("uqload") || lower.contains("ok.ru")
                || lower.contains("mega.nz") || lower.contains("premiunvip")
                || lower.contains("animepelix") || lower.contains("animev1")
                || lower.contains("/embed") || lower.contains("/e/")
                || lower.contains(".m3u8") || lower.contains(".mp4");
    }

    /**
     * Deduplicación por "slug" del servidor — evita tener /e/XYZ y /v/XYZ
     * del mismo servidor como dos entradas distintas.
     * Extrae el ID del video (último segmento de la ruta sin query) y compara.
     */
    private static boolean isDuplicateBySlug(List<Server> servers, String newUrl) {
        if (newUrl == null) return false;
        // Comparar también por dominio+id para evitar /e/ y /v/ del mismo video
        String newSlug = extractVideoSlug(newUrl);
        String newDomain = extractDomain(newUrl);
        for (Server s : servers) {
            String existing = s.getEmbedUrl();
            if (existing == null) continue;
            if (existing.equalsIgnoreCase(newUrl)) return true;
            // Mismo dominio, mismo slug de video → duplicado
            if (newDomain.equals(extractDomain(existing))
                    && !newSlug.isEmpty()
                    && newSlug.equals(extractVideoSlug(existing))) {
                return true;
            }
        }
        return false;
    }

    private static String extractVideoSlug(String url) {
        if (url == null) return "";
        try {
            String path = url.split("\\?")[0];
            if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
            int last = path.lastIndexOf('/');
            return last >= 0 ? path.substring(last + 1).toLowerCase() : "";
        } catch (Exception e) { return ""; }
    }

    private static String extractDomain(String url) {
        if (url == null) return "";
        try {
            java.net.URL u = new java.net.URL(url);
            return u.getHost().toLowerCase();
        } catch (Exception e) { return ""; }
    }

    // ────────────────────────────────────────────────────
    // HELPERS INTERNOS
    // ────────────────────────────────────────────────────

    /** Carga una página del directorio y parsea las tarjetas de anime. */
    private static List<AnimeItem> fetchFromDirectorio(String url, int maxItems) throws IOException {
        List<AnimeItem> items = new ArrayList<>();
        Set<String>    seen  = new HashSet<>();
        try { Thread.sleep(800); } catch (InterruptedException ignored) {}
        Document doc = connect(url).get();
        parseDirectorioCards(doc, items, seen, maxItems);
        Log.d(TAG, "fetchFromDirectorio [" + url + "]: " + items.size() + " items");
        return items;
    }

    /**
     * Parsea las tarjetas de anime del directorio o resultados de búsqueda.
     *
     * En animev1 el directorio tiene una lista de <li> o <a> con:
     *   - Imagen de portada (img[src*='portadas'] o img[src*='cdn.animemovil'])
     *   - Título del anime
     *   - Badge de tipo (TV Anime, Película, ONA…)
     *   - Badge de estado (En emision, Finalizado…)
     *   - Link apuntando a /{slug}
     */
    private static void parseDirectorioCards(Document doc,
                                             List<AnimeItem> out,
                                             Set<String> seen,
                                             int max) {
        // Selector basado en la estructura observada: lista de links con portada
        Elements cards = doc.select(
                "li:has(a[href]):has(img), " +
                        "a[href]:has(img[src*='cdn.animemovil']), " +
                        "a[href]:has(img[src*='portadas']), " +
                        "div.anime-card a[href]:has(img), " +
                        ".listupd a[href]:has(img), " +
                        "article:has(a[href]):has(img)");

        for (Element card : cards) {
            if (out.size() >= max) break;

            Element linkEl = card.tagName().equals("a") ? card : card.selectFirst("a[href]");
            if (linkEl == null) continue;

            String url = linkEl.absUrl("href");
            // Excluir episodios (/ver/) y páginas de sistema
            if (url.isEmpty() || url.contains("/ver/") || url.contains("/directorio")
                    || url.contains("/user/") || seen.contains(url)) continue;
            // Debe ser del dominio animev1
            if (!url.contains("animev1.com")) continue;
            seen.add(url);

            String image = extractImg(card);
            if (image == null || image.isEmpty()) continue;

            String titulo = card.attr("title").trim();
            if (titulo.isEmpty()) {
                Element img = card.selectFirst("img");
                if (img != null) titulo = img.attr("alt").trim();
            }
            if (titulo.isEmpty()) titulo = linkEl.text().trim();
            if (titulo.isEmpty() || titulo.length() < 2) continue;

            AnimeItem item = new AnimeItem(titulo, "", image, url, 0);
            item.setAnime(true);
            item.setFuente(FUENTE);
            out.add(item);
        }
    }

    /** Obtiene el nombre del botón de servidor correspondiente al índice vid{n}. */
    private static String getServerButtonName(Document doc, int index) {
        // Los botones tienen href="#vidN" y su texto es el nombre del servidor
        Element btn = doc.selectFirst("a[href='#vid" + index + "']");
        if (btn != null) {
            String name = btn.attr("title").trim();
            if (name.isEmpty()) name = btn.text().trim();
            if (!name.isEmpty()) return name;
        }
        return "Servidor " + index;
    }

    /** Extrae la primera imagen válida de un elemento contenedor. */
    private static String extractImg(Element container) {
        Element img = container.selectFirst("img");
        if (img == null) return null;

        String src = img.absUrl("src");
        if (src.isEmpty()) src = img.absUrl("data-src");
        if (src.isEmpty()) src = img.absUrl("data-lazy-src");
        if (src.isEmpty()) src = img.attr("src");

        if (src.contains("placeholder") || src.contains("blank.gif") ||
                src.contains("spinner") || src.endsWith("logo.svg")) return null;

        return src.isEmpty() ? null : src;
    }

    private static String resolveEpisodeThumbnail(Element link, String fallbackPoster) {
        if (link != null) {
            String directImage = extractImg(link);
            if (directImage != null && !directImage.isEmpty()) return directImage;

            Element parent = link.parent();
            int depth = 0;
            while (parent != null && depth < 4) {
                String parentImage = extractImg(parent);
                if (parentImage != null && !parentImage.isEmpty()) return parentImage;
                parent = parent.parent();
                depth++;
            }
        }

        if (fallbackPoster != null && !fallbackPoster.trim().isEmpty()) {
            return fallbackPoster.trim();
        }
        return null;
    }

    /** Extrae el número de episodio desde una URL tipo /ver/{slug}-{num}. */
    private static String extractEpNumberFromUrl(String url) {
        if (url == null) return "";
        Matcher m = Pattern.compile("-(\\d+)/?$").matcher(url);
        if (m.find()) return "Episodio " + m.group(1);
        return "";
    }

    /** Convierte el texto de episodio ("Episodio 5") a int para ordenar. */
    private static int parseEpNumber(String text) {
        if (text == null) return 0;
        Matcher m = Pattern.compile("(\\d+)").matcher(text);
        if (m.find()) { try { return Integer.parseInt(m.group(1)); } catch (Exception ignored) {} }
        return 0;
    }

    /** Identifica el nombre legible de un servidor por su URL. */
    private static String identifyServer(String url) {
        if (url == null) return "Servidor";
        String l = url.toLowerCase();
        if (l.contains("streamtape") || l.contains("strtape")) return "StreamTape";
        if (l.contains("mp4upload"))                            return "Mp4Upload";
        if (l.contains("voe.sx") || l.contains("voe.to") ||
                l.contains("voe.la") || l.contains("voex"))        return "VOE";
        if (l.contains("uqload"))                               return "Uqload";
        if (l.contains("streamwish") || l.contains("sfastwish")
                || l.contains("wishembed"))                         return "StreamWish";
        if (l.contains("filemoon") || l.contains("moonplayer")) return "FileMoon";
        if (l.contains("mixdrop"))                              return "MixDrop";
        if (l.contains("doodstream") || l.contains("dood."))   return "DoodStream";
        if (l.contains("ok.ru"))                                return "OK.ru";
        if (l.contains("mega.nz"))                              return "Mega";
        if (l.contains("premiunvip"))                           return "PremiunVIP";
        if (l.contains("animepelix"))                           return "AnimePelix";
        if (l.contains(".m3u8"))                                return "HLS Direct";
        if (l.contains(".mp4"))                                 return "MP4 Direct";
        return "Servidor";
    }

    /** Comprueba si una URL ya está en la lista (evita duplicados). */
    private static boolean isDuplicate(List<Server> list, String url) {
        String base = url.split("\\?")[0].toLowerCase();
        for (Server s : list) {
            if (s.getEmbedUrl() == null) continue;
            if (s.getEmbedUrl().equalsIgnoreCase(url)) return true;
            if (s.getEmbedUrl().split("\\?")[0].equalsIgnoreCase(base)) return true;
        }
        return false;
    }

    /** Limpia caracteres de escape y entidades HTML de una URL. */
    private static String cleanUrl(String url) {
        if (url == null) return "";
        return url.replace("\\", "")
                .replace("&amp;", "&")
                .replace("&#x2F;", "/")
                .replace("&#47;", "/")
                .replace("&#x3D;", "=")
                .trim();
    }

    /** Configura la conexión Jsoup con headers comunes. */
    private static org.jsoup.Connection connect(String url) {
        return HumanRequestExecutor.buildConnection(url, USER_AGENT, TIMEOUT_MS, BASE_URL)
            // Simular comportamiento humano
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
            .header("Cache-Control", "no-cache")
            .header("Sec-Fetch-Dest", "document")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Site", "none");
    }
}
