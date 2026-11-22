package com.example.anime.offline;

import android.content.Context;
import androidx.appcompat.app.AlertDialog;
import com.example.anime.R;
import java.util.function.IntConsumer;

/** Choosing an audio track does not start work until the user confirms. */
public final class OfflineDownloadLanguageDialog {
    private OfflineDownloadLanguageDialog() {}

    public static AlertDialog show(Context context, String[] labels, int preferred, IntConsumer confirmed) {
        return show(context, context.getString(R.string.offline_choose_language), labels, preferred, confirmed);
    }
    public static AlertDialog show(Context context, String title, String[] labels, int preferred, IntConsumer confirmed) {
        int[] selected = {preferred};
        return new AlertDialog.Builder(context).setTitle(title)
                .setSingleChoiceItems(labels, preferred, (dialog, index) -> selected[0] = index)
                .setPositiveButton(R.string.offline_download_now, (dialog, which) -> confirmed.accept(selected[0]))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
