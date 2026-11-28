package com.viniison.tasblockblast;

import android.content.Context;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Real-time TAS Automation & Vision-Guided Execution Engine.
 *
 * Orchestrates:
 * - Clean self-occlusion-free MediaProjection frame capture
 * - 2-frame animation stability locking (never misreads line clears or tray pop-ins)
 * - 64-bit Bitboard Grandmaster solving
 * - Closed-loop 1st-move hold-and-measure auto-calibration
 * - High-speed ballistic touch dispatch + live post-drop shift auto-correction
 */
public final class TasEngineController {

    public interface OverlayHook {
        void setVisualOverlaysVisible(boolean visible);
        void requestOverlayRedraw();
    }

    public interface AutoDetectCallback {
        void onDetected(boolean ok, float confidence, String summary);
    }

    private final Context appContext;
    private final OverlayHook overlayHook;
    private final BoardVisionParser vision = new BoardVisionParser();
    private final BitboardSolver solver = new BitboardSolver(160);
    private final AtomicBoolean running = new AtomicBoolean(false);

    private Thread workerThread;
    private volatile boolean sessionCalibrated = false;
    private int currentCombo = 0;
    private int movesSinceClear = 0;
    private int snapBackStreak = 0;
    private int consecutiveEmptyReads = 0;

    public TasEngineController(Context context, OverlayHook overlayHook) {
        this.appContext = context.getApplicationContext();
        this.overlayHook = overlayHook;
    }

    public boolean isRunning() {
        return running.get();
    }

    public void resetCalibrationLock() {
        sessionCalibrated = false;
        vision.resetBaseline();
    }

    public synchronized void start() {
        if (running.get()) return;
        running.set(true);
        TasStateBus.tasRunning = true;
        TasStateBus.clearSessionStats();
        currentCombo = 0;
        movesSinceClear = 0;
        snapBackStreak = 0;
        consecutiveEmptyReads = 0;
        sessionCalibrated = false;
        vision.resetBaseline();
        TasStateBus.setStatus("INICIANDO TAS...");
        TasStateBus.log("Motor TAS iniciado!");

        workerThread = new Thread(this::runLoop, "TasEngineWorker");
        workerThread.setPriority(Thread.MAX_PRIORITY);
        workerThread.start();
    }

    public synchronized void stop() {
        if (!running.get()) return;
        running.set(false);
        TasStateBus.tasRunning = false;
        if (workerThread != null) {
            workerThread.interrupt();
            workerThread = null;
        }
        TasStateBus.lastPlan = null;
        TasStateBus.setStatus("PAUSADO");
        TasStateBus.log("Motor TAS pausado.");
        if (overlayHook != null) overlayHook.requestOverlayRedraw();
    }

    /**
     * One-shot automatic detection of the 8x8 Block Blast board and 3-slot tray.
     */
    public void runAutoDetect(AutoDetectCallback cb) {
        new Thread(() -> {
            TasCaptureService cap = TasCaptureService.getInstance();
            if (cap == null || !TasCaptureService.isRunning()) {
                if (cb != null) cb.onDetected(false, 0f, "Ative a Captura de Tela (Visão TAS) primeiro.");
                return;
            }
            TasCaptureService.CapturedFrame frame = captureCleanFrame(cap, 55);
            if (frame == null) {
                if (cb != null) cb.onDetected(false, 0f, "Nenhum quadro recebido ainda. Aguarde 1s.");
                return;
            }
            BoardVisionParser.DetectedLayout layout = vision.autoDetectRegions(frame.asPixelSource());
            // Convert capture coords back to physical screen coords
            BoardVisionParser.RegionRect scrBoard = new BoardVisionParser.RegionRect(
                    frame.capToScreenX(layout.boardRect.left),
                    frame.capToScreenY(layout.boardRect.top),
                    frame.capToScreenX(layout.boardRect.right),
                    frame.capToScreenY(layout.boardRect.bottom));
            BoardVisionParser.RegionRect scrTray = new BoardVisionParser.RegionRect(
                    frame.capToScreenX(layout.trayRect.left),
                    frame.capToScreenY(layout.trayRect.top),
                    frame.capToScreenX(layout.trayRect.right),
                    frame.capToScreenY(layout.trayRect.bottom));

            TasConfig cfg = TasConfig.load(appContext);
            cfg.setFromPixelRects(scrBoard, scrTray, frame.screenWidth, frame.screenHeight);
            cfg.save(appContext);
            vision.resetBaseline();

            String msg = String.format("Grade 8×8 detectada (confiança %.0f%%)!", layout.confidence * 100f);
            TasStateBus.log(msg);
            if (overlayHook != null) overlayHook.requestOverlayRedraw();
            if (cb != null) cb.onDetected(true, layout.confidence, msg);
        }, "TasAutoDetect").start();
    }

