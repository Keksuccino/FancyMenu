package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the modes of intra blocks, in intra frames and in inter frames (sections 5.11.7, 5.11.22, 5.11.24 and 5.11.42 to 5.11.45 of the specification).
 */
final class IntraModeParser {

    private static final byte[] INTRA_MODE_CONTEXT = {0, 1, 2, 3, 4, 4, 4, 4, 3, 0, 1, 2, 0};

    private final RangeDecoder decoder;
    private final Block block;
    private final BlockContexts contexts;
    private final PaletteParser palette;

    private boolean allowPalette;
    private boolean enableFilterIntra;

    IntraModeParser(@NotNull RangeDecoder decoder, @NotNull Block block, @NotNull BlockContexts contexts, @NotNull PaletteParser palette) {
        this.decoder = decoder;
        this.block = block;
        this.contexts = contexts;
        this.palette = palette;
    }

    void startTile(@NotNull FrameHeader header) {
        this.allowPalette = header.allowScreenContentTools;
        this.enableFilterIntra = header.sequence.enableFilterIntra;
    }

    /** The part of intra_frame_mode_info for blocks without intra block copy. */
    void readIntraFrame() {
        int above = INTRA_MODE_CONTEXT[(this.contexts.above >>> BlockContexts.MODE_SHIFT) & 31];
        int left = INTRA_MODE_CONTEXT[(this.contexts.left >>> BlockContexts.MODE_SHIFT) & 31];
        this.read(this.decoder.symbol(Cdfs.INTRA_FRAME_Y_MODE + (((above * 5) + left) * Cdfs.INTRA_FRAME_Y_MODE_SIZE), Av1Constants.INTRA_MODES));
    }

    /** intra_block_mode_info. */
    void readInterFrame() {
        this.read(this.decoder.symbol(Cdfs.Y_MODE + (Av1Tables.SIZE_GROUP[this.block.size] * Cdfs.Y_MODE_SIZE), Av1Constants.INTRA_MODES));
    }

    private void read(int yMode) {
        Block block = this.block;
        block.isInter = false;
        block.useIntrabc = false;
        block.refFrame0 = Av1Constants.INTRA_FRAME;
        block.refFrame1 = Av1Constants.NONE;
        block.yMode = yMode;
        block.angleDeltaY = this.readAngleDelta(yMode);
        block.uvMode = Av1Constants.DC_PRED;
        block.angleDeltaUV = 0;
        if (block.hasChroma) this.readChromaMode(yMode);
        block.paletteSizeY = 0;
        block.paletteSizeUV = 0;
        if (this.allowPalette && (block.size >= Av1Constants.BLOCK_8X8) && (block.width4 <= 16) && (block.height4 <= 16)) this.palette.readModeInfo();
        this.readFilterIntra();
    }

    private int readAngleDelta(int mode) {
        if ((this.block.size < Av1Constants.BLOCK_8X8) || (mode < Av1Constants.V_PRED) || (mode > Av1Constants.D67_PRED)) return 0;
        return this.decoder.symbol(Cdfs.ANGLE_DELTA + ((mode - Av1Constants.V_PRED) * Cdfs.ANGLE_DELTA_SIZE), 7) - 3;
    }

    private void readChromaMode(int yMode) {
        Block block = this.block;
        boolean cflAllowed;
        if (block.lossless) {
            cflAllowed = Av1Tables.CHROMA_BLOCK_SIZE[block.size] == Av1Constants.BLOCK_4X4;
        } else {
            cflAllowed = (block.width4 <= 8) && (block.height4 <= 8);
        }
        if (cflAllowed) {
            block.uvMode = this.decoder.symbol(Cdfs.UV_MODE_CFL_ALLOWED + (yMode * Cdfs.UV_MODE_CFL_ALLOWED_SIZE), 14);
        } else {
            block.uvMode = this.decoder.symbol(Cdfs.UV_MODE_CFL_NOT_ALLOWED + (yMode * Cdfs.UV_MODE_CFL_NOT_ALLOWED_SIZE), 13);
        }
        if (block.uvMode == Av1Constants.UV_CFL_PRED) {
            this.readCflAlphas();
        } else {
            block.angleDeltaUV = this.readAngleDelta(block.uvMode);
        }
    }

    /** read_cfl_alphas. */
    private void readCflAlphas() {
        int signs = this.decoder.symbol(Cdfs.CFL_SIGN, 8) + 1;
        // 0: zero, 1: negative, 2: positive
        int signU = signs / 3;
        int signV = signs % 3;
        this.block.cflAlphaU = this.readCflAlpha(signU, signV);
        this.block.cflAlphaV = this.readCflAlpha(signV, signU);
    }

    private int readCflAlpha(int sign, int otherSign) {
        if (sign == 0) return 0;
        int context = ((sign - 1) * 3) + otherSign;
        int alpha = 1 + this.decoder.symbol(Cdfs.CFL_ALPHA + (context * Cdfs.CFL_ALPHA_SIZE), 16);
        return (sign == 1) ? -alpha : alpha;
    }

    /** filter_intra_mode_info. */
    private void readFilterIntra() {
        Block block = this.block;
        block.useFilterIntra = false;
        block.filterIntraMode = 0;
        if (!this.enableFilterIntra || (block.yMode != Av1Constants.DC_PRED) || (block.paletteSizeY != 0) || (block.width4 > 8) || (block.height4 > 8)) return;
        if (this.decoder.bool(Cdfs.FILTER_INTRA + (block.size * Cdfs.FILTER_INTRA_SIZE))) {
            block.useFilterIntra = true;
            block.filterIntraMode = this.decoder.symbol(Cdfs.FILTER_INTRA_MODE, 5);
        }
    }

}
