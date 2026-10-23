package com.example.anime.ui;

import com.example.anime.models.Episode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Windows the catalog without changing its order, numbering or playback URLs. */
public final class EpisodePagination {
    public static final int PAGE_SIZE = 24;
    private final List<Episode> episodes;

    public EpisodePagination(List<Episode> episodes) {
        this.episodes = episodes != null ? episodes : Collections.emptyList();
    }

    public int size() { return episodes.size(); }

    public int pageCount() {
        return size() == 0 ? 0 : 1 + (size() - 1) / PAGE_SIZE;
    }

    public int clampPage(int page) {
        return Math.max(0, Math.min(page, pageCount() - 1));
    }

    public int startIndex(int page) { return clampPage(page) * PAGE_SIZE; }

    public int endIndex(int page) { return Math.min(size(), startIndex(page) + PAGE_SIZE); }

    public List<Episode> page(int page) {
        return new ArrayList<>(episodes.subList(startIndex(page), endIndex(page)));
    }

    public String labelAt(int index) {
        Episode episode = episodes.get(index);
        String number = episode.getEpisodeNumber();
        if (number != null && !number.trim().isEmpty()) return number.trim();
        if (episode.getEpisodeNumberInt() > 0) return String.valueOf(episode.getEpisodeNumberInt());
        return String.valueOf(index + 1);
    }

    /** Returns an actual catalog index; missing episode numbers must never be invented. */
    public int findEpisodeIndex(int number) {
        if (number <= 0) return -1;
        for (int i = 0; i < size(); i++) {
            Episode episode = episodes.get(i);
            String raw = episode.getEpisodeNumber();
            if (raw != null && !raw.trim().isEmpty()) {
                try {
                    if (Integer.parseInt(raw.trim()) == number) return i;
                } catch (NumberFormatException ignored) {
                    // Specials such as 12.5 are not episode 12.
                }
            } else if (episode.getEpisodeNumberInt() == number) {
                return i;
            }
        }
        return -1;
    }
}
