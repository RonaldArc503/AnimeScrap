package com.example.anime.home;

import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** Fixed controller-owned primary rows. Secondary catalog rows use a separate recyclable adapter. */
public final class HomePrimaryRowsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private final List<View> rows = new ArrayList<>();
    private final BiConsumer<View, Boolean> visibility;
    public HomePrimaryRowsAdapter(ViewGroup inflatedRows, BiConsumer<View, Boolean> visibility) {
        this.visibility = visibility;
        while (inflatedRows.getChildCount() > 0) {
            View row = inflatedRows.getChildAt(0); inflatedRows.removeViewAt(0);
            ViewGroup.LayoutParams original = row.getLayoutParams();
            FrameLayout.LayoutParams contentParams = original instanceof ViewGroup.MarginLayoutParams
                    ? new FrameLayout.LayoutParams((ViewGroup.MarginLayoutParams) original)
                    : new FrameLayout.LayoutParams(original);
            if (original instanceof LinearLayout.LayoutParams) contentParams.gravity = ((LinearLayout.LayoutParams) original).gravity;
            // RecyclerView still measures a GONE item root. A visible wrap-content host lets
            // FrameLayout exclude its GONE child, so hidden error/progress rows consume zero space.
            FrameLayout host = new FrameLayout(row.getContext());
            host.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            host.addView(row, contentParams);
            rows.add(host);
        }
    }
    @Override public int getItemCount() { return rows.size(); }
    @Override public int getItemViewType(int position) { return position; }
    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new RecyclerView.ViewHolder(rows.get(type)) { };
    }
    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) { }
    @Override public void onViewAttachedToWindow(@NonNull RecyclerView.ViewHolder holder) {
        visibility.accept(((FrameLayout) holder.itemView).getChildAt(0), true);
    }
    @Override public void onViewDetachedFromWindow(@NonNull RecyclerView.ViewHolder holder) {
        visibility.accept(((FrameLayout) holder.itemView).getChildAt(0), false);
    }
}
