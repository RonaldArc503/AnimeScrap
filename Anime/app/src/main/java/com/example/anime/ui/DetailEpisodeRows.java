package com.example.anime.ui;

import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Arrays;

/** Flat positions for the selected 24-episode windows; independent of views and Android state. */
public final class DetailEpisodeRows {
    private final List<Season> seasons;
    private final List<EpisodePagination> catalogs = new ArrayList<>();
    private final List<String> keys = new ArrayList<>();
    private final List<Integer> pages = new ArrayList<>();
    private final List<Object> contentSnapshot;

    public DetailEpisodeRows(List<Season> seasons) {
        this.seasons = new ArrayList<>();
        contentSnapshot = snapshot(seasons);
        if (seasons == null) return;
        for (int i = 0; i < seasons.size(); i++) {
            Season copy = new Season(seasons.get(i).getName());
            copy.setEpisodes(seasons.get(i).getEpisodes() == null ? new ArrayList<>() : new ArrayList<>(seasons.get(i).getEpisodes()));
            this.seasons.add(copy);
            EpisodePagination catalog = new EpisodePagination(copy.getEpisodes());
            catalogs.add(catalog); pages.add(0);
            String firstUrl = "";
            for (Episode episode : catalog.page(0)) {
                if (episode.getDetailUrl() != null && !episode.getDetailUrl().isEmpty()) {
                    firstUrl = episode.getDetailUrl(); break;
                }
            }
            // A catalog URL disambiguates seasons with the same display name.
            keys.add(firstUrl.isEmpty() ? "empty:" + seasons.get(i).getName() + ":" + i : firstUrl);
        }
    }
    private static List<Object> snapshot(List<Season> seasons) {
        List<Object> result = new ArrayList<>();
        if (seasons == null) return result;
        for (Season season : seasons) {
            List<Object> episodes = new ArrayList<>();
            if (season.getEpisodes() != null) for (Episode episode : season.getEpisodes()) {
                episodes.add(Arrays.asList(episode.getDetailUrl(), episode.getEpisodeNumber(), episode.getEpisodeNumberInt(),
                        episode.getTitle(), episode.getThumbnail()));
            }
            result.add(Arrays.asList(season.getName(), episodes));
        }
        return result;
    }
    public boolean hasSameCatalog(List<Season> seasons) { return contentSnapshot.equals(snapshot(seasons)); }
    public int seasonCount() { return seasons.size(); }
    public Season season(int index) { return seasons.get(index); }
    public EpisodePagination catalog(int index) { return catalogs.get(index); }
    public String seasonKey(int index) { return keys.get(index); }
    public int page(int index) { return pages.get(index); }
    public List<Episode> episodes(int index) { return catalog(index).page(page(index)); }
    public void selectPage(int index, int requested) { pages.set(index, catalog(index).clampPage(requested)); }
    public int headerPosition(int season) {
        int position = 0;
        for (int i = 0; i < season; i++) position += 2 + catalog(i).endIndex(page(i)) - catalog(i).startIndex(page(i));
        return position;
    }
    public int rowCount() { return headerPosition(seasonCount()); }
    public int jumpTo(int season, int number) {
        int index = catalog(season).findEpisodeIndex(number);
        if (index < 0) return -1;
        selectPage(season, index / EpisodePagination.PAGE_SIZE);
        return headerPosition(season) + 1 + index % EpisodePagination.PAGE_SIZE;
    }
    public Map<String,Integer> savePages() {
        Map<String,Integer> saved = new LinkedHashMap<>();
        for (int i = 0; i < seasonCount(); i++) saved.put(seasonKey(i), page(i));
        return saved;
    }
    public void restorePages(Map<String,Integer> saved) {
        for (int i = 0; i < seasonCount(); i++) {
            Integer page = saved.get(seasonKey(i)); if (page != null) selectPage(i, page);
        }
    }
    public String keyAt(int row) {
        for (int i = 0; i < seasonCount(); i++) {
            int offset = row - headerPosition(i), count = catalog(i).endIndex(page(i)) - catalog(i).startIndex(page(i));
            if (offset == 0) return "header:" + seasonKey(i);
            if (offset > 0 && offset <= count) return "episode:" + seasonKey(i) + "\n"
                    + season(i).getEpisodes().get(catalog(i).startIndex(page(i)) + offset - 1).getDetailUrl();
            if (offset == count + 1) return "footer:" + seasonKey(i);
        }
        return "";
    }
    public int positionOf(String key) {
        if (key == null || key.isEmpty()) return -1;
        for (int i = 0; i < rowCount(); i++) if (key.equals(keyAt(i))) return i;
        return -1;
    }
}
