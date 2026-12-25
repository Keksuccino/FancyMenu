package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Motion vector prediction (section 7.10 of the specification) of one tile parser. The results are in the public fields until the next block.<br><br>
 *
 * A candidate is a long with Mv[ 0 ] in the lower and Mv[ 1 ] in the upper half, or 0 in the upper half for blocks with one reference frame. That way most of the code
 * works for both kinds of blocks.
 */
public final class MvPredictor {

    /** MAX_REF_MV_STACK_SIZE. */
    private static final int MAX_STACK_SIZE = 8;
    /** MV_BORDER. */
    private static final int MV_BORDER = 128;
    private static final long FIRST_MV_MASK = 0xFFFFFFFFL;

    /** NumMvFound. */
    public int numMvFound;
    /** NewMvContext, RefMvContext and ZeroMvContext. */
    public int newMvContext;
    public int refMvContext;
    public int zeroMvContext;
    /** RefStackMv[ idx ][ 0 ] and RefStackMv[ idx ][ 1 ], packed. */
    public final int[] refStackMv0 = new int[10];
    public final int[] refStackMv1 = new int[10];
    /** DrlCtxStack. */
    public final int[] drlContexts = new int[10];
    /** GlobalMvs[ 0 ] and GlobalMvs[ 1 ], packed. */
    public int globalMv0;
    public int globalMv1;
    /** NumSamples, set by {@link #findWarpSamples(Block)}. */
    public int numSamples;
    /** LocalValid and LocalWarpParams, set by {@link #estimateLocalWarp(Block)}. */
    public boolean localValid;
    public final int[] localWarpParams = new int[6];

    private final GlobalMvPredictor globalMvs = new GlobalMvPredictor();
    private final CompoundMvBuilder compoundMvs = new CompoundMvBuilder();
    private final LocalWarpEstimator warpEstimator = new LocalWarpEstimator();

    // Values of the frame and the tile
    private FrameHeader header;
    private ModeInfoMap modeInfo;
    private int[] cells;
    private int[] rowOffsets;
    private int stride;
    private long[] mvs;
    private int firstRecord;
    private int miRowStart;
    private int miRowEnd;
    private int miColStart;
    private int miColEnd;
    private int superblockMask;
    private int precision;
    private MotionField motionField;
    /** The motion field, its width and {@link MotionField#factors}. */
    private int[] field;
    private int fieldStride;
    private int[] projectionFactors;
    /** The last row of 64 pixels of the motion field that got requested. */
    private int fieldRow;
    /** RefFrameSignBias, one bit per reference frame. */
    private int signBias;

    // Values of the block
    private int reference0;
    private int reference1;
    private boolean compound;
    /** The bits that a cell of {@link ModeInfoMap} has if the block uses the needed reference frames. */
    private int wantedReferences;
    /** The bits of all reference frames below the wanted one: if a compound block has one of them, the wanted one is its second reference frame. 0 for compound. */
    private int lowerReferences;
    /** The bits of a candidate that belong to the block, only the lower half if it isn't a compound block. */
    private long candidateMask;
    /** The parts of a candidate that get replaced if its block uses warped global motion, and what they get replaced with. */
    private long globalMask;
    private long globalCandidate;

    // RefStackMv and WeightStack. The weights have one more entry, for candidates that don't fit anymore.
    private final long[] stack = new long[MAX_STACK_SIZE + 1];
    private final int[] weights = new int[MAX_STACK_SIZE + 1];
    private int stackSize;
    // Additional results of scanNear: the index of the candidate if there is only one block, otherwise -1, and how many scans are done
    private int nearIndex;
    private int nearScans;

