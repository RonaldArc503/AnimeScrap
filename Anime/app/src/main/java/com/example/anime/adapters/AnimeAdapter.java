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
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;

import java.util.List;

/**
 * Adapter para mostrar items de anime en RecyclerView con CardView.
 * Usa Glide para cargar imágenes (thumbnails) de forma eficiente.
 */
public class AnimeAdapter extends RecyclerView.Adapter<AnimeAdapter.AnimeViewHolder> {

    // Cached Glide options — avoid allocating per-bind
    private static final RequestOptions GLIDE_OPTIONS = new RequestOptions()
            .placeholder(R.drawable.ic_launcher_foreground)
            .error(R.drawable.ic_launcher_foreground)
            .transform(new CenterCrop(), new RoundedCorners(12));

    private final Context context;
    private final List<AnimeItem> animeList;
    private final OnAnimeClickListener listener;

    /**
     * Interface para manejar clicks en items de anime
     */
    public interface OnAnimeClickListener {
        void onAnimeClick(AnimeItem item);
    }

    public AnimeAdapter(Context context, List<AnimeItem> animeList, OnAnimeClickListener listener) {
        this.context = context;
        this.animeList = animeList;
        this.listener = listener;
    }

    @NonNull
    @Override
    public AnimeViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_anime, parent, false);
        return new AnimeViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull AnimeViewHolder holder, int position) {
        AnimeItem item = animeList.get(position);

        // Título del anime
        holder.tvTitle.setText(item.getTitulo() != null ? item.getTitulo() : "Sin título");

        // Número de episodio
        holder.tvEpisode.setText(item.getEpisodio() != null ? item.getEpisodio() : "");

        // Badge LAT
        if (holder.tvLatBadge != null) {
            holder.tvLatBadge.setVisibility(item.isHasLatino() ? View.VISIBLE : View.GONE);
        }

        // Cargar imagen con Glide (maneja caché, placeholder y errores)
        if (item.getImagenUrl() != null && !item.getImagenUrl().isEmpty()) {
            Glide.with(holder.ivThumbnail)
                    .load(item.getImagenUrl())
                    .apply(GLIDE_OPTIONS)
                    .into(holder.ivThumbnail);
        } else {
            Glide.with(holder.ivThumbnail).clear(holder.ivThumbnail);
            holder.ivThumbnail.setImageResource(R.drawable.ic_launcher_foreground);
        }

        // Click en el item → abrir detalle del episodio
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onAnimeClick(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return animeList.size();
    }

    /**
     * Actualiza la lista completa de datos y refresca la vista
     */
    public void updateData(List<AnimeItem> newList) {
        animeList.clear();
        animeList.addAll(newList);
        notifyDataSetChanged();
    }

    /**
     * ViewHolder para cada card de anime
     */
    static class AnimeViewHolder extends RecyclerView.ViewHolder {
        ImageView ivThumbnail;
        TextView tvTitle;
        TextView tvEpisode;
        TextView tvLatBadge;

        AnimeViewHolder(@NonNull View itemView) {
            super(itemView);
            ivThumbnail = itemView.findViewById(R.id.ivThumbnail);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvEpisode = itemView.findViewById(R.id.tvEpisode);
            tvLatBadge = itemView.findViewById(R.id.tvLatBadge);
        }
    }
}
