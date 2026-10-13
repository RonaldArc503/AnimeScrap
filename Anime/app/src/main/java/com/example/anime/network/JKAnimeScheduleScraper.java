package com.example.anime.network;

import android.util.Log;

import com.example.anime.models.AnimeSchedule;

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
 * Scraper modular para el horario y calendario semanal de JKAnime.
 * Extraído de JKAnimeScraper para modularizar la capa de red y parseo HTML.
 */
public final class JKAnimeScheduleScraper {

    private static final String TAG = "JKAnimeScheduleScraper";
    private static final String BASE_URL = "https://jkanime.net/";
    private static final String CALENDARIO_URL = BASE_URL + "horario/";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";
    private static final int TIMEOUT_MS = 15000;

    private JKAnimeScheduleScraper() {
        // Utility class
    }

    public static Map<String, List<AnimeSchedule>> fetchFullSchedule() {
        Map<String, List<AnimeSchedule>> scheduleMap = new LinkedHashMap<>();
        String[] days = {"Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"};
        for (String day : days) scheduleMap.put(day, new ArrayList<>());

        try {
            Document doc = HumanRequestExecutor.getDocument(CALENDARIO_URL, USER_AGENT, TIMEOUT_MS, BASE_URL);
            Log.d(TAG, "Calendar HTML length: " + (doc != null && doc.html() != null ? doc.html().length() : 0));
            if (doc == null) return scheduleMap;

            boolean found = tryHorarioStrategy(doc, scheduleMap);
            if (!found) found = tryTabStrategy(doc, scheduleMap);
            if (!found) found = tryContainerStrategy(doc, scheduleMap);
            if (!found) tryHeadingPlusSiblingsStrategy(doc, scheduleMap);

            int total = countScheduleItems(scheduleMap);
            Log.d(TAG, "Calendar items found: " + total);
        } catch (Exception e) {
            Log.e(TAG, "Error fetching schedule: " + e.getMessage());
        }

        return scheduleMap;
    }

