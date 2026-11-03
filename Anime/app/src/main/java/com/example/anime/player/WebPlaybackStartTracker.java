package com.example.anime.player;

/** A restored position is not playback: require plausible advancement between live samples. */
final class WebPlaybackStartTracker {
    private double previous = Double.NaN;
    private long sampledAt;

    boolean observe(double seconds, boolean playing, long nowMs) {
        if (!playing || !Double.isFinite(seconds) || seconds < 0) {
            previous = Double.NaN;
            return false;
        }
        long elapsed = nowMs - sampledAt;
        double advance = seconds - previous;
        // Ignore restoration/seeks; allow normal playback speeds up to 4x.
        boolean advancing = Double.isFinite(previous) && elapsed >= 100 && advance > 0.05
                && advance <= elapsed / 1000.0 * 4 + 0.5;
        previous = seconds;
        sampledAt = nowMs;
        return advancing;
    }
}
