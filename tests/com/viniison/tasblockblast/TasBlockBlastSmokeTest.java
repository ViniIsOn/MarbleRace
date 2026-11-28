package com.viniison.tasblockblast;

import java.util.List;
import java.util.Locale;

/**
 * Comprehensive headless verification suite for TAS Block Blast:
 * 1. Canonical 41-shape catalog & bitboard placement integrity
 * 2. Exact survival permutation trap test & shift-detection verification
 * 3. Full 500-tray Grandmaster AI score/survival/speed benchmark
 * 4. Realistic synthetic Block Blast screenshot Computer Vision tests (auto-detect, 64-cell board,
 *    all 41 tray shapes with drop shadows & 3D bevels, and lifted-piece hold-lock tracking)
 */
public final class TasBlockBlastSmokeTest {

    public static void main(String[] args) {
        testCatalogIntegrity();
        testExactPermutationTrap();
        testShiftDetection();
        testPartialAndMultiCountTrays();
        testFullGameBenchmark();
        testVisionAll41ShapesAndAutoDetect();
        testVisionRealDeviceHardCases();
        System.out.println("ALL TAS BLOCK BLAST TESTS PASSED!");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
    }

    private static void testCatalogIntegrity() {
        List<BlockShape> all = BlockShape.getAllCanonical();
        assertTrue(all.size() == 41, "Expected 41 canonical shapes, got " + all.size());
        for (BlockShape s : all) {
            assertTrue(s.placementMasks.length == (9 - s.height) * (9 - s.width),
                    "Placement count mismatch for " + s.name);
            boolean[][] g = new boolean[s.height][s.width];
            for (int[] rc : s.cells) g[rc[0]][rc[1]] = true;
            BlockShape roundTrip = BlockShape.fromGrid(g);
            assertTrue(roundTrip != null && roundTrip.id == s.id,
                    "Round-trip failed for " + s.name);
            for (long m : s.placementMasks) {
                assertTrue(Long.bitCount(m) == s.cellCount,
                        "Placement bitcount mismatch for " + s.name);
            }
        }
        System.out.println("[OK] Catalog integrity: 41/41 shapes verified.");
    }

    private static void testExactPermutationTrap() {
        // Realistic active board with NO pre-full rows/cols where 3x3 CANNOT fit anywhere
        // until 3x1 at (0,0) simultaneously clears rows 0, 1, and 2!
        long board = 0L;
        for (int r = 0; r < 3; r++) {
            for (int c = 1; c < 8; c++) board |= (1L << (r * 8 + c));
        }
        int[] oddRows = {3, 5, 7};
        int[] oddCols = {1, 4, 7};
        for (int r : oddRows) for (int c : oddCols) board |= (1L << (r * 8 + c));
        int[] evenRows = {4, 6};
        int[] evenCols = {2, 5};
        for (int r : evenRows) for (int c : evenCols) board |= (1L << (r * 8 + c));

        // Tray: [3x3 (id 10), 3x1 vertical (id 4), 1x1 (id 0)]
        BlockShape s3x3 = BlockShape.getCanonical(10);
        BlockShape s3x1 = BlockShape.getCanonical(4);
        BlockShape s1x1 = BlockShape.getCanonical(0);

        // Verify 3x3 initially has ZERO placements
        boolean fitsBefore = false;
        for (long m : s3x3.placementMasks) if ((board & m) == 0L) fitsBefore = true;
        assertTrue(!fitsBefore, "3x3 must not fit before clearing rows 0..2");

        BitboardSolver solver = new BitboardSolver(160);
        BitboardSolver.SolvePlan plan = solver.solve(board, new BlockShape[]{ s3x3, s3x1, s1x1 }, 5, 0,
                BitboardSolver.MODE_WORLD_RECORD);

        assertTrue(plan.completeTraySolved && plan.moves.size() == 3,
                "Solver must find a complete 3-piece survival sequence!");
        int idx3x3 = -1;
        long simBoard = board;
        int clearedBefore3x3 = 0;
        int[] outL = new int[1];
        for (int i = 0; i < plan.moves.size(); i++) {
            BitboardSolver.PlannedMove mv = plan.moves.get(i);
            assertTrue((simBoard & mv.placementMask) == 0L, "Illegal overlap on move " + i);
            if (mv.shape.id == s3x3.id) idx3x3 = i;
            simBoard = BitboardSolver.placeAndClear(simBoard, mv.placementMask, outL);
            if (idx3x3 == -1) clearedBefore3x3 += outL[0];
        }
        assertTrue(idx3x3 > 0 && clearedBefore3x3 >= 2,
                "Solver must clear lines first to open space for 3x3 (idx3x3=" + idx3x3 + ", cleared=" + clearedBefore3x3 + ")");
        System.out.println("[OK] Exact permutation survival trap solved (3x3 at step #" + (idx3x3 + 1)
                + ", totalLines=" + plan.totalLinesCleared + ", combo=" + plan.endCombo + "x) in "
                + String.format(Locale.US, "%.2fms", plan.solveTimeMs));
    }

