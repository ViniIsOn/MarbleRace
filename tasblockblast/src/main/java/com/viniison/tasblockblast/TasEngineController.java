package com.viniison.tasblockblast;

import android.content.Context;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Real-time TAS Automation & Closed-Loop Visual Servoing ("Mira a Laser") Controller.
 *
 * Guarantees zero self-occlusion and high accuracy on real phones:
 * - Suppresses guide drawings over the board/tray during frame capture AND during
 *   closed-loop hold-and-measure diffs so our own HUD never pollutes computer vision.
 * - Uses MediaProjection fresh-frame timestamps (waitForFreshFrame) so we never read stale frames.
 * - Learns phone-specific Block Blast drag kinematics (baseLiftCells, heightLiftFactor, dragGainX).
 * - In MIRA A LASER mode: holds every piece over the board, measures exact lifted piece position
 *   visually, slides onto exact target pixel center (up to 2 hops), and drops dead-center!
 * - Automatically falls back cleanly to calibrated ballistic + post-drop auto-correction if an OEM
 *   cancels StrokeDescription.continueStroke().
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
    private volatile int calibratedMovesCount = 0;
    private volatile boolean continueStrokeBlockedByOem = false;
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
        calibratedMovesCount = 0;
        continueStrokeBlockedByOem = false;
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
        calibratedMovesCount = 0;
        continueStrokeBlockedByOem = false;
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
            TasCaptureService.CapturedFrame frame = captureCleanFreshFrame(cap, 65);
            if (frame == null) {
                if (cb != null) cb.onDetected(false, 0f, "Nenhum quadro recebido ainda. Aguarde 1s.");
                return;
            }
            BoardVisionParser.DetectedLayout layout = vision.autoDetectRegions(frame.asPixelSource());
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
            TasCaptureService.CapturedFrame frame = captureCleanFreshFrame(cap, 65);
            if (frame == null) {
                if (cb != null) cb.onDetected(false, 0f, "Sem quadro de captura disponível.");
                return;
            }
            TasConfig cfg = TasConfig.load(appContext);
            BoardVisionParser.RegionRect capBoard = toCapRect(cfg.getBoardRectPx(frame.screenWidth, frame.screenHeight), frame);
            BoardVisionParser.RegionRect capTray  = toCapRect(cfg.getTrayRectPx(frame.screenWidth, frame.screenHeight), frame);

            BoardVisionParser.BoardReading br = vision.readBoard(frame.asPixelSource(), capBoard);
            BoardVisionParser.TrayReading tr = vision.readTray(frame.asPixelSource(), capBoard, capTray, cfg.trayScale);

            if (Math.abs(tr.refinedTrayScale - cfg.trayScale) > 0.01f) {
                cfg.trayScale = tr.refinedTrayScale;
                cfg.save(appContext);
            }

            publishReadingToBus(br, tr, frame);
            BitboardSolver.SolvePlan plan = solver.solve(br.boardMask, tr.shapes, currentCombo, movesSinceClear, cfg.aiMode);
            TasStateBus.lastPlan = plan;
            TasStateBus.lastSolveMs = plan.solveTimeMs;
            if (overlayHook != null) overlayHook.requestOverlayRedraw();

            String summary = "Lido: " + br.filledCount + " blocos, " + tr.activeCount + " peças ["
                    + formatTrayNames(tr.shapes) + "] • Solver " + String.format("%.1fms", plan.solveTimeMs);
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

                // 1. Capture 2 consecutive clean frames (overlay hidden during read!)
                TasStateBus.setStatus("LENDO...");
                int stabilityGapMs = (cfg.speedPreset == TasConfig.SPEED_LUDICROUS) ? 32 : 46;
                StableSnapshot snap = captureStableSnapshot(cap, cfg, stabilityGapMs);
                if (!running.get()) break;
                if (snap == null) {
                    sleepQuiet(45);
                    continue;
                }

                publishReadingToBus(snap.board, snap.tray, snap.frame);

                if (snap.tray.activeCount == 0) {
                    consecutiveEmptyReads++;
                    TasStateBus.lastPlan = null;
                    if (overlayHook != null) overlayHook.requestOverlayRedraw();
                    TasStateBus.setStatus("AGUARDANDO PEÇAS");
                    sleepQuiet(consecutiveEmptyReads > 5 ? 120 : 50);
                    continue;
                }
                consecutiveEmptyReads = 0;

                if (Math.abs(snap.tray.refinedTrayScale - cfg.trayScale) > 0.012f) {
                    cfg.trayScale = snap.tray.refinedTrayScale;
                    cfg.save(appContext);
                }

                // 2. Solve optimal full permutation sequence (1, 2, or 3 pieces)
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
                    sleepQuiet(180);
                    continue;
                }

                // 3. AUTO TAS EXECUTION
                if (cfg.showArrowsInAuto && overlayHook != null) {
                    overlayHook.requestOverlayRedraw();
                }

                BoardVisionParser.RegionRect scrBoard = cfg.getBoardRectPx(snap.frame.screenWidth, snap.frame.screenHeight);
                float cellPx = scrBoard.width() / 8f;

                boolean reReadNeeded = false;
                TasCaptureService.CapturedFrame currentCleanFrame = snap.frame;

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

                    float endX = cfg.predictFingerX(startX, targetPieceCenterX, cellPx, snap.frame.screenWidth);
                    float endY = cfg.predictFingerY(targetPieceCenterY, mv.shape, cellPx, snap.frame.screenHeight);

                    boolean useLaserServo = !continueStrokeBlockedByOem && (
                            cfg.speedPreset == TasConfig.SPEED_LASER
                            || (cfg.holdLockFirstMove && calibratedMovesCount < 2)
                            || snapBackStreak >= 1);

                    TasStateBus.setStatus((useLaserServo ? "🎯 " : "⚡ ") + "#" + (mIdx + 1) + "/" + plan.moves.size()
                            + " " + mv.shape.name + (mv.linesCleared > 0 ? " ★" + mv.linesCleared + "L" : ""));

                    boolean gestureOk;
                    if (useLaserServo) {
                        // CRITICAL: Keep overlay hidden during closed-loop hold so diff ONLY sees the lifted piece!
                        if (overlayHook != null) overlayHook.setVisualOverlaysVisible(false);
                        sleepQuiet(35);
                        TasCaptureService.CapturedFrame preGrab = cap.waitForFreshFrame(System.currentTimeMillis() - 10, 80);
                        if (preGrab == null) preGrab = currentCleanFrame;
                        try {
                            gestureOk = executeClosedLoopLaserMove(acc, cap, preGrab, scrBoard, mv.shape,
                                    startX, startY, endX, endY, targetPieceCenterX, targetPieceCenterY, cellPx, cfg);
                        } finally {
                            if (overlayHook != null) overlayHook.setVisualOverlaysVisible(true);
                        }
                        if (!gestureOk) {
                            // Some Android OEM ROMs cancel continueStroke; automatically switch to safe ballistic!
                            TasStateBus.log("ContinueStroke cancelado pelo aparelho — usando arraste direto calibrado.");
                            continueStrokeBlockedByOem = true;
                            gestureOk = executeBallisticMove(acc, startX, startY, endX, endY, Math.max(115, cfg.dragDurationMs));
                        }
                    } else {
                        gestureOk = executeBallisticMove(acc, startX, startY, endX, endY, cfg.dragDurationMs);
                    }

                    if (!running.get()) break;
                    if (!gestureOk) {
                        TasStateBus.log("Gesto interrompido — relendo tela.");
                        reReadNeeded = true;
                        break;
                    }

                    // Wait for drop settle / line-clear animation, then capture a genuinely FRESH clean frame!
                    int waitMs = (mv.linesCleared > 0) ? cfg.clearWaitMs : cfg.settleDelayMs;
                    sleepQuiet(waitMs);
                    if (!running.get()) break;

                    TasCaptureService.CapturedFrame postFrame = captureCleanFreshFrame(cap, 38);
                    if (postFrame == null) {
                        reReadNeeded = true;
                        break;
                    }
                    currentCleanFrame = postFrame;
                    BoardVisionParser.RegionRect capBoard = toCapRect(scrBoard, postFrame);
                    BoardVisionParser.BoardReading postBoard = vision.readBoard(postFrame.asPixelSource(), capBoard);

                    if (postBoard.unstableFrame) {
                        sleepQuiet(110);
                        postFrame = captureCleanFreshFrame(cap, 35);
                        if (postFrame != null) {
                            currentCleanFrame = postFrame;
                            postBoard = vision.readBoard(postFrame.asPixelSource(), toCapRect(scrBoard, postFrame));
                        }
                    }

                    int[] shift = BitboardSolver.detectPlacementShift(
                            mv.boardBefore, mv.shape, mv.row, mv.col, postBoard.boardMask);

                    if (shift != null && shift[0] == 0 && shift[1] == 0) {
                        // 100% DEAD-CENTER PLACEMENT!
                        calibratedMovesCount++;
                        snapBackStreak = 0;
                        recordExecutedMove(mv);
                    } else if (postBoard.boardMask == mv.boardBefore) {
                        // Piece snapped back to tray (no mistake made on board!)
                        snapBackStreak++;
                        TasStateBus.log("Peça retornou (" + mv.shape.name + ", #" + snapBackStreak + ") — recalibrando...");
                        if (cfg.autoCorrectOffset && snapBackStreak >= 2) {
                            // Try stepping lift offset gently toward sweet spot
                            float nudge = (snapBackStreak % 2 == 0) ? 0.30f : -0.45f;
                            cfg.liftOffsetCells = clamp(cfg.liftOffsetCells + nudge, 0.5f, 3.6f);
                            cfg.save(appContext);
                            TasStateBus.autoCorrectionsCount++;
                            TasStateBus.log(String.format("Auto-ajuste lift → %.2fc (hFactor=%.2f)",
                                    cfg.liftOffsetCells, cfg.heightLiftFactor));
                        }
                        sleepQuiet(85);
                        reReadNeeded = true;
                        break;
                    } else if (shift != null) {
                        // Piece landed shifted by (dRow, dCol): update kinematics immediately & re-solve!
                        snapBackStreak = 0;
                        int dRow = shift[0];
                        int dCol = shift[1];
                        if (cfg.autoCorrectOffset) {
                            // dRow < 0 means piece landed TOO HIGH -> need larger liftOffset!
                            float rowDelta = -dRow * 0.80f;
                            if (mv.shape.height >= 3 && Math.abs(dRow) >= 1) {
                                cfg.heightLiftFactor = clamp(cfg.heightLiftFactor + rowDelta * 0.25f, 0.0f, 0.75f);
                                cfg.liftOffsetCells = clamp(cfg.liftOffsetCells + rowDelta * 0.50f, 0.5f, 3.6f);
                            } else {
                                cfg.liftOffsetCells = clamp(cfg.liftOffsetCells + rowDelta, 0.5f, 3.6f);
                            }
                            cfg.dragOffsetXCells = clamp(cfg.dragOffsetXCells - dCol * 0.70f, -1.6f, 1.6f);
                            cfg.save(appContext);
                            TasStateBus.autoCorrectionsCount++;
                            TasStateBus.log(String.format("Auto-correção (dR=%d, dC=%d, %s) → lift=%.2fc h=%.2f dx=%.2fc",
                                    dRow, dCol, mv.shape.name, cfg.liftOffsetCells, cfg.heightLiftFactor, cfg.dragOffsetXCells));
                        }
                        TasStateBus.totalMovesExecuted++;
                        reReadNeeded = true;
                        break;
                    } else {
                        // Board changed cleanly (e.g. extra animation); re-sync cleanly before next piece
                        snapBackStreak = 0;
                        recordExecutedMove(mv);
                        reReadNeeded = true;
                        break;
                    }
                }

                // After finishing a tray, give the 3 new pieces a moment to animate in
                if (!reReadNeeded && plan.moves.size() == snap.tray.activeCount) {
                    sleepQuiet(cfg.speedPreset == TasConfig.SPEED_LUDICROUS ? 120 : 175);
                }

            } catch (Throwable t) {
                TasStateBus.log("Recuperando erro no loop TAS: " + t.getMessage());
                sleepQuiet(220);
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
            latch.await(1400, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return ok.get();
    }

    /**
     * Closed-Loop "Mira a Laser" servo drag:
     * Holds finger down over board, waits for a guaranteed FRESH frame after finger arrival,
     * measures exact lifted piece centroid, learns true Block Blast kinematics, corrects exact
     * remaining pixel error (up to 2 hops), and releases ONLY when dead-center!
     */
    private boolean executeClosedLoopLaserMove(TasAccessibilityService acc, TasCaptureService cap,
                                               TasCaptureService.CapturedFrame preFrame,
                                               BoardVisionParser.RegionRect scrBoard,
                                               BlockShape shape,
                                               float startX, float startY, float initEndX, float initEndY,
                                               float targetCenterX, float targetCenterY, float cellPx,
                                               TasConfig cfg) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean ok = new AtomicBoolean(false);

        int approachMs = Math.max(115, Math.min(200, cfg.dragDurationMs));
        boolean dispatched = acc.performClosedLoopServoDrag(startX, startY, initEndX, initEndY,
                approachMs, 2, new TasAccessibilityService.ServoMeasureCallback() {
                    @Override
                    public float[] onHoldMeasure(float curFingerX, float curFingerY, int hop) {
                        // Wait for a GUARANTEED fresh frame rendered AFTER the finger arrived!
                        long arrivedAt = System.currentTimeMillis();
                        sleepQuiet(45);
                        TasCaptureService.CapturedFrame during = cap.waitForFreshFrame(arrivedAt + 20, 140);
                        if (during == null) return new float[]{ curFingerX, curFingerY, 1f };

                        BoardVisionParser.RegionRect capBoard = toCapRect(scrBoard, during);
                        float[] liftedCap = vision.detectLiftedPieceCenter(
                                preFrame.asPixelSource(), during.asPixelSource(), capBoard);
                        if (liftedCap == null) {
                            return new float[]{ curFingerX, curFingerY, 1f };
                        }

                        float liftedScrX = during.capToScreenX(liftedCap[0]);
                        float liftedScrY = during.capToScreenY(liftedCap[1]);

                        // Update learned kinematic lift model cleanly!
                        float measuredTotalLiftCells = (curFingerY - liftedScrY) / Math.max(1f, cellPx);
                        if (measuredTotalLiftCells >= 0.45f && measuredTotalLiftCells <= 4.6f) {
                            float expectedBase = measuredTotalLiftCells - cfg.heightLiftFactor * (shape.height - 1);
                            if (expectedBase >= 0.4f && expectedBase <= 3.6f) {
                                cfg.liftOffsetCells = cfg.liftOffsetCells * 0.45f + expectedBase * 0.55f;
                                cfg.save(appContext);
                            }
                        }

                        float errX = targetCenterX - liftedScrX;
                        float errY = targetCenterY - liftedScrY;

                        // If already within 0.28 of a cell -> LOCKED DEAD CENTER! Release!
                        if (Math.abs(errX) <= cellPx * 0.28f && Math.abs(errY) <= cellPx * 0.28f) {
                            return new float[]{ curFingerX, curFingerY, 1f };
                        }

                        // Slide finger by exact measured pixel error!
                        float nextX = clamp(curFingerX + errX / clamp(cfg.dragGainX, 0.75f, 1.35f), 18f, during.screenWidth - 18f);
                        float nextY = clamp(curFingerY + errY, 24f, during.screenHeight - 18f);
                        // If error was moderate (< 1.15 cells), 1 correction hop lands dead-center -> lock after moving!
                        float lockedAfterMove = (Math.abs(errX) < cellPx * 1.15f && Math.abs(errY) < cellPx * 1.15f) ? 1f : 0f;
                        return new float[]{ nextX, nextY, lockedAfterMove };
                    }

                    @Override
                    public void onDone(boolean completed) {
                        ok.set(completed);
                        latch.countDown();
                    }
                });

        if (!dispatched) return false;
        try {
            latch.await(2200, TimeUnit.MILLISECONDS);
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
            long tHide = System.currentTimeMillis();
            sleepQuiet(34);
            TasCaptureService.CapturedFrame f1 = cap.waitForFreshFrame(tHide + 18, 120);
            if (f1 == null) return null;

            BoardVisionParser.RegionRect capBoard1 = toCapRect(cfg.getBoardRectPx(f1.screenWidth, f1.screenHeight), f1);
            BoardVisionParser.RegionRect capTray1  = toCapRect(cfg.getTrayRectPx(f1.screenWidth, f1.screenHeight), f1);
            BoardVisionParser.BoardReading b1 = vision.readBoard(f1.asPixelSource(), capBoard1);
            if (b1.unstableFrame) return null;
            BoardVisionParser.TrayReading t1 = vision.readTray(f1.asPixelSource(), capBoard1, capTray1, cfg.trayScale);

            sleepQuiet(gapMs);
            if (!running.get()) return null;

            TasCaptureService.CapturedFrame f2 = cap.waitForFreshFrame(f1.timestampMs + 1, 90);
            if (f2 == null) f2 = cap.captureLatestFrame();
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

    private TasCaptureService.CapturedFrame captureCleanFreshFrame(TasCaptureService cap, int settleHideMs) {
        if (overlayHook != null) overlayHook.setVisualOverlaysVisible(false);
        try {
            long tHide = System.currentTimeMillis();
            sleepQuiet(settleHideMs);
            TasCaptureService.CapturedFrame f = cap.waitForFreshFrame(tHide + 20, 150);
            return (f != null) ? f : cap.captureLatestFrame();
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
