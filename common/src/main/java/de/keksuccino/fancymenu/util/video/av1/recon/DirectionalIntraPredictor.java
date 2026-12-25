package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The directional intra prediction process (section 7.11.2.4 of the specification) for all angles except 90 and 180, which are simple copies. One object per thread, because it has
 * scratch memory.<br><br>
 *
 * Every pixel is a mix of two neighboring pixels of an edge. All pixels of a row have the same weights if they come from the edge above, so rows can get calculated eight pixels at
 * once. The same is true for the columns of pixels that come from the left edge. Those get calculated like rows and transposed afterwards.
 */
final class DirectionalIntraPredictor {

    /** Dr_Intra_Derivative: 64 / tan(angle), 0 for angles that don't exist. */
    private static final short[] DERIVATIVES = {
            0, 0, 0, 1023, 0, 0, 547, 0, 0, 372, 0, 0, 0, 0,
            273, 0, 0, 215, 0, 0, 178, 0, 0, 151, 0, 0, 132, 0, 0,
            116, 0, 0, 102, 0, 0, 0, 90, 0, 0, 80, 0, 0, 71, 0, 0,
            64, 0, 0, 57, 0, 0, 51, 0, 0, 45, 0, 0, 0, 40, 0, 0,
            35, 0, 0, 31, 0, 0, 27, 0, 0, 23, 0, 0, 19, 0, 0,
            15, 0, 0, 0, 0, 11, 0, 0, 7, 0, 0, 3, 0, 0
    };

    private static final int START = IntraEdge.START;

    private final IntraEdge aboveEdge = new IntraEdge();
    private final IntraEdge leftEdge = new IntraEdge();

    /**
     * Predicts a block. The left edge always gets read from the target.
     *
     * @param angle pAngle.
     * @param above Array with the row above the block. The pixel in front of it has to be the one at the top left of the block, if there is one.
     * @param aboveCount How many pixels of the row above are available. Up to width + height for angles below 90, otherwise up to the width.
     * @param leftCount How many pixels of the left column are available. Up to width + height for angles above 180, otherwise up to the height.
     * @param filterEdges enable_intra_edge_filter
     * @param smooth If a neighbor block uses a smooth mode.
     */
    void predict(byte[] target, int offset, int stride, int width, int height, int angle, byte[] above, int aboveOffset, int aboveCount, int leftCount, boolean haveAbove, boolean haveLeft, boolean filterEdges, boolean smooth) {
        if (angle < 90) {
            if (haveAbove) {
                int corner = above[haveLeft ? (aboveOffset - 1) : aboveOffset] & 255;
                this.predictFromAbove(target, offset, stride, width, height, angle, above, aboveOffset, aboveCount, corner, filterEdges, smooth);
            } else {
                // All pixels of the edge are the same
                BasicIntraPredictor.fill(target, offset, stride, width, height, haveLeft ? (target[offset - 1] & 255) : 127);
            }
        } else if (angle > 180) {
            if (haveLeft) {
                int corner = (haveAbove ? above[aboveOffset - 1] : target[offset - 1]) & 255;
                this.predictFromLeft(target, offset, stride, width, height, angle, leftCount, corner, filterEdges, smooth);
            } else {
                BasicIntraPredictor.fill(target, offset, stride, width, height, haveAbove ? (above[aboveOffset] & 255) : 129);
            }
        } else {
            this.predictFromBoth(target, offset, stride, width, height, angle, above, aboveOffset, aboveCount, leftCount, haveAbove, haveLeft, filterEdges, smooth);
        }
    }

    private void predictFromAbove(byte[] target, int offset, int stride, int width, int height, int angle, byte[] above, int aboveOffset, int aboveCount, int corner, boolean filterEdges, boolean smooth) {
        int length = width + height;
        int filter = filterEdges ? IntraEdge.selectFilter(length, 90 - angle, smooth) : 0;
        this.aboveEdge.loadRow(above, aboveOffset, aboveCount, length);
        byte[] edge = this.aboveEdge.finish(corner, filter, Math.min(width, aboveCount) + height, length);
        int step = DERIVATIVES[angle];
        if (filter == IntraEdge.UPSAMPLE) {
            predictRowsUpsampled(target, offset, stride, width, height, edge, step);
        } else if (step == 64) {
            copyRows(target, offset, stride, width, height, edge, START + 1, 1);
        } else {
            predictRows(target, offset, stride, width, height, edge, step);
        }
    }

