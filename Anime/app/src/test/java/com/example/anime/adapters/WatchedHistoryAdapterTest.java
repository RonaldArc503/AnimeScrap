package com.example.anime.adapters;

import static org.junit.Assert.assertEquals;

import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListUpdateCallback;

import com.example.anime.WatchedHistoryManager.WatchedEntry;
import com.example.anime.adapters.WatchedHistoryAdapter.Card;

import org.junit.Test;

import java.util.Arrays;

public class WatchedHistoryAdapterTest {
    @Test
    public void refreshKeepsEpisodeIdentityAndUpdatesChangedCard() {
        Card first = card("1", "E1 • Sub", 100L);
        Card second = card("2", "E2 • Sub", 200L);
        Card recent = card("3", "E3 • Dub | Sub", 300L);
        Card updated = card("2", "E2 • Dub | Sub", 200L);

        DiffUtil.DiffResult diff = WatchedHistoryAdapter.diffCards(
                Arrays.asList(first, second), Arrays.asList(recent, first, updated));

        assertEquals(1, diff.convertOldPositionToNew(0));
        assertEquals(2, diff.convertOldPositionToNew(1));
        int[] counts = new int[2];
        diff.dispatchUpdatesTo(new ListUpdateCallback() {
            @Override public void onInserted(int position, int count) { counts[0] += count; }
            @Override public void onRemoved(int position, int count) { }
            @Override public void onMoved(int fromPosition, int toPosition) { }
            @Override public void onChanged(int position, int count, Object payload) { counts[1] += count; }
        });
        assertEquals(1, counts[0]);
        assertEquals(1, counts[1]);
    }

    private static Card card(String episode, String label, long progressMs) {
        WatchedEntry entry = new WatchedEntry("Serie", episode, "", "https://example.com/" + episode,
                "source", progressMs, 500L);
        return new Card(entry, episode, label, "", null, "", null, progressMs, false, false);
    }
}