    public void startTile(@NotNull DecodingFrame frame, int miRowStart, int miRowEnd, int miColStart, int miColEnd) {
        FrameHeader header = frame.header;
        this.header = header;
        this.modeInfo = frame.modeInfo;
        this.motionField = frame.motionField;
        this.field = this.motionField.field;
        this.fieldStride = this.motionField.width;
        this.projectionFactors = this.motionField.factors;
        this.fieldRow = -1;
        this.cells = this.modeInfo.cells;
        this.rowOffsets = this.modeInfo.rowOffsets;
        this.stride = this.modeInfo.stride;
        this.mvs = this.modeInfo.mvs;
        this.firstRecord = this.modeInfo.firstRecord(miRowStart, miColStart);
        this.miRowStart = miRowStart;
        this.miRowEnd = miRowEnd;
        this.miColStart = miColStart;
        this.miColEnd = miColEnd;
        this.superblockMask = frame.superblockSize4 - 1;
        this.precision = header.allowHighPrecisionMv ? MvMath.PRECISION_HIGH : (header.forceIntegerMv ? MvMath.PRECISION_INTEGER : MvMath.PRECISION_LOW);
        this.signBias = 0;
        for (int reference = Av1Constants.LAST_FRAME; reference <= Av1Constants.ALTREF_FRAME; reference++) {
            if (header.refFrameSignBias[reference]) this.signBias |= 1 << reference;
        }
        this.globalMvs.startFrame(header, this.precision);
        this.warpEstimator.startTile(frame, this.firstRecord);
    }

    /** find_mv_stack for the reference frames of the block. Also used for intra block copy, with the reference frame INTRA_FRAME. */
    public void findMvStack(@NotNull Block block) {
        this.startBlock(block);
        int miRow = block.miRow;
        int miCol = block.miCol;
        int width4 = block.width4;
        int height4 = block.height4;
        int position = this.rowOffsets[miRow] + miCol;
        int rowAbove = block.availU ? (this.rowOffsets[miRow - 1] + miCol) : 0;
        int endColumn = Math.min(Math.min(width4, this.header.miCols - miCol), 16);
        int endRow = Math.min(Math.min(height4, this.header.miRows - miRow), 16);

        // Both are the combined cells of all candidates, so they are 0 if there are none, and have CELL_NEW_MV if one of them has it
        int above = 0;
        int left = 0;
        // The candidate's index if there is only one block above or on the left, and how many of the 3 scans in this direction are done
        int aboveIndex = -1;
        int leftIndex = -1;
        int doneRows = 1;
        int doneColumns = 1;
        if (block.availU) {
            above = this.scanNear(rowAbove, 1, endColumn, ModeInfoMap.CELL_WIDTH_SHIFT, ModeInfoMap.CELL_HEIGHT_SHIFT, width4, height4);
            aboveIndex = this.nearIndex;
            doneRows = this.nearScans;
        }
        if (block.availL) {
            left = this.scanNear(position - 1, this.stride, endRow, ModeInfoMap.CELL_HEIGHT_SHIFT, ModeInfoMap.CELL_WIDTH_SHIFT, height4, width4);
            leftIndex = this.nearIndex;
            doneColumns = this.nearScans;
        }
        int aboveOnly = (aboveIndex >= 0) ? above : 0;
        int leftOnly = (leftIndex >= 0) ? left : 0;
        if (this.isAboveRightDecoded(block)) above |= this.scanPoint(this.cells[rowAbove + width4], aboveOnly, aboveIndex, leftOnly, leftIndex);
        int closeMatches = ((above != 0) ? 1 : 0) + ((left != 0) ? 1 : 0);
        boolean hasNewMv = ((above | left) & ModeInfoMap.CELL_NEW_MV) != 0;
        // The specification adds REF_CAT_LEVEL to the weights of these candidates. That's not needed, because they always stay in front of all others.
        int numNearest = this.stackSize;

        this.zeroMvContext = 0;
        if (this.header.useRefFrameMvs) this.scanTemporal(miRow, miCol, width4, height4);

        if (block.availU && block.availL) above |= this.scanPoint(this.cells[rowAbove - 1], aboveOnly, aboveIndex, leftOnly, leftIndex);
        // The rows and columns further away only use cells with an odd row and column
        int minWidth = (width4 >= 16) ? 4 : 2;
        int minHeight = (height4 >= 16) ? 4 : 2;
        int farRow = (miRow - 3) | 1;
        int farColumn = (miCol - 3) | 1;
        int firstRow = this.rowOffsets[miRow | 1];
        int firstColumn = miCol | 1;
        if ((doneRows < 2) && (farRow >= this.miRowStart)) above |= this.scan(this.rowOffsets[farRow] + firstColumn, 1, endColumn, ModeInfoMap.CELL_WIDTH_SHIFT, minWidth, width4);
        if ((doneColumns < 2) && (farColumn >= this.miColStart)) left |= this.scan(firstRow + farColumn, this.stride, endRow, ModeInfoMap.CELL_HEIGHT_SHIFT, minHeight, height4);
        if ((doneRows < 3) && (height4 > 1) && ((farRow - 2) >= this.miRowStart)) above |= this.scan(this.rowOffsets[farRow - 2] + firstColumn, 1, endColumn, ModeInfoMap.CELL_WIDTH_SHIFT, minWidth, width4);
        if ((doneColumns < 3) && (width4 > 1) && ((farColumn - 2) >= this.miColStart)) left |= this.scan(firstRow + farColumn - 2, this.stride, endRow, ModeInfoMap.CELL_HEIGHT_SHIFT, minHeight, height4);
        int totalMatches = ((above != 0) ? 1 : 0) + ((left != 0) ? 1 : 0);

        this.sort(0, numNearest);
        this.sort(numNearest, this.stackSize);
        if (this.stackSize < 2) this.searchExtra(block, position, rowAbove);
        this.finishStack(block, numNearest);
        this.setContexts(closeMatches, totalMatches, hasNewMv);
    }

