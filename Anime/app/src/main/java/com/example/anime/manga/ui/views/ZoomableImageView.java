package com.example.anime.manga.ui.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

public class ZoomableImageView extends AppCompatImageView {

    public interface OnTapListener {
        void onTap(float x, float width);
    }

    private static final float MIN_SCALE = 1.0f;
    private static final float MAX_SCALE = 4.0f;
    private static final float DOUBLE_TAP_SCALE = 2.4f;

    private final Matrix currentMatrix = new Matrix();
    private final float[] matrixValues = new float[9];

    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;
    private OnTapListener tapListener;

    private float baseScale = 1.0f;
    private float currentScaleFactor = 1.0f;
    private boolean isMatrixInitialized = false;
    private ValueAnimator zoomAnimator;

    public ZoomableImageView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public ZoomableImageView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ZoomableImageView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setScaleType(ScaleType.MATRIX);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(@NonNull ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                float newScale = currentScaleFactor * factor;

                if (newScale < 0.85f) {
                    newScale = 0.85f;
                    factor = newScale / currentScaleFactor;
                } else if (newScale > MAX_SCALE) {
                    newScale = MAX_SCALE;
                    factor = newScale / currentScaleFactor;
                }

                currentScaleFactor = newScale;
                currentMatrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                checkBoundsAndApply();

                if (currentScaleFactor > 1.05f) {
                    disallowParentIntercept(true);
                }
                return true;
            }

