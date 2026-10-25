package com.example.anime.ui;

import android.util.SparseArray;
import android.util.SparseIntArray;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;

/** Existing detail controls retained by their owner, with zero-height hosts for hidden rows. */
public final class DetailContentRows extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private final List<View> rows = new ArrayList<>();
    private final SparseArray<View> views = new SparseArray<>();
    private final SparseIntArray positions = new SparseIntArray();
    public DetailContentRows(ViewGroup content) {
        while (content.getChildCount() > 0) {
            View child = content.getChildAt(0); content.removeViewAt(0);
            index(child, rows.size());
            ViewGroup.LayoutParams original = child.getLayoutParams();
            FrameLayout.LayoutParams params = original instanceof ViewGroup.MarginLayoutParams
                    ? new FrameLayout.LayoutParams((ViewGroup.MarginLayoutParams) original) : new FrameLayout.LayoutParams(original);
            if (original instanceof LinearLayout.LayoutParams) params.gravity = ((LinearLayout.LayoutParams) original).gravity;
            FrameLayout host = new FrameLayout(child.getContext()); host.setClipChildren(false); host.setClipToPadding(false);
            host.setLayoutParams(new RecyclerView.LayoutParams(-1, -2)); host.addView(child, params); rows.add(host);
        }
    }
    private void index(View view, int position) {
        if (view.getId() != View.NO_ID) { views.put(view.getId(), view); positions.put(view.getId(), position); }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) index(group.getChildAt(i), position);
        }
    }
    @SuppressWarnings("unchecked") public <T extends View> T findView(int id) { return (T) views.get(id); }
    public int positionOfView(int id) { return positions.get(id, -1); }
    @Override public int getItemCount() { return rows.size(); }
    @Override public int getItemViewType(int position) { return position; }
    @Override public long getItemId(int position) { return position; }
    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new RecyclerView.ViewHolder(rows.get(type)) { };
    }
    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) { }
}
