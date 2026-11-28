package com.viniison.tasblockblast;

import java.util.Arrays;

/**
 * High-speed, theme-adaptive Computer Vision parser for real Block Blast screens.
 * Operates on a pure PixelSource interface so it runs identically on Android
 * MediaProjection ImageReader buffers and on headless JVM verification tests.
 */
public final class BoardVisionParser {

    public interface PixelSource {
        int getWidth();
        int getHeight();
        /** Returns packed 0xFFRRGGBB pixel at (x, y), clamped to bounds. */
        int getRgb(int x, int y);
    }

    /** Direct wrapper around Android ImageReader RGBA_8888 plane bytes (respects rowStride & pixelStride). */
    public static final class RgbaBufferSource implements PixelSource {
        private final byte[] data;
        private final int width;
        private final int height;
        private final int rowStride;
        private final int pixelStride;

        public RgbaBufferSource(byte[] data, int width, int height, int rowStride, int pixelStride) {
            this.data = data;
            this.width = width;
            this.height = height;
            this.rowStride = rowStride;
            this.pixelStride = pixelStride;
        }

        @Override public int getWidth() { return width; }
        @Override public int getHeight() { return height; }

        @Override
        public int getRgb(int x, int y) {
            if (x < 0) x = 0; else if (x >= width) x = width - 1;
            if (y < 0) y = 0; else if (y >= height) y = height - 1;
            int idx = y * rowStride + x * pixelStride;
            if (idx < 0 || idx + 2 >= data.length) return 0xFF000000;
            int r = data[idx] & 0xFF;
            int g = data[idx + 1] & 0xFF;
            int b = data[idx + 2] & 0xFF;
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }
    }

    /** Direct wrapper around packed ARGB int[] arrays (Bitmaps & JVM tests). */
    public static final class IntArraySource implements PixelSource {
        private final int[] pixels;
        private final int width;
        private final int height;

        public IntArraySource(int[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }

        @Override public int getWidth() { return width; }
        @Override public int getHeight() { return height; }

        @Override
        public int getRgb(int x, int y) {
            if (x < 0) x = 0; else if (x >= width) x = width - 1;
            if (y < 0) y = 0; else if (y >= height) y = height - 1;
            return pixels[y * width + x];
        }
    }

    public static final class RegionRect {
        public float left;
        public float top;
        public float right;
        public float bottom;

        public RegionRect(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public float width() { return Math.max(1f, right - left); }
        public float height() { return Math.max(1f, bottom - top); }
        public float centerX() { return (left + right) * 0.5f; }
        public float centerY() { return (top + bottom) * 0.5f; }
    }

    public static final class DetectedLayout {
        public final RegionRect boardRect;
        public final RegionRect trayRect;
        public final float confidence;

        public DetectedLayout(RegionRect boardRect, RegionRect trayRect, float confidence) {
            this.boardRect = boardRect;
            this.trayRect = trayRect;
            this.confidence = confidence;
        }
    }

    public static final class BoardReading {
        public final long boardMask;
        public final boolean unstableFrame;
        public final float emptyR, emptyG, emptyB, emptyLum;
        public final int filledCount;

        public BoardReading(long boardMask, boolean unstableFrame,
                            float emptyR, float emptyG, float emptyB, float emptyLum, int filledCount) {
            this.boardMask = boardMask;
            this.unstableFrame = unstableFrame;
            this.emptyR = emptyR;
            this.emptyG = emptyG;
            this.emptyB = emptyB;
            this.emptyLum = emptyLum;
            this.filledCount = filledCount;
        }
    }

    public static final class TrayReading {
        public final BlockShape[] shapes = new BlockShape[3];
        public final float[] slotCenterX = new float[3];
        public final float[] slotCenterY = new float[3];
        public final float[] slotConfidence = new float[3];
        public final int activeCount;
        public final float refinedTrayScale;

        public TrayReading(int activeCount, float refinedTrayScale) {
            this.activeCount = activeCount;
            this.refinedTrayScale = refinedTrayScale;
        }
    }

    // Learned empty-cell baseline (persisted across frames for theme invariance)
    private boolean hasEmptyBaseline = false;
    private float baseEmptyR = 27f;
    private float baseEmptyG = 36f;
    private float baseEmptyB = 68f;
    private float baseEmptyLum = 37f;
    private float baseEmptySat = 0.58f;

    public void resetBaseline() {
        hasEmptyBaseline = false;
    }

