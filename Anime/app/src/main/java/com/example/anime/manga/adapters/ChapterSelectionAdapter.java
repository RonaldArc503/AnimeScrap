package com.example.anime.manga.adapters;

import android.graphics.Color;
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

public class ChapterSelectionAdapter extends RecyclerView.Adapter<ChapterSelectionAdapter.ViewHolder> {

    public interface OnChapterSelectedListener {
        void onChapterSelected(MangaChapter chapter);
    }

    private final List<MangaChapter> items = new ArrayList<>();
    private String currentChapterId;
    private final OnChapterSelectedListener listener;

    public ChapterSelectionAdapter(OnChapterSelectedListener listener) {
        this.listener = listener;
    }

    public void setData(List<MangaChapter> chapters, String currentChapterId) {
        this.items.clear();
        if (chapters != null) {
            this.items.addAll(chapters);
        }
        this.currentChapterId = currentChapterId;
        notifyDataSetChanged();
    }

    public int getPositionForChapterId(String chapterId) {
        if (chapterId == null) return -1;
        for (int i = 0; i < items.size(); i++) {
            if (chapterId.equals(items.get(i).getId())) {
                return i;
            }
        }
        return -1;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_reader_chapter_select, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        MangaChapter item = items.get(position);
        holder.bind(item, currentChapterId, listener);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final View root;
        private final TextView tvNumber;
        private final TextView tvLangBadge;
        private final TextView tvTitle;
        private final TextView tvMeta;
        private final TextView tvBadge;
        private final ImageView ivCheck;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            root = itemView.findViewById(R.id.layoutChapterItemRoot);
            tvNumber = itemView.findViewById(R.id.tvSelectChapterNumber);
            tvLangBadge = itemView.findViewById(R.id.tvSelectLangBadge);
            tvTitle = itemView.findViewById(R.id.tvSelectChapterTitle);
            tvMeta = itemView.findViewById(R.id.tvSelectChapterMeta);
            tvBadge = itemView.findViewById(R.id.tvCurrentBadge);
            ivCheck = itemView.findViewById(R.id.ivSelectChapterCheck);
        }

        void bind(MangaChapter item, String currentChapterId, OnChapterSelectedListener listener) {
            boolean isCurrent = item.getId() != null && item.getId().equals(currentChapterId);

            String chNum = item.getChapterNumber();
            tvNumber.setText("Capítulo " + (chNum != null && !chNum.isEmpty() ? chNum : "-"));

            if (tvLangBadge != null) {
                if (item.isFallbackEnglish() || "en".equalsIgnoreCase(item.getTranslatedLanguage())) {
                    tvLangBadge.setText("EN");
                    tvLangBadge.setTextColor(Color.parseColor("#FAB20D"));
                    tvLangBadge.setBackgroundResource(R.drawable.bg_badge_lang_en);
                } else {
                    tvLangBadge.setText("ES");
                    tvLangBadge.setTextColor(Color.parseColor("#C084FC"));
                    tvLangBadge.setBackgroundResource(R.drawable.bg_badge_lang_es);
                }
            }

            String title = item.getTitle();
            if (title != null && !title.trim().isEmpty()) {
                tvTitle.setText(title);
                tvTitle.setVisibility(View.VISIBLE);
            } else {
                tvTitle.setVisibility(View.GONE);
            }

            StringBuilder meta = new StringBuilder();
            if (item.getScanlationGroup() != null && !item.getScanlationGroup().isEmpty()) {
                meta.append(item.getScanlationGroup());
            }
            if (item.getPagesCount() > 0) {
                if (meta.length() > 0) meta.append(" • ");
                meta.append(item.getPagesCount()).append(" págs");
            }
            if (item.isExternal()) {
                if (meta.length() > 0) meta.append(" • ");
                meta.append("Externo");
            }
            tvMeta.setText(meta.toString());
            tvMeta.setVisibility(meta.length() > 0 ? View.VISIBLE : View.GONE);

            if (isCurrent) {
                root.setBackgroundColor(Color.parseColor("#2A1945"));
                tvNumber.setTextColor(Color.parseColor("#BB86FC"));
                tvBadge.setText("Leyendo");
                tvBadge.setVisibility(View.VISIBLE);
                ivCheck.setVisibility(View.VISIBLE);
            } else if (item.isRead()) {
                root.setBackgroundResource(android.R.color.transparent);
                tvNumber.setTextColor(Color.parseColor("#B0B0B0"));
                tvBadge.setText("✓ Leído");
                tvBadge.setVisibility(View.VISIBLE);
                ivCheck.setVisibility(View.GONE);
            } else {
                root.setBackgroundResource(android.R.color.transparent);
                tvNumber.setTextColor(Color.parseColor("#FFFFFF"));
                tvBadge.setVisibility(View.GONE);
                ivCheck.setVisibility(View.GONE);
            }

            root.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onChapterSelected(item);
                }
            });
        }
    }
}
