package com.viniison.tasblockblast;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Queue;

/**
 * High-FPS built-in Block Blast TAS Arena View for testing the exact Bitboard AI engine
 * at 1x, 5x, 25x, or MAX TAS speed right inside the app.
 */
public final class ArenaSimView extends View {

    public interface StatsListener {
        void onArenaStats(long score, long best, int combo, int maxCombo,
                          int pieces, int lines, float solveMs, boolean gameOver);
    }

    private final BlockBlastSimEngine sim = new BlockBlastSimEngine(System.currentTimeMillis(), true);
    private final BitboardSolver solver = new BitboardSolver(144);
    private final Queue<BitboardSolver.PlannedMove> pendingPlan = new ArrayDeque<>();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boardFramePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyCellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tilePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ghostPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean running = false;
    private int aiMode = BitboardSolver.MODE_WORLD_RECORD;
    // Speed levels: 0 = 1x (220ms), 1 = 5x (55ms), 2 = 25x (14ms), 3 = MAX TAS (8 moves/frame!)
    private int speedLevel = 1;
    private StatsListener statsListener;

    private long flashMask = 0L;
    private float flashAlpha = 0f;
    private String bannerText = "";
    private float bannerAlpha = 0f;
    private long lastTickMs = 0L;

    private final Runnable loopRunnable = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            long now = System.currentTimeMillis();
            if (speedLevel == 3) {
                // MAX TAS: execute a whole burst of moves per frame!
                for (int k = 0; k < 6 && !sim.gameOver; k++) {
                    stepSingleTasMove();
                }
                invalidate();
                notifyStats();
                if (!sim.gameOver) {
                    uiHandler.postDelayed(this, 16);
                } else {
                    running = false;
                    notifyStats();
                }
                return;
            }

