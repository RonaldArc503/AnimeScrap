package com.example.anime.manga.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;
import com.example.anime.manga.models.MangaChapter;

import java.util.ArrayList;
import java.util.List;

public class MangaChapterAdapter extends RecyclerView.Adapter<MangaChapterAdapter.ViewHolder> {

    private final List<MangaChapter> items = new ArrayList<>();
    private final OnChapterClickListener listener;

    public interface OnChapterClickListener {
        void onChapterClick(MangaChapter chapter);
    }

    public MangaChapterAdapter(OnChapterClickListener listener) {
        this.listener = listener;
    }

    public void setItems(List<MangaChapter> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_manga_chapter, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        MangaChapter item = items.get(position);

        String chNum = item.getChapterNumber();
        if (chNum == null || chNum.isEmpty()) chNum = "-";
        holder.tvNumber.setText(chNum);

        String title = item.getTitle();
        if (title == null || title.isEmpty()) {
            title = "Capítulo " + chNum;
        }
        holder.tvTitle.setText(title);

        String source;
        switch (item.getSource()) {
            case MangaChapter.SOURCE_ONFMANGAS: source = "ONF Mangas"; break;
            case MangaChapter.SOURCE_LECTORMANGAS_LAT: source = "LectorMangasLat"; break;
            case MangaChapter.SOURCE_LECTORTMO: source = "LectorTmo"; break;
            case MangaChapter.SOURCE_MANGAFIRE: source = "MangaFire"; break;
            case MangaChapter.SOURCE_MANHUATOP: source = "ManhuaTop"; break;
            default: source = "Fuente externa";
        }
        StringBuilder sub = new StringBuilder(source);
        if (item.getScanlationGroup() != null) {
            sub.append(" • ").append(item.getScanlationGroup());
        }
        if (item.getPagesCount() > 0) {
            if (sub.length() > 0) sub.append(" • ");
            sub.append(item.getPagesCount()).append(" págs.");
        }
        if (item.isExternal()) {
            if (sub.length() > 0) sub.append(" • ");
            sub.append("MangaPlus ↗");
        }
        holder.tvScanlation.setText(sub.toString());

        if (item.isFallbackEnglish() || "en".equalsIgnoreCase(item.getTranslatedLanguage())) {
            holder.tvLangBadge.setText("EN");
            holder.tvLangBadge.setTextColor(android.graphics.Color.parseColor("#FAB20D"));
            holder.tvLangBadge.setBackgroundResource(R.drawable.bg_badge_lang_en);
        } else {
            holder.tvLangBadge.setText("ES");
            holder.tvLangBadge.setTextColor(android.graphics.Color.parseColor("#C084FC"));
            holder.tvLangBadge.setBackgroundResource(R.drawable.bg_badge_lang_es);
        }

        if (item.isRead()) {
            holder.tvReadBadge.setVisibility(View.VISIBLE);
        } else {
            holder.tvReadBadge.setVisibility(View.GONE);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onChapterClick(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvNumber;
        TextView tvTitle;
        TextView tvScanlation;
        TextView tvLangBadge;
        TextView tvReadBadge;
        ImageView ivExternalIcon;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvNumber = itemView.findViewById(R.id.tvChapterNumber);
            tvTitle = itemView.findViewById(R.id.tvChapterTitle);
            tvScanlation = itemView.findViewById(R.id.tvChapterScanlation);
            tvLangBadge = itemView.findViewById(R.id.tvLangBadge);
            tvReadBadge = itemView.findViewById(R.id.tvReadBadge);
            ivExternalIcon = itemView.findViewById(R.id.ivExternalIcon);
        }
    }
}