    private void startBlock(@NotNull Block block) {
        int reference0 = block.refFrame0;
        int reference1 = block.refFrame1;
        this.stackSize = 0;
        this.reference0 = reference0;
        this.reference1 = reference1;
        this.compound = reference1 > Av1Constants.INTRA_FRAME;
        this.globalMv0 = this.globalMvs.predict(block, reference0);
        this.wantedReferences = 1 << (ModeInfoMap.CELL_REFERENCES_SHIFT + reference0);
        if (this.compound) {
            this.globalMv1 = this.globalMvs.predict(block, reference1);
            this.wantedReferences |= 1 << (ModeInfoMap.CELL_REFERENCES_SHIFT + reference1);
            this.lowerReferences = 0;
            this.candidateMask = -1L;
            this.globalMask = (this.globalMvs.isWarped(reference0) ? FIRST_MV_MASK : 0L) | (this.globalMvs.isWarped(reference1) ? ~FIRST_MV_MASK : 0L);
            this.globalCandidate = ((this.globalMv0 & FIRST_MV_MASK) | ((long) this.globalMv1 << 32)) & this.globalMask;
        } else {
            this.lowerReferences = (this.wantedReferences - 1) & ModeInfoMap.CELL_INTER_REFERENCES_MASK;
            this.candidateMask = FIRST_MV_MASK;
            this.globalMask = this.globalMvs.isWarped(reference0) ? FIRST_MV_MASK : 0L;
            this.globalCandidate = this.globalMv0 & this.globalMask;
        }
    }

    /**
     * The scan row or scan col process for the direct neighbors. Most of the time there is only one neighbor, and it's often large enough to be the candidate of the scans at
     * a distance of 3 and 5 cells too. Those get done at once then.
     *
     * @param end Number of cells in the row or column.
     * @param length4 Size of the block along the row or column.
     * @param depth4 Size of the block in the other direction.
     * @return All cells with a match, combined with OR.
     */
    private int scanNear(int position, int increment, int end, int lengthShift, int depthShift, int length4, int depth4) {
        int cell = this.cells[position];
        int length = 1 << ((cell >>> lengthShift) & 7);
        int minLength = (length4 >= 16) ? 4 : 1;
        this.nearIndex = -1;
        this.nearScans = 1;
        if ((length < end) || (length4 == 1)) return this.scan(position, increment, end, lengthShift, minLength, length4);
        int depth = 1 << ((cell >>> depthShift) & 7);
        // The scan at a distance of 5 cells doesn't exist for blocks with a size of 1
        int scans = (depth < 4) ? 1 : (((depth == 4) || (depth4 == 1)) ? 2 : 3);
        this.nearScans = scans;
        if ((cell & this.wantedReferences) != this.wantedReferences) return 0;
        this.nearIndex = this.addBlock(cell, Math.max(minLength, Math.min(length4, length)) * 2 * scans);
        return cell;
    }

