package com.example.anime.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.R;
import com.example.anime.models.Episode;

import java.util.List;

public class EpisodeAdapter extends RecyclerView.Adapter<EpisodeAdapter.VH> {

    public interface OnEpisodeClick {
        void onEpisodeClick(Episode episode);
    }

    private final Context ctx;
    private final List<Episode> episodes;
    private final OnEpisodeClick listener;

    public EpisodeAdapter(Context ctx, List<Episode> episodes, OnEpisodeClick listener) {
        this.ctx = ctx; this.episodes = episodes; this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_episode, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Episode e = episodes.get(position);
        holder.tvTitle.setText(e.getTitle() == null ? "" : e.getTitle());
        holder.tvNumber.setText(e.getEpisodeNumber() == null ? "" : e.getEpisodeNumber());
        if (e.getThumbnail() != null && !e.getThumbnail().isEmpty()) {
            Glide.with(ctx).load(e.getThumbnail()).placeholder(R.drawable.ic_launcher_foreground).into(holder.ivThumb);
        } else {
            holder.ivThumb.setImageResource(R.drawable.ic_launcher_foreground);
        }
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onEpisodeClick(e);
        });
    }

    @Override public int getItemCount() { return episodes.size(); }

    static class VH extends RecyclerView.ViewHolder {
        ImageView ivThumb; TextView tvTitle, tvNumber;
        VH(@NonNull View itemView) {
            super(itemView);
            ivThumb = itemView.findViewById(R.id.ivEpThumb);
            tvTitle = itemView.findViewById(R.id.tvEpTitle);
            tvNumber = itemView.findViewById(R.id.tvEpNumber);
        }
    }
}
