package com.viniison.tasblockblast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Complete catalog of Block Blast polyomino shapes with precomputed 64-bit bitboard
 * placements across the 8x8 board, plus dynamic fallback for custom/adventure shapes.
 */
public final class BlockShape {

    public static final int BOARD_SIZE = 8;

    public final int id;
    public final String name;
    public final int width;
    public final int height;
    public final int cellCount;
    /** 25-bit normalized mask: bit (r * 5 + c) = 1 if occupied. */
    public final int gridMask;
    public final int[][] cells;
    public final long[] placementMasks;
    public final byte[] placementRows;
    public final byte[] placementCols;
    public final int colorArgb;
    public final int spawnWeight;
    public final boolean canonical;

    private static final List<BlockShape> CANONICAL_LIST = new ArrayList<>();
    private static final Map<Integer, BlockShape> CANONICAL_BY_KEY = new HashMap<>();
    private static int nextDynamicId = 1000;

    static {
        // Palette matching Block Blast jewel hues
        final int CYAN    = 0xFF00D4FF;
        final int MAGENTA = 0xFFFF2E93;
        final int GOLD    = 0xFFFFC400;
        final int EMERALD = 0xFF00E676;
        final int VIOLET  = 0xFF8C52FF;
        final int CORAL   = 0xFFFF6D00;
        final int CRIMSON = 0xFFFF3D57;
        final int BLUE    = 0xFF2979FF;

        // 0: 1x1
        reg("1×1", new int[][]{{0,0}}, CYAN, 5);

        // 1-2: 1x2, 2x1
        reg("1×2", new int[][]{{0,0},{0,1}}, EMERALD, 8);
        reg("2×1", new int[][]{{0,0},{1,0}}, EMERALD, 8);

        // 3-4: 1x3, 3x1
        reg("1×3", new int[][]{{0,0},{0,1},{0,2}}, GOLD, 10);
        reg("3×1", new int[][]{{0,0},{1,0},{2,0}}, GOLD, 10);

        // 5-6: 1x4, 4x1
        reg("1×4", new int[][]{{0,0},{0,1},{0,2},{0,3}}, MAGENTA, 8);
        reg("4×1", new int[][]{{0,0},{1,0},{2,0},{3,0}}, MAGENTA, 8);

        // 7-8: 1x5, 5x1
        reg("1×5", new int[][]{{0,0},{0,1},{0,2},{0,3},{0,4}}, CRIMSON, 6);
        reg("5×1", new int[][]{{0,0},{1,0},{2,0},{3,0},{4,0}}, CRIMSON, 6);

        // 9-10: 2x2, 3x3
        reg("2×2", new int[][]{{0,0},{0,1},{1,0},{1,1}}, GOLD, 12);
        reg("3×3", new int[][]{
                {0,0},{0,1},{0,2},
                {1,0},{1,1},{1,2},
                {2,0},{2,1},{2,2}
        }, VIOLET, 7);

        // 11-12: 2x3, 3x2
        reg("2×3", new int[][]{{0,0},{0,1},{0,2},{1,0},{1,1},{1,2}}, BLUE, 7);
        reg("3×2", new int[][]{{0,0},{0,1},{1,0},{1,1},{2,0},{2,1}}, BLUE, 7);

        // 13-16: Small L (2x2 corner, 4 rotations)
        reg("L2-BL", new int[][]{{0,0},{1,0},{1,1}}, CORAL, 8);
        reg("L2-BR", new int[][]{{0,1},{1,0},{1,1}}, CORAL, 8);
        reg("L2-TL", new int[][]{{0,0},{0,1},{1,0}}, CORAL, 8);
        reg("L2-TR", new int[][]{{0,0},{0,1},{1,1}}, CORAL, 8);

        // 17-20: Big L (3x3 corner, 4 rotations)
        reg("L3-BL", new int[][]{{0,0},{1,0},{2,0},{2,1},{2,2}}, CYAN, 5);
        reg("L3-BR", new int[][]{{0,2},{1,2},{2,0},{2,1},{2,2}}, CYAN, 5);
        reg("L3-TL", new int[][]{{0,0},{0,1},{0,2},{1,0},{2,0}}, CYAN, 5);
        reg("L3-TR", new int[][]{{0,0},{0,1},{0,2},{1,2},{2,2}}, CYAN, 5);

        // 21-28: J/L tetromino (2x3 & 3x2, 8 rotations)
        reg("J-1", new int[][]{{0,0},{1,0},{2,0},{2,1}}, BLUE, 7);
        reg("J-2", new int[][]{{0,1},{1,1},{2,0},{2,1}}, BLUE, 7);
        reg("J-3", new int[][]{{0,0},{0,1},{1,0},{2,0}}, BLUE, 7);
        reg("J-4", new int[][]{{0,0},{0,1},{1,1},{2,1}}, BLUE, 7);
        reg("J-5", new int[][]{{0,0},{0,1},{0,2},{1,0}}, CORAL, 7);
        reg("J-6", new int[][]{{0,0},{0,1},{0,2},{1,2}}, CORAL, 7);
        reg("J-7", new int[][]{{0,0},{1,0},{1,1},{1,2}}, CORAL, 7);
        reg("J-8", new int[][]{{0,2},{1,0},{1,1},{1,2}}, CORAL, 7);

        // 29-32: T tetromino (4 rotations)
        reg("T-D", new int[][]{{0,0},{0,1},{0,2},{1,1}}, VIOLET, 8);
        reg("T-U", new int[][]{{0,1},{1,0},{1,1},{1,2}}, VIOLET, 8);
        reg("T-R", new int[][]{{0,0},{1,0},{1,1},{2,0}}, VIOLET, 8);
        reg("T-L", new int[][]{{0,1},{1,0},{1,1},{2,1}}, VIOLET, 8);

        // 33-36: S/Z tetromino (4 rotations)
        reg("S-H", new int[][]{{0,1},{0,2},{1,0},{1,1}}, EMERALD, 7);
        reg("Z-H", new int[][]{{0,0},{0,1},{1,1},{1,2}}, CRIMSON, 7);
        reg("S-V", new int[][]{{0,0},{1,0},{1,1},{2,1}}, EMERALD, 7);
        reg("Z-V", new int[][]{{0,1},{1,0},{1,1},{2,0}}, CRIMSON, 7);

        // 37-40: Diagonals (2-cell and 3-cell)
        reg("Diag2-\\", new int[][]{{0,0},{1,1}}, MAGENTA, 5);
        reg("Diag2-/",  new int[][]{{0,1},{1,0}}, MAGENTA, 5);
        reg("Diag3-\\", new int[][]{{0,0},{1,1},{2,2}}, MAGENTA, 3);
        reg("Diag3-/",  new int[][]{{0,2},{1,1},{2,0}}, MAGENTA, 3);
    }

