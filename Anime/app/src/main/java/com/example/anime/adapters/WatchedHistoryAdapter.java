package com.example.anime.adapters;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.example.anime.ContinueWatchingManager;
import com.example.anime.R;
import com.example.anime.WatchedHistoryManager;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.models.AnimeItem;

import java.util.List;

public class WatchedHistoryAdapter extends RecyclerView.Adapter<WatchedHistoryAdapter.VH> {

    private static final RequestOptions GLIDE_OPTS = new RequestOptions()
            .placeholder(R.drawable.ic_launcher_foreground)
            .error(R.drawable.ic_launcher_foreground)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .transform(new CenterCrop(), new RoundedCorners(12));

    private final Context ctx;
    private final List<WatchedHistoryManager.WatchedEntry> items;

    public WatchedHistoryAdapter(Context ctx, List<WatchedHistoryManager.WatchedEntry> items) {
        this.ctx = ctx;
        this.items = items;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_watched_history, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        WatchedHistoryManager.WatchedEntry entry = items.get(position);

        holder.tvTitle.setText(entry.title != null ? entry.title : "");
        holder.tvEpisode.setText(entry.episode != null ? entry.episode : "");

        long progressMs = entry.progressMs;
        if (progressMs > 0) {
            holder.tvProgress.setVisibility(View.VISIBLE);
            holder.tvProgress.setText("Min " + ContinueWatchingManager.formatTime(progressMs));
        } else {
            holder.tvProgress.setVisibility(View.GONE);
        }

        if (entry.imageUrl != null && !entry.imageUrl.isEmpty()) {
            Glide.with(holder.ivThumb)
                    .load(entry.imageUrl)
                    .apply(GLIDE_OPTS)
                    .into(holder.ivThumb);
        } else {
            Glide.with(holder.ivThumb).clear(holder.ivThumb);
            holder.ivThumb.setImageResource(R.drawable.ic_launcher_foreground);
        }

        holder.itemView.setOnClickListener(v -> openEpisode(entry));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private void openEpisode(WatchedHistoryManager.WatchedEntry entry) {
        AnimeItem item = new AnimeItem(
                entry.title,
                entry.episode,
                entry.imageUrl,
                entry.detailUrl,
                0
        );
        if (entry.fuente != null && !entry.fuente.isEmpty()) {
            item.setFuente(entry.fuente);
        }
        Intent intent = new Intent(ctx, EpisodeDetailActivity.class);
        intent.putExtra("anime_item", item);
        if (!(ctx instanceof android.app.Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        ctx.startActivity(intent);
    }

    static class VH extends RecyclerView.ViewHolder {
        ImageView ivThumb;
        TextView tvTitle;
        TextView tvEpisode;
        TextView tvProgress;

        VH(@NonNull View itemView) {
            super(itemView);
            ivThumb = itemView.findViewById(R.id.ivWatchedThumb);
            tvTitle = itemView.findViewById(R.id.tvWatchedTitle);
            tvEpisode = itemView.findViewById(R.id.tvWatchedEpisode);
            tvProgress = itemView.findViewById(R.id.tvWatchedProgress);
        }
    }
}