    /**
     * One-shot vision + solver diagnostic read (updates HUD preview without touching screen).
     */
    public void runSingleVisionPreview(AutoDetectCallback cb) {
        new Thread(() -> {
            TasCaptureService cap = TasCaptureService.getInstance();
            if (cap == null || !TasCaptureService.isRunning()) {
                if (cb != null) cb.onDetected(false, 0f, "Ative a Visão TAS (Captura de Tela) primeiro.");
                return;
            }
            TasCaptureService.CapturedFrame frame = captureCleanFrame(cap, 50);
            if (frame == null) {
                if (cb != null) cb.onDetected(false, 0f, "Sem quadro de captura disponível.");
                return;
            }
            TasConfig cfg = TasConfig.load(appContext);
            BoardVisionParser.RegionRect capBoard = toCapRect(cfg.getBoardRectPx(frame.screenWidth, frame.screenHeight), frame);
            BoardVisionParser.RegionRect capTray  = toCapRect(cfg.getTrayRectPx(frame.screenWidth, frame.screenHeight), frame);

            BoardVisionParser.BoardReading br = vision.readBoard(frame.asPixelSource(), capBoard);
            BoardVisionParser.TrayReading tr = vision.readTray(frame.asPixelSource(), capBoard, capTray, cfg.trayScale);

            publishReadingToBus(br, tr, frame);
            BitboardSolver.SolvePlan plan = solver.solve(br.boardMask, tr.shapes, currentCombo, movesSinceClear, cfg.aiMode);
            TasStateBus.lastPlan = plan;
            TasStateBus.lastSolveMs = plan.solveTimeMs;
            if (overlayHook != null) overlayHook.requestOverlayRedraw();

            String summary = "Lido: " + br.filledCount + " blocos, " + tr.activeCount + " peças ("
                    + formatTrayNames(tr.shapes) + ") • Solver " + String.format("%.1fms", plan.solveTimeMs);
            TasStateBus.log(summary);
            if (cb != null) cb.onDetected(true, 1f, summary);
        }, "TasVisionPreview").start();
    }

