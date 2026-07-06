package com.example.anime.network;

import android.util.Log;

import com.example.anime.models.AnimeSchedule;
import org.jsoup.Connection;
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

/**
 * Scraper robusto para el horario semanal de JKAnime.
 * Cumple requisitos: detección dinámica de días, validaciones, logs y fallbacks.
 */
public class ScheduleScraper {
    private static final String TAG = "ScheduleScraper";
    private static final String URL = "https://jkanime.net/horario";
    private static final String USER_AGENT = "Mozilla/5.0 (Android) Chrome/120.0.6099.230 Mobile Safari/537.36";
    private static final String REFERRER = "https://jkanime.net/";
    private static final int TIMEOUT_MS = 20000;

    public static Map<String, List<AnimeSchedule>> fetchSchedule() throws Exception {
        Log.d(TAG, "Starting fetchSchedule -> " + URL);

        // Conexión con manejo de códigos HTTP
        Connection.Response resp = HumanRequestExecutor.executeJsoup(URL, () ->
            HumanRequestExecutor.buildConnection(URL, USER_AGENT, TIMEOUT_MS, REFERRER)
                .ignoreHttpErrors(true));

        Document doc;
        try {
            int status = resp.statusCode();
            if (status == 403) {
                Log.w(TAG, "Received 403 from server (Cloudflare?)");
                throw new Exception("HTTP 403: acceso bloqueado por el servidor");
            }

            doc = resp.parse();
        } finally {
            ((java.io.Closeable) resp).close();
        }

        // Buscar contenedor principal del horario con varios fallbacks
        Element main = null;
        String[] mainSelectors = new String[]{
                "section#horario", "#horario", "div.horario-wrapper", "section.horario",
                "div.schedule", "div.horario", "div.schedule-wrapper", "div#schedule"
        };
        for (String sel : mainSelectors) {
            Element found = doc.selectFirst(sel);
            if (found != null) {
                main = found;
                Log.d(TAG, "Found main container by selector: " + sel);
                break;
            }
        }
        if (main == null) {
            main = doc.body();
            Log.w(TAG, "Main container not found with selectors - falling back to <body>");
        }

        Map<String, List<AnimeSchedule>> grouped = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>(); // evitar duplicados por URL+titulo

        // Intentar selectores explícitos de día primero
        Elements dayBlocks = main.select("div.horario-dia, div.horario__day, div.day, div.schedule-day, .weekday, .dia");

        // Si no encontramos, intentar detectar por estructura: header (h2/h3/h4) + bloque siguiente
        if (dayBlocks.isEmpty()) {
            Log.d(TAG, "No dayBlocks from class-based selectors, trying header-based detection");
            for (Element header : main.select("h2, h3, h4")) {
                String headerText = header.text().trim();
                if (isIgnoredHeader(headerText)) continue;
                Element container = header.nextElementSibling();
                if (container == null) continue;
                // Heurística: el contenedor debe tener al menos un enlace o imagen
                if (container.select("a[href], img").size() > 0) {
                    dayBlocks.add(container);
                    // Añadimos un atributo temporal para recuperar el header luego
                    container.attr("data-detected-header", headerText);
                }
            }
        }

        // Si aún vacío, intentar alternativa buscando nodos con encabezados dentro
        if (dayBlocks.isEmpty()) {
            Log.d(TAG, "Still no dayBlocks - scanning for nodes that contain day headers inside");
            for (Element candidate : main.select("div, section")) {
                Element innerHeader = candidate.selectFirst("h2, h3, h4, .day-title, .horario-titulo");
                    if (innerHeader != null && candidate.select("a[href], img").size() > 0) {
                    if (!isIgnoredHeader(innerHeader.text())) {
                        dayBlocks.add(candidate);
                    }
                }
            }
        }

        // Parsear cada bloque como día
        for (Element block : dayBlocks) {
            String dayName = null;

            // 1) Preferir header dentro del bloque
            Element header = block.selectFirst("h2, h3, h4, .day-title, .horario-titulo");
            if (header != null) dayName = header.text().trim();

            // 2) Si fue marcado por la detección header->sibling, usarlo
            if ((dayName == null || dayName.isEmpty()) && block.hasAttr("data-detected-header")) {
                dayName = block.attr("data-detected-header");
            }

            // 3) Si no hay header, intentar inferir por atributo o dataset
            if (dayName == null || dayName.isEmpty()) {
                if (block.hasAttr("data-day")) dayName = block.attr("data-day").trim();
            }

            if (dayName == null || dayName.isEmpty()) {
                // fallback: usar posición (Dia 1, Dia 2, ...)
                dayName = "Día " + (grouped.size() + 1);
            }

            if (isIgnoredHeader(dayName)) {
                Log.d(TAG, "Skipping ignored block header: " + dayName);
                continue;
            }

            List<AnimeSchedule> list = new ArrayList<>();

            // Buscar los elementos de anime dentro del bloque con múltiples selectores
            Elements items = block.select(
                    "div.horario-item, div.horario__item, div.anime, div.card, li, article, .anime-item, .schedule-item");

            // Si no hay items explícitos, buscar anchors que contienen imagen o título
            if (items.isEmpty()) {
                for (Element a : block.select("a[href]")) {
                    // heurística: el anchor debe contener img o texto significativo
                    if (a.selectFirst("img") != null || a.text().trim().length() > 2) {
                        items.add(a);
                    }
                }
            }

            for (Element item : items) {
                // Si el item es un anchor que pertenece a otra sección, saltar
                Element linkEl = item.tagName().equals("a") ? item : item.selectFirst("a[href]");
                if (linkEl == null) continue;
                String detailUrl = linkEl.absUrl("href");
                if (detailUrl == null || detailUrl.isEmpty()) continue;

                // Evitar enlaces externos irrelevantes
                if (!detailUrl.contains("jkanime.net") && !detailUrl.startsWith("http")) continue;

                // Título: buscar etiquetas internas de título o usar el texto del enlace
                Element titleEl = item.selectFirst("h3, h4, h5, .title, .anime-title, .card-title, a[title]");
                String title = titleEl != null ? titleEl.text().trim() : linkEl.attr("title").trim();
                if (title == null || title.isEmpty()) {
                    title = linkEl.text().trim();
                }
                if (title == null || title.isEmpty()) continue;

                // Imagen
                Element imgEl = item.selectFirst("img");
                String imageUrl = imgEl != null ? imgEl.absUrl("src") : "";
                if ((imageUrl == null || imageUrl.isEmpty()) && imgEl != null) {
                    imageUrl = imgEl.attr("data-src").trim();
                }

                // Validación simple: asegurarse que el item esté contenido dentro del bloque
                if (!isDescendant(block, linkEl)) {
                    Log.d(TAG, "Skipping item not descendant of block: " + detailUrl);
                    continue;
                }

                String key = (detailUrl + "|" + title).toLowerCase();
                if (seen.contains(key)) continue; // evitar duplicados
                seen.add(key);

                list.add(new AnimeSchedule(dayName, title, imageUrl, detailUrl));
            }

            if (!list.isEmpty()) {
                grouped.put(dayName, list);
                Log.d(TAG, String.format("Detected day '%s' with %d animes", dayName, list.size()));
            } else {
                Log.d(TAG, "Detected day '" + dayName + "' but no animes found inside block");
            }
        }

        Log.d(TAG, "Total days detected: " + grouped.size());
        int totalAnimes = grouped.values().stream().mapToInt(List::size).sum();
        Log.d(TAG, "Total animes detected: " + totalAnimes);

        if (grouped.size() == 1) {
            Log.w(TAG, "Warning: Only one day detected - likely the parser captured 'episodios recientes' or a wrong container");
        }

        // Validación extra: comprobar si un solo día contiene prácticamente todo
        for (Map.Entry<String, List<AnimeSchedule>> e : grouped.entrySet()) {
            if (totalAnimes > 0 && e.getValue().size() == totalAnimes) {
                Log.w(TAG, "Warning: Day '" + e.getKey() + "' contains all detected animes. Verify selectors/fallbacks.");
            }
        }

        return grouped;
    }

    private static boolean isIgnoredHeader(String text) {
        if (text == null) return true;
        String t = text.toLowerCase();
        return t.contains("reciente") || t.contains("recientes") || t.contains("último") ||
                t.contains("últimos") || t.contains("episodios recientes") || t.contains("recomend") ||
                t.contains("banner") || t.contains("destacado");
    }

    private static boolean isDescendant(Element ancestor, Element child) {
        Element cur = child;
        while (cur != null) {
            if (cur.equals(ancestor)) return true;
            cur = cur.parent();
        }
        return false;
    }
}
