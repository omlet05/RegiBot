package com.juancavr6.regibot.executor;

import android.graphics.Path;

/**
 * Pure-Java geometry builder for straight and curveball (spin) throws.
 * Keeps wind-up control points strictly left of the Fast Catch drawer hold
 * position (0.775w, 0.909h) so finger 2 never conflicts with finger 1.
 */
public final class ThrowPathBuilder {

    public static final float FAST_CATCH_DRAWER_HOLD_X_RATIO = 0.775f;
    public static final float FAST_CATCH_DRAWER_Y_RATIO = 0.909f;
    public static final float WINDUP_MAX_X_RATIO = 0.68f;
    public static final float WINDUP_MIN_X_RATIO = 0.06f;
    public static final float RELEASE_MAX_X_RATIO = 0.88f;

    public static final long MIN_THROW_DURATION_MS = 100L;
    public static final long MIN_CURVEBALL_DURATION_MS = 320L;
    public static final long CURVEBALL_EXTRA_DURATION_MS = 180L;
    public static final long FAST_CATCH_POST_RELEASE_HOLD_MS = 550L;

    private ThrowPathBuilder() {}

    public static final class ThrowSpec {
        public final boolean curveball;
        public final long durationMs;
        public final float startX;
        public final float startY;
        public final float finalX;
        public final float finalY;

        // Wind-up segment 1 (start -> left -> top)
        public final float w1c1x, w1c1y;
        public final float w1c2x, w1c2y;
        public final float w1ex, w1ey;

        // Wind-up segment 2 (top -> right -> bottom-right exit)
        public final float w2c1x, w2c1y;
        public final float w2c2x, w2c2y;
        public final float w2ex, w2ey;

        // Curved release segment (exit -> right sweep -> target)
        public final float rc1x, rc1y;
        public final float rc2x, rc2y;

        ThrowSpec(boolean curveball, long durationMs,
                  float startX, float startY, float finalX, float finalY,
                  float w1c1x, float w1c1y, float w1c2x, float w1c2y, float w1ex, float w1ey,
                  float w2c1x, float w2c1y, float w2c2x, float w2c2y, float w2ex, float w2ey,
                  float rc1x, float rc1y, float rc2x, float rc2y) {
            this.curveball = curveball;
            this.durationMs = durationMs;
            this.startX = startX;
            this.startY = startY;
            this.finalX = finalX;
            this.finalY = finalY;
            this.w1c1x = w1c1x;
            this.w1c1y = w1c1y;
            this.w1c2x = w1c2x;
            this.w1c2y = w1c2y;
            this.w1ex = w1ex;
            this.w1ey = w1ey;
            this.w2c1x = w2c1x;
            this.w2c1y = w2c1y;
            this.w2c2x = w2c2x;
            this.w2c2y = w2c2y;
            this.w2ex = w2ex;
            this.w2ey = w2ey;
            this.rc1x = rc1x;
            this.rc1y = rc1y;
            this.rc2x = rc2x;
            this.rc2y = rc2y;
        }

        /** Maximum X coordinate reached by any wind-up point (used to verify Fast Catch clearance). */
        public float maxWindupX() {
            float max = startX;
            max = Math.max(max, w1c1x);
            max = Math.max(max, w1c2x);
            max = Math.max(max, w1ex);
            max = Math.max(max, w2c1x);
            max = Math.max(max, w2c2x);
            max = Math.max(max, w2ex);
            return max;
        }
    }

    /**
     * Scales throw duration cleanly when curveball is enabled so the spin loop
     * plus curved release is never compressed into a tiny swipe that Unity drops.
     */
    public static long computeDurationMs(long baseDurationMs, boolean curveball) {
        long clampedBase = Math.max(MIN_THROW_DURATION_MS, baseDurationMs);
        if (!curveball) {
            return clampedBase;
        }
        return Math.max(MIN_CURVEBALL_DURATION_MS, clampedBase + CURVEBALL_EXTRA_DURATION_MS);
    }

    /** Computes how long finger 1 must hold the Fast Catch drawer after starting phase 2. */
    public static long computeFastCatchHoldDurationMs(long throwStartMs, long effectiveThrowDurationMs) {
        return throwStartMs + effectiveThrowDurationMs + FAST_CATCH_POST_RELEASE_HOLD_MS;
    }