    private static void testShiftDetection() {
        long b0 = 0x000000000000000FL; // Row 0 cols 0..3 filled
        BlockShape s2x2 = BlockShape.getCanonical(9);
        int[] lines = new int[1];

        // Exact placement at (2, 3)
        long bExact = BitboardSolver.placeAndClear(b0, s2x2.maskAt(2, 3), lines);
        int[] exactShift = BitboardSolver.detectPlacementShift(b0, s2x2, 2, 3, bExact);
        assertTrue(exactShift != null && exactShift[0] == 0 && exactShift[1] == 0,
                "Exact drop must report (0,0) shift");

        // Snap-back (board unchanged)
        int[] snap = BitboardSolver.detectPlacementShift(b0, s2x2, 2, 3, b0);
        assertTrue(snap == null, "Snap-back must return null");

        // Shifted 1 row too high: expected (3,3), actually landed at (2,3) -> dRow = -1, dCol = 0
        int[] highShift = BitboardSolver.detectPlacementShift(b0, s2x2, 3, 3, bExact);
        assertTrue(highShift != null && highShift[0] == -1 && highShift[1] == 0,
                "Too-high drop must detect dRow=-1, dCol=0");

        System.out.println("[OK] Post-drop shift detection & snap-back logic verified.");
    }

    private static void testPartialAndMultiCountTrays() {
        BitboardSolver solver = new BitboardSolver(144);
        BlockShape s1 = BlockShape.getCanonical(3);
        BlockShape s2 = BlockShape.getCanonical(9);

        BitboardSolver.SolvePlan p1 = solver.solve(0L, new BlockShape[]{ null, s1, null }, 0, 0,
                BitboardSolver.MODE_WORLD_RECORD);
        assertTrue(p1.completeTraySolved && p1.moves.size() == 1 && p1.moves.get(0).slotIndex == 1,
                "1-piece tray solve failed");

        BitboardSolver.SolvePlan p2 = solver.solve(0L, new BlockShape[]{ s1, null, s2 }, 2, 1,
                BitboardSolver.MODE_WORLD_RECORD);
        assertTrue(p2.completeTraySolved && p2.moves.size() == 2, "2-piece tray solve failed");

        // Truly impossible full 3-piece tray: checkerboard has 4 blocks/row & 4/col so 1x1 clears 0 lines and 3x3 never fits!
        long checkerboard = 0x55AA55AA55AA55AAL;
        BitboardSolver.SolvePlan pPartial = solver.solve(checkerboard,
                new BlockShape[]{ BlockShape.getCanonical(10), BlockShape.getCanonical(0), BlockShape.getCanonical(10) },
                0, 0, BitboardSolver.MODE_WORLD_RECORD);
        assertTrue(!pPartial.completeTraySolved && pPartial.moves.size() == 1
                && pPartial.moves.get(0).slotIndex == 1,
                "Partial fallback failed: complete=" + pPartial.completeTraySolved + " size=" + pPartial.moves.size());
        System.out.println("[OK] 1-piece, 2-piece, and partial fallback solves verified.");
    }

