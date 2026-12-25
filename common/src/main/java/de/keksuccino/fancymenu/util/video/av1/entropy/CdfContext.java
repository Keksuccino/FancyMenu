package de.keksuccino.fancymenu.util.video.av1.entropy;

import org.jetbrains.annotations.NotNull;

/**
 * A complete set of adaptive CDFs, see {@link Cdfs} for the layout.
 */
public final class CdfContext {

    private static final long[] NON_COEFFICIENTS = DefaultCdfs.nonCoefficients();
    private static final long[][] COEFFICIENTS = {DefaultCdfs.coefficients(0), DefaultCdfs.coefficients(1), DefaultCdfs.coefficients(2), DefaultCdfs.coefficients(3)};
    /** The bits of the values, without the ones of the adaptation counter. */
    private static final long VALUES_MASK = (1L << 57) - 1L;

    final long @NotNull [] values = new long[Cdfs.LENGTH];

    /**
     * init_non_coeff_cdfs and init_coeff_cdfs: resets all CDFs to their default values.
     */
    public void setDefaults(int baseQIdx) {
        int qContext = (baseQIdx <= 20) ? 0 : (baseQIdx <= 60) ? 1 : (baseQIdx <= 120) ? 2 : 3;
        System.arraycopy(NON_COEFFICIENTS, 0, this.values, 0, Cdfs.NON_COEFFICIENT_LENGTH);
        System.arraycopy(COEFFICIENTS[qContext], 0, this.values, Cdfs.NON_COEFFICIENT_LENGTH, Cdfs.LENGTH - Cdfs.NON_COEFFICIENT_LENGTH);
    }

    public void copyFrom(@NotNull CdfContext source) {
        System.arraycopy(source.values, 0, this.values, 0, Cdfs.LENGTH);
    }

    /**
     * Copies the CDFs a tile ended with and prepares them for the next frame: sets all adaptation counters to 0, like load_cdfs of the specification does it.
     */
    public void saveFrom(@NotNull CdfContext tile) {
        this.save(tile.values, NON_COEFFICIENTS, 0);
        this.save(tile.values, COEFFICIENTS[0], Cdfs.NON_COEFFICIENT_LENGTH);
    }

    /**
     * @param defaults Any default values of the CDFs starting at {@code offset}, their counters are 0.
     */
    private void save(long[] source, long[] defaults, int offset) {
        long[] target = this.values;
        for (int i = 0; i < defaults.length; i++) {
            target[offset + i] = (source[offset + i] & VALUES_MASK) | (defaults[i] & ~VALUES_MASK);
        }
    }

}
