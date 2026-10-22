package com.example.anime.player;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;

/** Evita que un botón recién mostrado capture el segundo toque de un doble tap. */
public final class EpisodePlayerControlsLayout extends ConstraintLayout {
    interface DoubleTapInterceptor {
        boolean shouldIntercept(MotionEvent event);
    }

    private DoubleTapInterceptor doubleTapInterceptor;

    public EpisodePlayerControlsLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    void setDoubleTapInterceptor(@Nullable DoubleTapInterceptor interceptor) {
        doubleTapInterceptor = interceptor;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (doubleTapInterceptor != null && doubleTapInterceptor.shouldIntercept(event)) {
            return true;
        }
        return super.onInterceptTouchEvent(event);
    }
}