    /**
     * The scan row and scan col processes (section 7.10.2.2 and 7.10.2.3).
     *
     * @param position Index of the first cell.
     * @param increment Distance between two cells of the row or column.
     * @param end Number of cells in the row or column.
     * @param sizeShift Position of the size of a block along the row or column inside of a cell.
     * @param minLength Minimum number of cells to move forward.
     * @param maxLength Size of the current block along the row or column.
     * @return All cells with a match, combined with OR.
     */
    private int scan(int position, int increment, int end, int sizeShift, int minLength, int maxLength) {
        int[] cells = this.cells;
        int wanted = this.wantedReferences;
        int found = 0;
        for (int i = 0; i < end; ) {
            int cell = cells[position + (i * increment)];
            int length = Math.max(minLength, Math.min(maxLength, 1 << ((cell >>> sizeShift) & 7)));
            if ((cell & wanted) == wanted) {
                found |= cell;
                this.addBlock(cell, length * 2);
            }
            i += length;
        }
        return found;
    }

    /**
     * The scan point process (section 7.10.2.4) for a cell that is decoded already.
     *
     * @param above The cell above if there is only one block above and it's a candidate, otherwise 0. Large neighbors often are the block at the corner too.
     */
    private int scanPoint(int cell, int above, int aboveIndex, int left, int leftIndex) {
        if ((cell & this.wantedReferences) != this.wantedReferences) return 0;
        if (cell == above) {
            this.weights[aboveIndex] += 4;
        } else if (cell == left) {
            this.weights[leftIndex] += 4;
        } else {
            this.addBlock(cell, 4);
        }
        return cell;
    }

    /**
     * If the scan point process can use the cell above the first column on the right side of the block. It's only decoded already if the block is in the lower half of the
     * smallest square of the partition tree that contains both, because the squares get decoded in the order top left, top right, bottom left, bottom right.
     */
    private boolean isAboveRightDecoded(@NotNull Block block) {
        int miRow = block.miRow;
        int miCol = block.miCol;
        int width4 = block.width4;
        if (!block.availU || (Math.max(width4, block.height4) > 16) || ((miCol + width4) >= this.miColEnd)) return false;
        if ((miRow & this.superblockMask) == 0) return true;
        // The highest bits in which the positions of the block and the cell differ are half of the size of that square
        int rowBit = miRow & -miRow;
        int columnBit = Integer.highestOneBit(miCol ^ (miCol + width4));
        if (rowBit != columnBit) return rowBit > columnBit;
        // PARTITION_VERT_A is the exception: it has two blocks on the left side, and the right one comes after both of them. Then the previous block is directly above.
        int above = this.cells[this.rowOffsets[miRow - 1] + miCol];
        return ((above & ModeInfoMap.CELL_RECORD_MASK) != this.modeInfo.lastRecord(miRow, miCol)) || ((1 << ((above >>> ModeInfoMap.CELL_WIDTH_SHIFT) & 7)) > width4);
    }

    /**
     * The search stack process and the compound search stack process (section 7.10.2.8 and 7.10.2.9). Motion vectors of the current frame never have more precision than
     * the frame allows, so they don't need the lower precision process.
     *
     * @return The index of the candidate in the stack, see {@link #add(long, int)}.
     */
    private int addBlock(int cell, int weight) {
        int shift = ((cell & this.lowerReferences) != 0) ? 32 : 0;
        long candidate = (this.mvs[this.firstRecord + (cell & ModeInfoMap.CELL_RECORD_MASK)] >>> shift) & this.candidateMask;
        // CELL_GLOBAL_MV is the sign bit
        if (cell < 0) candidate = (candidate & ~this.globalMask) | this.globalCandidate;
        return this.add(candidate, weight);
    }

    /**
     * Adds a candidate to the stack, or increases its weight if it's already there.
     *
     * @return Its index, or {@link #MAX_STACK_SIZE} if it doesn't fit anymore.
     */
    private int add(long candidate, int weight) {
        long[] stack = this.stack;
        int size = this.stackSize;
        int index;
        // Nearly all stacks are small, and starting a loop costs more than these comparisons
        if ((size > 0) && (stack[0] == candidate)) {
            index = 0;
        } else if ((size > 1) && (stack[1] == candidate)) {
            index = 1;
        } else {
            index = 2;
            while ((index < size) && (stack[index] != candidate)) {
                index++;
            }
            if (index >= size) {
                if (size < MAX_STACK_SIZE) {
                    stack[size] = candidate;
                    this.weights[size] = weight;
                    this.stackSize = size + 1;
                }
                return size;
            }
        }
        this.weights[index] += weight;
        return index;
    }