    private void runLoop() {
        while (running.get()) {
            try {
                TasCaptureService cap = TasCaptureService.getInstance();
                if (cap == null || !TasCaptureService.isRunning()) {
                    TasStateBus.setStatus("SEM CAPTURA");
                    sleepQuiet(350);
                    continue;
                }

                TasConfig cfg = TasConfig.load(appContext);
                if (cfg.execMode == TasConfig.EXEC_AUTO_TAS && !TasAccessibilityService.isConnected()) {
                    TasStateBus.setStatus("ATIVE ACESSIBILIDADE");
                    sleepQuiet(400);
                    continue;
                }

                // 1. Capture 2 consecutive stable frames (immune to clear animations & tray pop-in)
                TasStateBus.setStatus("LENDO...");
                int stabilityGapMs = (cfg.speedPreset == TasConfig.SPEED_PRECISION) ? 45 : 28;
                StableSnapshot snap = captureStableSnapshot(cap, cfg, stabilityGapMs);
                if (!running.get()) break;
                if (snap == null) {
                    sleepQuiet(40);
                    continue;
                }

                publishReadingToBus(snap.board, snap.tray, snap.frame);

                if (snap.tray.activeCount == 0) {
                    consecutiveEmptyReads++;
                    TasStateBus.lastPlan = null;
                    if (overlayHook != null) overlayHook.requestOverlayRedraw();
                    TasStateBus.setStatus("AGUARDANDO PEÇAS");
                    sleepQuiet(consecutiveEmptyReads > 5 ? 110 : 45);
                    continue;
                }
                consecutiveEmptyReads = 0;

                // Update refined tray scale gently
                if (Math.abs(snap.tray.refinedTrayScale - cfg.trayScale) > 0.015f) {
                    cfg.trayScale = snap.tray.refinedTrayScale;
                    cfg.save(appContext);
                }

                // 2. Solve optimal full 3-piece permutation sequence!
                BitboardSolver.SolvePlan plan = solver.solve(
                        snap.board.boardMask, snap.tray.shapes, currentCombo, movesSinceClear, cfg.aiMode);
                TasStateBus.lastPlan = plan;
                TasStateBus.lastSolveMs = plan.solveTimeMs;

                if (plan.moves.isEmpty()) {
                    TasStateBus.setStatus("SEM JOGADA LEGAL");
                    if (overlayHook != null) overlayHook.requestOverlayRedraw();
                    sleepQuiet(220);
                    continue;
                }

                if (cfg.execMode == TasConfig.EXEC_VISUAL_GUIDE) {
                    TasStateBus.setStatus(String.format("GUIA %.1fms", plan.solveTimeMs));
                    if (overlayHook != null) overlayHook.requestOverlayRedraw();
                    sleepQuiet(150);
                    continue;
                }

                // 3. AUTO TAS EXECUTION!
                if (cfg.showArrowsInAuto && overlayHook != null) {
                    overlayHook.requestOverlayRedraw();
                }

                BoardVisionParser.RegionRect scrBoard = cfg.getBoardRectPx(snap.frame.screenWidth, snap.frame.screenHeight);
                float cellPx = scrBoard.width() / 8f;

                boolean reReadNeeded = false;
                for (int mIdx = 0; mIdx < plan.moves.size() && running.get(); mIdx++) {
                    BitboardSolver.PlannedMove mv = plan.moves.get(mIdx);
                    TasAccessibilityService acc = TasAccessibilityService.getInstance();
                    if (acc == null) {
                        reReadNeeded = true;
                        break;
                    }

                    float startX = snap.frame.capToScreenX(snap.tray.slotCenterX[mv.slotIndex]);
                    float startY = snap.frame.capToScreenY(snap.tray.slotCenterY[mv.slotIndex]);

                    float targetPieceCenterX = scrBoard.left + (mv.col + mv.shape.width * 0.5f) * cellPx;
                    float targetPieceCenterY = scrBoard.top  + (mv.row + mv.shape.height * 0.5f) * cellPx;

                    float endX = clamp(targetPieceCenterX + cfg.dragOffsetXCells * cellPx, 18f, snap.frame.screenWidth - 18f);
                    float endY = clamp(targetPieceCenterY + cfg.liftOffsetCells * cellPx, 18f, snap.frame.screenHeight - 18f);

                    TasStateBus.setStatus("TAS #" + (mIdx + 1) + "/" + plan.moves.size()
                            + (mv.linesCleared > 0 ? " ★" + mv.linesCleared + "L" : ""));

                    boolean gestureOk;
                    if (cfg.holdLockFirstMove && !sessionCalibrated) {
                        gestureOk = executeHoldCalibratingMove(acc, cap, snap.frame, scrBoard,
                                startX, startY, endX, endY, targetPieceCenterX, targetPieceCenterY, cellPx, cfg);
                    } else {
                        gestureOk = executeBallisticMove(acc, startX, startY, endX, endY, cfg.dragDurationMs);
                    }

                    if (!running.get()) break;
                    if (!gestureOk) {
                        TasStateBus.log("Gesto cancelado pelo sistema — relendo tabuleiro.");
                        reReadNeeded = true;
                        break;
                    }

                    // Wait for Block Blast drop / line-clear settle
                    int waitMs = (mv.linesCleared > 0) ? cfg.clearWaitMs : cfg.settleDelayMs;
                    sleepQuiet(waitMs);
                    if (!running.get()) break;

                    // Post-drop verification!
                    TasCaptureService.CapturedFrame postFrame = captureCleanFrame(cap, 22);
                    if (postFrame == null) {
                        reReadNeeded = true;
                        break;
                    }
                    BoardVisionParser.RegionRect capBoard = toCapRect(scrBoard, postFrame);
                    BoardVisionParser.BoardReading postBoard = vision.readBoard(postFrame.asPixelSource(), capBoard);

                    if (postBoard.unstableFrame) {
                        sleepQuiet(85);
                        postFrame = captureCleanFrame(cap, 22);
                        if (postFrame != null) {
                            postBoard = vision.readBoard(postFrame.asPixelSource(), toCapRect(scrBoard, postFrame));
                        }
                    }

                    int[] shift = BitboardSolver.detectPlacementShift(
                            mv.boardBefore, mv.shape, mv.row, mv.col, postBoard.boardMask);

                    if (shift != null && shift[0] == 0 && shift[1] == 0) {
                        // PERFECT SUB-PIXEL LANDING!
                        sessionCalibrated = true;
                        snapBackStreak = 0;
                        recordExecutedMove(mv);
                    } else if (postBoard.boardMask == mv.boardBefore) {
                        // Piece snapped back to tray (zero error on board!)
                        snapBackStreak++;
                        TasStateBus.log("Peça retornou à bandeja (#" + snapBackStreak + ") — ajustando...");
                        if (cfg.autoCorrectOffset && snapBackStreak >= 2) {
                            float delta = (snapBackStreak % 2 == 0) ? 0.25f : -0.35f;
                            cfg.liftOffsetCells = clamp(cfg.liftOffsetCells + delta, 0.5f, 4.2f);
                            cfg.save(appContext);
                            TasStateBus.autoCorrectionsCount++;
                            TasStateBus.log(String.format("Auto-ajuste lift após snap-back → %.2fc", cfg.liftOffsetCells));
                        }
                        sleepQuiet(75);
                        reReadNeeded = true;
                        break;
                    } else if (shift != null) {
                        // Piece landed shifted by (dRow, dCol): auto-calibrate liftOffset immediately!
                        snapBackStreak = 0;
                        int dRow = shift[0];
                        int dCol = shift[1];
                        if (cfg.autoCorrectOffset) {
                            // If dRow < 0 (landed too HIGH), finger must drop LOWER -> increase liftOffsetCells!
                            cfg.liftOffsetCells = clamp(cfg.liftOffsetCells - dRow * 0.85f, 0.5f, 4.2f);
                            cfg.dragOffsetXCells = clamp(cfg.dragOffsetXCells - dCol * 0.70f, -1.6f, 1.6f);
                            cfg.save(appContext);
                            sessionCalibrated = true;
                            TasStateBus.autoCorrectionsCount++;
                            TasStateBus.log(String.format("Auto-correção offset (dR=%d, dC=%d) → lift=%.2fc",
                                    dRow, dCol, cfg.liftOffsetCells));
                        }
                        TasStateBus.totalMovesExecuted++;
                        reReadNeeded = true;
                        break;
                    } else {
                        // Board changed cleanly (e.g. extra animation or multi-clear); re-sync on next cycle
                        snapBackStreak = 0;
                        recordExecutedMove(mv);
                        if (mIdx + 1 < plan.moves.size()) {
                            reReadNeeded = true;
                            break;
                        }
                    }
                }

                // After finishing all 3 moves of a tray, give new 3 pieces a short moment to pop in
                if (!reReadNeeded && plan.moves.size() == snap.tray.activeCount) {
                    sleepQuiet(cfg.speedPreset == TasConfig.SPEED_LUDICROUS ? 95 : 140);
                }

            } catch (Throwable t) {
                TasStateBus.log("Recuperando erro no loop TAS: " + t.getMessage());
                sleepQuiet(200);
            }
        }
    }

