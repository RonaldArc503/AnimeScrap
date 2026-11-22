package com.example.anime.offline;

import android.content.Context;
import androidx.appcompat.app.AlertDialog;
import com.example.anime.R;
import java.util.function.IntConsumer;

public final class OfflineRetentionDialog {
    private OfflineRetentionDialog() {}
    public static AlertDialog show(Context context, int days, IntConsumer saved) {
        int[] selected = {days == 7 ? 0 : 1};
        return new AlertDialog.Builder(context).setTitle(R.string.offline_retention_title)
                .setSingleChoiceItems(new String[]{context.getString(R.string.offline_one_week), context.getString(R.string.offline_two_weeks)},
                        selected[0], (dialog, which) -> selected[0] = which)
                .setPositiveButton(R.string.offline_save, (dialog, which) -> saved.accept(selected[0] == 0 ? 7 : 14))
                .setNegativeButton(android.R.string.cancel, null).show();
    }
}
