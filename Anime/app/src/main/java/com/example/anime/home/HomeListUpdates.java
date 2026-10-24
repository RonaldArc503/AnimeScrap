package com.example.anime.home;

import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.example.anime.models.AnimeItem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Small Home rows: bounded diff, with immutable keys and no full invalidation. Main thread only. */
public final class HomeListUpdates {
    private List<HomeItemSnapshot> presented = Collections.emptyList();
    public boolean apply(List<AnimeItem> target, RecyclerView.Adapter<?> adapter, List<AnimeItem> incoming) {
        List<AnimeItem> next = new ArrayList<>(incoming);
        List<HomeItemSnapshot> before = presented, after = HomeItemSnapshot.capture(next);
        if (before.equals(after)) return false;
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return before.size(); }
            @Override public int getNewListSize() { return after.size(); }
            @Override public boolean areItemsTheSame(int oldIndex, int newIndex) {
                return before.get(oldIndex).identity.equals(after.get(newIndex).identity);
            }
            @Override public boolean areContentsTheSame(int oldIndex, int newIndex) {
                return before.get(oldIndex).equals(after.get(newIndex));
            }
        });
        target.clear(); target.addAll(next); presented = after;
        diff.dispatchUpdatesTo(adapter);
        return true;
    }
}
