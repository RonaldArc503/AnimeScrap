package com.example.anime.ui.scroll;

import android.content.Context;
import android.util.AttributeSet;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import java.lang.reflect.Field;

/** Same AndroidX touch/nested scrolling, with friction applied once at creation. */
public class NaturalNestedScrollView extends NestedScrollView {
    // AndroidX is app-owned code, not an Android framework/hidden-API field.
    // Keep the field in R8 and verify it in device tests when upgrading AndroidX.
    private static final Field SCROLLER = findScroller();

    public NaturalNestedScrollView(@NonNull Context context) { this(context, null); }
    public NaturalNestedScrollView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, androidx.core.R.attr.nestedScrollViewStyle);
    }
    public NaturalNestedScrollView(@NonNull Context context, @Nullable AttributeSet attrs, int style) {
        super(context, attrs, style);
        if (SCROLLER != null) {
            try {
                SCROLLER.set(this, new NaturalOverScroller(context, (android.view.animation.Interpolator) null, ScrollPhysics.friction()));
            } catch (IllegalAccessException | RuntimeException error) {
                Log.w("ScrollPhysics", "Using default NestedScrollView friction", error);
            }
        }
    }

    private static Field findScroller() {
        try {
            Field field = NestedScrollView.class.getDeclaredField("mScroller");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w("ScrollPhysics", "Using default NestedScrollView friction", error);
            return null;
        }
    }
}
