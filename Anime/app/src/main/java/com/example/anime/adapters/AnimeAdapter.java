package com.example.anime.adapters;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.example.anime.AnimeDetailActivity;
import com.example.anime.ContinueWatchingManager;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.example.anime.FavoritesManager;
import com.example.anime.R;
import com.example.anime.WatchedHistoryManager;
import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;

import java.util.ArrayList;
import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Adapter para mostrar items de anime en RecyclerView con CardView.
 * Usa Glide para cargar imágenes (thumbnails) de forma eficiente.
 */
public class AnimeAdapter extends RecyclerView.Adapter<AnimeAdapter.AnimeViewHolder> {

    // Cached Glide options — avoid allocating per-bind
    private static final RequestOptions GLIDE_OPTIONS = new RequestOptions()
            .placeholder(R.drawable.bg_poster_placeholder)
            .error(R.drawable.bg_poster_placeholder)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .centerCrop();

    public static RequestOptions posterOptions(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        return GLIDE_OPTIONS.clone().override(Math.round(168 * density), Math.round(260 * density));
    }

    private final Context context;
    private final com.bumptech.glide.RequestManager imageRequests;
    private final RequestOptions posterOptions;
    private final List<AnimeItem> animeList;
    private final OnAnimeClickListener listener;
    private OnWatchedListener watchedListener;
    private Map<String, File> localPosters = Collections.emptyMap();
    private static final String FAVORITE_PAYLOAD = "favorite";

    public void refreshVisibleFavorites(RecyclerView recycler) {
        for (int i = 0; i < recycler.getChildCount(); i++) {
            int position = recycler.getChildAdapterPosition(recycler.getChildAt(i));
            if (position != RecyclerView.NO_POSITION) notifyItemChanged(position, FAVORITE_PAYLOAD);
        }
    }