    /**
     * Builds a pure-Java throw specification without touching Android framework classes.
     */
    public static ThrowSpec buildSpec(float startX, float startY,
                                      float finalX, float finalY,
                                      int screenWidth, int screenHeight,
                                      long baseDurationMs,
                                      boolean curveball) {
        long duration = computeDurationMs(baseDurationMs, curveball);
        if (!curveball) {
            return new ThrowSpec(false, duration,
                    startX, startY, finalX, finalY,
                    startX, startY, startX, startY, startX, startY,
                    startX, startY, startX, startY, startX, startY,
                    finalX, finalY, finalX, finalY);
        }

        float w = Math.max(1f, screenWidth);
        float h = Math.max(1f, screenHeight);
        float minWindupX = w * WINDUP_MIN_X_RATIO;
        float maxWindupX = w * WINDUP_MAX_X_RATIO;
        float maxReleaseX = w * RELEASE_MAX_X_RATIO;

        // Clockwise wind-up radius (~0.10w) clamped to stay strictly clear of Fast Catch drawer (0.775w)
        float radius = clamp(w * 0.10f, w * 0.08f, w * 0.12f);

        // Segment 1: start -> left -> top of clockwise loop
        float w1c1x = clamp(startX - radius, minWindupX, maxWindupX);
        float w1c1y = clamp(startY, h * 0.50f, h * 0.96f);
        float w1c2x = clamp(startX - radius, minWindupX, maxWindupX);
        float w1c2y = clamp(startY - radius * 1.35f, h * 0.50f, h * 0.95f);
        float w1ex = clamp(startX + radius * 0.15f, minWindupX, maxWindupX);
        float w1ey = w1c2y;

        // Segment 2: top -> right side -> bottom-right release pivot (stays <= 0.68w)
        float w2c1x = clamp(startX + radius * 1.05f, minWindupX, maxWindupX);
        float w2c1y = w1ey;
        float w2c2x = clamp(startX + radius * 0.90f, minWindupX, maxWindupX);
        float w2c2y = clamp(startY - radius * 0.15f, h * 0.50f, h * 0.95f);
        float w2ex = clamp(startX + radius * 0.15f, minWindupX, maxWindupX);
        float w2ey = clamp(startY - radius * 0.25f, h * 0.50f, h * 0.95f);

        // Segment 3: real clockwise (CW) curveball release calibrated on 2-phase full-speed
        // screenrecord (curve2_a.png & curve3_sheet.png at 54%/180ms ~7 px/ms):
        //   - lead=-0.05w -> crossed target plane at x=0.80w (curve2_a.png)
        //   - lead=-0.32w -> crossed target plane at x=0.56w (curve3_sheet.png: 0.16w -> 0.33w -> 0.56w)
        // Setting lead=-0.36w brings the arc dead-center onto x=0.50w.
        float releaseLeadX = -w * 0.36f;
        float releaseEndX = clamp(finalX + releaseLeadX, minWindupX, maxReleaseX);
        float dx = releaseEndX - w2ex;
        float dy = finalY - w2ey;
        float rc1x = clamp(w2ex + dx * 0.35f, minWindupX, maxWindupX);
        float rc1y = clamp(w2ey + dy * 0.35f, 40f, h * 0.78f);
        float rc2x = clamp(w2ex + dx * 0.75f, minWindupX, maxReleaseX);
        float rc2y = clamp(w2ey + dy * 0.75f, 40f, h * 0.75f);

        return new ThrowSpec(true, duration,
                startX, startY, releaseEndX, finalY,
                w1c1x, w1c1y, w1c2x, w1c2y, w1ex, w1ey,
                w2c1x, w2c1y, w2c2x, w2c2y, w2ex, w2ey,
                rc1x, rc1y, rc2x, rc2y);
    }

    /** Converts a ThrowSpec into an Android Path for GestureDescription. */
    public static Path buildPath(ThrowSpec spec) {
        Path path = new Path();
        path.moveTo(spec.startX, spec.startY);
        if (!spec.curveball) {
            path.lineTo(spec.finalX, spec.finalY);
            return path;
        }
        path.cubicTo(spec.w1c1x, spec.w1c1y, spec.w1c2x, spec.w1c2y, spec.w1ex, spec.w1ey);
        path.cubicTo(spec.w2c1x, spec.w2c1y, spec.w2c2x, spec.w2c2y, spec.w2ex, spec.w2ey);
        path.cubicTo(spec.rc1x, spec.rc1y, spec.rc2x, spec.rc2y, spec.finalX, spec.finalY);
        return path;
    }

    /**
     * Phase 1 of a 2-phase curveball (clockwise spin loop only). Chaining with
     * {@link #buildReleasePath(ThrowSpec)} via continueStroke() lets the release fly at full
     * straight-throw velocity (~7 px/ms) instead of being slowed down by the wind-up arc length.
     */
    public static Path buildSpinPath(ThrowSpec spec) {
        Path path = new Path();
        path.moveTo(spec.startX, spec.startY);
        path.cubicTo(spec.w1c1x, spec.w1c1y, spec.w1c2x, spec.w1c2y, spec.w1ex, spec.w1ey);
        path.cubicTo(spec.w2c1x, spec.w2c1y, spec.w2c2x, spec.w2c2y, spec.w2ex, spec.w2ey);
        return path;
    }

    /**
     * Phase 2 of a 2-phase curveball (release segment starting cleanly at the end of the spin loop).
     */
    public static Path buildReleasePath(ThrowSpec spec) {
        Path path = new Path();
        path.moveTo(spec.w2ex, spec.w2ey);
        path.cubicTo(spec.rc1x, spec.rc1y, spec.rc2x, spec.rc2y, spec.finalX, spec.finalY);
        return path;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
