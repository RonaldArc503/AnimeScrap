package com.example.anime.feedback;

/** Pure decisions shared by the controller and regression tests. */
public final class FeedbackPolicy {
    public static final long FIVE_DAYS = 5L * 24 * 60 * 60 * 1000;
    public static final long SNOOZE_MS = 7L * 24 * 60 * 60 * 1000;
    private FeedbackPolicy() { }
    public static boolean isUpdate(long previous, long installed, long firstInstall, long lastUpdate) {
        return previous > 0 ? installed > previous : lastUpdate > firstInstall;
    }
    public static boolean eligible(long now, long created, boolean activity, long pendingVersion,
                                   long installed, long answered, long skipped, long snoozedUntil) {
        return created > 0 && now > created && now - created > FIVE_DAYS && activity
                && pendingVersion == installed && installed > answered && installed != skipped
                && now >= snoozedUntil;
    }
    public static String documentId(String uid, long code) { return uid + "_" + code; }
}
