package com.example.anime.calendar;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import java.util.function.IntConsumer;

/** Pull feedback belongs to the container, so even days without emissions can be navigated. */
public final class CalendarDaySwipeLayout extends FrameLayout {
    private final CalendarEdgeGesture gesture;
    private final float slop;
    private final float feedbackDistance;
    private RecyclerView list;
    private TextView hint;
    private IntConsumer listener;
    private boolean available, dragging, settling;
    private String previous, next;

    public CalendarDaySwipeLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        gesture = new CalendarEdgeGesture(88 * density);
        feedbackDistance = 24 * density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    public void bind(RecyclerView list, TextView hint, IntConsumer listener) {
        this.list = list; this.hint = hint; this.listener = listener;
    }

    public void setDays(String previous, String next) { this.previous = previous; this.next = next; }
    public void setAvailable(boolean available) { this.available = available; }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (!available || list == null || settling) return false;
        if (event.getPointerCount() != 1) { gesture.cancel(); return false; }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                gesture.begin(event.getX(), event.getY(), event.getEventTime(),
                        !list.canScrollVertically(-1), !list.canScrollVertically(1),
                        list.getScrollState() == RecyclerView.SCROLL_STATE_IDLE);
                dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                float progress = gesture.move(event.getX(), event.getY());
                if (progress * 88 * getResources().getDisplayMetrics().density > slop) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                gesture.cancel();
                break;
        }
        return false;
    }

    // RecyclerView normally reserves the whole drag. Keep observing until an edge pull is claimed.
    @Override public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) { }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!available || settling) return true;
        if (event.getPointerCount() != 1) { reset(); return true; }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_MOVE:
                float progress = gesture.move(event.getX(), event.getY());
                if (progress * 88 * getResources().getDisplayMetrics().density > slop) dragging = true;
                showFeedback(progress);
                return true;
            case MotionEvent.ACTION_UP:
                int direction = gesture.release(event.getEventTime());
                reset();
                if (dragging && direction != 0 && listener != null) {
                    settling = true;
                    listener.accept(direction);
                    postDelayed(unlock, 240);
                }
                dragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                reset(); dragging = false;
                return true;
            default: return true;
        }
    }

    private final Runnable unlock = () -> settling = false;

    private void showFeedback(float progress) {
        int direction = gesture.direction();
        list.setTranslationY(-direction * feedbackDistance * progress);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) hint.getLayoutParams();
        int gravity = (direction < 0 ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        if (params.gravity != gravity) { params.gravity = gravity; hint.setLayoutParams(params); }
        String message = (progress >= 1 ? "Suelta para ir a " : "Desliza para ir a ")
                + (direction < 0 ? previous : next);
        if (!android.text.TextUtils.equals(hint.getText(), message)) hint.setText(message);
        hint.setAlpha(progress);
        hint.setVisibility(progress > 0 ? VISIBLE : GONE);
    }

    public void reset() {
        gesture.cancel();
        if (list != null && list.getTranslationY() != 0) list.animate().translationY(0).setDuration(150).start();
        if (hint != null) hint.setVisibility(GONE);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(unlock);
        settling = false;
        if (list != null) { list.animate().cancel(); list.setTranslationY(0); }
        super.onDetachedFromWindow();
    }
}
