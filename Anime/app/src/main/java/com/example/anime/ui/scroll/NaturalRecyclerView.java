package com.example.anime.ui.scroll;

import android.content.Context;
import android.util.AttributeSet;
import android.view.ViewConfiguration;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.ScrollFrictionCompat;

/** Native touch handling and fling physics, with one shared friction setting. */
public class NaturalRecyclerView extends RecyclerView {
    public NaturalRecyclerView(@NonNull Context context) { this(context, null); }
    public NaturalRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, androidx.recyclerview.R.attr.recyclerViewStyle);
    }
    public NaturalRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs, int style) {
        super(context, attrs, style);
        ScrollFrictionCompat.prepare(this, ScrollPhysics.friction());
    }

    @Override public boolean dispatchNestedPreFling(float velocityX, float velocityY) {
        boolean consumed = super.dispatchNestedPreFling(velocityX, velocityY);
        if (!consumed) {
            // This hook runs after fling's native min-velocity/layout checks and
            // the parent's veto, but before ViewFlinger calculates its trajectory.
            // SnapHelper/pagers retain their own settling and default fallback.
            ScrollFrictionCompat.prepare(this, getOnFlingListener() == null
                    ? ScrollPhysics.friction() : ViewConfiguration.getScrollFriction());
        }
        return consumed;
    }
}
