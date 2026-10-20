package com.example.anime.data.sync;

import android.content.Context;

/** Account-scoped marker separating playback recorded before and after a full reset. */
public final class PlaybackResetState {
    private static final String PREFS = "playback_reset_state";
    private static final String KEY_PREFIX = "generation_";

    private PlaybackResetState() {}

    public static String get(Context context, String uid) {
        if (uid == null || uid.isEmpty()) return "";
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_PREFIX + uid, "");
    }

    public static void set(Context context, String uid, String generation) {
        if (uid == null || uid.isEmpty()) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_PREFIX + uid, generation == null ? "" : generation)
                .commit();
    }
}
