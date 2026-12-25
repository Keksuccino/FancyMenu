package de.keksuccino.fancymenu.util.video.webm;

/**
 * Colors of a video like the file describes them. The numbers of the primaries, the transfer function and the matrix are the ones of ITU-T H.273, which AV1 uses too. 2
 * means unspecified.
 *
 * @param range 0 = unspecified, 1 = limited (16 to 235), 2 = full (0 to 255), 3 = defined by the matrix and transfer function.
 * @param bitsPerChannel 0 = unspecified.
 */
public record WebmColorInfo(int primaries, int transferCharacteristics, int matrixCoefficients, int range, int bitsPerChannel) {

    public static final int UNSPECIFIED = 2;

    static final WebmColorInfo UNKNOWN = new WebmColorInfo(UNSPECIFIED, UNSPECIFIED, UNSPECIFIED, 0, 0);

}