    private static void reg(String name, int[][] cells, int colorArgb, int weight) {
        int id = CANONICAL_LIST.size();
        BlockShape shape = new BlockShape(id, name, cells, colorArgb, weight, true);
        CANONICAL_LIST.add(shape);
        CANONICAL_BY_KEY.put(makeKey(shape.width, shape.height, shape.gridMask), shape);
    }

    private BlockShape(int id, String name, int[][] rawCells, int colorArgb, int spawnWeight, boolean canonical) {
        this.id = id;
        this.name = name;
        this.colorArgb = colorArgb;
        this.spawnWeight = spawnWeight;
        this.canonical = canonical;

        int minR = 99, minC = 99, maxR = -1, maxC = -1;
        for (int[] rc : rawCells) {
            if (rc[0] < minR) minR = rc[0];
            if (rc[1] < minC) minC = rc[1];
            if (rc[0] > maxR) maxR = rc[0];
            if (rc[1] > maxC) maxC = rc[1];
        }
        this.height = maxR - minR + 1;
        this.width = maxC - minC + 1;
        this.cellCount = rawCells.length;
        this.cells = new int[cellCount][2];

        int gm = 0;
        for (int i = 0; i < cellCount; i++) {
            int r = rawCells[i][0] - minR;
            int c = rawCells[i][1] - minC;
            this.cells[i][0] = r;
            this.cells[i][1] = c;
            if (r < 5 && c < 5) {
                gm |= (1 << (r * 5 + c));
            }
        }
        this.gridMask = gm;

        int maxDr = Math.max(0, BOARD_SIZE - height);
        int maxDc = Math.max(0, BOARD_SIZE - width);
        int totalPlacements = (height <= BOARD_SIZE && width <= BOARD_SIZE)
                ? (maxDr + 1) * (maxDc + 1) : 0;

        this.placementMasks = new long[totalPlacements];
        this.placementRows = new byte[totalPlacements];
        this.placementCols = new byte[totalPlacements];

        int idx = 0;
        for (int dr = 0; dr <= maxDr && height <= BOARD_SIZE; dr++) {
            for (int dc = 0; dc <= maxDc && width <= BOARD_SIZE; dc++) {
                long mask = 0L;
                for (int i = 0; i < cellCount; i++) {
                    int br = dr + this.cells[i][0];
                    int bc = dc + this.cells[i][1];
                    mask |= (1L << (br * BOARD_SIZE + bc));
                }
                this.placementMasks[idx] = mask;
                this.placementRows[idx] = (byte) dr;
                this.placementCols[idx] = (byte) dc;
                idx++;
            }
        }
    }

