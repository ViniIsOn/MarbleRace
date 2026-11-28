package com.viniison.tasblockblast;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent configuration for TAS Block Blast:
 * - Screen-normalized 8x8 board & 3-slot tray calibration rectangles
 * - Learned Block Blast drag kinematics (baseLiftCells, heightLiftFactor, dragGainX, dragOffsetXCells)
 * - Speed & precision modes (MIRA A LASER closed-loop vs TURBO vs LUDICROUS)
 */
public final class TasConfig {

    public static final int SPEED_LUDICROUS = 0; // Maximum calibrated ballistic speed
    public static final int SPEED_TURBO     = 1; // Fast calibrated drags + auto-recalibration
    public static final int SPEED_LASER     = 2; // Closed-loop Mira a Laser visual lock EVERY move (zero errors!)

    public static final int EXEC_AUTO_TAS     = 0;
    public static final int EXEC_VISUAL_GUIDE = 1;

    private static final String PREFS = "tas_block_blast_prefs_v2";

    // Normalized [0..1] screen fractions for 8x8 board & 3-slot tray (safely above bottom banner ads!)
    public float boardLeftFrac   = 0.045f;
    public float boardTopFrac    = 0.245f;
    public float boardWidthFrac  = 0.910f; // Square in physical pixels (height = width in px)

    public float trayLeftFrac    = 0.035f;
    public float trayTopFrac     = 0.700f;
    public float trayRightFrac   = 0.965f;
    public float trayBottomFrac  = 0.875f;

    public float trayScale        = 0.43f; // Realistic Block Blast miniature piece cell scale
    public float liftOffsetCells  = 1.85f; // Base vertical lift above finger (in board cells) for height=1
    public float heightLiftFactor = 0.42f; // Extra lift per additional piece row (Block Blast bottom-anchors tall pieces!)
    public float dragGainX        = 1.00f; // Horizontal sensitivity multiplier
    public float dragOffsetXCells = 0.00f; // Fine horizontal correction

    public int speedPreset       = SPEED_LASER; // Default to 100% accurate Mira a Laser!
    public int dragDurationMs    = 145;
    public int settleDelayMs     = 95;
    public int clearWaitMs       = 250;

    public int aiMode            = BitboardSolver.MODE_WORLD_RECORD;
    public int execMode          = EXEC_AUTO_TAS;
    public boolean autoCorrectOffset = true;
    public boolean holdLockFirstMove = true;
    public boolean showArrowsInAuto  = true;
    public boolean showVisionHud     = true;
    public boolean calibratedOnce    = false;

    public static TasConfig load(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        TasConfig c = new TasConfig();
        c.boardLeftFrac    = p.getFloat("boardLeftFrac", c.boardLeftFrac);
        c.boardTopFrac     = p.getFloat("boardTopFrac", c.boardTopFrac);
        c.boardWidthFrac   = p.getFloat("boardWidthFrac", c.boardWidthFrac);
        c.trayLeftFrac     = p.getFloat("trayLeftFrac", c.trayLeftFrac);
        c.trayTopFrac      = p.getFloat("trayTopFrac", c.trayTopFrac);
        c.trayRightFrac    = p.getFloat("trayRightFrac", c.trayRightFrac);
        c.trayBottomFrac   = p.getFloat("trayBottomFrac", c.trayBottomFrac);
        c.trayScale        = p.getFloat("trayScale", c.trayScale);
        c.liftOffsetCells  = p.getFloat("liftOffsetCells", c.liftOffsetCells);
        c.heightLiftFactor = p.getFloat("heightLiftFactor", c.heightLiftFactor);
        c.dragGainX        = p.getFloat("dragGainX", c.dragGainX);
        c.dragOffsetXCells = p.getFloat("dragOffsetXCells", c.dragOffsetXCells);
        c.speedPreset      = p.getInt("speedPreset", c.speedPreset);
        c.dragDurationMs   = p.getInt("dragDurationMs", c.dragDurationMs);
        c.settleDelayMs    = p.getInt("settleDelayMs", c.settleDelayMs);
        c.clearWaitMs      = p.getInt("clearWaitMs", c.clearWaitMs);
        c.aiMode           = p.getInt("aiMode", c.aiMode);
        c.execMode         = p.getInt("execMode", c.execMode);
        c.autoCorrectOffset = p.getBoolean("autoCorrectOffset", c.autoCorrectOffset);
        c.holdLockFirstMove = p.getBoolean("holdLockFirstMove", c.holdLockFirstMove);
        c.showArrowsInAuto  = p.getBoolean("showArrowsInAuto", c.showArrowsInAuto);
        c.showVisionHud     = p.getBoolean("showVisionHud", c.showVisionHud);
        c.calibratedOnce    = p.getBoolean("calibratedOnce", c.calibratedOnce);
        return c;
    }

