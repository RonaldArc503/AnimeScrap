package com.example.anime.manga.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.anime.R;
import com.example.anime.manga.models.MangaProgress;

import java.util.ArrayList;
import java.util.List;

public class ContinueReadingAdapter extends RecyclerView.Adapter<ContinueReadingAdapter.ViewHolder> {

    private final List<MangaProgress> items = new ArrayList<>();
    private final OnContinueClickListener listener;
    private final com.bumptech.glide.RequestManager imageRequests;

    public interface OnContinueClickListener {
        void onContinueClick(MangaProgress progress);
    }

    public ContinueReadingAdapter(OnContinueClickListener listener) { this(listener, null); }
    public ContinueReadingAdapter(OnContinueClickListener listener, com.bumptech.glide.RequestManager images) {
        this.listener = listener; this.imageRequests = images;
    }
    @Override public void onViewRecycled(@NonNull ViewHolder holder) { holder.images.clear(holder.ivCover); super.onViewRecycled(holder); }

    public void setItems(List<MangaProgress> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_continue_reading, parent, false);
        return new ViewHolder(view, imageRequests != null ? imageRequests : Glide.with(parent));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        MangaProgress progress = items.get(position);
        holder.tvTitle.setText(progress.getMangaTitle());

        String chInfo = "Cap. " + progress.getChapterNumber()
                + " • Pág. " + progress.getCurrentPage() + " / " + progress.getTotalPages();
        holder.tvChapterInfo.setText(chInfo);

        holder.progressBar.setMax(100);
        holder.progressBar.setProgress(progress.getProgressPercent());

        holder.images
                .load(progress.getCoverUrl())
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(R.color.surface_dark)
                .error(R.color.surface_dark)
                .centerCrop()
                .into(holder.ivCover);

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onContinueClick(progress);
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
        TextView tvChapterInfo;
        ProgressBar progressBar;

        final com.bumptech.glide.RequestManager images;
        ViewHolder(@NonNull View itemView, com.bumptech.glide.RequestManager images) {
            super(itemView); this.images = images;
            ivCover = itemView.findViewById(R.id.ivContinueMangaCover);
            tvTitle = itemView.findViewById(R.id.tvMangaTitle);
            tvChapterInfo = itemView.findViewById(R.id.tvChapterInfo);
            progressBar = itemView.findViewById(R.id.pbReadingProgress);
        }
    }
}