    /**
     * The temporal scan process (section 7.10.2.5). Positions are in units of 8 pixels here, because the motion field has one motion vector per 8x8 pixels.
     */
    private void scanTemporal(int miRow, int miCol, int width4, int height4) {
        this.zeroMvContext = 1;
        if (this.motionField.sourceCount == 0) return;
        int row64 = miRow >> 4;
        if (row64 != this.fieldRow) {
            this.motionField.ensureRow(row64);
            this.fieldRow = row64;
        }
        int[] field = this.field;
        int stride = this.fieldStride;
        int stepX = (width4 >= 16) ? 2 : 1;
        int stepY = (height4 >= 16) ? 2 : 1;
        int startX = miCol >> 1;
        int startY = miRow >> 1;
        int endX = Math.min(miCol + Math.min(width4, 16) + 1, this.miColEnd) >> 1;
        int endY = Math.min(miRow + Math.min(height4, 16) + 1, this.miRowEnd) >> 1;

        int lastValue = field[(startY * stride) + startX];
        int index = 0;
        if (lastValue != 0) {
            long candidate = this.projectCandidate(lastValue);
            if (isClose((int) candidate, this.globalMv0) && (!this.compound || isClose((int) (candidate >>> 32), this.globalMv1))) this.zeroMvContext = 0;
            index = this.add(candidate, 2);
        }
        int x = startX + stepX;
        for (int y = startY; y < endY; y += stepY) {
            for (; x < endX; x += stepX) {
                int value = field[(y * stride) + x];
                if (value == 0) continue;
                if (value == lastValue) {
                    this.weights[index] += 2;
                } else {
                    lastValue = value;
                    index = this.add(this.projectCandidate(value), 2);
                }
            }
            x = startX;
        }

        // Positions around the block, but only inside of the same 64x64 pixels
        if ((Math.min(width4, height4) < 2) || (Math.max(width4, height4) >= 16)) return;
        boolean below = (((miRow & 15) + height4) < 16) && ((miRow + height4) < this.miRowEnd);
        boolean right = (((miCol & 15) + width4) < 16) && ((miCol + width4) < this.miColEnd);
        int rowBelow = (startY + (height4 >> 1)) * stride;
        int columnRight = startX + (width4 >> 1);
        if (below && ((miCol & 15) >= 2)) this.addTemporal(field[rowBelow + startX - 1]);
        if (below && right) this.addTemporal(field[rowBelow + columnRight]);
        if (right && ((miRow + height4 - 2) < this.miRowEnd)) this.addTemporal(field[rowBelow - stride + columnRight]);
    }

    private void addTemporal(int value) {
        if (value != 0) this.add(this.projectCandidate(value), 2);
    }

    /**
     * Scales a motion vector of the motion field for the reference frames of the block.
     */
    private long projectCandidate(int value) {
        int row = MotionField.mvRow(value);
        int column = MotionField.mvColumn(value);
        int distance = value & MotionField.INFO_MASK;
        long candidate = this.projectMv(row, column, this.projectionFactors[(this.reference0 * 32) + distance]) & FIRST_MV_MASK;
        if (this.compound) candidate |= (long) this.projectMv(row, column, this.projectionFactors[(this.reference1 * 32) + distance]) << 32;
        return candidate;
    }

    private int projectMv(int row, int column, int factor) {
        return MvMath.lowerPrecision(BlockCommands.packMv(MvMath.project(row, factor), MvMath.project(column, factor)), this.precision);
    }

    private static boolean isClose(int mv, int globalMv) {
        return (Math.abs((mv >> 16) - (globalMv >> 16)) < 16) && (Math.abs((short) mv - (short) globalMv) < 16);
    }