    private void predictFromLeft(byte[] target, int offset, int stride, int width, int height, int angle, int leftCount, int corner, boolean filterEdges, boolean smooth) {
        int length = width + height;
        int filter = filterEdges ? IntraEdge.selectFilter(length, angle - 180, smooth) : 0;
        this.leftEdge.loadColumn(target, offset - 1, stride, leftCount, length);
        byte[] edge = this.leftEdge.finish(corner, filter, Math.min(height, leftCount) + width, length);
        int step = DERIVATIVES[270 - angle];
        if (filter == IntraEdge.UPSAMPLE) {
            predictColumnsUpsampled(target, offset, stride, width, height, edge, step, 0);
        } else {
            predictColumns(target, offset, stride, width, height, edge, step, 0);
        }
    }

    private void predictFromBoth(byte[] target, int offset, int stride, int width, int height, int angle, byte[] above, int aboveOffset, int aboveCount, int leftCount, boolean haveAbove, boolean haveLeft, boolean filterEdges, boolean smooth) {
        // An edge that isn't available has the same value everywhere
        int firstAbove = haveAbove ? (above[aboveOffset] & 255) : 127;
        int firstLeft = haveLeft ? (target[offset - 1] & 255) : 129;
        int corner = 128;
        if (haveAbove && haveLeft) {
            corner = above[aboveOffset - 1] & 255;
        } else if (haveAbove) {
            corner = firstAbove;
            firstLeft = firstAbove;
        } else if (haveLeft) {
            corner = firstLeft;
            firstAbove = firstLeft;
        }
        int aboveFilter = 0;
        int leftFilter = 0;
        if (filterEdges) {
            int size = width + height;
            // The filter corner process (section 7.11.2.7 of the specification)
            if (size >= 24) corner = (((firstLeft + firstAbove) * 5) + (corner * 6) + 8) >> 4;
            aboveFilter = IntraEdge.selectFilter(size, angle - 90, smooth);
            leftFilter = IntraEdge.selectFilter(size, 180 - angle, smooth);
            // Upsampling also happens to edges that aren't available
            if (!haveAbove && (aboveFilter != IntraEdge.UPSAMPLE)) aboveFilter = 0;
            if (!haveLeft && (leftFilter != IntraEdge.UPSAMPLE)) leftFilter = 0;
        }
        int aboveStep = DERIVATIVES[180 - angle];
        // Small blocks with angles near 90 or 180 often need only one of the edges
        boolean useAbove = countLeftPixels(0, aboveStep) < width;
        boolean useLeft = countLeftPixels(height - 1, aboveStep) > 0;
        // Loading both edges before filtering them is faster, because filtering reads the pixels that got written by loading them
        if (useAbove) {
            if (haveAbove) {
                this.aboveEdge.loadRow(above, aboveOffset, aboveCount, width);
            } else {
                this.aboveEdge.fill(firstAbove, width);
            }
        }
        if (useLeft) {
            if (haveLeft) {
                this.leftEdge.loadColumn(target, offset - 1, stride, leftCount, height);
            } else {
                this.leftEdge.fill(firstLeft, height);
            }
        }
        byte[] aboveLine = useAbove ? this.aboveEdge.finish(corner, aboveFilter, aboveCount, width) : null;
        byte[] leftLine = useLeft ? this.leftEdge.finish(corner, leftFilter, leftCount, height) : null;
        if (angle == 135) {
            // Put the reversed left edge in front of the corner, so every row is a copy of one line that starts one pixel further left than in the row before
            for (int i = 0; i < height; i += 8) {
                IntraLanes.setLong(aboveLine, START - 9 - i, Long.reverseBytes(IntraLanes.getLong(leftLine, START + i)));
            }
            copyRows(target, offset, stride, width, height, aboveLine, START - 1, -1);
            return;
        }
        if (useLeft) {
            int leftStep = DERIVATIVES[angle - 90];
            if (leftFilter == IntraEdge.UPSAMPLE) {
                predictColumnsUpsampled(target, offset, stride, width, height, leftLine, -leftStep, aboveStep);
            } else {
                predictColumns(target, offset, stride, width, height, leftLine, -leftStep, aboveStep);
            }
        }
        if (useAbove) {
            if (aboveFilter == IntraEdge.UPSAMPLE) {
                predictRemainingRowsUpsampled(target, offset, stride, width, height, aboveLine, aboveStep);
            } else {
                predictRemainingRows(target, offset, stride, width, height, aboveLine, aboveStep);
            }
        }
    }

