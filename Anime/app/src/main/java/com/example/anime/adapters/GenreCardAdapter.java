package com.example.anime.adapters;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.example.anime.R;
import com.example.anime.models.GenreCardItem;

import java.util.List;

/**
 * Adaptador de alto rendimiento para la cuadrícula 2x de géneros en SearchFragment.
 * Incluye downsampling (override) para evitar lag de memoria y degradados fluidos.
 */
public class GenreCardAdapter extends RecyclerView.Adapter<GenreCardAdapter.ViewHolder> {

    public interface OnGenreClickListener {
        void onGenreClick(GenreCardItem item);
    }

    private final Context context;
    private final List<GenreCardItem> items;
    private final OnGenreClickListener listener;

    public GenreCardAdapter(Context context, List<GenreCardItem> items, OnGenreClickListener listener) {
        this.context = context;
        this.items = items;
        this.listener = listener;
        setHasStableIds(true);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(context).inflate(R.layout.item_genre_card, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        GenreCardItem item = items.get(position);

        holder.tvGenreName.setText(item.getDisplayName());
        holder.ivIcon.setImageResource(item.getIconRes());

        // Placeholder y fondo degradado dinámico (garantiza que la tarjeta se vea estética incluso sin internet)
        GradientDrawable gradientPlaceholder = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{item.getAccentColor(), Color.parseColor("#0D0D1A")}
        );
        gradientPlaceholder.setCornerRadius(12f);

        if (item.getBannerUrl() != null && !item.getBannerUrl().isEmpty()) {
            Glide.with(holder.itemView)
                    .load(item.getBannerUrl())
                    .placeholder(gradientPlaceholder)
                    .error(gradientPlaceholder)
                    .override(480, 240) // Optimización clave: limita tamaño en memoria
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .transition(DrawableTransitionOptions.withCrossFade(200))
                    .centerCrop()
                    .into(holder.ivBackground);
        } else {
            holder.ivBackground.setImageDrawable(gradientPlaceholder);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onGenreClick(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView ivBackground;
        ImageView ivIcon;
        TextView tvGenreName;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivBackground = itemView.findViewById(R.id.ivBackground);
            ivIcon = itemView.findViewById(R.id.ivIcon);
            tvGenreName = itemView.findViewById(R.id.tvGenreName);
        }
    }
}
