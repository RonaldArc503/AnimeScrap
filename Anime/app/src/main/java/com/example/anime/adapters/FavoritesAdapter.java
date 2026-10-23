package com.example.anime.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.example.anime.FavoritesManager;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Adapter para la grilla de favoritos en ProfileFragment.
 */
public class FavoritesAdapter extends RecyclerView.Adapter<FavoritesAdapter.VH> {
    public enum Mode { FAVORITES, COMPLETED }

    private static final RequestOptions GLIDE_OPTS = new RequestOptions()
            .placeholder(R.drawable.ic_launcher_foreground)
            .error(R.drawable.ic_launcher_foreground)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .transform(new CenterCrop(), new RoundedCorners(10));

    public interface OnFavoriteActionListener {
        void onItemClick(AnimeItem item);
        void onRemove(AnimeItem item, int position);
    }

    private final Context ctx;
    private final List<AnimeItem> list;
    private final OnFavoriteActionListener listener;
    private final Mode mode;
    private Map<String, File> localPosters = Collections.emptyMap();

    public FavoritesAdapter(Context ctx, List<AnimeItem> list, OnFavoriteActionListener listener) {
        this(ctx, list, listener, Mode.FAVORITES);
    }

    public FavoritesAdapter(Context ctx, List<AnimeItem> list, OnFavoriteActionListener listener, Mode mode) {
        this.ctx = ctx;
        this.list = list;
        this.listener = listener;
        this.mode = mode;
    }

    public void setLocalPosters(Map<String, File> posters) {
        localPosters = posters != null ? posters : Collections.emptyMap();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_favorite, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        AnimeItem item = list.get(position);

        holder.tvTitle.setText(item.getTitulo() != null ? item.getTitulo() : "Sin título");

        if (item.getImagenUrl() != null && !item.getImagenUrl().isEmpty()) {
            Glide.with(holder.ivThumb)
                    .load(localPosters.containsKey(item.getImagenUrl())
                            ? localPosters.get(item.getImagenUrl()) : item.getImagenUrl())
                    .apply(GLIDE_OPTS)
                    .into(holder.ivThumb);
        } else {
            Glide.with(holder.ivThumb).clear(holder.ivThumb);
            holder.ivThumb.setImageResource(R.drawable.ic_launcher_foreground);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onItemClick(item);
        });

        boolean favorite = mode == Mode.FAVORITES || FavoritesManager.isFavorite(ctx, item);
        holder.btnRemove.setImageResource(favorite ? R.drawable.ic_favorite : R.drawable.ic_favorite_border);
        holder.btnRemove.setContentDescription(favorite ? "Quitar de favoritos" : "Agregar a favoritos");

        holder.btnRemove.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) return;
            if (mode == Mode.COMPLETED) {
                if (FavoritesManager.isFavorite(ctx, item)) FavoritesManager.removeFavorite(ctx, item);
                else FavoritesManager.addFavorite(ctx, item);
                notifyItemChanged(pos);
                return;
            }
            FavoritesManager.removeFavorite(ctx, item);
            list.remove(pos);
            notifyItemRemoved(pos);
            if (listener != null) listener.onRemove(item, pos);
        });
    }

    @Override
    public int getItemCount() { return list.size(); }

    static class VH extends RecyclerView.ViewHolder {
        ImageView ivThumb;
        TextView tvTitle;
        ImageButton btnRemove;

        VH(@NonNull View itemView) {
            super(itemView);
            ivThumb   = itemView.findViewById(R.id.ivFavThumbnail);
            tvTitle   = itemView.findViewById(R.id.tvFavTitle);
            btnRemove = itemView.findViewById(R.id.btnRemoveFav);
        }
    }
}