            @Override
            public void onScaleEnd(@NonNull ScaleGestureDetector detector) {
                if (currentScaleFactor < MIN_SCALE) {
                    animateZoomTo(MIN_SCALE, getWidth() / 2f, getHeight() / 2f);
                }
            }
        });

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                if (tapListener != null) {
                    tapListener.onTap(e.getX(), getWidth());
                } else {
                    performClick();
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(@NonNull MotionEvent e) {
                if (currentScaleFactor > 1.15f) {
                    animateZoomTo(MIN_SCALE, e.getX(), e.getY());
                } else {
                    animateZoomTo(DOUBLE_TAP_SCALE, e.getX(), e.getY());
                }
                return true;
            }

            @Override
            public boolean onScroll(@Nullable MotionEvent e1, @NonNull MotionEvent e2, float distanceX, float distanceY) {
                if (currentScaleFactor > 1.05f) {
                    disallowParentIntercept(true);
                    currentMatrix.postTranslate(-distanceX, -distanceY);
                    checkBoundsAndApply();
                    return true;
                }
                return false;
            }
        });
    }

    public void setOnTapListener(OnTapListener listener) {
        this.tapListener = listener;
    }

    public boolean isZoomed() {
        return currentScaleFactor > 1.05f;
    }

    public void resetZoom(boolean animated) {
        if (animated && currentScaleFactor > 1.05f) {
            animateZoomTo(MIN_SCALE, getWidth() / 2f, getHeight() / 2f);
        } else {
            fitImageToCenter();
        }
    }

    private void disallowParentIntercept(boolean disallow) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(disallow);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getDrawable() == null) {
            return super.onTouchEvent(event);
        }

        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);

        int action = event.getActionMasked();
        int pointerCount = event.getPointerCount();

        if (action == MotionEvent.ACTION_DOWN) {
            if (zoomAnimator != null && zoomAnimator.isRunning()) {
                zoomAnimator.cancel();
            }
            if (isZoomed()) {
                disallowParentIntercept(true);
            }
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            disallowParentIntercept(true);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (currentScaleFactor <= 1.05f) {
                if (currentScaleFactor != 1.0f) {
                    fitImageToCenter();
                }
                disallowParentIntercept(false);
            }
        }

        if (isZoomed() || pointerCount > 1) {
            return true;
        }

        return super.onTouchEvent(event) || true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        Drawable d = getDrawable();
        if (d != null && d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0) {
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int heightMode = MeasureSpec.getMode(heightMeasureSpec);
            int widthSize = MeasureSpec.getSize(widthMeasureSpec);
            int heightSize = MeasureSpec.getSize(heightMeasureSpec);

            if (heightMode != MeasureSpec.EXACTLY && widthMode == MeasureSpec.EXACTLY) {
                int calculatedHeight = (int) Math.ceil((float) widthSize * d.getIntrinsicHeight() / d.getIntrinsicWidth());
                if (heightMode == MeasureSpec.AT_MOST) {
                    calculatedHeight = Math.min(calculatedHeight, heightSize);
                }
                setMeasuredDimension(widthSize, calculatedHeight);
                return;
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            fitImageToCenter();
        }
    }

    @Override
    public void setImageDrawable(@Nullable Drawable drawable) {
        super.setImageDrawable(drawable);
        if (getWidth() > 0 && getHeight() > 0) {
            fitImageToCenter();
        } else {
            isMatrixInitialized = false;
        }
    }

    private void fitImageToCenter() {
        Drawable drawable = getDrawable();
        int viewWidth = getWidth();
        int viewHeight = getHeight();

        if (drawable == null || viewWidth <= 0 || viewHeight <= 0) {
            return;
        }

        int drawableWidth = drawable.getIntrinsicWidth();
        int drawableHeight = drawable.getIntrinsicHeight();

        if (drawableWidth <= 0 || drawableHeight <= 0) {
            return;
        }

        float scaleX = (float) viewWidth / drawableWidth;
        float scaleY = (float) viewHeight / drawableHeight;
        baseScale = Math.min(scaleX, scaleY);
        currentScaleFactor = 1.0f;

        float scaledWidth = drawableWidth * baseScale;
        float scaledHeight = drawableHeight * baseScale;
        float dx = (viewWidth - scaledWidth) / 2f;
        float dy = (viewHeight - scaledHeight) / 2f;

        currentMatrix.reset();
        currentMatrix.postScale(baseScale, baseScale);
        currentMatrix.postTranslate(dx, dy);

        setImageMatrix(currentMatrix);
        isMatrixInitialized = true;
        disallowParentIntercept(false);
    }

    private void checkBoundsAndApply() {
        Drawable drawable = getDrawable();
        if (drawable == null) return;

        int viewWidth = getWidth();
        int viewHeight = getHeight();
        if (viewWidth <= 0 || viewHeight <= 0) return;

        RectF rect = new RectF(0, 0, drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight());
        currentMatrix.mapRect(rect);

        float deltaX = 0f;
        float deltaY = 0f;

        if (rect.width() <= viewWidth) {
            deltaX = (viewWidth - rect.width()) / 2f - rect.left;
        } else {
            if (rect.left > 0) {
                deltaX = -rect.left;
            } else if (rect.right < viewWidth) {
                deltaX = viewWidth - rect.right;
            }
        }

        if (rect.height() <= viewHeight) {
            deltaY = (viewHeight - rect.height()) / 2f - rect.top;
        } else {
            if (rect.top > 0) {
                deltaY = -rect.top;
            } else if (rect.bottom < viewHeight) {
                deltaY = viewHeight - rect.bottom;
            }
        }

        currentMatrix.postTranslate(deltaX, deltaY);
        setImageMatrix(currentMatrix);
    }

    private void animateZoomTo(float targetScaleFactor, float focusX, float focusY) {
        if (zoomAnimator != null && zoomAnimator.isRunning()) {
            zoomAnimator.cancel();
        }

        final float startScaleFactor = currentScaleFactor;
        zoomAnimator = ValueAnimator.ofFloat(startScaleFactor, targetScaleFactor);
        zoomAnimator.setDuration(240);
        zoomAnimator.setInterpolator(new DecelerateInterpolator());

        zoomAnimator.addUpdateListener(animation -> {
            float val = (float) animation.getAnimatedValue();
            float stepFactor = val / currentScaleFactor;
            currentScaleFactor = val;

            currentMatrix.postScale(stepFactor, stepFactor, focusX, focusY);
            checkBoundsAndApply();
        });

        zoomAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                // do nothing
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (targetScaleFactor <= 1.05f) {
                    fitImageToCenter();
                    disallowParentIntercept(false);
                } else {
                    disallowParentIntercept(true);
                }
            }
        });

        zoomAnimator.start();
    }
}
