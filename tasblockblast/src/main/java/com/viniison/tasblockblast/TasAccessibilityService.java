package com.viniison.tasblockblast;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.accessibility.AccessibilityEvent;

/**
 * Ultra-fast, zero-overshoot Android AccessibilityService touch engine.
 *
 * Uses eased micro-settle drag paths so Block Blast pieces stop dead-center over
 * the target 8x8 cell even during 50ms Ludicrous TAS swipes, plus optional API 26+
 * StrokeDescription(willContinue=true) closed-loop hold-and-calibrate gestures.
 */
public final class TasAccessibilityService extends AccessibilityService {

    public interface DragCallback {
        void onFinished(boolean completed);
    }

    public interface HoldCalibrateCallback {
        /**
         * Called while the finger is actively held at (holdX, holdY).
         * Return float[]{finalFingerX, finalFingerY} to finish dropping the piece,
         * or null to release at current hold position.
         */
        float[] onHoldMeasure(float holdX, float holdY);
        void onDone(boolean completed);
    }

    private static volatile TasAccessibilityService instance;
    private HandlerThread gestureThread;
    private Handler gestureHandler;

    public static TasAccessibilityService getInstance() {
        return instance;
    }

    public static boolean isConnected() {
        return instance != null;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        if (gestureThread == null) {
            gestureThread = new HandlerThread("TasGestureThread");
            gestureThread.start();
            gestureHandler = new Handler(gestureThread.getLooper());
        }
        instance = this;
        TasStateBus.log("Serviço de Acessibilidade TAS conectado e pronto!");
        TasStateBus.notifyChanged();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Not needed for gesture injection
    }

    @Override
    public void onInterrupt() {
        TasStateBus.log("Acessibilidade TAS interrompida pelo sistema.");
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        if (gestureThread != null) {
            try { gestureThread.quitSafely(); } catch (Throwable ignored) {}
            gestureThread = null;
            gestureHandler = null;
        }
        TasStateBus.notifyChanged();
        super.onDestroy();
    }

    /**
     * Performs a precision drag-and-drop gesture with:
     * 1. Initial grab lock (0.5px micro-hold at start so Block Blast always registers grab)
     * 2. Fast cubic-eased travel toward destination
     * 3. Micro-settle deceleration right over (endX, endY) eliminating fling inertia!
     */
    public boolean performPrecisionDrag(float startX, float startY, float endX, float endY,
                                        int durationMs, DragCallback callback) {
        int clampedDur = Math.max(42, Math.min(500, durationMs));
        Path path = buildZeroOvershootPath(startX, startY, endX, endY);

        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, clampedDur, false);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(stroke)
                .build();

        return dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                if (callback != null) callback.onFinished(true);
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                if (callback != null) callback.onFinished(false);
            }
        }, gestureHandler);
    }

    /**
     * Closed-loop hold-and-measure drag using StrokeDescription.continueStroke() (API 26+):
     * Grabs piece -> drags to (probeX, probeY) and holds finger down -> invokes onHoldMeasure()
     * so MediaProjection measures exact lifted piece position -> continues straight to final target!
     */
    public boolean performCalibratingDrag(float startX, float startY, float probeX, float probeY,
                                          int approachMs, HoldCalibrateCallback callback) {
        int dur1 = Math.max(65, Math.min(220, approachMs));
        Path p1 = new Path();
        p1.moveTo(startX, startY);
        p1.lineTo(startX + 0.5f, startY - 0.5f);
        p1.lineTo(probeX, probeY);

        final GestureDescription.StrokeDescription stroke1 =
                new GestureDescription.StrokeDescription(p1, 0, dur1, true);
        GestureDescription g1 = new GestureDescription.Builder().addStroke(stroke1).build();

        return dispatchGesture(g1, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                float[] target = null;
                try {
                    target = callback.onHoldMeasure(probeX, probeY);
                } catch (Throwable ignored) {}

                float fx = (target != null && target.length >= 2) ? target[0] : probeX;
                float fy = (target != null && target.length >= 2) ? target[1] : probeY;

                Path p2 = buildZeroOvershootPath(probeX, probeY, fx, fy);
                GestureDescription.StrokeDescription stroke2 = stroke1.continueStroke(p2, 0, 58, false);
                GestureDescription g2 = new GestureDescription.Builder().addStroke(stroke2).build();
                boolean ok = dispatchGesture(g2, new GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription gd) {
                        callback.onDone(true);
                    }

                    @Override
                    public void onCancelled(GestureDescription gd) {
                        callback.onDone(false);
                    }
                }, gestureHandler);
                if (!ok) callback.onDone(false);
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                callback.onDone(false);
            }
        }, gestureHandler);
    }

    /**
     * Builds a dense eased path whose velocity approaches zero at the end so Unity/Block Blast
     * drop logic snaps cleanly to the target cell with zero touch-velocity drift.
     */
    private static Path buildZeroOvershootPath(float x0, float y0, float x1, float y1) {
        Path path = new Path();
        path.moveTo(x0, y0);

        float dx = x1 - x0;
        float dy = y1 - y0;
        float dist = (float) Math.hypot(dx, dy);
        if (dist < 1f) {
            path.lineTo(x1 + 0.3f, y1 + 0.3f);
            path.lineTo(x1, y1);
            return path;
        }

        // Tiny grab-start anchor + eased fast travel + crisp micro-settle tail
        final int steps = 16;
        for (int i = 1; i <= steps; i++) {
            float u = i / (float) steps;
            float ease;
            if (u < 0.12f) {
                // Slow initial lift pickup (first ~12% of time stays near tray grab point)
                float t = u / 0.12f;
                ease = 0.03f * t * t;
            } else if (u < 0.84f) {
                // Smooth cubic ease-out travel
                float t = (u - 0.12f) / 0.72f;
                float inv = 1f - t;
                ease = 0.03f + 0.965f * (1f - inv * inv * inv);
            } else {
                // Final 16% of gesture settles gently to exact target with ~0 velocity!
                float t = (u - 0.84f) / 0.16f;
                ease = 0.995f + 0.005f * t;
            }
            path.lineTo(x0 + dx * ease, y0 + dy * ease);
        }
        return path;
    }
}
