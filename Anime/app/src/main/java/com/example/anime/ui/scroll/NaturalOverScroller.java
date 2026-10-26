package com.example.anime.ui.scroll;

import android.content.Context;
import android.view.ViewConfiguration;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.widget.OverScroller;

/**
 * Keep AndroidX's native frame runner, cancellation, bounds and nested scrolling.
 * Some OEM OverScroller implementations ignore setFriction during fling. Use the
 * device's own default travel as a reference, then extend its braking distance
 * and time together with Android's spline, without multiplying release velocity.
 */
public final class NaturalOverScroller extends OverScroller {
    private final OverScroller reference;
    private final MotionInterpolator motion;
    private float frictionScale;
    private FlingProfile profile;
    private long startedAt;
    private float currentVelocity;
    private int directionX, directionY;

    public NaturalOverScroller(Context context, Interpolator normal, float friction) {
        this(context, new MotionInterpolator(normal), friction);
    }

    private NaturalOverScroller(Context context, MotionInterpolator motion, float friction) {
        super(context, motion);
        this.motion = motion;
        reference = new OverScroller(context);
        configureFriction(friction);
    }

    public void configureFriction(float friction) {
        frictionScale = friction / ViewConfiguration.getScrollFriction();
        setFriction(friction);
    }

    @Override public void fling(int x, int y, int vx, int vy, int minX, int maxX, int minY, int maxY) {
        fling(x, y, vx, vy, minX, maxX, minY, maxY, 0, 0);
    }

    @Override public void fling(int x, int y, int vx, int vy, int minX, int maxX, int minY, int maxY, int overX, int overY) {
        boolean horizontal = vx != 0 && vy == 0;
        boolean vertical = vy != 0 && vx == 0;
        boolean unlimited = horizontal ? minX == Integer.MIN_VALUE && maxX == Integer.MAX_VALUE
                : vertical && minY == Integer.MIN_VALUE && maxY == Integer.MAX_VALUE;
        if (!unlimited || overX != 0 || overY != 0) {
            clearProfile();
            super.fling(x, y, vx, vy, minX, maxX, minY, maxY, overX, overY);
            return;
        }
        // Match native flywheel only for an uninterrupted fling in the same axis.
        if (profile != null && !isFinished()) {
            if (horizontal && directionX == Integer.signum(vx)) vx += Math.round(currentVelocity) * directionX;
            if (vertical && directionY == Integer.signum(vy)) vy += Math.round(currentVelocity) * directionY;
        }
        reference.forceFinished(true); // The reference must never accumulate flywheel velocity.
        reference.fling(0, 0, vx, vy, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE);
        int travel = horizontal ? reference.getFinalX() : reference.getFinalY();
        int velocity = horizontal ? vx : vy;
        if (travel == 0) {
            clearProfile();
            super.fling(x, y, vx, vy, minX, maxX, minY, maxY, overX, overY);
            return;
        }
        profile = new FlingProfile(travel, velocity, frictionScale);
        motion.fling = true;
        startedAt = AnimationUtils.currentAnimationTimeMillis();
        currentVelocity = Math.abs((float) velocity);
        directionX = Integer.signum(vx); directionY = Integer.signum(vy);
        super.startScroll(x, y, horizontal ? profile.distance : 0, vertical ? profile.distance : 0, profile.durationMs);
    }

    @Override public boolean computeScrollOffset() {
        boolean running = super.computeScrollOffset();
        if (profile != null) {
            float fraction = (AnimationUtils.currentAnimationTimeMillis() - startedAt) / (float) profile.durationMs;
            currentVelocity = isFinished() ? 0 : Math.abs((float) profile.distance) * 1000f / profile.durationMs * FlingProfile.slope(fraction);
        }
        return running;
    }

    @Override public float getCurrVelocity() {
        return profile == null ? super.getCurrVelocity() : isFinished() ? 0 : currentVelocity;
    }

    @Override public void startScroll(int x, int y, int dx, int dy, int duration) {
        clearProfile(); super.startScroll(x, y, dx, dy, duration);
    }
    @Override public void startScroll(int x, int y, int dx, int dy) {
        clearProfile(); super.startScroll(x, y, dx, dy);
    }
    @Override public boolean springBack(int x, int y, int minX, int maxX, int minY, int maxY) {
        clearProfile(); return super.springBack(x, y, minX, maxX, minY, maxY);
    }
    @Override public void abortAnimation() { clearProfile(); super.abortAnimation(); }
    private void clearProfile() { profile = null; motion.fling = false; }

    private static final class MotionInterpolator implements Interpolator {
        private final Interpolator normal;
        private boolean fling;
        private final float viscousNormalization = 1 / viscous(1);
        private final float viscousOffset = 1 - viscousNormalization * viscous(1);
        MotionInterpolator(Interpolator normal) { this.normal = normal; }
        @Override public float getInterpolation(float input) {
            if (fling) return FlingProfile.position(input);
            if (normal != null) return normal.getInterpolation(input);
            // Same default viscous-fluid curve as Android; ordinary smooth-scrolls
            // keep their original curve and duration.
            float value = viscousNormalization * viscous(input);
            return value > 0 ? value + viscousOffset : value;
        }
        private static float viscous(float input) {
            float x = input * 8;
            if (x < 1) return x - (1 - (float) Math.exp(-x));
            return (float) (Math.exp(-1) + (1 - Math.exp(1 - x)) * (1 - Math.exp(-1)));
        }
    }
}