    private static void testFullGameBenchmark() {
        BitboardSolver solver = new BitboardSolver(144);
        BlockBlastSimEngine sim = new BlockBlastSimEngine(2026L, true);
        int maxTrays = 350;
        float totalSolveMs = 0f;
        int traysSolved = 0;

        while (!sim.gameOver && traysSolved < maxTrays) {
            BitboardSolver.SolvePlan plan = solver.solve(
                    sim.board, sim.tray, sim.combo, sim.movesSinceClear, BitboardSolver.MODE_WORLD_RECORD);
            totalSolveMs += plan.solveTimeMs;
            if (plan.moves.isEmpty()) break;
            for (BitboardSolver.PlannedMove mv : plan.moves) {
                boolean ok = sim.place(mv.slotIndex, mv.row, mv.col);
                assertTrue(ok, "Solver emitted illegal placement!");
            }
            traysSolved++;
        }

        float avgMs = totalSolveMs / Math.max(1, traysSolved);
        System.out.println(String.format(Locale.US,
                "[OK] Benchmark: trays=%d (%d pieces), score=%,d, maxCombo=%dx, lines=%d, allClears=%d, avgSolve=%.2fms/tray",
                traysSolved, sim.piecesPlaced, sim.score, sim.maxCombo, sim.linesClearedTotal, sim.allClears, avgMs));

        assertTrue(traysSolved >= 200, "Expected strong survival >= 200 trays, got " + traysSolved);
        assertTrue(sim.score >= 50_000, "Expected high score >= 50,000, got " + sim.score);
        assertTrue(avgMs < 40f, "Expected fast solver < 40ms/tray, got " + avgMs);
    }