    /**
     * Mixes eight pairs of neighboring pixels: {@code (edge[ i ] * (32 - weight) + edge[ i + 1 ] * weight + 16) / 32}. For fewer pixels, the lowest bytes of the result are the first
     * pixels.<br><br>
     *
     * This and the methods it uses are tiny on purpose. HotSpot only inlines methods up to 35 bytes of bytecode everywhere, for larger ones it depends on profiles that are different
     * in every run. Calling them for every column makes large blocks a lot slower.
     */
    private static long mix(byte[] edge, int position, long weight) {
        return mix(IntraLanes.getLong(edge, position), IntraLanes.getLong(edge, position + 1), weight);
    }

    /**
     * @param pixels The first pixels of the pairs.
     * @param nextPixels The second pixels of the pairs.
     */
    private static long mix(long pixels, long nextPixels, long weight) {
        return mixLanes(pixels & IntraLanes.EVEN, (pixels >>> 8) & IntraLanes.EVEN, (nextPixels >>> 8) & IntraLanes.EVEN, weight);
    }

    private static long mixLanes(long a, long b, long c, long weight) {
        return ((sum(a, b, weight) >>> 5) & IntraLanes.EVEN) | ((sum(b, c, weight) << 3) & IntraLanes.ODD);
    }

    /**
     * 32 times the result of mixing two pixels in every lane, and 16 for rounding.
     */
    private static long sum(long a, long b, long weight) {
        return (a << 5) + ((b - a) * weight) + (16L * IntraLanes.LANES);
    }

    /**
     * The same as {@link #mix(byte[], int, long)} for an upsampled edge, where the pairs start at every second pixel.
     */
    private static long mixUpsampled(byte[] edge, int position, long weight) {
        return (mixUpsampled(IntraLanes.getLong(edge, position), weight) & 0xFFFFFFFFL) | ((long) mixUpsampled(IntraLanes.getLong(edge, position + 8), weight) << 32);
    }

    private static int mixUpsampled(long pixels, long weight) {
        return IntraLanes.pack((sum(pixels & IntraLanes.EVEN, (pixels >>> 8) & IntraLanes.EVEN, weight) >>> 5) & IntraLanes.EVEN);
    }

