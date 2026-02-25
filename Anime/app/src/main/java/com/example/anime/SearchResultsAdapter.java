package com.example.anime;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.models.AnimeSearchResult;

import java.util.List;

public class SearchResultsAdapter extends RecyclerView.Adapter<SearchResultsAdapter.VH> {

    public interface OnItemClick { void onClick(AnimeSearchResult r); }

    private final Context ctx;
    private final List<AnimeSearchResult> items;
    private final OnItemClick listener;

    public SearchResultsAdapter(Context ctx, List<AnimeSearchResult> items, OnItemClick l) {
        this.ctx = ctx; this.items = items; this.listener = l;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_search_result, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        AnimeSearchResult r = items.get(position);
        holder.tvTitle.setText(r.title == null ? "" : r.title);
        if (r.imageUrl != null && !r.imageUrl.isEmpty()) {
            Glide.with(ctx).load(r.imageUrl).placeholder(R.drawable.ic_launcher_foreground).into(holder.iv);
        } else holder.iv.setImageResource(R.drawable.ic_launcher_foreground);
        holder.itemView.setOnClickListener(v -> { if (listener!=null) listener.onClick(r); });
    }

    @Override public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        ImageView iv; TextView tvTitle;
        VH(@NonNull View itemView) { super(itemView); iv = itemView.findViewById(R.id.ivThumb); tvTitle = itemView.findViewById(R.id.tvTitle); }
    }
}