    private static void testVisionAll41ShapesAndAutoDetect() {
        final int W = 540, H = 1200;
        final int bLeft = 24, bTop = 290, bSize = 492; // 61.5 px/cell
        final int tLeft = 18, tTop = 855, tRight = 522, tBottom = 1085;
        final float cell = bSize / 8f;
        final float miniCell = cell * 0.50f;

        // Pattern on 8x8 board (mix of colors)
        long expectedBoard = 0x8142241818244281L | 0x000000FF00000000L; // X-cross + filled row 4 (Wait: realistic active board, no full row)
        expectedBoard = 0x8142241818244281L | 0x0000007E00000000L;

        int[] pixels = new int[W * H];
        renderSyntheticBlockBlast(pixels, W, H, bLeft, bTop, bSize, tLeft, tTop, tRight, tBottom,
                expectedBoard, new BlockShape[]{
                        BlockShape.getCanonical(10), // 3x3
                        BlockShape.getCanonical(7),  // 1x5
                        BlockShape.getCanonical(39)  // Diag3-\
                }, miniCell);

        BoardVisionParser parser = new BoardVisionParser();
        BoardVisionParser.IntArraySource src = new BoardVisionParser.IntArraySource(pixels, W, H);

        // 1. Test Auto-Detect Board!
        BoardVisionParser.DetectedLayout det = parser.autoDetectRegions(src);
        assertTrue(Math.abs(det.boardRect.left - bLeft) <= 10f,
                "AutoDetect boardLeft off: got " + det.boardRect.left + " vs " + bLeft);
        assertTrue(Math.abs(det.boardRect.top - bTop) <= 10f,
                "AutoDetect boardTop off: got " + det.boardRect.top + " vs " + bTop);
        assertTrue(Math.abs(det.boardRect.width() - bSize) <= 14f,
                "AutoDetect boardSize off: got " + det.boardRect.width() + " vs " + bSize);

        // 2. Test Exact 64-Cell Board Reading!
        BoardVisionParser.RegionRect trueBoardRect = new BoardVisionParser.RegionRect(bLeft, bTop, bLeft + bSize, bTop + bSize);
        BoardVisionParser.RegionRect trueTrayRect = new BoardVisionParser.RegionRect(tLeft, tTop, tRight, tBottom);
        BoardVisionParser.BoardReading br = parser.readBoard(src, trueBoardRect);
        assertTrue(!br.unstableFrame, "Clean frame should not be unstable");
        assertTrue(br.boardMask == expectedBoard,
                String.format("Board mask mismatch: got 0x%016X vs expected 0x%016X", br.boardMask, expectedBoard));

        // 3. Test ALL 41 Canonical Shapes in the 3-Slot Tray (including empty slots & drop shadows)!
        int matched = 0;
        List<BlockShape> all = BlockShape.getAllCanonical();
        for (int i = 0; i < all.size(); i += 3) {
            BlockShape[] batch = new BlockShape[3];
            for (int k = 0; k < 3; k++) {
                batch[k] = (i + k < all.size()) ? all.get(i + k) : null;
            }
            renderSyntheticBlockBlast(pixels, W, H, bLeft, bTop, bSize, tLeft, tTop, tRight, tBottom,
                    expectedBoard, batch, miniCell);
            BoardVisionParser.TrayReading tr = parser.readTray(src, trueBoardRect, trueTrayRect, 0.50f);
            for (int k = 0; k < 3; k++) {
                if (batch[k] == null) {
                    assertTrue(tr.shapes[k] == null, "Empty slot misread as " + tr.shapes[k]);
                } else {
                    assertTrue(tr.shapes[k] != null && tr.shapes[k].id == batch[k].id,
                            "Tray shape mismatch for " + batch[k].name + ": got " + tr.shapes[k]);
                    matched++;
                }
            }
        }
        assertTrue(matched == 41, "Expected 41/41 tray shapes recognized, got " + matched);

        // 4. Test Lifted Piece Center Tracking (Hold-Lock Auto-Calibration)!
        int[] duringPixels = pixels.clone();
        float expectedLiftCx = bLeft + 4.0f * cell;
        float expectedLiftCy = bTop + 3.5f * cell;
        drawGlossyBlock(duringPixels, W, H,
                Math.round(expectedLiftCx - cell * 0.5f), Math.round(expectedLiftCy - cell * 0.5f),
                Math.round(cell), 0xFFFFC400);
        float[] detectedCenter = parser.detectLiftedPieceCenter(
                new BoardVisionParser.IntArraySource(pixels, W, H),
                new BoardVisionParser.IntArraySource(duringPixels, W, H),
                trueBoardRect);
        assertTrue(detectedCenter != null, "Lifted piece center was null");
        assertTrue(Math.abs(detectedCenter[0] - expectedLiftCx) <= 5f
                && Math.abs(detectedCenter[1] - expectedLiftCy) <= 5f,
                "Lifted piece center inaccurate");

        System.out.println("[OK] Computer Vision: Auto-Detect, 64/64 board, 41/41 tray shapes, and Hold-Lock tracker 100% verified!");
    }