    /**
     * Fills every row with a copy of the edge that starts {@code step} pixels after the one of the row before.
     */
    private static void copyRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int position, int step) {
        if (width == 4) {
            for (int y = 0; y < height; y++, offset += stride, position += step) {
                IntraLanes.setInt(target, offset, IntraLanes.getInt(edge, position));
            }
            return;
        }
        for (int y = 0; y < height; y++, offset += stride, position += step) {
            for (int x = 0; x < width; x += 8) {
                IntraLanes.setLong(target, offset + x, IntraLanes.getLong(edge, position + x));
            }
        }
    }

    /**
     * Predicts from the edge above, for angles below 90.
     *
     * @param step How far the position on the edge moves with every row, in 1/64 pixels.
     */
    private static void predictRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        int last = START + width + height - 1;
        // Only steep angles can go over the end of the edge
        if (step > 64) IntraEdge.repeat(edge, last + 1, last + width, edge[last] & 255);
        for (int y = 0, position = step; y < height; y++, position += step, offset += stride) {
            int base = START + (position >> 6);
            if (base >= last) {
                BasicIntraPredictor.fill(target, offset, stride, width, height - y, edge[last] & 255);
                return;
            }
            long weight = (position >> 1) & 31;
            if (width == 4) {
                IntraLanes.setInt(target, offset, (int) mix(edge, base, weight));
            } else {
                for (int x = 0; x < width; x += 8) {
                    IntraLanes.setLong(target, offset + x, mix(edge, base + x, weight));
                }
            }
        }
    }

    /**
     * The same for an upsampled edge. Only blocks up to 8x8 pixels have those.
     */
    private static void predictRowsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        for (int y = 0, position = step; y < height; y++, position += step, offset += stride) {
            int base = START + (position >> 5);
            long weight = position & 31;
            if (width == 4) {
                IntraLanes.setInt(target, offset, mixUpsampled(IntraLanes.getLong(edge, base), weight));
            } else {
                IntraLanes.setLong(target, offset, mixUpsampled(edge, base, weight));
            }
        }
    }

    /**
     * Predicts the pixels that come from the edge above for angles between 90 and 180, after {@link #predictColumns} predicted the ones from the left edge.
     */
    private static void predictRemainingRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        for (int y = 0, position = -step; y < height; y++, position -= step, offset += stride) {
            int x = countLeftPixels(y, step);
            if (x >= width) return;
            // The first pixels of the first group come from the left edge and have to stay like they are
            long mask = -1L << ((x & 7) << 3);
            x &= ~7;
            int base = START + x + (position >> 6);
            long weight = (position >> 1) & 31;
            long pixels = mix(edge, base, weight) & mask;
            if (width == 4) {
                IntraLanes.setInt(target, offset, (IntraLanes.getInt(target, offset) & (int) ~mask) | (int) pixels);
                continue;
            }
            IntraLanes.setLong(target, offset + x, (IntraLanes.getLong(target, offset + x) & ~mask) | pixels);
            for (x += 8, base += 8; x < width; x += 8, base += 8) {
                IntraLanes.setLong(target, offset + x, mix(edge, base, weight));
            }
        }
    }

    /**
     * The same for an upsampled edge. Only blocks up to 8x8 pixels have those.
     */
    private static void predictRemainingRowsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        for (int y = 0, position = -step; y < height; y++, position -= step, offset += stride) {
            int x = countLeftPixels(y, step);
            if (x >= width) return;
            long mask = -1L << (x << 3);
            int base = START + (position >> 5);
            long weight = position & 31;
            if (width == 4) {
                IntraLanes.setInt(target, offset, (IntraLanes.getInt(target, offset) & (int) ~mask) | (mixUpsampled(IntraLanes.getLong(edge, base), weight) & (int) mask));
            } else {
                IntraLanes.setLong(target, offset, (IntraLanes.getLong(target, offset) & ~mask) | (mixUpsampled(edge, base, weight) & mask));
            }
        }
    }

    /**
     * How many pixels at the start of a row come from the left edge for angles between 90 and 180. It can be more than the width of the block.
     */
    private static int countLeftPixels(int y, int aboveStep) {
        return (((y + 1) * aboveStep) - 1) >> 6;
    }

    /**
     * Predicts from the left edge.
     *
     * @param step How far the position on the edge moves with every column, in 1/64 pixels.
     * @param aboveStep For angles between 90 and 180 the step of the edge above. Then only the pixels that come from the left edge are right, and others may be missing. Otherwise 0.
     */
    private static void predictColumns(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step, int aboveStep) {
        int rows = Math.min(height, 8);
        for (int y = 0; y < height; y += 8, offset += stride << 3) {
            int columns = (aboveStep == 0) ? width : Math.min(width, countLeftPixels(y + rows - 1, aboveStep));
            // Columns with pixels from the left edge always start less than 8 pixels in front of it. The limit is for the other ones of the same group, their pixels don't matter.
            int start = START + y;
            int limit = START - 8;
            for (int x = 0, position = step; x < columns; x += 4) {
                int index = Math.max(start + (position >> 6), limit);
                long column0 = mix(IntraLanes.getLong(edge, index), IntraLanes.getLong(edge, index + 1), (position >> 1) & 31);
                position += step;
                index = Math.max(start + (position >> 6), limit);
                long column1 = mix(IntraLanes.getLong(edge, index), IntraLanes.getLong(edge, index + 1), (position >> 1) & 31);
                position += step;
                index = Math.max(start + (position >> 6), limit);
                long column2 = mix(IntraLanes.getLong(edge, index), IntraLanes.getLong(edge, index + 1), (position >> 1) & 31);
                position += step;
                index = Math.max(start + (position >> 6), limit);
                long column3 = mix(IntraLanes.getLong(edge, index), IntraLanes.getLong(edge, index + 1), (position >> 1) & 31);
                position += step;
                transpose(target, offset + x, stride, rows, column0, column1, column2, column3);
            }
        }
    }

    /**
     * The same for an upsampled edge. Only blocks up to 8x8 pixels have those.
     */
    private static void predictColumnsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step, int aboveStep) {
        int columns = (aboveStep == 0) ? width : Math.min(width, countLeftPixels(height - 1, aboveStep));
        int limit = START - 16;
        for (int x = 0, position = step; x < columns; x += 4) {
            long column0 = mixUpsampled(edge, Math.max(START + (position >> 5), limit), position & 31);
            position += step;
            long column1 = mixUpsampled(edge, Math.max(START + (position >> 5), limit), position & 31);
            position += step;
            long column2 = mixUpsampled(edge, Math.max(START + (position >> 5), limit), position & 31);
            position += step;
            long column3 = mixUpsampled(edge, Math.max(START + (position >> 5), limit), position & 31);
            position += step;
            transpose(target, offset + x, stride, height, column0, column1, column2, column3);
        }
    }

    /**
     * Writes four columns with four or eight pixels.
     */
    private static void transpose(byte[] target, int offset, int stride, int rows, long column0, long column1, long column2, long column3) {
        long even01 = (column0 & IntraLanes.EVEN) | ((column1 & IntraLanes.EVEN) << 8);
        long odd01 = ((column0 >>> 8) & IntraLanes.EVEN) | (column1 & IntraLanes.ODD);
        long even23 = (column2 & IntraLanes.EVEN) | ((column3 & IntraLanes.EVEN) << 8);
        long odd23 = ((column2 >>> 8) & IntraLanes.EVEN) | (column3 & IntraLanes.ODD);
        long rows04 = (even01 & IntraLanes.EVEN_LANES) | ((even23 & IntraLanes.EVEN_LANES) << 16);
        long rows15 = (odd01 & IntraLanes.EVEN_LANES) | ((odd23 & IntraLanes.EVEN_LANES) << 16);
        long rows26 = ((even01 >>> 16) & IntraLanes.EVEN_LANES) | (even23 & ~IntraLanes.EVEN_LANES);
        long rows37 = ((odd01 >>> 16) & IntraLanes.EVEN_LANES) | (odd23 & ~IntraLanes.EVEN_LANES);
        IntraLanes.setInt(target, offset, (int) rows04);
        IntraLanes.setInt(target, offset + stride, (int) rows15);
        IntraLanes.setInt(target, offset + (stride << 1), (int) rows26);
        IntraLanes.setInt(target, offset + (stride * 3), (int) rows37);
        if (rows == 4) return;
        offset += stride << 2;
        IntraLanes.setInt(target, offset, (int) (rows04 >>> 32));
        IntraLanes.setInt(target, offset + stride, (int) (rows15 >>> 32));
        IntraLanes.setInt(target, offset + (stride << 1), (int) (rows26 >>> 32));
        IntraLanes.setInt(target, offset + (stride * 3), (int) (rows37 >>> 32));
    }

}