    /**
     * Automatically detects the 8x8 square Block Blast board and the 3-slot tray below it.
     *
     * Stage 1: Median outer-background estimation + horizontal/vertical contiguous projection
     *          pinpoints the exact dark 8x8 board container (skipping narrow score text above).
     * Stage 2: Exact 8-fold grid-line periodicity refinement trims the outer frame bezel down
     *          to sub-2px alignment on the true 8x8 cells.
     * Stage 3: Coarse-to-fine grid periodicity fallback for textured/gradient backgrounds.
     */
    public DetectedLayout autoDetectRegions(PixelSource src) {
        int w = src.getWidth();
        int h = src.getHeight();

        // Sample outer background RGB via median along left/right side margins & top/bottom safe strips
        int[] bgRs = new int[64], bgGs = new int[64], bgBs = new int[64];
        int bgCnt = 0;
        for (int i = 0; i < 16; i++) {
            int sy = Math.round(h * (0.14f + i * 0.045f));
            for (int sx : new int[]{ Math.max(2, (int)(w * 0.015f)), Math.min(w - 3, (int)(w * 0.985f)) }) {
                if (bgCnt < 64) {
                    int c = src.getRgb(sx, sy);
                    bgRs[bgCnt] = (c >> 16) & 0xFF;
                    bgGs[bgCnt] = (c >> 8) & 0xFF;
                    bgBs[bgCnt] = c & 0xFF;
                    bgCnt++;
                }
            }
        }
        Arrays.sort(bgRs, 0, bgCnt);
        Arrays.sort(bgGs, 0, bgCnt);
        Arrays.sort(bgBs, 0, bgCnt);
        float bgR = bgRs[bgCnt / 2];
        float bgG = bgGs[bgCnt / 2];
        float bgB = bgBs[bgCnt / 2];
        float bgLum = lum(bgR, bgG, bgB);

        // Stage 1: Contiguous non-background vertical projection (board spans ~85-95% width solidly)
        int yStart = Math.round(h * 0.12f);
        int yEnd = Math.round(h * 0.80f);
        int bestRunStart = -1, bestRunLen = 0;
        int curStart = -1;
        int xSampleStart = Math.round(w * 0.16f);
        int xSampleEnd = Math.round(w * 0.84f);
        int xStep = Math.max(3, (xSampleEnd - xSampleStart) / 36);

        for (int y = yStart; y <= yEnd; y++) {
            int nonBg = 0, tot = 0;
            for (int x = xSampleStart; x <= xSampleEnd; x += xStep) {
                if (colorDist(src.getRgb(x, y), bgR, bgG, bgB) > 24f) nonBg++;
                tot++;
            }
            boolean isBoardRow = (tot > 0 && (nonBg / (float) tot) >= 0.78f);
            if (isBoardRow) {
                if (curStart < 0) curStart = y;
                int len = y - curStart + 1;
                if (len > bestRunLen) {
                    bestRunLen = len;
                    bestRunStart = curStart;
                }
            } else {
                curStart = -1;
            }
        }

        float fLeft, fTop, fSize;
        float fineBestScore;

        if (bestRunLen >= w * 0.68f && bestRunLen <= w * 1.06f) {
            int outerTop = bestRunStart;
            int outerBot = bestRunStart + bestRunLen - 1;

            // Horizontal projection inside [outerTop..outerBot] to get exact outerLeft..outerRight
            int bestColStart = -1, bestColLen = 0, curCol = -1;
            int yIn0 = outerTop + Math.max(4, bestRunLen / 16);
            int yIn1 = outerBot - Math.max(4, bestRunLen / 16);
            int yStep = Math.max(3, (yIn1 - yIn0) / 32);
            for (int x = 0; x < w; x++) {
                int nonBg = 0, tot = 0;
                for (int y = yIn0; y <= yIn1; y += yStep) {
                    if (colorDist(src.getRgb(x, y), bgR, bgG, bgB) > 24f) nonBg++;
                    tot++;
                }
                if (tot > 0 && (nonBg / (float) tot) >= 0.78f) {
                    if (curCol < 0) curCol = x;
                    int len = x - curCol + 1;
                    if (len > bestColLen) {
                        bestColLen = len;
                        bestColStart = curCol;
                    }
                } else {
                    curCol = -1;
                }
            }

            float outerLeft = (bestColLen >= w * 0.68f) ? bestColStart : (w - bestRunLen) * 0.5f;
            float outerW = (bestColLen >= w * 0.68f) ? bestColLen : bestRunLen;
            float outerSize = Math.min(outerW, bestRunLen);
            float baseLeft = outerLeft + (outerW - outerSize) * 0.5f;
            float baseTop = outerTop + (bestRunLen - outerSize) * 0.5f;

            // Stage 2: Exact bezel-trim & 8-fold internal grid-line lock (0..18px bezel inset)
            fLeft = baseLeft;
            fTop = baseTop;
            fSize = outerSize;
            fineBestScore = -1e9f;
            int maxBezel = Math.min(22, Math.max(8, Math.round(outerSize * 0.045f)));

            for (int inset = 0; inset <= maxBezel; inset++) {
                float sz = outerSize - inset * 2f;
                if (sz < w * 0.65f) break;
                for (int dl = -2; dl <= 2; dl++) {
                    for (int dt = -2; dt <= 2; dt++) {
                        float lf = baseLeft + inset + dl;
                        float tp = baseTop + inset + dt;
                        float sc = scoreGridPeriodicity(src, lf, tp, sz);
                        if (sc > fineBestScore) {
                            fineBestScore = sc;
                            fLeft = lf;
                            fTop = tp;
                            fSize = sz;
                        }
                    }
                }
            }
            fineBestScore += 35f; // Strong projection lock confidence bonus
        } else {
            // Stage 3: Fallback coarse-to-fine scan for gradient/patterned backgrounds
            float bestScore = -1e9f;
            float bestLeft = w * 0.05f;
            float bestTop = h * 0.24f;
            float bestSize = w * 0.90f;

            int minSize = (int) (w * 0.80f);
            int maxSize = (int) (w * 0.97f);
            int stepSize = Math.max(6, w / 64);
            int minTop = (int) (h * 0.14f);
            int maxTop = (int) (h * 0.44f);
            int stepTop = Math.max(6, h / 96);

            for (int size = minSize; size <= maxSize; size += stepSize) {
                int centerLeft = (w - size) / 2;
                for (int top = minTop; top <= maxTop; top += stepTop) {
                    if (top + size > h * 0.78f) continue;
                    float sc = scoreBoardCandidate(src, centerLeft, top, size, bgR, bgG, bgB, bgLum);
                    if (sc > bestScore) {
                        bestScore = sc;
                        bestLeft = centerLeft;
                        bestTop = top;
                        bestSize = size;
                    }
                }
            }

            fineBestScore = bestScore;
            fLeft = bestLeft;
            fTop = bestTop;
            fSize = bestSize;
            int fineRange = Math.max(8, stepSize);
            for (int ds = -fineRange; ds <= fineRange; ds += 2) {
                float sz = bestSize + ds;
                if (sz < w * 0.76f || sz > w * 0.99f) continue;
                for (int dl = -6; dl <= 6; dl += 2) {
                    float lf = (w - sz) * 0.5f + dl;
                    if (lf < 0 || lf + sz > w) continue;
                    for (int dt = -fineRange; dt <= fineRange; dt += 2) {
                        float tp = bestTop + dt;
                        if (tp < h * 0.10f || tp + sz > h * 0.80f) continue;
                        float sc = scoreBoardCandidate(src, lf, tp, sz, bgR, bgG, bgB, bgLum);
                        if (sc > fineBestScore) {
                            fineBestScore = sc;
                            fLeft = lf;
                            fTop = tp;
                            fSize = sz;
                        }
                    }
                }
            }
        }

        RegionRect boardRect = new RegionRect(fLeft, fTop, fLeft + fSize, fTop + fSize);
        float boardBottom = fTop + fSize;
        float cellPx = fSize / 8f;
        float trayLeft = Math.max(0f, fLeft - cellPx * 0.15f);
        float trayRight = Math.min(w, fLeft + fSize + cellPx * 0.15f);
        float trayTop = Math.min(h - cellPx * 2.5f, boardBottom + cellPx * 0.45f);
        float trayBottom = Math.min(h * 0.94f, trayTop + cellPx * 3.15f);
        if (trayBottom - trayTop < cellPx * 1.8f) {
            trayBottom = Math.min(h * 0.97f, trayTop + cellPx * 2.2f);
        }
        RegionRect trayRect = new RegionRect(trayLeft, trayTop, trayRight, trayBottom);

        float conf = clamp01((fineBestScore + 10f) / 60f);
        return new DetectedLayout(boardRect, trayRect, conf);
    }

