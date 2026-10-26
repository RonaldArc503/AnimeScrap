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

public class MangaBannerAdapter extends RecyclerView.Adapter<MangaBannerAdapter.ViewHolder> {

    private final List<MangaItem> items = new ArrayList<>();
    private final OnBannerClickListener listener;
    private final com.bumptech.glide.RequestManager imageRequests;

    public interface OnBannerClickListener {
        void onBannerClick(MangaItem item);
    }

    public MangaBannerAdapter(OnBannerClickListener listener) { this(listener, null); }
    public MangaBannerAdapter(OnBannerClickListener listener, com.bumptech.glide.RequestManager images) {
        this.listener = listener; this.imageRequests = images;
    }
    @Override public void onViewRecycled(@NonNull ViewHolder holder) { holder.images.clear(holder.ivBanner); super.onViewRecycled(holder); }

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
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_carousel_banner, parent, false);
        return new ViewHolder(view, imageRequests != null ? imageRequests : Glide.with(parent));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        MangaItem item = items.get(position);
        holder.tvBannerTitle.setText(item.getTitle());

        if (item.getTags() != null && !item.getTags().isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(3, item.getTags().size()); i++) {
                if (i > 0) sb.append(" • ");
                sb.append(item.getTags().get(i));
            }
            holder.tvBannerGenres.setText(sb.toString());
            holder.tvBannerGenres.setVisibility(View.VISIBLE);
        } else {
            holder.tvBannerGenres.setVisibility(View.GONE);
        }

        holder.images
                .load(item.getCoverUrl())
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(R.color.surface_dark)
                .error(R.color.surface_dark)
                .centerCrop()
                .into(holder.ivBanner);

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onBannerClick(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView ivBanner;
        TextView tvBannerTitle;
        TextView tvBannerGenres;

        final com.bumptech.glide.RequestManager images;
        ViewHolder(@NonNull View itemView, com.bumptech.glide.RequestManager images) {
            super(itemView); this.images = images;
            ivBanner = itemView.findViewById(R.id.ivBanner);
            tvBannerTitle = itemView.findViewById(R.id.tvBannerTitle);
            tvBannerGenres = itemView.findViewById(R.id.tvBannerGenres);
        }
    }
}
