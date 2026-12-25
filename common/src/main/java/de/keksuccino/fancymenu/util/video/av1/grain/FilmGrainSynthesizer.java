package de.keksuccino.fancymenu.util.video.av1.grain;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.header.FilmGrainParams;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Film grain synthesis (section 7.18.3 of the specification). It only changes the frames that get shown, never the reference frames.
 */
public final class FilmGrainSynthesizer {

    private final LumaGrain luma = new LumaGrain();
    private final ChromaGrain cb = new ChromaGrain();
    private final ChromaGrain cr = new ChromaGrain();
    private final int[] scaling = new int[256];
    private boolean hasLuma;
    /** Film grain is always for both chroma planes or for none of them. */
    private boolean hasChroma;

    /** Generates the grain templates and scaling tables for a frame. Has to get called before {@link #apply}, which can run on several threads afterwards. */
    public void prepare(@NotNull FilmGrainParams params, boolean monoChrome, boolean identityMatrix) {
        this.hasLuma = params.numYPoints > 0;
        this.hasChroma = !monoChrome && (params.chromaScalingFromLuma || (params.numCbPoints > 0));
        this.fillScaling(params.numYPoints, params.pointYValue, params.pointYScaling);
        if (this.hasLuma) this.luma.prepare(params, this.scaling);
        GrainTemplate lumaTemplate = this.hasLuma ? this.luma.template : null;
        if (!this.hasChroma) return;
        if (!params.chromaScalingFromLuma) this.fillScaling(params.numCbPoints, params.pointCbValue, params.pointCbScaling);
        this.cb.prepare(params, false, this.scaling, lumaTemplate, null, identityMatrix);
        if (!params.chromaScalingFromLuma) this.fillScaling(params.numCrPoints, params.pointCrValue, params.pointCrScaling);
        this.cr.prepare(params, true, this.scaling, lumaTemplate, this.cb, identityMatrix);
    }

    /**
     * Scaling lookup initialization process (section 7.18.3.4): straight lines between the points, and the values of the first and the last point outside of them.
     */
    private void fillScaling(int points, int[] values, int[] scaling) {
        if (points == 0) {
            Arrays.fill(this.scaling, 0);
            return;
        }
        Arrays.fill(this.scaling, 0, values[0], scaling[0]);
        for (int i = 0; i < points - 1; i++) {
            int deltaX = values[i + 1] - values[i];
            int delta = (scaling[i + 1] - scaling[i]) * ((65536 + (deltaX >> 1)) / deltaX);
            for (int x = 0; x < deltaX; x++) {
                this.scaling[values[i] + x] = scaling[i] + (((x * delta) + 32768) >> 16);
            }
        }
        Arrays.fill(this.scaling, values[points - 1], 256, scaling[points - 1]);
    }

    /**
     * Writes the source frame with grain into the target frame, which has to be another frame. Its memory outside of the picture gets random values. Planes without grain get
     * copied. Different rows can get done by different threads at the same time, in any order.
     *
     * @param firstRow Number of the first row with a height of 32 luma pixels.
     * @param endRow Number of the row after the last one.
     */
    public void apply(@NotNull Av1Frame source, @NotNull Av1Frame target, int width, int height, int firstRow, int endRow) {
        int endY = Math.min(endRow << 5, height);
        for (int y = firstRow << 5; y < endY; y += 2) {
            // The chroma rows need the luma row of the target as temporary memory, so they always have to come before it
            if (source.numPlanes > 1) this.applyChroma(source, target, width, y);
            this.applyLuma(source, target, width, y);
            if (y + 1 < endY) this.applyLuma(source, target, width, y + 1);
        }
    }

    private void applyLuma(Av1Frame source, Av1Frame target, int width, int y) {
        int from = Av1Frame.ORIGIN + (y * source.strides[0]);
        int to = Av1Frame.ORIGIN + (y * target.strides[0]);
        if (this.hasLuma) {
            this.luma.writeRow(source.planes[0], from, target.planes[0], to, target.strides[0], width, y);
        } else {
            System.arraycopy(source.planes[0], from, target.planes[0], to, width);
        }
    }

    private void applyChroma(Av1Frame source, Av1Frame target, int width, int lumaY) {
        int averages = Av1Frame.ORIGIN + (lumaY * target.strides[0]);
        if (this.hasChroma) ChromaGrain.averageLuma(source.planes[0], Av1Frame.ORIGIN + (lumaY * source.strides[0]), target.planes[0], averages, width);
        int chromaWidth = (width + 1) >> 1;
        for (int plane = 1; plane < 3; plane++) {
            int from = Av1Frame.ORIGIN + ((lumaY >> 1) * source.strides[plane]);
            int to = Av1Frame.ORIGIN + ((lumaY >> 1) * target.strides[plane]);
            if (this.hasChroma) {
                ChromaGrain grain = (plane == 1) ? this.cb : this.cr;
                grain.writeRow(source.planes[plane], from, target.planes[0], averages, target.planes[plane], to, target.strides[plane], chromaWidth, lumaY >> 1);
            } else {
                System.arraycopy(source.planes[plane], from, target.planes[plane], to, chromaWidth);
            }
        }
    }

}