    /**
     * Scores exact 8x8 alignment by measuring how cleanly the 7 internal vertical & horizontal
     * grid dividers fall in dark gaps between the 8x8 cell centers.
     */
    private float scoreGridPeriodicity(PixelSource src, float left, float top, float size) {
        float cell = size / 8f;
        float dipSum = 0f;
        int samples = 0;
        for (int i = 1; i < 8; i++) {
            int gx = Math.round(left + i * cell);
            int gy = Math.round(top + i * cell);
            for (int k = 0; k < 8; k++) {
                int mx = Math.round(left + (k + 0.5f) * cell);
                int my = Math.round(top + (k + 0.5f) * cell);
                float lMid = lum(src.getRgb(mx, my));
                float lV = lum(src.getRgb(gx, my));
                float lH = lum(src.getRgb(mx, gy));
                // Also compare immediate left/right of divider to confirm local dark valley
                float lAdjV = 0.5f * (lum(src.getRgb(gx - Math.max(2, Math.round(cell * 0.15f)), my))
                        + lum(src.getRgb(gx + Math.max(2, Math.round(cell * 0.15f)), my)));
                float lAdjH = 0.5f * (lum(src.getRgb(mx, gy - Math.max(2, Math.round(cell * 0.15f))))
                        + lum(src.getRgb(mx, gy + Math.max(2, Math.round(cell * 0.15f)))));
                dipSum += clamp(lAdjV - lV, -12f, 32f) + clamp(lAdjH - lH, -12f, 32f);
                dipSum += clamp(lMid - 0.5f * (lV + lH), -10f, 25f) * 0.35f;
                samples++;
            }
        }
        return dipSum / Math.max(1, samples);
    }