    @Override public void onBindViewHolder(@NonNull AnimeViewHolder holder, int position,
            @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(FAVORITE_PAYLOAD)) {
            if (holder.btnMore != null) updateMoreButton(holder.btnMore,
                    FavoritesManager.isFavorite(context, getBaseAnimeItem(animeList.get(position))));
        } else onBindViewHolder(holder, position);
    }

    /**
     * Interface para manejar clicks en items de anime
     */
    public interface OnAnimeClickListener {
        void onAnimeClick(AnimeItem item);
    }

    /**
     * Interface para manejar cuando un episodio se marca como visto
     */
    public interface OnWatchedListener {
        void onWatched(AnimeItem item);
    }

    public AnimeAdapter(Context context, List<AnimeItem> animeList, OnAnimeClickListener listener) {
        this.context = context;
        this.imageRequests = Glide.with(context);
        this.posterOptions = posterOptions(context);
        this.animeList = animeList;
        this.listener = listener;
    }

    /** Optional file sources for the Profile screen's offline posters. */
    public void setLocalPosters(Map<String, File> posters) {
        localPosters = posters != null ? posters : Collections.emptyMap();
    }

    /** Establecer el listener para cuando se marca como visto */
    public void setOnWatchedListener(OnWatchedListener listener) {
        this.watchedListener = listener;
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

        // Badge LAT removido de los bloques de inicio (la detección real Dob/Sub se gestiona en Detalle)
        if (holder.tvLatBadge != null) {
            holder.tvLatBadge.setVisibility(View.GONE);
        }

        // Ícono del botón menú según estado de favorito
        if (holder.btnMore != null) {
            holder.btnMore.animate().cancel();
            holder.btnMore.setScaleX(1.0f);
            holder.btnMore.setScaleY(1.0f);
            AnimeItem baseItem = getBaseAnimeItem(item);
            boolean isFav = FavoritesManager.isFavorite(context, baseItem);
            updateMoreButton(holder.btnMore, isFav);
            holder.btnMore.setOnClickListener(v -> showPopupMenu(v, item, holder));
        }

        // Cargar imagen con Glide (maneja caché, placeholder y errores)
        if (item.getImagenUrl() != null && !item.getImagenUrl().isEmpty()) {
            imageRequests
                    .load(localPosters.containsKey(item.getImagenUrl())
                            ? localPosters.get(item.getImagenUrl()) : item.getImagenUrl())
                    .apply(posterOptions)
                    .into(holder.ivThumbnail);
        } else {
            imageRequests.clear(holder.ivThumbnail);
            holder.ivThumbnail.setImageResource(R.drawable.bg_poster_placeholder);
        }

        // Click en el item → abrir detalle
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onAnimeClick(item);
            }
        });
    }

    @Override public void onViewRecycled(@NonNull AnimeViewHolder holder) {
        imageRequests.clear(holder.ivThumbnail);
        super.onViewRecycled(holder);
    }

    /** Muestra el PopupMenu de opciones del anime. */
    private void showPopupMenu(View anchor, AnimeItem item, AnimeViewHolder holder) {
        PopupMenu popup = new PopupMenu(context, anchor);
        AnimeItem baseItem = getBaseAnimeItem(item);
        boolean isFav = FavoritesManager.isFavorite(context, baseItem);
        popup.getMenu().add(0, 0, 0, isFav ? "💔 Quitar de favoritos" : "❤️ Agregar a favoritos");
        // Solo mostrar "Ir al Anime" si el item es un episodio (no un anime completo)
        if (!item.isAnime()) {
            popup.getMenu().add(0, 1, 1, "🎬 Ir al Anime");
            popup.getMenu().add(0, 2, 2, "✓ Marcar como visto");
        }
        popup.setOnMenuItemClickListener(menuItem -> {
            if (menuItem.getItemId() == 1) {
                // Navegar al detalle del anime extrayendo la URL base
                String animeUrl = getAnimeBaseUrl(item.getDetailUrl());
                Intent intent = new Intent(context, AnimeDetailActivity.class);
                intent.putExtra("detailUrl", animeUrl);
                intent.putExtra("animeItem", item);
                if (item.getFuente() != null) intent.putExtra("fuente", item.getFuente());
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } else if (menuItem.getItemId() == 2) {
                // Marcar como visto - quitar de "Continuar viendo"
                try {
                    WatchedManager.markWatched(context, item.getDetailUrl(), item.getTitulo());
                    Class<?> homeFragmentClass = Class.forName("com.example.anime.HomeFragment");
                    java.lang.reflect.Method removeMethod = homeFragmentClass.getMethod("removeFromHistory", 
                            Context.class, com.example.anime.models.AnimeItem.class);
                    removeMethod.invoke(null, context, item);
                    WatchedHistoryManager.addWatchedEpisode(
                        context,
                        item,
                        ContinueWatchingManager.getSavedProgressMs(context, item.getDetailUrl())
                    );
                    Toast.makeText(context, "Marcado como visto", Toast.LENGTH_SHORT).show();
                    // Notificar al listener si existe
                    if (watchedListener != null) {
                        watchedListener.onWatched(item);
                    }
                } catch (Exception e) {
                    Toast.makeText(context, "Error al marcar como visto", Toast.LENGTH_SHORT).show();
                }
            } else {
                AnimeItem targetFav = getBaseAnimeItem(item);
                boolean wasFav = FavoritesManager.isFavorite(context, targetFav);
                boolean newFavState = !wasFav;
                if (wasFav) {
                    FavoritesManager.removeFavorite(context, targetFav);
                    Toast.makeText(context, "Quitado de favoritos", Toast.LENGTH_SHORT).show();
                } else {
                    FavoritesManager.addFavorite(context, targetFav);
                    Toast.makeText(context, "❤️ Agregado a favoritos", Toast.LENGTH_SHORT).show();
                }
                int pos = holder.getAbsoluteAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    if (holder.btnMore != null) {
                        holder.btnMore.animate()
                                .scaleX(0.7f).scaleY(0.7f)
                                .setDuration(90)
                                .withEndAction(() -> {
                                    updateMoreButton(holder.btnMore, newFavState);
                                    holder.btnMore.animate()
                                            .scaleX(1.3f).scaleY(1.3f)
                                            .setDuration(160)
                                            .setInterpolator(new OvershootInterpolator(2.8f))
                                            .withEndAction(() -> holder.btnMore.animate()
                                                    .scaleX(1.0f).scaleY(1.0f)
                                                    .setDuration(100)
                                                    .start())
                                            .start();
                                })
                                .start();
                    } else {
                        notifyItemChanged(pos);
                    }
                }
            }
            return true;
        });
        popup.show();
    }

    private AnimeItem getBaseAnimeItem(AnimeItem item) {
        if (item == null) return null;
        String rawUrl = item.getDetailUrl();
        String baseUrl = getAnimeBaseUrl(rawUrl);
        boolean isEpisodeUrl = rawUrl != null && !rawUrl.equals(baseUrl);
        boolean hasEpisodeLabel = item.getEpisodio() != null && !item.getEpisodio().trim().isEmpty();

        if (item.isAnime() && !isEpisodeUrl && !hasEpisodeLabel) {
            return item;
        }

        AnimeItem base = new AnimeItem();
        base.setTitulo(item.getTitulo());
        base.setImagenUrl(item.getImagenUrl());
        base.setDetailUrl(baseUrl != null && !baseUrl.isEmpty() ? baseUrl : rawUrl);
        base.setEpisodio("");
        base.setSinopsis(item.getSinopsis());
        base.setAnime(true);
        base.setFuente(item.getFuente());
        return base;
    }

    private void updateMoreButton(ImageButton btn, boolean isFav) {
        if (btn == null) return;
        btn.setImageResource(isFav ? R.drawable.ic_favorite : R.drawable.ic_more_vert);
        int tint = isFav ? Color.parseColor("#FF6584") : Color.WHITE;
        btn.setImageTintList(ColorStateList.valueOf(tint));
        btn.setAlpha(isFav ? 1.0f : 0.8f);
    }

    /** Extrae la URL base del anime (sin el número de episodio al final). */
    private String getAnimeBaseUrl(String detailUrl) {
        return WatchedManager.getAnimeBaseUrl(detailUrl);
    }

    @Override
    public int getItemCount() {
        return animeList.size();
    }

    /**
     * Actualiza la lista completa de datos y refresca la vista
     */
    public void updateData(List<AnimeItem> newList) {
        List<AnimeItem> snapshot = newList == null ? new ArrayList<>() : new ArrayList<>(newList);
        animeList.clear();
        animeList.addAll(snapshot);
        notifyDataSetChanged();
    }

    public void updateList(List<AnimeItem> newList) {
        List<AnimeItem> snapshot = newList == null ? new ArrayList<>() : new ArrayList<>(newList);
        animeList.clear();
        animeList.addAll(snapshot);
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
        ImageButton btnMore;

        AnimeViewHolder(@NonNull View itemView) {
            super(itemView);
            ivThumbnail = itemView.findViewById(R.id.ivThumbnail);
            tvTitle     = itemView.findViewById(R.id.tvTitle);
            tvEpisode   = itemView.findViewById(R.id.tvEpisode);
            tvLatBadge  = itemView.findViewById(R.id.tvLatBadge);
            btnMore     = itemView.findViewById(R.id.btnMore);
        }
    }
}
