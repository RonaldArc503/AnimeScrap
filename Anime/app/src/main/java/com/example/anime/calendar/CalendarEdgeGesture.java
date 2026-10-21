package com.example.anime.calendar;

/** Deliberate extra drag starting at a resting edge; flings never select another day. */
public final class CalendarEdgeGesture {
    private final float threshold;
    private float x, y, distance;
    private long startedAt;
    private boolean top, bottom, active;
    private int direction;

    public CalendarEdgeGesture(float threshold) { this.threshold = threshold; }

    public void begin(float x, float y, long time, boolean top, boolean bottom, boolean resting) {
        this.x = x; this.y = y; startedAt = time;
        this.top = top; this.bottom = bottom; active = resting;
        distance = 0; direction = 0;
    }

    public float move(float x, float y) {
        float dx = Math.abs(x - this.x), dy = y - this.y;
        if (!active) return 0;
        if (dx > threshold / 4 && dx > Math.abs(dy)) { cancel(); return 0; }
        direction = dy > 0 && top ? -1 : dy < 0 && bottom ? 1 : 0;
        distance = direction != 0 && Math.abs(dy) > dx * 1.5f ? Math.abs(dy) : 0;
        return Math.min(1f, distance / threshold);
    }

    public int direction() { return direction; }
    public int release(long time) {
        int result = active && distance >= threshold && time - startedAt >= 180 ? direction : 0;
        cancel();
        return result;
    }
    public void cancel() { active = false; distance = 0; direction = 0; }
}
