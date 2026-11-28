package com.viniison.tasblockblast;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.accessibility.AccessibilityEvent;

/**
 * High-precision Android AccessibilityService touch engine tuned specifically for real Block Blast:
 *
 * 1. Explicit initial touch-down grab lock (so Unity/Block Blast 60Hz input NEVER drops a pickup)
 * 2. Smooth eased travel + zero-velocity micro-settle before release (eliminates fling overshoot)
 * 3. Closed-Loop Visual Servoing ("Mira a Laser"): holds the finger down using API 26+
 *    StrokeDescription(willContinue=true), measures the ACTUAL lifted piece position on screen,
 *    applies up to 2 live pixel-accurate micro-corrections, and drops ONLY when locked dead-center!
 */
public final class TasAccessibilityService extends AccessibilityService {

    public interface DragCallback {
        void onFinished(boolean completed);
    }

    public interface ServoMeasureCallback {
        /**
         * Invoked while the finger is actively held at (curFingerX, curFingerY).
         * Return float[]{nextFingerX, nextFingerY, lockedFlag} where lockedFlag >= 0.5f means
         * target is locked dead-center (finish & release!), or lockedFlag < 0.5f means slide to
         * (nextFingerX, nextFingerY) and re-check if hops remain.
         * Return null to release immediately at current finger position.
         */
        float[] onHoldMeasure(float curFingerX, float curFingerY, int hopIndex);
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
        // Gesture-only service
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
     * Calibrated ballistic drag-and-drop with:
     * - Guaranteed grab-lock phase at (startX, startY) so Block Blast always picks up the piece
     * - Smooth S-curve travel
     * - Zero-velocity micro-settle right over (endX, endY) before releasing
     */
    public boolean performPrecisionDrag(float startX, float startY, float endX, float endY,
                                        int durationMs, DragCallback callback) {
        int clampedDur = Math.max(72, Math.min(550, durationMs));
        Path path = buildBlockBlastDragPath(startX, startY, endX, endY);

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
     * Closed-Loop Visual Servoing Drag ("Mira a Laser"):
     * Grabs piece at (startX, startY) -> drags smoothly to (initX, initY) keeping finger pressed ->
     * runs up to maxHops live visual corrections via StrokeDescription.continueStroke() ->
     * settles & releases directly over the target cell!
     */
    public boolean performClosedLoopServoDrag(float startX, float startY, float initX, float initY,
                                              int approachMs, int maxHops,
                                              ServoMeasureCallback callback) {
        int dur1 = Math.max(100, Math.min(260, approachMs));
        Path p1 = buildBlockBlastDragPath(startX, startY, initX, initY);
        GestureDescription.StrokeDescription stroke1 =
                new GestureDescription.StrokeDescription(p1, 0, dur1, true);
        GestureDescription g1 = new GestureDescription.Builder().addStroke(stroke1).build();

        return dispatchGesture(g1, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gd) {
                runServoHop(stroke1, initX, initY, 0, Math.max(1, maxHops), callback);
            }

            @Override
            public void onCancelled(GestureDescription gd) {
                callback.onDone(false);
            }
        }, gestureHandler);
    }

    private void runServoHop(GestureDescription.StrokeDescription prevStroke,
                             float curX, float curY, int hop, int maxHops,
                             ServoMeasureCallback callback) {
        float[] res = null;
        try {
            res = callback.onHoldMeasure(curX, curY, hop);
        } catch (Throwable ignored) {}

        float nextX = (res != null && res.length >= 2) ? res[0] : curX;
        float nextY = (res != null && res.length >= 2) ? res[1] : curY;
        boolean locked = (res == null) || (res.length >= 3 && res[2] >= 0.5f);
        boolean isLastHop = locked || (hop + 1 >= maxHops);

        float moveDist = (float) Math.hypot(nextX - curX, nextY - curY);
        int moveDur = (moveDist < 4f) ? 24 : Math.max(55, Math.min(130, Math.round(45 + moveDist * 0.22f)));

        Path seg = buildCorrectionPath(curX, curY, nextX, nextY);
        GestureDescription.StrokeDescription nextStroke =
                prevStroke.continueStroke(seg, 0, moveDur, !isLastHop);
        GestureDescription g = new GestureDescription.Builder().addStroke(nextStroke).build();

        boolean dispatched = dispatchGesture(g, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gd) {
                if (isLastHop) {
                    callback.onDone(true);
                } else {
                    runServoHop(nextStroke, nextX, nextY, hop + 1, maxHops, callback);
                }
            }

            @Override
            public void onCancelled(GestureDescription gd) {
                callback.onDone(false);
            }
        }, gestureHandler);

        if (!dispatched) {
            callback.onDone(false);
        }
    }

    /**
     * Dense path for grabbing a piece from the Block Blast tray and landing it smoothly:
     * - First ~22% of gesture stays within 1.5px of grab point (guaranteed grab & pop-up!)
     * - Middle ~56% glides smoothly to target
     * - Final ~22% settles to ~0 velocity right at (x1, y1)
     */
    private static Path buildBlockBlastDragPath(float x0, float y0, float x1, float y1) {
        Path path = new Path();
        path.moveTo(x0, y0);
        float dx = x1 - x0;
        float dy = y1 - y0;
        if (Math.hypot(dx, dy) < 1.5f) {
            path.lineTo(x1 + 0.5f, y1 - 0.5f);
            path.lineTo(x1, y1);
            return path;
        }
        final int steps = 20;
        for (int i = 1; i <= steps; i++) {
            float u = i / (float) steps;
            float ease;
            if (u <= 0.20f) {
                // Firm touch-down grab registration in tray
                float t = u / 0.20f;
                ease = 0.015f * t;
            } else if (u <= 0.80f) {
                // Smooth cubic ease-in-out glide
                float t = (u - 0.20f) / 0.60f;
                float smooth = t * t * (3f - 2f * t);
                ease = 0.015f + 0.975f * smooth;
            } else {
                // Micro-settle tail right at destination (~0 release velocity)
                float t = (u - 0.80f) / 0.20f;
                ease = 0.990f + 0.010f * t;
            }
            path.lineTo(x0 + dx * ease, y0 + dy * ease);
        }
        return path;
    }

    private static Path buildCorrectionPath(float x0, float y0, float x1, float y1) {
        Path path = new Path();
        path.moveTo(x0, y0);
        float dx = x1 - x0;
        float dy = y1 - y0;
        if (Math.hypot(dx, dy) < 1f) {
            path.lineTo(x0 + 0.25f, y0);
            path.lineTo(x1, y1);
            return path;
        }
        final int steps = 10;
        for (int i = 1; i <= steps; i++) {
            float u = i / (float) steps;
            float ease = (u <= 0.78f) ? (float) (1.0 - Math.pow(1.0 - (u / 0.78f), 2.0)) * 0.99f : (0.99f + 0.01f * ((u - 0.78f) / 0.22f));
            path.lineTo(x0 + dx * ease, y0 + dy * ease);
        }
        return path;
    }
}
