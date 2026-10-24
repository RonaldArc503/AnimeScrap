package com.example.anime.manga.adapters;

import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.example.anime.R;
import com.example.anime.manga.ui.views.ZoomableImageView;

import java.util.ArrayList;
import java.util.List;

public class MangaReaderHorizontalAdapter extends RecyclerView.Adapter<MangaReaderHorizontalAdapter.ViewHolder> {

    private final List<String> pageUrls = new ArrayList<>();
    private final OnHorizontalPageTapListener listener;

    public interface OnHorizontalPageTapListener {
        void onLeftTap();
        void onCenterTap();
        void onRightTap();
    }

    public MangaReaderHorizontalAdapter(OnHorizontalPageTapListener listener) {
        this.listener = listener;
    }

    public void setPages(List<String> pages) {
        pageUrls.clear();
        if (pages != null) {
            for (String p : pages) {
                if (p != null && !pageUrls.contains(p)) {
                    pageUrls.add(p);
                }
            }
        }
        notifyDataSetChanged();
    }

    public boolean hasPages(List<String> pages) {
        return pageUrls.equals(pages);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_manga_reader_page_horizontal, parent, false);
        return new ViewHolder(view);
    }

    private Object buildGlideModel(String url) {
        if (url != null && (url.contains("cloudfront.net") || url.contains("onfmangas"))) {
            return new com.bumptech.glide.load.model.GlideUrl(url, new com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://onfmangas.com/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                    .build());
        }
        if (url != null && (url.contains("ikigaicomics") || url.contains("zerocomics") || url.contains("lector-mangas"))) {
            return new com.bumptech.glide.load.model.GlideUrl(url, new com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://lector-mangas.lat/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                    .build());
        }
        if (url != null && (url.contains("repelishd.onl") || url.contains("lectortmo") || url.contains("zonatmo"))) {
            return new com.bumptech.glide.load.model.GlideUrl(url, new com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://lectortmo.vip/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                    .build());
        }
        if (url != null && (url.contains("manhuatop") || url.contains("manhuaplus") || url.contains("wp-content"))) {
            return new com.bumptech.glide.load.model.GlideUrl(url, new com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://manhuatop.org/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                    .build());
        }
        return url;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        String url = pageUrls.get(position);
        holder.tvPageNumber.setText((position + 1) + " / " + pageUrls.size());
        holder.pbLoading.setVisibility(View.VISIBLE);
        holder.ivPage.resetZoom(false);

        Glide.with(holder.itemView.getContext())
                .load(buildGlideModel(url))
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .listener(new RequestListener<Drawable>() {
                    @Override
                    public boolean onLoadFailed(@Nullable GlideException e, Object model, Target<Drawable> target, boolean isFirstResource) {
                        holder.pbLoading.setVisibility(View.GONE);
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(Drawable resource, Object model, Target<Drawable> target, DataSource dataSource, boolean isFirstResource) {
                        holder.pbLoading.setVisibility(View.GONE);
                        return false;
                    }
                })
                .into(holder.ivPage);

        // Preload página siguiente y anterior
        if (position + 1 < pageUrls.size()) {
            Glide.with(holder.itemView.getContext()).load(buildGlideModel(pageUrls.get(position + 1))).diskCacheStrategy(DiskCacheStrategy.ALL).preload();
        }
        if (position - 1 >= 0) {
            Glide.with(holder.itemView.getContext()).load(buildGlideModel(pageUrls.get(position - 1))).diskCacheStrategy(DiskCacheStrategy.ALL).preload();
        }

        holder.ivPage.setOnTapListener((x, width) -> {
            if (holder.ivPage.isZoomed()) {
                if (listener != null) listener.onCenterTap();
                return;
            }
            if (width <= 0) return;
            if (listener != null) {
                if (x < width * 0.30f) {
                    listener.onLeftTap();
                } else if (x > width * 0.70f) {
                    listener.onRightTap();
                } else {
                    listener.onCenterTap();
                }
            }
        });

        holder.itemView.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP) {
                holder.lastTouchX = event.getX();
            }
            return false;
        });

        holder.itemView.setOnClickListener(v -> {
            float width = v.getWidth();
            if (width <= 0) return;
            if (listener != null) {
                if (holder.lastTouchX < width * 0.30f) {
                    listener.onLeftTap();
                } else if (holder.lastTouchX > width * 0.70f) {
                    listener.onRightTap();
                } else {
                    listener.onCenterTap();
                }
            }
        });
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        super.onViewRecycled(holder);
        Glide.with(holder.itemView.getContext()).clear(holder.ivPage);
    }

    @Override
    public int getItemCount() {
        return pageUrls.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ZoomableImageView ivPage;
        ProgressBar pbLoading;
        TextView tvPageNumber;
        float lastTouchX = 0f;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivPage = itemView.findViewById(R.id.ivReaderPage);
            pbLoading = itemView.findViewById(R.id.pbPageLoading);
            tvPageNumber = itemView.findViewById(R.id.tvPageNumberOverlay);
        }
    }
}
