package com.example.anime.adapters;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;

import java.util.List;

/**
 * Adapter para el carousel de animes populares/destacados (ViewPager2).
 * Estilo Crunchyroll: imagen a pantalla completa, overlay degradado,
 * título + descripción abajo, sin botón "Ver Ahora".
 * El click en cualquier parte del banner abre el anime.
 */
public class CarouselBannerAdapter extends RecyclerView.Adapter<CarouselBannerAdapter.BannerViewHolder> {

    private static final int DOT_ACTIVE_W_DP  = 24;
    private static final int DOT_INACTIVE_W_DP = 7;
    private static final int DOT_H_DP          = 4;
    private static final int DOT_MARGIN_DP     = 3;
    private static final int DOT_ACTIVE_COLOR  = 0xFFFF6600;
    private static final int DOT_INACTIVE_COLOR = 0x55FFFFFF;

    private final Context  context;
    private final List<AnimeItem> animeList;
    private final OnBannerClickListener listener;

    // Página activa para pintar dots correctamente
    private int currentPosition = 0;

    public interface OnBannerClickListener {
        void onBannerClick(AnimeItem anime);
        // onWatchNowClick eliminado — ya no hay botón Ver Ahora
    }

    public CarouselBannerAdapter(Context context, List<AnimeItem> animeList,
                                 OnBannerClickListener listener) {
        this.context   = context;
        this.animeList = animeList;
        this.listener  = listener;
    }

