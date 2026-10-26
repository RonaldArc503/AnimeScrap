package com.example.anime.ui.scroll;

/** Android's spline geometry, independent of device density and frame rate. */
public final class FlingProfile {
    private static final double RATE = Math.log(.78) / Math.log(.9);
    private static final double INITIAL_SLOPE = .5 / .175;
    public final int distance;
    public final int durationMs;

    public FlingProfile(int nativeDistance, int velocity, float frictionScale) {
        if (velocity == 0 || frictionScale <= 0 || !Float.isFinite(frictionScale)) {
            throw new IllegalArgumentException("A fling needs velocity and positive finite friction");
        }
        double travel = nativeDistance * Math.pow(frictionScale, -1 / (RATE - 1));
        distance = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, Math.round(travel)));
        // Spline slope at release is 1 / .35. Extend distance and duration together,
        // so the initial derivative remains the measured finger velocity.
        durationMs = (int) Math.max(1, Math.min(Integer.MAX_VALUE,
                Math.round(Math.abs((double) distance / velocity) * INITIAL_SLOPE * 1000)));
    }

    public static float position(float time) {
        if (time <= 0) return 0;
        if (time >= 1) return 1;
        double t = parameter(time);
        return (float) (1.5 * t - .5 * t * t * t);
    }

    public static float slope(float time) {
        if (time <= 0) return (float) INITIAL_SLOPE;
        if (time >= 1) return 0;
        double t = parameter(time), inverse = 1 - t;
        double dx = 3 * inverse * inverse * .175 + 6 * inverse * t * (.35 - .175) + 3 * t * t * (1 - .35);
        return (float) ((1.5 - 1.5 * t * t) / dx);
    }

    private static double parameter(float time) {
        double low = 0, high = 1, t = time;
        for (int i = 0; i < 18; i++) {
            t = (low + high) * .5;
            double inverse = 1 - t;
            double x = 3 * inverse * inverse * t * .175 + 3 * inverse * t * t * .35 + t * t * t;
            if (x < time) low = t; else high = t;
        }
        return t;
    }
}