    private float scoreBoardCandidate(PixelSource src, float left, float top, float size,
                                      float bgR, float bgG, float bgB, float bgLum) {
        float cell = size / 8f;
        // 1. Check 8-fold grid-line darkness/consistency vs cell interiors
        float lineLumSum = 0f;
        float midLumSum = 0f;
        int darkCells = 0;
        int samples = 0;

        for (int i = 1; i < 8; i++) {
            int gx = Math.round(left + i * cell);
            int gy = Math.round(top + i * cell);
            for (int k = 0; k < 8; k++) {
                int mx = Math.round(left + (k + 0.5f) * cell);
                int my = Math.round(top + (k + 0.5f) * cell);
                int cVLine = src.getRgb(gx, my);
                int cHLine = src.getRgb(mx, gy);
                int cMid = src.getRgb(mx, my);

                float lV = lum(cVLine);
                float lH = lum(cHLine);
                float lM = lum(cMid);
                lineLumSum += (lV + lH) * 0.5f;
                midLumSum += lM;
                if (lM < bgLum - 8f || lM < 92f) darkCells++;
                samples++;
            }
        }
        float avgLineLum = lineLumSum / Math.max(1, samples);
        float avgMidLum = midLumSum / Math.max(1, samples);

        // 2. Check sharp contrast across all 4 outer borders (outside should resemble bg, inside darker)
        float borderContrast = 0f;
        int bCount = 0;
        int pad = Math.max(4, Math.round(cell * 0.14f));
        for (int k = 0; k < 8; k++) {
            int mx = Math.round(left + (k + 0.5f) * cell);
            int my = Math.round(top + (k + 0.5f) * cell);
            // Top & bottom border step
            float outT = colorDist(src.getRgb(mx, Math.round(top) - pad), bgR, bgG, bgB);
            float inT  = lum(src.getRgb(mx, Math.round(top) + pad));
            float outB = colorDist(src.getRgb(mx, Math.round(top + size) + pad), bgR, bgG, bgB);
            float inB  = lum(src.getRgb(mx, Math.round(top + size) - pad));
            // Left & right border step
            float outL = colorDist(src.getRgb(Math.round(left) - pad, my), bgR, bgG, bgB);
            float inL  = lum(src.getRgb(Math.round(left) + pad, my));
            float outR = colorDist(src.getRgb(Math.round(left + size) + pad, my), bgR, bgG, bgB);
            float inR  = lum(src.getRgb(Math.round(left + size) - pad, my));

            float outerBgMatch = (outT < 35f ? 1f : 0f) + (outB < 35f ? 1f : 0f)
                    + (outL < 35f ? 1f : 0f) + (outR < 35f ? 1f : 0f);
            float insideDark = (inT < bgLum - 6f ? 1f : 0f) + (inB < bgLum - 6f ? 1f : 0f)
                    + (inL < bgLum - 6f ? 1f : 0f) + (inR < bgLum - 6f ? 1f : 0f);
            borderContrast += outerBgMatch * 1.4f + insideDark * 1.8f;
            bCount++;
        }
        borderContrast /= Math.max(1, bCount);

        // 3. Grid-line dip: true grid dividers sit consistently darker than cell centers
        float gridDip = clamp((avgMidLum - avgLineLum), -15f, 35f);
        float darkFrac = darkCells / (float) Math.max(1, samples);
        // Penalize board lines that are brighter than outer background
        float lineDarkBonus = (avgLineLum < bgLum - 10f) ? 14f : ((avgLineLum < 75f) ? 10f : -12f);

        return borderContrast * 5.0f + gridDip * 1.35f + darkFrac * 22.0f + lineDarkBonus;
    }