            long interval = (speedLevel == 0) ? 240 : (speedLevel == 1 ? 65 : 18);
            if (now - lastTickMs >= interval) {
                lastTickMs = now;
                if (!sim.gameOver) {
                    stepSingleTasMove();
                    notifyStats();
                } else {
                    running = false;
                    notifyStats();
                }
            }
            if (flashAlpha > 0.01f) flashAlpha = Math.max(0f, flashAlpha - 0.14f);
            if (bannerAlpha > 0.01f) bannerAlpha = Math.max(0f, bannerAlpha - 0.045f);
            invalidate();
            if (running) {
                uiHandler.postDelayed(this, 16);
            }
        }
    };

    public ArenaSimView(Context context) {
        super(context);
        boardFramePaint.setColor(0xFF0E1630);
        emptyCellPaint.setColor(0xFF172244);
        ghostPaint.setStyle(Paint.Style.STROKE);
        ghostPaint.setStrokeWidth(4f);
        ghostPaint.setColor(0xCC00E5FF);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setStatsListener(StatsListener listener) {
        this.statsListener = listener;
        notifyStats();
    }

    public void setAiMode(int mode) {
        this.aiMode = mode;
        pendingPlan.clear();
    }

    public void setSpeedLevel(int level) {
        this.speedLevel = Math.max(0, Math.min(3, level));
    }

    public int getSpeedLevel() {
        return speedLevel;
    }

    public boolean isRunning() {
        return running;
    }

    public void startAuto() {
        if (sim.gameOver) resetGame();
        if (running) return;
        running = true;
        lastTickMs = 0L;
        uiHandler.removeCallbacks(loopRunnable);
        uiHandler.post(loopRunnable);
    }

    public void pauseAuto() {
        running = false;
        uiHandler.removeCallbacks(loopRunnable);
        invalidate();
    }

    public void resetGame() {
        pauseAuto();
        pendingPlan.clear();
        sim.reset();
        flashMask = 0L;
        flashAlpha = 0f;
        bannerText = "";
        bannerAlpha = 0f;
        notifyStats();
        invalidate();
    }

    private void stepSingleTasMove() {
        if (sim.gameOver) return;
        if (pendingPlan.isEmpty()) {
            BitboardSolver.SolvePlan plan = solver.solve(
                    sim.board, sim.tray, sim.combo, sim.movesSinceClear, aiMode);
            sim.lastSolveMs = plan.solveTimeMs;
            sim.lastStatesEvaluated = plan.statesEvaluated;
            if (plan.moves.isEmpty()) {
                sim.gameOver = true;
                return;
            }
            pendingPlan.addAll(plan.moves);
        }
        BitboardSolver.PlannedMove mv = pendingPlan.poll();
        if (mv == null) return;
        boolean ok = sim.place(mv.slotIndex, mv.row, mv.col);
        if (!ok) {
            pendingPlan.clear();
            return;
        }
        if (sim.lastLinesCleared > 0) {
            flashMask = sim.lastClearedMask;
            flashAlpha = 1f;
            if (sim.board == 0L) {
                bannerText = "ALL CLEAR! +" + sim.lastPointsGained;
            } else if (sim.lastLinesCleared >= 2) {
                bannerText = sim.lastLinesCleared + "× CLEAR • COMBO " + sim.combo + "x!";
            } else {
                bannerText = "COMBO " + sim.combo + "x  +" + sim.lastPointsGained;
            }
            bannerAlpha = 1f;
        }
    }

    private void notifyStats() {
        if (statsListener != null) {
            statsListener.onArenaStats(sim.score, sim.bestScore, sim.combo, sim.maxCombo,
                    sim.piecesPlaced, sim.linesClearedTotal, sim.lastSolveMs, sim.gameOver);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        pauseAuto();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Subtle dark cyber gradient background
        bgPaint.setShader(new LinearGradient(0, 0, 0, h, 0xFF0A1228, 0xFF050814, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(0, 0, w, h, 24f, 24f, bgPaint);

        float pad = Math.min(w, h) * 0.045f;
        float maxBoardW = w - pad * 2f;
        float maxBoardH = h * 0.72f;
        float boardSize = Math.min(maxBoardW, maxBoardH);
        float boardLeft = (w - boardSize) * 0.5f;
        float boardTop = pad;
        float cell = boardSize / 8f;

        // Board outer frame
        RectF frameRect = new RectF(boardLeft - 8f, boardTop - 8f,
                boardLeft + boardSize + 8f, boardTop + boardSize + 8f);
        canvas.drawRoundRect(frameRect, 18f, 18f, boardFramePaint);

        // Draw 8x8 cells
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                float x = boardLeft + c * cell;
                float y = boardTop + r * cell;
                RectF rf = new RectF(x + 2.5f, y + 2.5f, x + cell - 2.5f, y + cell - 2.5f);
                int idx = r * 8 + c;
                boolean occ = ((sim.board >>> idx) & 1L) != 0L;
                if (!occ) {
                    canvas.drawRoundRect(rf, 6f, 6f, emptyCellPaint);
                } else {
                    int color = sim.cellColors[idx];
                    if (color == 0) color = 0xFF00D4FF;
                    drawGlossyCube(canvas, rf, color);
                }

                // Line clear glow flash
                if (flashAlpha > 0.02f && ((flashMask >>> idx) & 1L) != 0L) {
                    flashPaint.setColor(Color.argb((int) (flashAlpha * 210), 0, 229, 255));
                    canvas.drawRoundRect(rf, 6f, 6f, flashPaint);
                }
            }
        }

        // Draw planned next move ghost outline
        BitboardSolver.PlannedMove nextMv = pendingPlan.peek();
        if (nextMv != null && speedLevel < 3) {
            for (int[] rc : nextMv.shape.cells) {
                float x = boardLeft + (nextMv.col + rc[1]) * cell;
                float y = boardTop + (nextMv.row + rc[0]) * cell;
                canvas.drawRoundRect(x + 4f, y + 4f, x + cell - 4f, y + cell - 4f, 6f, 6f, ghostPaint);
            }
        }

        // Floating combo/clear banner
        if (bannerAlpha > 0.03f && !bannerText.isEmpty()) {
            textPaint.setTextSize(Math.max(30f, boardSize * 0.068f));
            textPaint.setColor(Color.argb((int) (bannerAlpha * 255), 255, 224, 60));
            canvas.drawText(bannerText, boardLeft + boardSize * 0.5f,
                    boardTop + boardSize * 0.48f - (1f - bannerAlpha) * 35f, textPaint);
        }

        // 3-piece bottom tray preview
        float trayTop = boardTop + boardSize + pad * 0.8f;
        float trayH = Math.max(60f, h - trayTop - pad * 0.6f);
        float slotW = boardSize / 3f;
        float miniCell = Math.min(cell * 0.46f, trayH / 5.4f);

        for (int s = 0; s < 3; s++) {
            BlockShape sh = sim.tray[s];
            float slotCx = boardLeft + (s + 0.5f) * slotW;
            float slotCy = trayTop + trayH * 0.5f;
            if (sh == null) continue;
            float pw = sh.width * miniCell;
            float ph = sh.height * miniCell;
            float ox = slotCx - pw * 0.5f;
            float oy = slotCy - ph * 0.5f;
            for (int[] rc : sh.cells) {
                float cx = ox + rc[1] * miniCell;
                float cy = oy + rc[0] * miniCell;
                drawGlossyCube(canvas, new RectF(cx + 1.5f, cy + 1.5f,
                        cx + miniCell - 1.5f, cy + miniCell - 1.5f), sh.colorArgb);
            }
        }

        if (sim.gameOver) {
            flashPaint.setColor(0xAA050814);
            canvas.drawRoundRect(frameRect, 18f, 18f, flashPaint);
            textPaint.setTextSize(Math.max(36f, boardSize * 0.08f));
            textPaint.setColor(0xFFFFD600);
            canvas.drawText("FIM DE PARTIDA", boardLeft + boardSize * 0.5f, boardTop + boardSize * 0.45f, textPaint);
            textPaint.setTextSize(Math.max(26f, boardSize * 0.055f));
            textPaint.setColor(0xFF00E5FF);
            canvas.drawText(String.format(Locale.US, "%,d PTS • COMBO %dx", sim.score, sim.maxCombo),
                    boardLeft + boardSize * 0.5f, boardTop + boardSize * 0.55f, textPaint);
        }
    }

    private void drawGlossyCube(Canvas canvas, RectF rf, int argb) {
        tilePaint.setColor(argb);
        canvas.drawRoundRect(rf, 6f, 6f, tilePaint);

        // Top-left bright bevel specular
        hiPaint.setColor(0x66FFFFFF);
        canvas.drawRoundRect(rf.left + 2f, rf.top + 2f, rf.right - 2f, rf.top + rf.height() * 0.34f, 4f, 4f, hiPaint);

        // Bottom-right depth shadow
        shPaint.setColor(0x4D000000);
        canvas.drawRoundRect(rf.left + 2f, rf.bottom - rf.height() * 0.24f, rf.right - 2f, rf.bottom - 2f, 4f, 4f, shPaint);
    }
}