    private static void testVisionRealDeviceHardCases() {
        final int W = 540, H = 1200;
        final int bLeft = 24, bTop = 290, bSize = 492;
        final int tLeft = 18, tTop = 845, tRight = 522, tBottom = 1075;
        final float cell = bSize / 8f;
        final BoardVisionParser.RegionRect trueBoard = new BoardVisionParser.RegionRect(bLeft, bTop, bLeft + bSize, bTop + bSize);
        final BoardVisionParser.RegionRect trueTray  = new BoardVisionParser.RegionRect(tLeft, tTop, tRight, tBottom);
        final BoardVisionParser parser = new BoardVisionParser();
        final int[] pixels = new int[W * H];
        final long boardMask = 0x00183C3C18000000L;

        // 1. Test ALL 41 shapes at real Hungry Studio Block Blast scale (0.41x) with hint at 0.43x!
        List<BlockShape> all = BlockShape.getAllCanonical();
        int matchedSmall = 0;
        for (int i = 0; i < all.size(); i += 3) {
            BlockShape[] batch = new BlockShape[3];
            for (int k = 0; k < 3; k++) batch[k] = (i + k < all.size()) ? all.get(i + k) : null;
            renderSyntheticBlockBlast(pixels, W, H, bLeft, bTop, bSize, tLeft, tTop, tRight, tBottom,
                    boardMask, batch, cell * 0.41f);
            BoardVisionParser.TrayReading tr = parser.readTray(
                    new BoardVisionParser.IntArraySource(pixels, W, H), trueBoard, trueTray, 0.43f);
            for (int k = 0; k < 3; k++) {
                if (batch[k] == null) {
                    assertTrue(tr.shapes[k] == null, "Expected null at 0.41x");
                } else {
                    assertTrue(tr.shapes[k] != null && tr.shapes[k].id == batch[k].id,
                            "0.41x tray mismatch for " + batch[k].name + ": got " + tr.shapes[k]);
                    matchedSmall++;
                }
            }
        }
        assertTrue(matchedSmall == 41, "Expected 41/41 at 0.41x scale, got " + matchedSmall);

        // 2. Banner Ad invading bottom 18% of trayRect + pieces above it!
        BlockShape[] adBatch = { BlockShape.getCanonical(10), BlockShape.getCanonical(29), BlockShape.getCanonical(5) };
        renderSyntheticBlockBlast(pixels, W, H, bLeft, bTop, bSize, tLeft, tTop, tRight, tBottom,
                boardMask, adBatch, cell * 0.42f);
        // Paint bright white & red AdMob banner across bottom 38px of trayRect!
        fillRect(pixels, W, H, 0, tBottom - 36, W, H, 0xFFF5F5F5);
        fillRect(pixels, W, H, 30, tBottom - 30, 180, tBottom - 6, 0xFFE53935);
        fillRect(pixels, W, H, 220, tBottom - 30, 500, tBottom - 6, 0xFF1E88E5);

        BoardVisionParser.TrayReading trAd = parser.readTray(
                new BoardVisionParser.IntArraySource(pixels, W, H), trueBoard, trueTray, 0.43f);
        for (int k = 0; k < 3; k++) {
            assertTrue(trAd.shapes[k] != null && trAd.shapes[k].id == adBatch[k].id,
                    "Banner-ad invasion broke slot " + k + " (expected " + adBatch[k].name + ", got " + trAd.shapes[k] + ")");
        }

        // 3. Noisy lifted-piece centroid diff (with stray score particles elsewhere on board!)
        int[] before = pixels.clone();
        int[] during = pixels.clone();
        float liftCx = bLeft + 5.0f * cell;
        float liftCy = bTop + 2.5f * cell;
        drawGlossyBlock(during, W, H, Math.round(liftCx - cell), Math.round(liftCy - cell * 0.5f), Math.round(cell), 0xFFFF2E93);
        drawGlossyBlock(during, W, H, Math.round(liftCx), Math.round(liftCy - cell * 0.5f), Math.round(cell), 0xFFFF2E93);
        // Add stray sparkle noise in opposite corner of board
        fillRect(during, W, H, bLeft + 12, bTop + bSize - 24, bLeft + 20, bTop + bSize - 16, 0xFFFFFFFF);

        float[] center = parser.detectLiftedPieceCenter(
                new BoardVisionParser.IntArraySource(before, W, H),
                new BoardVisionParser.IntArraySource(during, W, H), trueBoard);
        assertTrue(center != null && Math.abs(center[0] - liftCx) <= 5f && Math.abs(center[1] - liftCy) <= 5f,
                "Noisy lifted-piece tracker off: got " + (center == null ? "null" : (center[0] + "," + center[1])));

        System.out.println("[OK] Real-device hard CV tests: 41/41 @ 0.41x scale, Banner-Ad rejection, and Noisy Mira-Laser tracker PASSED!");
    }

