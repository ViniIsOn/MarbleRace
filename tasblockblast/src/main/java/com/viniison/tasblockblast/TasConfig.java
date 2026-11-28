package com.viniison.tasblockblast;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent configuration for TAS Block Blast (calibration, speed profiles, AI mode, and offsets).
 */
public final class TasConfig {

    public static final int SPEED_LUDICROUS = 0; // Maximum raw speed
    public static final int SPEED_TURBO     = 1; // Blazing fast + tight verification
    public static final int SPEED_PRECISION = 2; // Zero-error conservative timing

    public static final int EXEC_AUTO_TAS     = 0;
    public static final int EXEC_VISUAL_GUIDE = 1;

    private static final String PREFS = "tas_block_blast_prefs";

    // Normalized [0..1] screen fractions for 8x8 board & 3-slot tray
    public float boardLeftFrac   = 0.045f;
    public float boardTopFrac    = 0.245f;
    public float boardWidthFrac  = 0.910f; // Square in physical pixels (height = width in px)

    public float trayLeftFrac    = 0.035f;
    public float trayTopFrac     = 0.725f;
    public float trayRightFrac   = 0.965f;
    public float trayBottomFrac  = 0.905f;

    public float trayScale       = 0.50f;  // Miniature piece cell size relative to board cell size
    public float liftOffsetCells = 2.35f;  // Vertical lift above finger in board-cell units
    public float dragOffsetXCells = 0.0f;  // Fine horizontal touch offset in board-cell units

    public int speedPreset       = SPEED_TURBO;
    public int dragDurationMs    = 80;
    public int settleDelayMs     = 60;
    public int clearWaitMs       = 210;

    public int aiMode            = BitboardSolver.MODE_WORLD_RECORD;
    public int execMode          = EXEC_AUTO_TAS;
    public boolean autoCorrectOffset = true;
    public boolean holdLockFirstMove = true;
    public boolean showArrowsInAuto  = true;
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
                .putBoolean("calibratedOnce", calibratedOnce)
                .apply();
    }

    public void applySpeedPreset(int preset) {
        this.speedPreset = preset;
        if (preset == SPEED_LUDICROUS) {
            dragDurationMs = 52;
            settleDelayMs  = 34;
            clearWaitMs    = 165;
        } else if (preset == SPEED_TURBO) {
            dragDurationMs = 82;
            settleDelayMs  = 60;
            clearWaitMs    = 215;
        } else {
            dragDurationMs = 135;
            settleDelayMs  = 110;
            clearWaitMs    = 285;
        }
    }

    public String speedLabel() {
        if (speedPreset == SPEED_LUDICROUS) return "LUDICROUS";
        if (speedPreset == SPEED_TURBO) return "TURBO";
        return "PRECISÃO";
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
