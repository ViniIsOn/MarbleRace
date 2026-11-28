package com.viniison.tasblockblast;

import java.util.List;
import java.util.Random;

/**
 * Faithful 8x8 Block Blast game engine used for the in-app TAS Speed Arena
 * and automated stress benchmarks.
 */
public final class BlockBlastSimEngine {

    public long board = 0L;
    public final int[] cellColors = new int[64];
    public final BlockShape[] tray = new BlockShape[3];

    public long score = 0;
    public long bestScore = 0;
    public int combo = 0;
    public int maxCombo = 0;
    public int movesSinceClear = 0;
    public int piecesPlaced = 0;
    public int linesClearedTotal = 0;
    public int allClears = 0;
    public boolean gameOver = false;
    public float lastSolveMs = 0f;
    public int lastStatesEvaluated = 0;

    // Last move animation metadata
    public long lastClearedMask = 0L;
    public int lastLinesCleared = 0;
    public int lastPointsGained = 0;
    public int lastPlacedRow = -1;
    public int lastPlacedCol = -1;
    public BlockShape lastPlacedShape = null;

    private final Random rng;
    private final int totalWeight;
    private final List<BlockShape> catalog;
    private final boolean realisticSolvableDeal;

    public BlockBlastSimEngine(long seed, boolean realisticSolvableDeal) {
        this.rng = new Random(seed);
        this.realisticSolvableDeal = realisticSolvableDeal;
        this.catalog = BlockShape.getAllCanonical();
        int sum = 0;
        for (BlockShape s : catalog) sum += s.spawnWeight;
        this.totalWeight = sum;
        reset();
    }

    public void reset() {
        if (score > bestScore) bestScore = score;
        board = 0L;
        for (int i = 0; i < 64; i++) cellColors[i] = 0;
        score = 0;
        combo = 0;
        maxCombo = 0;
        movesSinceClear = 0;
        piecesPlaced = 0;
        linesClearedTotal = 0;
        allClears = 0;
        gameOver = false;
        lastClearedMask = 0L;
        lastLinesCleared = 0;
        lastPointsGained = 0;
        lastPlacedShape = null;
        dealNextTray();
    }

    private BlockShape pickWeightedShape() {
        int r = rng.nextInt(totalWeight);
        int acc = 0;
        for (BlockShape s : catalog) {
            acc += s.spawnWeight;
            if (r < acc) return s;
        }
        return catalog.get(0);
    }

    public void dealNextTray() {
        if (!realisticSolvableDeal) {
            for (int i = 0; i < 3; i++) tray[i] = pickWeightedShape();
            checkGameOver();
            return;
        }
        // Like real Block Blast, deal a tray that has at least one valid 3-piece ordering
        // when possible (up to 16 attempts), preventing artificial early dead deals.
        BlockShape[] candidate = new BlockShape[3];
        for (int attempt = 0; attempt < 16; attempt++) {
            for (int i = 0; i < 3; i++) candidate[i] = pickWeightedShape();
            if (isTraySolvableQuick(board, candidate)) {
                System.arraycopy(candidate, 0, tray, 0, 3);
                gameOver = false;
                return;
            }
        }
        System.arraycopy(candidate, 0, tray, 0, 3);
        checkGameOver();
    }

    private static boolean isTraySolvableQuick(long b0, BlockShape[] t) {
        int[][] perms = {{0,1,2},{0,2,1},{1,0,2},{1,2,0},{2,0,1},{2,1,0}};
        int[] out = new int[1];
        for (int[] p : perms) {
            BlockShape s0 = t[p[0]], s1 = t[p[1]], s2 = t[p[2]];
            for (int i = 0; i < s0.placementMasks.length; i++) {
                long m0 = s0.placementMasks[i];
                if ((b0 & m0) != 0L) continue;
                long b1 = BitboardSolver.placeAndClear(b0, m0, out);
                for (int j = 0; j < s1.placementMasks.length; j++) {
                    long m1 = s1.placementMasks[j];
                    if ((b1 & m1) != 0L) continue;
                    long b2 = BitboardSolver.placeAndClear(b1, m1, out);
                    for (int k = 0; k < s2.placementMasks.length; k++) {
                        if ((b2 & s2.placementMasks[k]) == 0L) return true;
                    }
                }
            }
        }
        return false;
    }

    public boolean canPlace(int slot, int row, int col) {
        if (slot < 0 || slot >= 3 || tray[slot] == null) return false;
        long m = tray[slot].maskAt(row, col);
        return m != -1L && (board & m) == 0L;
    }

    public boolean place(int slot, int row, int col) {
        if (!canPlace(slot, row, col)) return false;
        BlockShape sh = tray[slot];
        long m = sh.maskAt(row, col);
        for (int i = 0; i < sh.cellCount; i++) {
            int br = row + sh.cells[i][0];
            int bc = col + sh.cells[i][1];
            cellColors[br * 8 + bc] = sh.colorArgb;
        }
        BitboardSolver.ClearResult cr = BitboardSolver.placeAndClearDetailed(board, m);
        board = cr.board;
        if (cr.clearedCellsMask != 0L) {
            for (int idx = 0; idx < 64; idx++) {
                if (((cr.clearedCellsMask >>> idx) & 1L) != 0L) {
                    cellColors[idx] = 0;
                }
            }
        }

        if (cr.linesCleared > 0) {
            combo++;
            movesSinceClear = 0;
            if (combo > maxCombo) maxCombo = combo;
            linesClearedTotal += cr.linesCleared;
        } else {
            movesSinceClear++;
            if (movesSinceClear >= 3) combo = 0;
        }

        boolean allClear = (cr.linesCleared > 0 && board == 0L);
        if (allClear) allClears++;

        int pts = BitboardSolver.computeMovePoints(sh.cellCount, cr.linesCleared, combo, allClear);
        score += pts;
        if (score > bestScore) bestScore = score;
        piecesPlaced++;

        lastClearedMask = cr.clearedCellsMask;
        lastLinesCleared = cr.linesCleared;
        lastPointsGained = pts;
        lastPlacedRow = row;
        lastPlacedCol = col;
        lastPlacedShape = sh;

        tray[slot] = null;
        if (tray[0] == null && tray[1] == null && tray[2] == null) {
            dealNextTray();
        } else {
            checkGameOver();
        }
        return true;
    }

    public void checkGameOver() {
        for (int s = 0; s < 3; s++) {
            BlockShape sh = tray[s];
            if (sh == null) continue;
            for (long m : sh.placementMasks) {
                if ((board & m) == 0L) {
                    gameOver = false;
                    return;
                }
            }
        }
        gameOver = true;
    }
}
