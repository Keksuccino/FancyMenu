package de.keksuccino.fancymenu.util.video.av1.entropy;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;

/**
 * The scan orders of transform blocks (get_scan and section 9.2 of the AV1 specification), together with everything else about a position that reading its coefficient needs.
 * The tables of the specification follow simple rules, so they get calculated.<br><br>
 *
 * The coefficients that were already read are in an array with {@link #STRIDE} entries per row, see {@link #LEVEL_INDEX_MASK}. Blocks of the horizontal transform class are
 * stored transposed there. This way the neighbors of a coefficient are at the same distances for both one-dimensional classes.<br>
 * An entry has these bits:
 * <pre>
 * 0  - 10   index in the array of coefficients that were already read
 * 11 - 20   position like in the specification: row * min(width, 32) + column
 * 21 - 25   context offset of coeff_br
 * 26 - 31   context offset of coeff_base (Coeff_Base_Ctx_Offset or Coeff_Base_Pos_Ctx_Offset)
 * </pre>
 */
final class ScanTables {

    /** Transform classes, with the numbers of the specification. */
    static final int CLASS_2D = 0;
    static final int CLASS_HORIZONTAL = 1;
    static final int CLASS_VERTICAL = 2;

    /** Rows need at least 4 unused entries behind the largest width (32), so neighbors over the edge of a block are always 0. */
    static final int STRIDE = 40;
    static final int LEVEL_INDEX_MASK = 2047;
    static final int POSITION_SHIFT = 11;
    static final int POSITION_MASK = 1023;
    static final int RANGE_OFFSET_SHIFT = 21;
    static final int RANGE_OFFSET_MASK = 31;
    /** Unsigned shift needed. */
    static final int BASE_OFFSET_SHIFT = 26;

    /** SIG_COEF_CONTEXTS_2D: context offset of coeff_base for the one-dimensional classes. */
    private static final int BASE_CONTEXTS_2D = 26;

    private static final int[][] TABLES = createTables();

    private ScanTables() {
    }

    /**
     * The scan table of a transform size and class. Read-only.
     */
    static int[] get(int txSize, int txClass) {
        return TABLES[(txSize * 3) + txClass];
    }

    private static int[][] createTables() {
        int[][] tables = new int[Av1Constants.TX_SIZES_ALL * 3][];
        for (int txSize = 0; txSize < Av1Constants.TX_SIZES_ALL; txSize++) {
            int width = Av1Tables.TX_WIDTH[txSize];
            int height = Av1Tables.TX_HEIGHT[txSize];
            tables[txSize * 3] = createDiagonal(width, height);
            // Larger transforms never use one-dimensional classes
            if ((width <= 16) && (height <= 16)) {
                tables[(txSize * 3) + CLASS_HORIZONTAL] = createLines(width, height, true);
                tables[(txSize * 3) + CLASS_VERTICAL] = createLines(width, height, false);
            }
        }
        return tables;
    }

    /**
     * The Default_Scan tables: diagonal after diagonal. In tall blocks every diagonal starts at the top right, in wide blocks at the bottom left, and square blocks alternate.
     */
    private static int[] createDiagonal(int width, int height) {
        int columns = Math.min(width, 32);
        int rows = Math.min(height, 32);
        // Not the shape of the coded part, 64x32 blocks use the 32x32 scan with the contexts of wide blocks
        boolean tall = width < height;
        boolean wide = width > height;
        boolean codedTall = columns < rows;
        boolean codedWide = columns > rows;
        int[] table = new int[columns * rows];
        int index = 0;
        for (int diagonal = 0; diagonal < columns + rows - 1; diagonal++) {
            boolean fromLeft = codedWide || (!codedTall && ((diagonal & 1) == 0));
            for (int i = 0; i <= diagonal; i++) {
                int column = fromLeft ? i : (diagonal - i);
                int row = diagonal - column;
                if ((column >= columns) || (row >= rows)) continue;
                int baseOffset;
                if (diagonal == 0) {
                    baseOffset = 0;
                } else if (tall && (row < 2)) {
                    baseOffset = 11;
                } else if (wide && (column < 2)) {
                    baseOffset = 16;
                } else if (!tall && !wide && (diagonal < 2)) {
                    baseOffset = 1;
                } else {
                    baseOffset = (diagonal < 4) ? 6 : 21;
                }
                int rangeOffset = (diagonal == 0) ? 0 : ((row < 2) && (column < 2)) ? 7 : 14;
                table[index++] = entry((row * STRIDE) + column, baseOffset, rangeOffset, (row * columns) + column);
            }
        }
        return table;
    }

    /**
     * The Mcol_Scan tables (column after column, horizontal class) and Mrow_Scan tables (row after row, vertical class).
     */
    private static int[] createLines(int width, int height, boolean horizontal) {
        int lineLength = horizontal ? height : width;
        int[] table = new int[width * height];
        for (int i = 0; i < table.length; i++) {
            int line = i / lineLength;
            int offset = i % lineLength;
            int baseOffset = BASE_CONTEXTS_2D + (Math.min(line, 2) * 5);
            int rangeOffset = (i == 0) ? 0 : (line == 0) ? 7 : 14;
            table[i] = entry((line * STRIDE) + offset, baseOffset, rangeOffset, horizontal ? ((offset * width) + line) : i);
        }
        return table;
    }

    private static int entry(int levelIndex, int baseOffset, int rangeOffset, int position) {
        return levelIndex | (baseOffset << BASE_OFFSET_SHIFT) | (rangeOffset << RANGE_OFFSET_SHIFT) | (position << POSITION_SHIFT);
    }

}