    /**
     * The sorting process (section 7.10.2.11): highest weight first, equal weights keep their order.
     */
    private void sort(int start, int end) {
        int[] weights = this.weights;
        for (int i = start + 1; i < end; i++) {
            if (weights[i] > weights[i - 1]) this.moveForward(start, i);
        }
    }

    private void moveForward(int start, int index) {
        long[] stack = this.stack;
        int[] weights = this.weights;
        long candidate = stack[index];
        int weight = weights[index];
        do {
            stack[index] = stack[index - 1];
            weights[index] = weights[index - 1];
            index--;
        } while ((index > start) && (weight > weights[index - 1]));
        stack[index] = candidate;
        weights[index] = weight;
    }

    /**
     * The extra search process (section 7.10.2.12): looks for motion vectors with other reference frames if there are less than two candidates.
     */
    private void searchExtra(@NotNull Block block, int position, int rowAbove) {
        int size = Math.min(Math.min(16, Math.min(block.width4, this.header.miCols - block.miCol)), Math.min(block.height4, this.header.miRows - block.miRow));
        if (this.compound) this.compoundMvs.clear();
        if (block.availU) this.searchExtra(rowAbove, 1, size, ModeInfoMap.CELL_WIDTH_SHIFT);
        if (block.availL) this.searchExtra(position - 1, this.stride, size, ModeInfoMap.CELL_HEIGHT_SHIFT);
        if (this.compound) this.addCompoundCandidates();
    }

    private void searchExtra(int position, int increment, int size, int sizeShift) {
        for (int i = 0; (i < size) && (this.stackSize < 2); ) {
            int cell = this.cells[position + (i * increment)];
            int references = (cell & ModeInfoMap.CELL_INTER_REFERENCES_MASK) >> ModeInfoMap.CELL_REFERENCES_SHIFT;
            if (references != 0) {
                long mvs = this.mvs[this.firstRecord + (cell & ModeInfoMap.CELL_RECORD_MASK)];
                int first = Integer.numberOfTrailingZeros(references);
                references &= references - 1;
                // The add extra MV candidate process (section 7.10.2.13)
                if (this.compound) {
                    this.addExtraCompound(first, (int) mvs);
                    if (references != 0) this.addExtraCompound(Integer.numberOfTrailingZeros(references), (int) (mvs >>> 32));
                } else {
                    this.addExtraSingle(first, (int) mvs);
                    if (references != 0) this.addExtraSingle(Integer.numberOfTrailingZeros(references), (int) (mvs >>> 32));
                }
            }
            i += 1 << ((cell >>> sizeShift) & 7);
        }
    }

    private void addExtraSingle(int reference, int mv) {
        // The weight doesn't matter anymore, because the stack is sorted already
        this.add(this.alignDirection(mv, reference, this.reference0) & FIRST_MV_MASK, 0);
    }

    private void addExtraCompound(int reference, int mv) {
        this.compoundMvs.add(0, reference == this.reference0, this.alignDirection(mv, reference, this.reference0));
        this.compoundMvs.add(1, reference == this.reference1, this.alignDirection(mv, reference, this.reference1));
    }

    /**
     * Turns a motion vector around if one of the reference frames is before and the other one after the current frame.
     */
    private int alignDirection(int mv, int reference, int blockReference) {
        return (((this.signBias >> reference) ^ (this.signBias >> blockReference)) & 1) != 0 ? MvMath.negate(mv) : mv;
    }

    /**
     * Fills the stack with 2 candidates that got combined from the motion vectors of several blocks.
     */
    private void addCompoundCandidates() {
        long first = this.compoundCandidate(0);
        long second = this.compoundCandidate(1);
        if (this.stackSize == 0) {
            this.stack[0] = first;
            this.stack[1] = second;
        } else {
            this.stack[1] = (first == this.stack[0]) ? second : first;
        }
        this.stackSize = 2;
    }

    private long compoundCandidate(int index) {
        return (this.compoundMvs.get(0, index, this.globalMv0) & FIRST_MV_MASK) | ((long) this.compoundMvs.get(1, index, this.globalMv1) << 32);
    }

