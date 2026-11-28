package com.viniison.tasblockblast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe shared telemetry and state bus across UI, Overlay, Capture, and Accessibility services.
 */
public final class TasStateBus {

    public interface Listener {
        void onTasStateChanged();
    }

    private static final int MAX_LOGS = 80;
    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<String> LOGS = new ArrayList<>();
    private static final SimpleDateFormat TIME_FMT = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

    public static volatile boolean overlayActive = false;
    public static volatile boolean captureActive = false;
    public static volatile boolean tasRunning = false;
    public static volatile boolean calibrating = false;

    public static volatile String statusText = "PRONTO";
    public static volatile long lastBoardMask = 0L;
    public static volatile BlockShape[] lastTrayShapes = new BlockShape[3];
    public static volatile float[] lastSlotCentersX = new float[3];
    public static volatile float[] lastSlotCentersY = new float[3];
    public static volatile BitboardSolver.SolvePlan lastPlan = null;

    public static volatile int totalMovesExecuted = 0;
    public static volatile int totalLinesCleared = 0;
    public static volatile int estimatedCombo = 0;
    public static volatile int maxEstimatedCombo = 0;
    public static volatile float lastSolveMs = 0f;
    public static volatile float avgVisionConfidence = 0f;
    public static volatile int capturedScreenW = 0;
    public static volatile int capturedScreenH = 0;
    public static volatile int autoCorrectionsCount = 0;

    private TasStateBus() {}

    public static void addListener(Listener l) {
        if (l != null && !LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    public static void notifyChanged() {
        for (Listener l : LISTENERS) {
            try {
                l.onTasStateChanged();
            } catch (Throwable ignored) {}
        }
    }

    public static void setStatus(String status) {
        statusText = status;
        notifyChanged();
    }

    public static void log(String msg) {
        String line;
        synchronized (LOGS) {
            line = "[" + TIME_FMT.format(new Date()) + "] " + msg;
            LOGS.add(line);
            if (LOGS.size() > MAX_LOGS) {
                LOGS.remove(0);
            }
        }
        notifyChanged();
    }

    public static String getLogsText() {
        synchronized (LOGS) {
            if (LOGS.isEmpty()) return "Nenhum evento TAS registrado ainda.";
            StringBuilder sb = new StringBuilder();
            for (int i = LOGS.size() - 1; i >= 0; i--) {
                sb.append(LOGS.get(i)).append('\n');
            }
            return sb.toString();
        }
    }

    public static void clearSessionStats() {
        totalMovesExecuted = 0;
        totalLinesCleared = 0;
        estimatedCombo = 0;
        maxEstimatedCombo = 0;
        lastPlan = null;
        autoCorrectionsCount = 0;
        notifyChanged();
    }
}