    public static int makeKey(int width, int height, int gridMask) {
        return (height << 28) | (width << 25) | (gridMask & 0x01FFFFFF);
    }

    public static List<BlockShape> getAllCanonical() {
        return CANONICAL_LIST;
    }

    public static int getCanonicalCount() {
        return CANONICAL_LIST.size();
    }

    public static BlockShape getCanonical(int id) {
        return CANONICAL_LIST.get(id);
    }

    public boolean hasCell(int r, int c) {
        if (r < 0 || r >= height || c < 0 || c >= width) return false;
        return ((gridMask >>> (r * 5 + c)) & 1) != 0;
    }

    public long maskAt(int row, int col) {
        long m = 0L;
        for (int i = 0; i < cellCount; i++) {
            int br = row + cells[i][0];
            int bc = col + cells[i][1];
            if (br < 0 || br >= BOARD_SIZE || bc < 0 || bc >= BOARD_SIZE) return -1L;
            m |= (1L << (br * BOARD_SIZE + bc));
        }
        return m;
    }

    /**
     * Exact lookup in canonical Block Blast catalog; returns null if not canonical.
     */
    public static BlockShape findCanonical(int width, int height, int gridMask) {
        return CANONICAL_BY_KEY.get(makeKey(width, height, gridMask));
    }

    /**
     * Converts any boolean[rows][cols] grid (up to 5x5) into a canonical BlockShape
     * if recognized, or constructs a full dynamic BlockShape so even rare Adventure
     * pieces are solved without error.
     */
    public static BlockShape fromGrid(boolean[][] grid) {
        if (grid == null || grid.length == 0 || grid[0].length == 0) return null;
        int rows = grid.length;
        int cols = grid[0].length;
        int minR = rows, minC = cols, maxR = -1, maxC = -1;
        int count = 0;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (grid[r][c]) {
                    if (r < minR) minR = r;
                    if (c < minC) minC = c;
                    if (r > maxR) maxR = r;
                    if (c > maxC) maxC = c;
                    count++;
                }
            }
        }
        if (count == 0) return null;
        int h = maxR - minR + 1;
        int w = maxC - minC + 1;
        if (h > 5 || w > 5) return null;

        int gm = 0;
        int[][] coords = new int[count][2];
        int k = 0;
        for (int r = minR; r <= maxR; r++) {
            for (int c = minC; c <= maxC; c++) {
                if (grid[r][c]) {
                    int nr = r - minR;
                    int nc = c - minC;
                    gm |= (1 << (nr * 5 + nc));
                    coords[k][0] = nr;
                    coords[k][1] = nc;
                    k++;
                }
            }
        }
        BlockShape found = CANONICAL_BY_KEY.get(makeKey(w, h, gm));
        if (found != null) return found;
        return new BlockShape(nextDynamicId++, "Custom " + w + "×" + h, coords, 0xFF00E5FF, 1, false);
    }

    @Override
    public String toString() {
        return name + " (" + cellCount + ")";
    }
}