    /**
     * The part of the context and clamping process (section 7.10.2.14) for the stack.
     */
    private void finishStack(@NotNull Block block, int numNearest) {
        int size = this.stackSize;
        this.numMvFound = size;
        int minRow = -(block.miRow * 32) - MV_BORDER - (block.height4 * 32);
        int maxRow = ((this.header.miRows - block.miRow) * 32) + MV_BORDER;
        int minColumn = -(block.miCol * 32) - MV_BORDER - (block.width4 * 32);
        int maxColumn = ((this.header.miCols - block.miCol) * 32) + MV_BORDER;
        for (int i = 0; i < size; i++) {
            long candidate = this.stack[i];
            this.refStackMv0[i] = clamp((int) candidate, minRow, maxRow, minColumn, maxColumn);
            if (this.compound) this.refStackMv1[i] = clamp((int) (candidate >>> 32), minRow, maxRow, minColumn, maxColumn);
            this.drlContexts[i] = ((i + 1) >= size) ? 0 : ((i >= numNearest) ? 2 : (((i + 1) == numNearest) ? 1 : 0));
        }
        // Only possible with a single reference frame. These entries don't count as found.
        for (int i = size; i < 2; i++) {
            this.refStackMv0[i] = this.globalMv0;
        }
    }

    private static int clamp(int mv, int minRow, int maxRow, int minColumn, int maxColumn) {
        return BlockCommands.packMv(Math.max(minRow, Math.min(maxRow, mv >> 16)), Math.max(minColumn, Math.min(maxColumn, (short) mv)));
    }

    /**
     * The part of the context and clamping process (section 7.10.2.14) for NewMvContext and RefMvContext.
     */
    private void setContexts(int closeMatches, int totalMatches, boolean hasNewMv) {
        if (closeMatches == 0) {
            this.newMvContext = Math.min(totalMatches, 1);
            this.refMvContext = totalMatches;
        } else if (closeMatches == 1) {
            this.newMvContext = hasNewMv ? 2 : 3;
            this.refMvContext = 2 + totalMatches;
        } else {
            this.newMvContext = hasNewMv ? 4 : 5;
            this.refMvContext = 5;
        }
    }

    /** has_overlappable_candidates. */
    public boolean hasOverlappableCandidates(@NotNull Block block) {
        if (block.availU) {
            int row = this.rowOffsets[block.miRow - 1];
            int end = Math.min(this.header.miCols, block.miCol + block.width4);
            if (this.hasInterBlock(row, 1, block.miCol, end, ModeInfoMap.CELL_WIDTH_SHIFT)) return true;
        }
        if (block.availL) {
            // The rows of a superblock are directly behind each other, so this can start at row 0 of an imaginary map
            int column = this.rowOffsets[block.miRow] - (block.miRow * this.stride) + block.miCol - 1;
            int end = Math.min(this.header.miRows, block.miRow + block.height4);
            return this.hasInterBlock(column, this.stride, block.miRow, end, ModeInfoMap.CELL_HEIGHT_SHIFT);
        }
        return false;
    }

    private boolean hasInterBlock(int position, int increment, int start, int end, int sizeShift) {
        for (int i = start; i < end; ) {
            int cell = this.cells[position + ((i | 1) * increment)];
            if ((cell & ModeInfoMap.CELL_INTER_REFERENCES_MASK) != 0) return true;
            // Blocks are aligned to their size, so this is the start of the next one
            i = ((i | 1) | ((1 << ((cell >>> sizeShift) & 7)) - 1)) + 1;
        }
        return false;
    }

    /** find_warp_samples. */
    public void findWarpSamples(@NotNull Block block) {
        int position = this.rowOffsets[block.miRow] + block.miCol;
        int rowAbove = block.availU ? (this.rowOffsets[block.miRow - 1] + block.miCol) : 0;
        this.warpEstimator.findSamples(block, position, rowAbove, this.isAboveRightDecoded(block));
        this.numSamples = this.warpEstimator.numSamples;
    }

    /** Warp estimation (section 7.11.3.8) with the samples of the last {@link #findWarpSamples(Block)} call and Mv[ 0 ] of the block, including the check of the shear parameters. */
    public void estimateLocalWarp(@NotNull Block block) {
        this.warpEstimator.estimate(block, this.localWarpParams);
        this.localValid = this.warpEstimator.valid;
    }

}
