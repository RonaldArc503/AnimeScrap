package com.example.anime.manga.ui;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

import com.example.anime.R;
import com.example.anime.manga.managers.AnimeMangaLinkStore;
import com.example.anime.manga.models.AnimeMangaMatcher;
import com.example.anime.manga.models.MangaItem;

public final class AnimeMangaNavigator {
    private AnimeMangaNavigator() {}

    public static void open(Activity activity, String animeTitle, boolean chooseAgain) {
        if (AnimeMangaMatcher.normalize(animeTitle).isEmpty()) {
            Toast.makeText(activity, R.string.anime_manga_wait_title, Toast.LENGTH_SHORT).show();
            return;
        }
        MangaItem saved = new AnimeMangaLinkStore(activity).get(animeTitle);
        if (saved != null && !chooseAgain) {
            activity.startActivity(detailIntent(activity, saved));
            return;
        }
        Intent intent = new Intent(activity, MangaSearchActivity.class);
        intent.putExtra(MangaSearchActivity.EXTRA_ANIME_TITLE, animeTitle);
        intent.putExtra(MangaSearchActivity.EXTRA_CHOOSE_AGAIN, chooseAgain);
        activity.startActivity(intent);
    }

    static Intent detailIntent(Activity activity, MangaItem item) {
        return new Intent(activity, MangaDetailActivity.class)
                .putExtra("manga_id", item.getId())
                .putExtra("manga_title", item.getTitle())
                .putExtra("manga_cover", item.getCoverUrl());
    }
}