    /** Llamar desde el PageChangeCallback del ViewPager2 para actualizar dots. */
    public void setCurrentPosition(int position) {
        if (this.currentPosition == position) return;
        this.currentPosition = position;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public BannerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context)
                .inflate(R.layout.item_carousel_banner, parent, false);
        return new BannerViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BannerViewHolder holder, int position) {
        if (animeList == null || animeList.isEmpty()) return;

        // Índice real usando módulo para el infinite scroll
        int realIndex = position % animeList.size();
        AnimeItem anime = animeList.get(realIndex);

        // ── Imagen ──────────────────────────────────────────────
        // Reduce zoom and align image to the left using a MATRIX scale
        holder.ivBanner.setScaleType(ImageView.ScaleType.MATRIX);

        Glide.with(context)
                .load(anime.getImagenUrl())
                .transition(DrawableTransitionOptions.withCrossFade(300))
                .placeholder(R.color.background_dark)
                .error(R.color.background_dark)
                .into(new com.bumptech.glide.request.target.CustomTarget<android.graphics.drawable.Drawable>() {
                    @Override
                    public void onResourceReady(@NonNull android.graphics.drawable.Drawable resource,
                                                @Nullable com.bumptech.glide.request.transition.Transition<? super android.graphics.drawable.Drawable> transition) {
                        holder.ivBanner.setImageDrawable(resource);
                        holder.ivBanner.post(() -> {
                            if (resource.getIntrinsicWidth() <= 0) return;
                            float vW = holder.ivBanner.getWidth();
                            float vH = holder.ivBanner.getHeight();
                            float dW = resource.getIntrinsicWidth();
                            float dH = resource.getIntrinsicHeight();

                            // Escala para cubrir exactamente el alto del contenedor
                            float scaleByHeight = vH / dH;
                            // Escala para cubrir exactamente el ancho del contenedor
                            float scaleByWidth  = vW / dW;

                            // Usar la escala por alto si la imagen es más ancha que el contenedor (banners panorámicos)

                            // Esto garantiza que no quede espacio arriba/abajo
                            float scale = (dW / dH > vW / vH) ? scaleByHeight : scaleByWidth;
                            float density = context.getResources().getDisplayMetrics().density; 
                            // Alinear al borde izquierdo, centrar verticalmente
                            float tx = -(450 * density); 
                            float ty = (vH - dH * scale) / 2f;
                            // Asegurar que no quede espacio arriba
                            if (ty > 0) ty = 0f;

                            android.graphics.Matrix matrix = new android.graphics.Matrix();
                            matrix.setScale(scale, scale);
                            matrix.postTranslate(tx, ty);
                            holder.ivBanner.setImageMatrix(matrix);
                        });
                    }

                    @Override
                    public void onLoadCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
                        holder.ivBanner.setImageDrawable(placeholder);
                    }
                });

        // ── Título ──────────────────────────────────────────────
        String title = anime.getTitulo() != null ? anime.getTitulo() : "";
        holder.tvBannerTitle.setText(title);

        // ── Descripción ─────────────────────────────────────────
        String desc = "";
        if (anime.getSinopsis() != null && !anime.getSinopsis().isEmpty()) {
            desc = anime.getSinopsis().length() > 100
                    ? anime.getSinopsis().substring(0, 100).trim() + "…"
                    : anime.getSinopsis();
        }
        holder.tvBannerDesc.setText(desc);
        holder.tvBannerDesc.setVisibility(desc.isEmpty() ? View.GONE : View.VISIBLE);

        // ── Badge de géneros (si el AnimeItem tiene géneros) ────
        String generos = buildGenreBadge(anime);
        if (!generos.isEmpty()) {
            holder.tvBannerGenres.setText(generos);
            holder.tvBannerGenres.setVisibility(View.VISIBLE);
        } else {
            holder.tvBannerGenres.setVisibility(View.GONE);
        }

        // ── Dots indicadores ────────────────────────────────────
        buildDots(holder.dotsContainer, realIndex);

        // ── Click en todo el banner ─────────────────────────────
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onBannerClick(anime);
        });
    }

    @Override
    public int getItemCount() {
        if (animeList == null || animeList.isEmpty()) return 0;
        return Integer.MAX_VALUE; // Infinite scroll
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private String buildGenreBadge(AnimeItem anime) {
        // Si AnimeItem tiene campo géneros úsalo; sino construimos algo a partir
        // del episodio o dejamos vacío para no mostrar nada forzado.
        if (anime.getEpisodio() != null && !anime.getEpisodio().isEmpty()) {
            // Mostrar el episodio como badge secundario si no hay géneros
            return anime.getEpisodio().toUpperCase();
        }
        return "";
    }

    private void buildDots(LinearLayout container, int realIndex) {
        container.removeAllViews();
        if (animeList == null || animeList.size() <= 1) return;

        float density = context.getResources().getDisplayMetrics().density;
        int dotH   = (int)(DOT_H_DP   * density);
        int margin = (int)(DOT_MARGIN_DP * density);

        int total = Math.min(animeList.size(), 8); // máximo 8 dots visibles
        int active = realIndex % total;

        for (int i = 0; i < total; i++) {
            boolean isActive = (i == active);
            int dotW = (int)((isActive ? DOT_ACTIVE_W_DP : DOT_INACTIVE_W_DP) * density);

            View dot = new View(context);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dotW, dotH);
            lp.setMargins(margin, 0, margin, 0);
            dot.setLayoutParams(lp);

            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.RECTANGLE);
            shape.setCornerRadius(dotH / 2f);
            shape.setColor(isActive ? DOT_ACTIVE_COLOR : DOT_INACTIVE_COLOR);
            dot.setBackground(shape);

            container.addView(dot);
        }
    }

    // ── ViewHolder ───────────────────────────────────────────────────────────

    public static class BannerViewHolder extends RecyclerView.ViewHolder {
        ImageView   ivBanner;
        TextView    tvBannerTitle;
        TextView    tvBannerDesc;
        TextView    tvBannerGenres;
        LinearLayout dotsContainer;

        public BannerViewHolder(@NonNull View itemView) {
            super(itemView);
            ivBanner       = itemView.findViewById(R.id.ivBanner);
            tvBannerTitle  = itemView.findViewById(R.id.tvBannerTitle);
            tvBannerDesc   = itemView.findViewById(R.id.tvBannerDesc);
            tvBannerGenres = itemView.findViewById(R.id.tvBannerGenres);
            dotsContainer  = itemView.findViewById(R.id.dotsContainer);
        }
    }
}