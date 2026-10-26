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

public class MangaCardAdapter extends RecyclerView.Adapter<MangaCardAdapter.ViewHolder> {

    private final List<MangaItem> items = new ArrayList<>();
    private final OnMangaClickListener listener;
    private final com.bumptech.glide.RequestManager imageRequests;

    public interface OnMangaClickListener {
        void onMangaClick(MangaItem item);
    }

    public MangaCardAdapter(OnMangaClickListener listener) { this(listener, null); }
    public MangaCardAdapter(OnMangaClickListener listener, com.bumptech.glide.RequestManager images) {
        this.listener = listener; this.imageRequests = images;
    }
    @Override public void onViewRecycled(@NonNull ViewHolder holder) { holder.images.clear(holder.ivCover); super.onViewRecycled(holder); }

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
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_manga_card, parent, false);
        return new ViewHolder(view, imageRequests != null ? imageRequests : Glide.with(parent));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        MangaItem item = items.get(position);
        holder.tvTitle.setText(item.getTitle());

        if (item.getTags() != null && !item.getTags().isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(2, item.getTags().size()); i++) {
                if (i > 0) sb.append(" • ");
                sb.append(item.getTags().get(i));
            }
            holder.tvSubtitle.setText(sb.toString());
            holder.tvSubtitle.setVisibility(View.VISIBLE);
        } else {
            holder.tvSubtitle.setVisibility(View.GONE);
        }

        if ("ongoing".equalsIgnoreCase(item.getStatus())) {
            holder.tvStatusBadge.setText("EMISIÓN");
            holder.tvStatusBadge.setVisibility(View.VISIBLE);
        } else if ("completed".equalsIgnoreCase(item.getStatus())) {
            holder.tvStatusBadge.setText("FINALIZADO");
            holder.tvStatusBadge.setVisibility(View.VISIBLE);
        } else {
            holder.tvStatusBadge.setVisibility(View.GONE);
        }

        holder.images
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
        TextView tvStatusBadge;

        final com.bumptech.glide.RequestManager images;
        ViewHolder(@NonNull View itemView, com.bumptech.glide.RequestManager images) {
            super(itemView); this.images = images;
            ivCover = itemView.findViewById(R.id.ivMangaCover);
            tvTitle = itemView.findViewById(R.id.tvMangaTitle);
            tvSubtitle = itemView.findViewById(R.id.tvMangaSubtitle);
            tvStatusBadge = itemView.findViewById(R.id.tvMangaStatusBadge);
        }
    }
}
