package com.example.anime.ui;

import android.os.Bundle;
import android.view.View;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.anime.adapters.SeasonAdapter;

/** Anchor is captured before replacing adapters and restored only when the current catalog is ready. */
public final class DetailScrollPosition {
    private DetailScrollPosition() { }
    public static Bundle capture(RecyclerView recycler, int headerCount, SeasonAdapter seasons) {
        LinearLayoutManager manager = (LinearLayoutManager) recycler.getLayoutManager();
        int position = manager.findFirstVisibleItemPosition(); if (position < 0) return null;
        View view = manager.findViewByPosition(position); if (view == null) return null;
        Bundle state = new Bundle(); state.putInt("position", position);
        int topMargin = ((RecyclerView.LayoutParams) view.getLayoutParams()).topMargin;
        state.putInt("offset", manager.getDecoratedTop(view) - topMargin - recycler.getPaddingTop());
        if (seasons != null && position >= headerCount) state.putString("key", seasons.rowKey(position - headerCount));
        return state;
    }
    public static void restore(RecyclerView recycler, int headerCount, SeasonAdapter seasons, Bundle state) {
        if (state == null) return;
        int position = state.getInt("position", 0);
        if (seasons != null) {
            int anchored = seasons.positionOf(state.getString("key", ""));
            if (anchored >= 0) position = headerCount + anchored;
        }
        int count = recycler.getAdapter() == null ? 0 : recycler.getAdapter().getItemCount();
        if (count == 0) return;
        ((LinearLayoutManager) recycler.getLayoutManager()).scrollToPositionWithOffset(
                Math.max(0, Math.min(position, count - 1)), state.getInt("offset", 0));
    }
}