    public void save(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putFloat("boardLeftFrac", boardLeftFrac)
                .putFloat("boardTopFrac", boardTopFrac)
                .putFloat("boardWidthFrac", boardWidthFrac)
                .putFloat("trayLeftFrac", trayLeftFrac)
                .putFloat("trayTopFrac", trayTopFrac)
                .putFloat("trayRightFrac", trayRightFrac)
                .putFloat("trayBottomFrac", trayBottomFrac)
                .putFloat("trayScale", trayScale)
                .putFloat("liftOffsetCells", liftOffsetCells)
                .putFloat("heightLiftFactor", heightLiftFactor)
                .putFloat("dragGainX", dragGainX)
                .putFloat("dragOffsetXCells", dragOffsetXCells)
                .putInt("speedPreset", speedPreset)
                .putInt("dragDurationMs", dragDurationMs)
                .putInt("settleDelayMs", settleDelayMs)
                .putInt("clearWaitMs", clearWaitMs)
                .putInt("aiMode", aiMode)
                .putInt("execMode", execMode)
                .putBoolean("autoCorrectOffset", autoCorrectOffset)
                .putBoolean("holdLockFirstMove", holdLockFirstMove)
                .putBoolean("showArrowsInAuto", showArrowsInAuto)
                .putBoolean("showVisionHud", showVisionHud)
                .putBoolean("calibratedOnce", calibratedOnce)
                .apply();
    }

    public void applySpeedPreset(int preset) {
        this.speedPreset = preset;
        if (preset == SPEED_LUDICROUS) {
            dragDurationMs = 88;
            settleDelayMs  = 52;
            clearWaitMs    = 190;
        } else if (preset == SPEED_TURBO) {
            dragDurationMs = 120;
            settleDelayMs  = 78;
            clearWaitMs    = 225;
        } else {
            // SPEED_LASER: closed-loop visual lock on every piece!
            dragDurationMs = 145;
            settleDelayMs  = 95;
            clearWaitMs    = 255;
        }
    }

    /**
     * Predicts the vertical lift (in board cells) for a given piece height.
     * Block Blast elevates tall pieces further above the finger so the bottom edge clears the thumb.
     */
    public float effectiveLiftCells(BlockShape shape) {
        int h = (shape != null) ? Math.max(1, shape.height) : 1;
        return clamp(liftOffsetCells + heightLiftFactor * (h - 1), 0.5f, 4.6f);
    }

    public float predictFingerX(float grabX, float targetPieceCenterX, float cellPx, int screenW) {
        float gain = clamp(dragGainX, 0.75f, 1.35f);
        float fx = grabX + (targetPieceCenterX - grabX) / gain + dragOffsetXCells * cellPx;
        return clamp(fx, 18f, screenW - 18f);
    }

    public float predictFingerY(float targetPieceCenterY, BlockShape shape, float cellPx, int screenH) {
        float fy = targetPieceCenterY + effectiveLiftCells(shape) * cellPx;
        return clamp(fy, 24f, screenH - 18f);
    }

    public String speedLabel() {
        if (speedPreset == SPEED_LUDICROUS) return "LUDICROUS";
        if (speedPreset == SPEED_TURBO) return "TURBO";
        return "MIRA LASER";
    }

    public String aiModeLabel() {
        if (aiMode == BitboardSolver.MODE_WORLD_RECORD) return "Recorde Mundial";
        if (aiMode == BitboardSolver.MODE_SURVIVAL) return "Sobrevivência Infinita";
        return "Caçador de Combos";
    }

    public BoardVisionParser.RegionRect getBoardRectPx(int screenW, int screenH) {
        float size = Math.min(screenW * boardWidthFrac, screenH * 0.65f);
        float left = clamp(screenW * boardLeftFrac, 0f, Math.max(0f, screenW - size));
        float top  = clamp(screenH * boardTopFrac, 0f, Math.max(0f, screenH - size));
        return new BoardVisionParser.RegionRect(left, top, left + size, top + size);
    }

    public BoardVisionParser.RegionRect getTrayRectPx(int screenW, int screenH) {
        float left   = clamp(screenW * trayLeftFrac, 0f, screenW - 40f);
        float right  = clamp(screenW * trayRightFrac, left + 40f, screenW);
        float top    = clamp(screenH * trayTopFrac, 0f, screenH - 40f);
        float bottom = clamp(screenH * trayBottomFrac, top + 40f, screenH);
        return new BoardVisionParser.RegionRect(left, top, right, bottom);
    }

    public void setFromPixelRects(BoardVisionParser.RegionRect board, BoardVisionParser.RegionRect tray,
                                  int screenW, int screenH) {
        if (screenW <= 0 || screenH <= 0) return;
        this.boardLeftFrac  = clamp(board.left / screenW, 0f, 0.4f);
        this.boardTopFrac   = clamp(board.top / screenH, 0.05f, 0.7f);
        this.boardWidthFrac = clamp(board.width() / screenW, 0.50f, 0.99f);
        this.trayLeftFrac   = clamp(tray.left / screenW, 0f, 0.4f);
        this.trayRightFrac  = clamp(tray.right / screenW, 0.6f, 1.0f);
        this.trayTopFrac    = clamp(tray.top / screenH, 0.45f, 0.90f);
        this.trayBottomFrac = clamp(tray.bottom / screenH, 0.55f, 0.99f);
        this.calibratedOnce = true;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