    /**
     * Reads the 8x8 board state as a 64-bit bitboard using adaptive empty-cell clustering.
     */
    public BoardReading readBoard(PixelSource src, RegionRect boardRect) {
        float cellW = boardRect.width() / 8f;
        float cellH = boardRect.height() / 8f;

        float[] cellR = new float[64];
        float[] cellG = new float[64];
        float[] cellB = new float[64];
        float[] cellLum = new float[64];
        float[] cellSat = new float[64];
        float[] cellSpread = new float[64];

        int flashCells = 0;

        for (int r = 0; r < 8; r++) {
            float y0 = boardRect.top + r * cellH;
            for (int c = 0; c < 8; c++) {
                float x0 = boardRect.left + c * cellW;
                int idx = r * 8 + c;

                float sr = 0, sg = 0, sb = 0, sLum = 0, sSat = 0;
                float minL = 255f, maxL = 0f;
                int cnt = 0;

                // 5x5 grid inside inner 54% of the cell (avoids grid lines & outer bevels)
                for (int sy = 0; sy < 5; sy++) {
                    int py = Math.round(y0 + cellH * (0.23f + sy * 0.135f));
                    for (int sx = 0; sx < 5; sx++) {
                        int px = Math.round(x0 + cellW * (0.23f + sx * 0.135f));
                        int rgb = src.getRgb(px, py);
                        int cr = (rgb >> 16) & 0xFF;
                        int cg = (rgb >> 8) & 0xFF;
                        int cb = rgb & 0xFF;
                        float l = lum(cr, cg, cb);
                        sr += cr; sg += cg; sb += cb;
                        sLum += l;
                        sSat += sat(cr, cg, cb);
                        if (l < minL) minL = l;
                        if (l > maxL) maxL = l;
                        cnt++;
                    }
                }
                cellR[idx] = sr / cnt;
                cellG[idx] = sg / cnt;
                cellB[idx] = sb / cnt;
                cellLum[idx] = sLum / cnt;
                cellSat[idx] = sSat / cnt;
                cellSpread[idx] = maxL - minL;

                if (cellLum[idx] > 232f && cellSat[idx] < 0.16f) {
                    flashCells++;
                }
            }
        }

        // Identify the empty-cell color cluster (darkest flat cells on the board)
        Integer[] order = new Integer[64];
        for (int i = 0; i < 64; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Float.compare(cellLum[a], cellLum[b]));

        float minCellLum = cellLum[order[0]];
        float candR = 0, candG = 0, candB = 0, candLum = 0, candSat = 0;
        int candCount = 0;
        for (int k = 0; k < 64; k++) {
            int idx = order[k];
            if (cellLum[idx] <= minCellLum + 16f && cellSpread[idx] < 38f) {
                candR += cellR[idx];
                candG += cellG[idx];
                candB += cellB[idx];
                candLum += cellLum[idx];
                candSat += cellSat[idx];
                candCount++;
            }
        }
        if (candCount >= 3 && (minCellLum < 125f)) {
            float nR = candR / candCount;
            float nG = candG / candCount;
            float nB = candB / candCount;
            float nLum = candLum / candCount;
            float nSat = candSat / candCount;
            if (!hasEmptyBaseline) {
                baseEmptyR = nR; baseEmptyG = nG; baseEmptyB = nB;
                baseEmptyLum = nLum; baseEmptySat = nSat;
                hasEmptyBaseline = true;
            } else {
                // Smooth update only when cluster looks genuinely like empty cells (not a 100% full board!)
                float dBase = colorDist(nR, nG, nB, baseEmptyR, baseEmptyG, baseEmptyB);
                if (dBase < 38f || (candCount >= 16 && nLum < 105f)) {
                    float alpha = (dBase < 22f) ? 0.25f : 0.15f;
                    baseEmptyR += (nR - baseEmptyR) * alpha;
                    baseEmptyG += (nG - baseEmptyG) * alpha;
                    baseEmptyB += (nB - baseEmptyB) * alpha;
                    baseEmptyLum += (nLum - baseEmptyLum) * alpha;
                    baseEmptySat += (nSat - baseEmptySat) * alpha;
                }
            }
        }

        long mask = 0L;
        int filled = 0;
        for (int idx = 0; idx < 64; idx++) {
            float d = colorDist(cellR[idx], cellG[idx], cellB[idx], baseEmptyR, baseEmptyG, baseEmptyB);
            float lumJump = cellLum[idx] - baseEmptyLum;
            float satJump = cellSat[idx] - baseEmptySat;
            boolean isFilled = (d > 38f)
                    || (lumJump > 26f && d > 25f)
                    || (satJump > 0.22f && d > 24f && lumJump > 10f);
            if (isFilled) {
                mask |= (1L << idx);
                filled++;
            }
        }

        boolean unstable = flashCells >= 12;
        return new BoardReading(mask, unstable, baseEmptyR, baseEmptyG, baseEmptyB, baseEmptyLum, filled);
    }

    /**
     * Reads all 3 tray slots and recognizes every Block Blast polyomino shape with
     * shadow filtering, tight bounding-box extraction, and multi-hypothesis grid/template scoring.
     */
    public TrayReading readTray(PixelSource src, RegionRect boardRect, RegionRect trayRect, float trayScaleHint) {
        float boardCellPx = boardRect.width() / 8f;
        float slotW = trayRect.width() / 3f;

        // Estimate exact tray background RGB from top & bottom horizontal strips of trayRect
        float[] bgStats = estimateTrayBackground(src, trayRect);
        float bgR = bgStats[0], bgG = bgStats[1], bgB = bgStats[2];
        float bgLum = lum(bgR, bgG, bgB);
        float bgSat = sat(bgR, bgG, bgB);

        BlockShape[] shapes = new BlockShape[3];
        float[] cx = new float[3];
        float[] cy = new float[3];
        float[] conf = new float[3];
        int active = 0;
        float observedCellSum = 0f;
        int observedCellCnt = 0;

        for (int s = 0; s < 3; s++) {
            float sLeft = trayRect.left + s * slotW;
            float sRight = sLeft + slotW;
            // Small horizontal inset to avoid touching neighboring slot pieces
            float padX = slotW * 0.03f;
            float padY = trayRect.height() * 0.04f;
            RegionRect slotRect = new RegionRect(
                    sLeft + padX, trayRect.top + padY,
                    sRight - padX, trayRect.bottom - padY);

            cx[s] = slotRect.centerX();
            cy[s] = slotRect.centerY();

            SlotResult sr = recognizeSlot(src, slotRect, bgR, bgG, bgB, bgLum, bgSat, boardCellPx, trayScaleHint);
            if (sr != null && sr.shape != null) {
                shapes[s] = sr.shape;
                cx[s] = sr.centerX;
                cy[s] = sr.centerY;
                conf[s] = sr.confidence;
                active++;
                // Non-square shapes give an unambiguous measurement of trayScale!
                if (sr.shape.width != sr.shape.height && sr.observedMiniCellPx > boardCellPx * 0.28f) {
                    observedCellSum += sr.observedMiniCellPx;
                    observedCellCnt++;
                }
            }
        }

        float refinedScale = trayScaleHint;
        if (observedCellCnt > 0) {
            float obsScale = (observedCellSum / observedCellCnt) / boardCellPx;
            if (obsScale >= 0.34f && obsScale <= 0.72f) {
                refinedScale = trayScaleHint * 0.7f + obsScale * 0.3f;
            }
        }

        TrayReading out = new TrayReading(active, refinedScale);
        for (int i = 0; i < 3; i++) {
            out.shapes[i] = shapes[i];
            out.slotCenterX[i] = cx[i];
            out.slotCenterY[i] = cy[i];
            out.slotConfidence[i] = conf[i];
        }
        return out;
    }

