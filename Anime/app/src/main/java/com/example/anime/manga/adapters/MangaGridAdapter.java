package com.example.anime.manga.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.anime.R;
import com.example.anime.manga.models.MangaItem;

import java.util.ArrayList;
import java.util.List;

public class MangaGridAdapter extends RecyclerView.Adapter<MangaGridAdapter.ViewHolder> {

    private final List<MangaItem> items = new ArrayList<>();
    private final OnMangaClickListener listener;

    public interface OnMangaClickListener {
        void onMangaClick(MangaItem item);
    }

    public MangaGridAdapter(OnMangaClickListener listener) {
        this.listener = listener;
    }

    public void setItems(List<MangaItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_manga_grid_card, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        MangaItem item = items.get(position);
        holder.tvTitle.setText(item.getTitle());

        if (item.getTags() != null && !item.getTags().isEmpty()) {
            holder.tvSubtitle.setText(item.getTags().get(0));
            holder.tvSubtitle.setVisibility(View.VISIBLE);
        } else {
            holder.tvSubtitle.setVisibility(View.GONE);
        }

        Glide.with(holder.itemView.getContext())
                .load(item.getCoverUrl())
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(R.color.surface_dark)
                .error(R.color.surface_dark)
                .centerCrop()
                .into(holder.ivCover);

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onMangaClick(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView ivCover;
        TextView tvTitle;
        TextView tvSubtitle;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivCover = itemView.findViewById(R.id.ivMangaCover);
            tvTitle = itemView.findViewById(R.id.tvMangaTitle);
            tvSubtitle = itemView.findViewById(R.id.tvMangaSubtitle);
        }
    }
}
