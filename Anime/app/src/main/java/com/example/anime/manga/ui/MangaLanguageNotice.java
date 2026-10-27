package com.example.anime.manga.ui;

import android.app.Activity;
import android.content.Context;
import com.example.anime.R;

/** The language change is acknowledged once per manga, before changing chapter state. */
public final class MangaLanguageNotice {
    private MangaLanguageNotice() {}
    public static boolean needed(Context context, String mangaId, boolean english) {
        return english && !context.getSharedPreferences("manga_language_notice_v1", Context.MODE_PRIVATE)
                .getBoolean("english_" + mangaId, false);
    }
    public static void confirm(Activity activity, String mangaId, boolean english, Runnable proceed) {
        confirm(activity, mangaId, english, proceed, () -> {});
    }
    public static void confirm(Activity activity, String mangaId, boolean english, Runnable proceed, Runnable cancel) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (!needed(activity, mangaId, english)) { proceed.run(); return; }
        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(R.string.manga_english_notice_title)
                .setMessage(R.string.manga_english_notice_body)
                .setPositiveButton(R.string.manga_english_continue, (dialog, which) -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    activity.getSharedPreferences("manga_language_notice_v1", Context.MODE_PRIVATE).edit()
                            .putBoolean("english_" + mangaId, true).apply();
                    proceed.run();
                })
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> cancel.run())
                .setOnCancelListener(dialog -> cancel.run()).show();
    }
}