    private static final class SlotResult {
        BlockShape shape;
        float centerX, centerY;
        float confidence;
        float observedMiniCellPx;
    }

    private float[] estimateTrayBackground(PixelSource src, RegionRect trayRect) {
        int samples = 48;
        int[] rs = new int[samples];
        int[] gs = new int[samples];
        int[] bs = new int[samples];
        int k = 0;
        // Sample along top edge, bottom edge, and the two vertical dividers between slots
        for (int i = 0; i < 16 && k < samples; i++) {
            float t = (i + 0.5f) / 16f;
            int cTop = src.getRgb(Math.round(trayRect.left + t * trayRect.width()), Math.round(trayRect.top + 3));
            rs[k] = (cTop >> 16) & 0xFF; gs[k] = (cTop >> 8) & 0xFF; bs[k] = cTop & 0xFF; k++;
            if (k < samples) {
                int cBot = src.getRgb(Math.round(trayRect.left + t * trayRect.width()), Math.round(trayRect.bottom - 3));
                rs[k] = (cBot >> 16) & 0xFF; gs[k] = (cBot >> 8) & 0xFF; bs[k] = cBot & 0xFF; k++;
            }
        }
        for (int i = 0; i < 8 && k < samples; i++) {
            float t = (i + 0.5f) / 8f;
            int y = Math.round(trayRect.top + t * trayRect.height());
            int cDiv1 = src.getRgb(Math.round(trayRect.left + trayRect.width() / 3f), y);
            rs[k] = (cDiv1 >> 16) & 0xFF; gs[k] = (cDiv1 >> 8) & 0xFF; bs[k] = cDiv1 & 0xFF; k++;
            if (k < samples) {
                int cDiv2 = src.getRgb(Math.round(trayRect.left + trayRect.width() * 2f / 3f), y);
                rs[k] = (cDiv2 >> 16) & 0xFF; gs[k] = (cDiv2 >> 8) & 0xFF; bs[k] = cDiv2 & 0xFF; k++;
            }
        }
        Arrays.sort(rs, 0, k);
        Arrays.sort(gs, 0, k);
        Arrays.sort(bs, 0, k);
        int mid = k / 2;
        return new float[]{ rs[mid], gs[mid], bs[mid] };
    }

    private SlotResult recognizeSlot(PixelSource src, RegionRect slotRect,
                                     float bgR, float bgG, float bgB, float bgLum, float bgSat,
                                     float boardCellPx, float trayScaleHint) {
        final int GW = 72;
        final int GH = 72;
        boolean[][] raw = new boolean[GH][GW];
        float[][] lumGrid = new float[GH][GW];

        float stepX = slotRect.width() / GW;
        float stepY = slotRect.height() / GH;

        int rawCount = 0;
        for (int gy = 0; gy < GH; gy++) {
            int py = Math.round(slotRect.top + (gy + 0.5f) * stepY);
            for (int gx = 0; gx < GW; gx++) {
                int px = Math.round(slotRect.left + (gx + 0.5f) * stepX);
                int rgb = src.getRgb(px, py);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                float l = lum(r, g, b);
                lumGrid[gy][gx] = l;
                float d = colorDist(r, g, b, bgR, bgG, bgB);
                float s = sat(r, g, b);
                // Filter out dark drop shadows (shadows are darker than tray bg & similar low hue shift)
                boolean notShadow = (l >= bgLum - 10f) || (s >= bgSat + 0.20f) || (d > 82f);
                if (d > 38f && notShadow) {
                    raw[gy][gx] = true;
                    rawCount++;
                }
            }
        }

        if (rawCount < 24) {
            return null; // Empty slot
        }

        // Despeckle (remove 1-pixel isolated noise dots)
        boolean[][] fg = new boolean[GH][GW];
        int minGx = GW, maxGx = -1, minGy = GH, maxGy = -1;
        int cleanCount = 0;
        for (int gy = 1; gy < GH - 1; gy++) {
            for (int gx = 1; gx < GW - 1; gx++) {
                if (!raw[gy][gx]) continue;
                int nb = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (raw[gy + dy][gx + dx]) nb++;
                    }
                }
                if (nb >= 4) {
                    fg[gy][gx] = true;
                    cleanCount++;
                    if (gx < minGx) minGx = gx;
                    if (gx > maxGx) maxGx = gx;
                    if (gy < minGy) minGy = gy;
                    if (gy > maxGy) maxGy = gy;
                }
            }
        }