    private void recordExecutedMove(BitboardSolver.PlannedMove mv) {
        TasStateBus.totalMovesExecuted++;
        TasStateBus.totalLinesCleared += mv.linesCleared;
        currentCombo = mv.comboAfter;
        movesSinceClear = mv.movesSinceClearAfter;
        TasStateBus.estimatedCombo = currentCombo;
        if (currentCombo > TasStateBus.maxEstimatedCombo) {
            TasStateBus.maxEstimatedCombo = currentCombo;
        }
        TasStateBus.lastBoardMask = mv.boardAfter;
        TasStateBus.notifyChanged();
    }

    private boolean executeBallisticMove(TasAccessibilityService acc, float sx, float sy,
                                         float ex, float ey, int durationMs) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean ok = new AtomicBoolean(false);
        boolean dispatched = acc.performPrecisionDrag(sx, sy, ex, ey, durationMs, completed -> {
            ok.set(completed);
            latch.countDown();
        });
        if (!dispatched) return false;
        try {
            latch.await(1200, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return ok.get();
    }

    private boolean executeHoldCalibratingMove(TasAccessibilityService acc, TasCaptureService cap,
                                               TasCaptureService.CapturedFrame preFrame,
                                               BoardVisionParser.RegionRect scrBoard,
                                               float startX, float startY, float initEndX, float initEndY,
                                               float targetCenterX, float targetCenterY, float cellPx,
                                               TasConfig cfg) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean ok = new AtomicBoolean(false);

        boolean dispatched = acc.performCalibratingDrag(startX, startY, initEndX, initEndY, 105,
                new TasAccessibilityService.HoldCalibrateCallback() {
                    @Override
                    public float[] onHoldMeasure(float holdX, float holdY) {
                        sleepQuiet(38);
                        TasCaptureService.CapturedFrame during = cap.captureLatestFrame();
                        if (during == null) return new float[]{ holdX, holdY };
                        BoardVisionParser.RegionRect capBoard = toCapRect(scrBoard, during);
                        float[] liftedCap = vision.detectLiftedPieceCenter(
                                preFrame.asPixelSource(), during.asPixelSource(), capBoard);
                        if (liftedCap == null) return new float[]{ holdX, holdY };

                        float liftedScrX = during.capToScreenX(liftedCap[0]);
                        float liftedScrY = during.capToScreenY(liftedCap[1]);

                        float measuredLiftPx = holdY - liftedScrY;
                        float measuredLiftCells = measuredLiftPx / Math.max(1f, cellPx);
                        if (measuredLiftCells >= 0.4f && measuredLiftCells <= 4.3f) {
                            cfg.liftOffsetCells = measuredLiftCells;
                            cfg.save(appContext);
                            sessionCalibrated = true;
                            TasStateBus.log(String.format("Hold-Lock calibrado! lift=%.2f células", measuredLiftCells));
                        }

                        float errX = targetCenterX - liftedScrX;
                        float errY = targetCenterY - liftedScrY;
                        float finalX = clamp(holdX + errX, 18f, during.screenWidth - 18f);
                        float finalY = clamp(holdY + errY, 18f, during.screenHeight - 18f);
                        return new float[]{ finalX, finalY };
                    }

                    @Override
                    public void onDone(boolean completed) {
                        ok.set(completed);
                        latch.countDown();
                    }
                });
        if (!dispatched) return false;
        try {
            latch.await(1600, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return ok.get();
    }

    private static final class StableSnapshot {
        final TasCaptureService.CapturedFrame frame;
        final BoardVisionParser.BoardReading board;
        final BoardVisionParser.TrayReading tray;

        StableSnapshot(TasCaptureService.CapturedFrame frame,
                       BoardVisionParser.BoardReading board,
                       BoardVisionParser.TrayReading tray) {
            this.frame = frame;
            this.board = board;
            this.tray = tray;
        }
    }

    private StableSnapshot captureStableSnapshot(TasCaptureService cap, TasConfig cfg, int gapMs) {
        if (overlayHook != null) overlayHook.setVisualOverlaysVisible(false);
        try {
            sleepQuiet(26);
            TasCaptureService.CapturedFrame f1 = cap.captureLatestFrame();
            if (f1 == null) return null;

            BoardVisionParser.RegionRect capBoard1 = toCapRect(cfg.getBoardRectPx(f1.screenWidth, f1.screenHeight), f1);
            BoardVisionParser.RegionRect capTray1  = toCapRect(cfg.getTrayRectPx(f1.screenWidth, f1.screenHeight), f1);
            BoardVisionParser.BoardReading b1 = vision.readBoard(f1.asPixelSource(), capBoard1);
            if (b1.unstableFrame) return null;
            BoardVisionParser.TrayReading t1 = vision.readTray(f1.asPixelSource(), capBoard1, capTray1, cfg.trayScale);

            sleepQuiet(gapMs);
            if (!running.get()) return null;

            TasCaptureService.CapturedFrame f2 = cap.captureLatestFrame();
            if (f2 == null) return null;
            BoardVisionParser.RegionRect capBoard2 = toCapRect(cfg.getBoardRectPx(f2.screenWidth, f2.screenHeight), f2);
            BoardVisionParser.RegionRect capTray2  = toCapRect(cfg.getTrayRectPx(f2.screenWidth, f2.screenHeight), f2);
            BoardVisionParser.BoardReading b2 = vision.readBoard(f2.asPixelSource(), capBoard2);
            if (b2.unstableFrame) return null;
            BoardVisionParser.TrayReading t2 = vision.readTray(f2.asPixelSource(), capBoard2, capTray2, cfg.trayScale);

            if (b1.boardMask != b2.boardMask) return null;
            for (int i = 0; i < 3; i++) {
                int id1 = (t1.shapes[i] == null) ? -1 : t1.shapes[i].id;
                int id2 = (t2.shapes[i] == null) ? -1 : t2.shapes[i].id;
                if (id1 != id2) return null;
            }
            return new StableSnapshot(f2, b2, t2);
        } finally {
            if (overlayHook != null) overlayHook.setVisualOverlaysVisible(true);
        }
    }

    private TasCaptureService.CapturedFrame captureCleanFrame(TasCaptureService cap, int settleHideMs) {
        if (overlayHook != null) overlayHook.setVisualOverlaysVisible(false);
        try {
            sleepQuiet(settleHideMs);
            return cap.captureLatestFrame();
        } finally {
            if (overlayHook != null) overlayHook.setVisualOverlaysVisible(true);
        }
    }

    private void publishReadingToBus(BoardVisionParser.BoardReading br,
                                     BoardVisionParser.TrayReading tr,
                                     TasCaptureService.CapturedFrame frame) {
        TasStateBus.lastBoardMask = br.boardMask;
        float confSum = 0f;
        int confCnt = 0;
        for (int i = 0; i < 3; i++) {
            TasStateBus.lastTrayShapes[i] = tr.shapes[i];
            TasStateBus.lastSlotCentersX[i] = frame.capToScreenX(tr.slotCenterX[i]);
            TasStateBus.lastSlotCentersY[i] = frame.capToScreenY(tr.slotCenterY[i]);
            if (tr.shapes[i] != null) {
                confSum += tr.slotConfidence[i];
                confCnt++;
            }
        }
        if (confCnt > 0) {
            TasStateBus.avgVisionConfidence = confSum / confCnt;
        }
        TasStateBus.notifyChanged();
    }

    private static BoardVisionParser.RegionRect toCapRect(BoardVisionParser.RegionRect scr,
                                                          TasCaptureService.CapturedFrame f) {
        return new BoardVisionParser.RegionRect(
                f.screenToCapX(scr.left), f.screenToCapY(scr.top),
                f.screenToCapX(scr.right), f.screenToCapY(scr.bottom));
    }

    private static String formatTrayNames(BlockShape[] shapes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (i > 0) sb.append(", ");
            sb.append(shapes[i] == null ? "—" : shapes[i].name);
        }
        return sb.toString();
    }

    private static void sleepQuiet(long ms) {
        if (ms <= 0) return;
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