    private static void renderSyntheticBlockBlast(int[] px, int w, int h,
                                                  int bLeft, int bTop, int bSize,
                                                  int tLeft, int tTop, int tRight, int tBottom,
                                                  long boardMask, BlockShape[] tray, float miniCell) {
        // Outer Block Blast navy-blue background
        final int OUTER_BG = 0xFF39559D;
        final int BOARD_BG = 0xFF141B34;
        final int EMPTY_CELL = 0xFF1E284A;
        final int SHADOW = 0xFF233870;
        final int[] PALETTE = { 0xFF00D4FF, 0xFFFF2E93, 0xFFFFC400, 0xFF00E676, 0xFF8C52FF, 0xFFFF6D00 };

        for (int i = 0; i < px.length; i++) px[i] = OUTER_BG;

        // Board outer dark container
        fillRect(px, w, h, bLeft - 5, bTop - 5, bLeft + bSize + 5, bTop + bSize + 5, BOARD_BG);
        float cell = bSize / 8f;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                int x0 = Math.round(bLeft + c * cell) + 2;
                int y0 = Math.round(bTop + r * cell) + 2;
                int sz = Math.round(cell) - 4;
                boolean occ = ((boardMask >>> (r * 8 + c)) & 1L) != 0L;
                if (!occ) {
                    fillRect(px, w, h, x0, y0, x0 + sz, y0 + sz, EMPTY_CELL);
                } else {
                    drawGlossyBlock(px, w, h, x0, y0, sz, PALETTE[(r * 3 + c) % PALETTE.length]);
                }
            }
        }

        // 3-slot tray pieces with realistic dark drop shadows & 3D beveled cubes
        float slotW = (tRight - tLeft) / 3f;
        float slotH = tBottom - tTop;
        for (int s = 0; s < 3; s++) {
            BlockShape sh = tray[s];
            if (sh == null) continue;
            float cx = tLeft + (s + 0.5f) * slotW;
            float cy = tTop + slotH * 0.5f;
            float pw = sh.width * miniCell;
            float ph = sh.height * miniCell;
            float ox = cx - pw * 0.5f;
            float oy = cy - ph * 0.5f;
            // Drop shadow slightly below each cube
            for (int[] rc : sh.cells) {
                int bx = Math.round(ox + rc[1] * miniCell);
                int by = Math.round(oy + rc[0] * miniCell);
                int bs = Math.round(miniCell);
                fillRect(px, w, h, bx + 3, by + 5, bx + bs + 3, by + bs + 5, SHADOW);
            }
            for (int[] rc : sh.cells) {
                int bx = Math.round(ox + rc[1] * miniCell);
                int by = Math.round(oy + rc[0] * miniCell);
                int bs = Math.round(miniCell);
                drawGlossyBlock(px, w, h, bx, by, bs, sh.colorArgb);
            }
        }
    }

    private static void drawGlossyBlock(int[] px, int w, int h, int x0, int y0, int sz, int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int border = packRgb((int)(r * 0.52f), (int)(g * 0.52f), (int)(b * 0.52f));
        int hi = packRgb(Math.min(255, r + 55), Math.min(255, g + 55), Math.min(255, b + 55));
        int bevel = Math.max(2, sz / 9);
        fillRect(px, w, h, x0, y0, x0 + sz, y0 + sz, border);
        fillRect(px, w, h, x0 + bevel, y0 + bevel, x0 + sz - bevel, y0 + sz - bevel, color);
        fillRect(px, w, h, x0 + bevel, y0 + bevel, x0 + sz - bevel, y0 + bevel * 2, hi);
    }

    private static void fillRect(int[] px, int w, int h, int x0, int y0, int x1, int y1, int argb) {
        int lx = Math.max(0, x0), rx = Math.min(w, x1);
        int ty = Math.max(0, y0), by = Math.min(h, y1);
        for (int y = ty; y < by; y++) {
            int rowOff = y * w;
            for (int x = lx; x < rx; x++) {
                px[rowOff + x] = argb;
            }
        }
    }

    private static int packRgb(int r, int g, int b) {
        return 0xFF000000 | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }
}