        if (cleanCount < 12 || maxGx <= minGx || maxGy <= minGy) {
            return null;
        }

        float bwPx = (maxGx - minGx + 1) * stepX;
        float bhPx = (maxGy - minGy + 1) * stepY;
        float expectedCellPx = boardCellPx * clamp(trayScaleHint, 0.35f, 0.68f);

        BlockShape bestShape = null;
        float bestScore = -1e9f;
        float bestCellPx = expectedCellPx;

        for (int rows = 1; rows <= 5; rows++) {
            for (int cols = 1; cols <= 5; cols++) {
                float cw = bwPx / cols;
                float ch = bhPx / rows;
                float maxC = Math.max(cw, ch);
                float aspectErr = Math.abs(cw - ch) / Math.max(1f, maxC);
                if (aspectErr > 0.30f) continue;

                float avgCell = 0.5f * (cw + ch);
                if (avgCell < boardCellPx * 0.24f || avgCell > boardCellPx * 0.88f) continue;

                boolean[][] occ = new boolean[rows][cols];
                float[][] fills = new float[rows][cols];
                float claritySum = 0f;
                int occupiedCount = 0;

                float gCellW = (maxGx - minGx + 1f) / cols;
                float gCellH = (maxGy - minGy + 1f) / rows;

                for (int r = 0; r < rows; r++) {
                    int yStart = Math.max(0, Math.round(minGy + (r + 0.20f) * gCellH));
                    int yEnd   = Math.min(GH - 1, Math.round(minGy + (r + 0.80f) * gCellH));
                    for (int c = 0; c < cols; c++) {
                        int xStart = Math.max(0, Math.round(minGx + (c + 0.20f) * gCellW));
                        int xEnd   = Math.min(GW - 1, Math.round(minGx + (c + 0.80f) * gCellW));
                        int hit = 0, tot = 0;
                        for (int gy = yStart; gy <= yEnd; gy++) {
                            for (int gx = xStart; gx <= xEnd; gx++) {
                                if (fg[gy][gx]) hit++;
                                tot++;
                            }
                        }
                        float f = (tot > 0) ? (hit / (float) tot) : 0f;
                        fills[r][c] = f;
                        boolean isOcc = f >= 0.44f;
                        occ[r][c] = isOcc;
                        if (isOcc) occupiedCount++;
                        // Binary clarity: 1.0 when f is 0.0 or 1.0, 0.0 when f is 0.5
                        claritySum += Math.abs(f - 0.5f) * 2f;
                    }
                }
                if (occupiedCount == 0) continue;

                // Ensure tight bounding box matches (rows x cols): top, bottom, left, right must all have >=1 occupied cell
                boolean topOk = false, botOk = false, leftOk = false, rightOk = false;
                for (int c = 0; c < cols; c++) {
                    if (occ[0][c]) topOk = true;
                    if (occ[rows - 1][c]) botOk = true;
                }
                for (int r = 0; r < rows; r++) {
                    if (occ[r][0]) leftOk = true;
                    if (occ[r][cols - 1]) rightOk = true;
                }
                if (!topOk || !botOk || !leftOk || !rightOk) continue;

                // Compute internal grid-seam contrast (separates 1x1 vs 2x2 vs 3x3 & 1x2..1x5!)
                float seamEvidence = measureInternalSeams(lumGrid, minGx, minGy, gCellW, gCellH, rows, cols, occ);

                float clarity = claritySum / (rows * cols);
                float relScaleErr = Math.abs(avgCell - expectedCellPx) / Math.max(1f, expectedCellPx);

                int gm = 0;
                for (int r = 0; r < rows; r++) {
                    for (int c = 0; c < cols; c++) {
                        if (occ[r][c]) gm |= (1 << (r * 5 + c));
                    }
                }
                BlockShape canonical = BlockShape.findCanonical(cols, rows, gm);

                float score = clarity * 2.2f
                        - aspectErr * 2.4f
                        - relScaleErr * 3.1f
                        + seamEvidence * 0.65f
                        + (canonical != null ? 0.55f : -0.35f);

                if (score > bestScore) {
                    bestScore = score;
                    bestShape = (canonical != null) ? canonical : BlockShape.fromGrid(occ);
                    bestCellPx = avgCell;
                }
            }
        }

        if (bestShape == null) return null;

        SlotResult res = new SlotResult();
        res.shape = bestShape;
        res.centerX = slotRect.left + ((minGx + maxGx + 1) * 0.5f) * stepX;
        res.centerY = slotRect.top + ((minGy + maxGy + 1) * 0.5f) * stepY;
        res.confidence = clamp01((bestScore + 0.5f) / 3.0f);
        res.observedMiniCellPx = bestCellPx;
        return res;
    }