    private static boolean tryHorarioStrategy(Document doc, Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements dayBoxes = doc.select("div.box.semana");
        if (dayBoxes.isEmpty()) {
            dayBoxes = doc.select("div.horarybox div.box");
            if (dayBoxes.isEmpty()) return false;
        }

        for (Element dayBox : dayBoxes) {
            Element h2 = dayBox.selectFirst("h2");
            if (h2 == null) continue;
            String day = detectDayFromText(h2.text());
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list == null) continue;

            Elements animeItems = dayBox.select("div.box.img, div.cajas > div");
            if (animeItems.isEmpty()) animeItems = dayBox.select("div.cajas a[href]");

            Set<String> seenUrls = new HashSet<>();
            for (Element item : animeItems) {
                try {
                    String title = "";
                    Element h3 = item.selectFirst("h3");
                    if (h3 != null) title = h3.text().trim();
                    if (title.isEmpty()) title = item.attr("title").trim();
                    if (title.isEmpty()) {
                        Element img = item.selectFirst("img");
                        if (img != null) title = img.attr("title").trim();
                    }
                    if (title.isEmpty()) {
                        Element a = item.selectFirst("a[href]");
                        if (a != null) title = a.attr("title").trim();
                    }
                    if (title.isEmpty()) continue;

                    String url = "";
                    Element linkEl = item.selectFirst("a[href]");
                    if (linkEl != null) url = linkEl.absUrl("href");
                    if (url.isEmpty() || seenUrls.contains(url)) continue;
                    seenUrls.add(url);

                    String imageUrl = "";
                    Element imgEl = item.selectFirst("img");
                    if (imgEl != null) {
                        imageUrl = imgEl.absUrl("src");
                        if (imageUrl.isEmpty()) imageUrl = imgEl.absUrl("data-src");
                        if (imageUrl.isEmpty()) imageUrl = imgEl.attr("src");
                    }

                    list.add(new AnimeSchedule(day, title, imageUrl, url));
                } catch (Exception ignored) {}
            }
        }
        return countScheduleItems(scheduleMap) > 0;
    }

    private static boolean tryTabStrategy(Document doc, Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements tabs = doc.select(".tab-pane, [role=tabpanel], .schedule-tab, .day-tab");
        if (tabs.isEmpty()) return false;

        for (Element tab : tabs) {
            String day = detectDayFromText(tab.id() + " " + tab.className() + " " +
                    tab.attr("data-day") + " " + tab.attr("aria-label"));
            if (day == null) {
                Element h = tab.selectFirst("h2, h3, h4, strong");
                if (h != null) day = detectDayFromText(h.text());
            }
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list != null) parseAnimeItemsIntoList(tab, list, day);
        }
        return countScheduleItems(scheduleMap) > 0;
    }

    private static boolean tryContainerStrategy(Document doc, Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements containers = doc.select(".schedule-list, .schedule-day, .calendar-section, " +
                ".anime-schedule, .day-schedule, .day-section, .horario");
        if (containers.isEmpty()) {
            containers = doc.select("div:has(> h2), div:has(> h3), section:has(> h2), section:has(> h3)");
        }

        for (Element container : containers) {
            Element heading = container.selectFirst("h2, h3, h4, .day-title, .schedule-title");
            if (heading == null) continue;
            String day = detectDayFromText(heading.text());
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list != null) parseAnimeItemsIntoList(container, list, day);
        }
        return countScheduleItems(scheduleMap) > 0;
    }

    private static void tryHeadingPlusSiblingsStrategy(Document doc,
                                                       Map<String, List<AnimeSchedule>> scheduleMap) {
        Elements headings = doc.select("h2, h3, h4, strong, b, .day-name, .schedule-day-title");

        for (Element heading : headings) {
            String day = detectDayFromText(heading.text().trim());
            if (day == null) continue;

            List<AnimeSchedule> list = scheduleMap.get(day);
            if (list == null) continue;

            Element parent = heading.parent();
            if (parent == null) continue;
            boolean afterHeading = false;
            for (Element sibling : parent.children()) {
                if (sibling == heading) { afterHeading = true; continue; }
                if (!afterHeading) continue;
                if (sibling.tagName().matches("h[2-4]") || sibling.hasClass("day-name")) {
                    if (detectDayFromText(sibling.text()) != null) break;
                }
                parseAnimeItemsIntoList(sibling, list, day);
            }
        }
    }

    private static void parseAnimeItemsIntoList(Element container,
                                                List<AnimeSchedule> list, String day) {
        Elements items = container.select("div.anime__item, .anime-card, .schedule-item, " +
                ".anime-box, article.anime, .card:has(img)");
        if (items.isEmpty()) items = container.select("a:has(img)");

        Set<String> seenUrls = new HashSet<>();
        for (Element item : items) {
            try {
                String title = "";
                Element titleEl = item.selectFirst(
                        "h5, h5 a, h4, h4 a, .anime__item__text h5, .title, .name");
                if (titleEl != null) title = titleEl.text().trim();
                if (title.isEmpty()) {
                    Element linkEl = item.selectFirst("a[href]");
                    if (linkEl != null) title = linkEl.attr("title").trim();
                }
                if (title.isEmpty()) continue;

                String url = "";
                Element linkEl = item.selectFirst("a[href]");
                if (linkEl != null) url = linkEl.absUrl("href");
                if (url.isEmpty() || seenUrls.contains(url)) continue;
                seenUrls.add(url);

                String imageUrl = "";
                Element bgDiv = item.selectFirst("[data-setbg]");
                if (bgDiv != null) imageUrl = bgDiv.attr("data-setbg");
                if (imageUrl.isEmpty()) {
                    Element imgEl = item.selectFirst("img");
                    if (imgEl != null) {
                        imageUrl = imgEl.absUrl("src");
                        if (imageUrl.isEmpty()) imageUrl = imgEl.absUrl("data-src");
                    }
                }

                list.add(new AnimeSchedule(day, title, imageUrl, url));
            } catch (Exception ignored) {}
        }
    }

    private static String detectDayFromText(String text) {
        if (text == null || text.isEmpty()) return null;
        String lh = text.toLowerCase();
        if (lh.contains("lunes") || lh.contains("monday")) return "Lunes";
        if (lh.contains("martes") || lh.contains("tuesday")) return "Martes";
        if (lh.contains("miércoles") || lh.contains("miercoles") || lh.contains("wednesday")) return "Miércoles";
        if (lh.contains("jueves") || lh.contains("thursday")) return "Jueves";
        if (lh.contains("viernes") || lh.contains("friday")) return "Viernes";
        if (lh.contains("sábado") || lh.contains("sabado") || lh.contains("saturday")) return "Sábado";
        if (lh.contains("domingo") || lh.contains("sunday")) return "Domingo";
        return null;
    }

    private static int countScheduleItems(Map<String, List<AnimeSchedule>> map) {
        int total = 0;
        for (List<AnimeSchedule> l : map.values()) total += l.size();
        return total;
    }
}
