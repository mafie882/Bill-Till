package com.billtill.app.util

private const val MAX_PIXELS = 4_000_000L

/**
 * What to divide each side of a [width] x [height] photo by when showing it in
 * a [boxWidth] x [boxHeight] box: the largest power of two that still fills the
 * box, or more if that would still be a huge picture (a long, thin photo).
 */
internal fun photoSampleSize(width: Int, height: Int, boxWidth: Int, boxHeight: Int): Int {
    var sample = 1
    if (boxWidth > 0 && boxHeight > 0) {
        while (width / (sample * 2) >= boxWidth && height / (sample * 2) >= boxHeight) sample *= 2
    }
    while ((width / sample).toLong() * (height / sample) > MAX_PIXELS) sample *= 2
    return sample
}