    /**
     * Measures luminance contrast along internal block dividers between adjacent filled sub-cells.
     * Real multi-cell blocks (2x2, 3x3, 1x4, etc.) have bevel seams along cell boundaries, whereas
     * over-splitting a 1x1 block cuts through a smooth flat tile face.
     */
    private float measureInternalSeams(float[][] lumGrid, int minGx, int minGy,
                                       float gCellW, float gCellH, int rows, int cols, boolean[][] occ) {
        int gh = lumGrid.length;
        int gw = lumGrid[0].length;
        float dipSum = 0f;
        int pairs = 0;

        // Vertical seams between (r, c) and (r, c+1)
        for (int r = 0; r < rows; r++) {
            int cy = clampInt(Math.round(minGy + (r + 0.5f) * gCellH), 0, gh - 1);
            for (int c = 0; c < cols - 1; c++) {
                if (!occ[r][c] || !occ[r][c + 1]) continue;
                int seamX = clampInt(Math.round(minGx + (c + 1) * gCellW), 0, gw - 1);
                int leftX = clampInt(Math.round(minGx + (c + 0.5f) * gCellW), 0, gw - 1);
                int rightX = clampInt(Math.round(minGx + (c + 1.5f) * gCellW), 0, gw - 1);
                float centerLum = 0.5f * (lumGrid[cy][leftX] + lumGrid[cy][rightX]);
                float seamLum = lumGrid[cy][seamX];
                // Check narrow 3-pixel seam window for darkest seam pixel
                if (seamX > 0) seamLum = Math.min(seamLum, lumGrid[cy][seamX - 1]);
                if (seamX + 1 < gw) seamLum = Math.min(seamLum, lumGrid[cy][seamX + 1]);
                dipSum += clamp((centerLum - seamLum) / 35f, -0.3f, 1.0f);
                pairs++;
            }
        }
        // Horizontal seams between (r, c) and (r+1, c)
        for (int c = 0; c < cols; c++) {
            int cx = clampInt(Math.round(minGx + (c + 0.5f) * gCellW), 0, gw - 1);
            for (int r = 0; r < rows - 1; r++) {
                if (!occ[r][c] || !occ[r + 1][c]) continue;
                int seamY = clampInt(Math.round(minGy + (r + 1) * gCellH), 0, gh - 1);
                int topY = clampInt(Math.round(minGy + (r + 0.5f) * gCellH), 0, gh - 1);
                int botY = clampInt(Math.round(minGy + (r + 1.5f) * gCellH), 0, gh - 1);
                float centerLum = 0.5f * (lumGrid[topY][cx] + lumGrid[botY][cx]);
                float seamLum = lumGrid[seamY][cx];
                if (seamY > 0) seamLum = Math.min(seamLum, lumGrid[seamY - 1][cx]);
                if (seamY + 1 < gh) seamLum = Math.min(seamLum, lumGrid[seamY + 1][cx]);
                dipSum += clamp((centerLum - seamLum) / 35f, -0.3f, 1.0f);
                pairs++;
            }
        }
        if (pairs == 0) return 0f;
        return dipSum / pairs;
    }

    /**
     * Diffs a frame taken while holding a dragged piece over the board against the pre-grab frame
     * to find the exact visual center (x, y) of the lifted piece. Powers 1-tap auto-calibration!
     */
    public float[] detectLiftedPieceCenter(PixelSource before, PixelSource during, RegionRect boardRect) {
        int x0 = Math.max(0, Math.round(boardRect.left - boardRect.width() * 0.05f));
        int x1 = Math.min(before.getWidth() - 1, Math.round(boardRect.right + boardRect.width() * 0.05f));
        int y0 = Math.max(0, Math.round(boardRect.top - boardRect.height() * 0.12f));
        int y1 = Math.min(before.getHeight() - 1, Math.round(boardRect.bottom + boardRect.height() * 0.12f));

        int step = Math.max(3, Math.round(boardRect.width() / 160f));
        int minX = Integer.MAX_VALUE, maxX = -1, minY = Integer.MAX_VALUE, maxY = -1;
        int hits = 0;

        for (int y = y0; y <= y1; y += step) {
            for (int x = x0; x <= x1; x += step) {
                int c0 = before.getRgb(x, y);
                int c1 = during.getRgb(x, y);
                float d = colorDist((c1 >> 16) & 0xFF, (c1 >> 8) & 0xFF, c1 & 0xFF,
                        (c0 >> 16) & 0xFF, (c0 >> 8) & 0xFF, c0 & 0xFF);
                if (d > 52f) {
                    hits++;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (hits < 12 || maxX <= minX || maxY <= minY) return null;
        return new float[]{ (minX + maxX) * 0.5f, (minY + maxY) * 0.5f };
    }

    private static float lum(int rgb) {
        return lum((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    private static float lum(float r, float g, float b) {
        return 0.299f * r + 0.587f * g + 0.114f * b;
    }

    private static float sat(float r, float g, float b) {
        float max = Math.max(r, Math.max(g, b));
        if (max <= 1f) return 0f;
        float min = Math.min(r, Math.min(g, b));
        return (max - min) / max;
    }

    private static float colorDist(int rgb, float r2, float g2, float b2) {
        return colorDist((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, r2, g2, b2);
    }

    private static float colorDist(float r1, float g1, float b1, float r2, float g2, float b2) {
        float dr = r1 - r2;
        float dg = g1 - g2;
        float db = b1 - b2;
        return (float) Math.sqrt(dr * dr + dg * dg + db * db);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float clamp01(float v) {
        return clamp(v, 0f, 1f);
    }

    private static int clampInt(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
